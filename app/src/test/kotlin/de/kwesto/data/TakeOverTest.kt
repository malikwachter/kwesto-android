package de.kwesto.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** What an app before v0.9 kept for its one account moves into that account's own file. */
class TakeOverTest {
    @get:Rule val folder = TemporaryFolder()

    private lateinit var phone: DataStore<Preferences>
    private lateinit var first: DataStore<Preferences>

    @Before
    fun files() {
        phone = store("settings")
        first = store("account-1")
    }

    private fun store(name: String) = PreferenceDataStoreFactory.create { folder.root.resolve("$name.preferences_pb") }
    private fun DataStore<Preferences>.now() = runBlocking { data.first() }
    private fun takeOver() = runBlocking { takeOver(phone) { if (it == 1) first else error("only one account") } }
    private fun text(name: String) = stringPreferencesKey(name)

    private val reminders = """{"reminders": [], "last_auto_battle": null, "game": "g1"}"""

    /** A phone with v0.8, everything in use. */
    private fun oldApp() = runBlocking {
        phone.edit {
            it[text("server")] = "https://kwesto.example.org"
            it[text("name")] = "Alex"
            it[text("account")] = "https://kwesto.example.org\nAlex"
            it[text("scheme")] = "ocean"
            it[text("reminders")] = reminders
            it[longPreferencesKey("reminders_at")] = 1_000L
            it[stringSetPreferencesKey("reminders_shown")] = setOf("daily-1")
            it[text("check_queue")] = queueToJson(listOf(QueuedCheck(7, "2026-12-24")))
            it[text("tap_queue")] = tapsToJson(listOf(QueuedTap(5, "2026-12-24", "abc")))
            it[text("game")] = "g1"
            it[text("newest_day")] = "2026-12-24"
            it[text("backup_folder")] = "content://folder"
            it[text("backup_last")] = "2026-12-24"
            it[text("backup_account")] = "https://kwesto.example.org\nAlex"
            it[booleanPreferencesKey("lock_on")] = true
            it[booleanPreferencesKey("icon_follows_scheme")] = true
        }
    }

    @Test
    fun everythingOfTheAccountMovesAndNobodyIsLoggedOut() {
        oldApp()
        takeOver()
        val list = AccountList.of(phone.now()[ACCOUNTS_KEY])!!
        // The WebView's usual storage (no profile), where the login's cookie already lies.
        assertEquals(Account(1, "https://kwesto.example.org", "Alex", null), list.current)
        val own = AccountSettings(list.current, first)
        runBlocking {
            assertEquals(reminders, own.loadReminders().text)
            assertEquals(1_000L, own.loadReminders().receivedAt)
            assertEquals(setOf("daily-1"), own.loadReminders().shown)
            assertEquals(1, own.loadReminders().account)
            assertEquals(listOf(QueuedCheck(7, "2026-12-24")), own.loadQueue())
            assertEquals(listOf(QueuedTap(5, "2026-12-24", "abc")), own.loadTaps())
            assertEquals("g1", own.game())
            assertEquals("2026-12-24", own.newestDay())
            assertEquals("content://folder", own.backupFolder())
            assertEquals("2026-12-24", own.backupState().last)
            assertEquals("ocean", own.loadScheme())
        }
        // The phone's own things stay where they are.
        assertEquals(true, phone.now()[booleanPreferencesKey("lock_on")])
        assertNull(first.now()[booleanPreferencesKey("lock_on")])
        assertEquals("ocean", phone.now()[text("scheme")])
    }

    @Test
    fun theOldValuesGoAtTheNextStart() {
        oldApp()
        takeOver()
        assertEquals(reminders, phone.now()[text("reminders")])   // still there, in case something went wrong
        val moved = first.now()
        takeOver()
        assertNull(phone.now()[text("reminders")])
        assertNull(phone.now()[text("check_queue")])
        assertNull(phone.now()[text("account")])
        assertNull(phone.now()[text("backup_account")])   // server and name: nothing reads it any more
        assertEquals("https://kwesto.example.org", phone.now()[text("server")])
        assertEquals(true, phone.now()[booleanPreferencesKey("icon_follows_scheme")])
        assertEquals(moved, first.now())   // not copied a second time
    }

    @Test
    fun interruptedItSimplyStartsAgain() {
        oldApp()
        runBlocking { first.edit { it[text("reminders")] = "half" ; it[text("tap_refused")] = "left over" } }
        try {
            runBlocking { takeOver(phone) { error("the phone went off") } }
            fail("should have stopped")
        } catch (_: IllegalStateException) {}
        assertNull(phone.now()[ACCOUNTS_KEY])
        takeOver()
        assertEquals(reminders, first.now()[text("reminders")])
        assertNull(first.now()[text("tap_refused")])
    }

    @Test
    fun withoutALoginThereIsNoAccount() {
        takeOver()
        runBlocking { phone.edit { it[text("server")] = "https://kwesto.example.org" } }   // only the address was typed
        takeOver()
        assertNull(phone.now()[ACCOUNTS_KEY])
        assertTrue(first.now().asMap().isEmpty())
    }

    /** A job that started for one account goes on writing there, whoever plays by then. */
    @Test
    fun twoAccountsNeverShareAnything() = runBlocking {
        val second = store("account-2")
        val job = AccountSettings(Account(1, "https://kwesto.example.org", "Alex"), first)
        val now = AccountSettings(Account(2, "https://kwesto.example.org", "Robin", "account-2"), second)
        job.editQueue { it + QueuedCheck(7, "2026-12-24") }
        now.editTaps { it + QueuedTap(5, "2026-12-24", "x") }
        assertEquals(1, job.waitingCount())
        assertEquals(emptyList<QueuedCheck>(), now.loadQueue())
        now.forgetAll()
        assertEquals(1, job.waitingCount())
        assertEquals(0, now.waitingCount())
    }
}
