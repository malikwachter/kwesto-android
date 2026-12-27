package de.kwesto.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The newest game day the app has seen: what may still wait offline hangs on it. */
class NewestDayTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var own: AccountSettings
    private val hour = 3_600_000L

    @Before
    fun file() {
        val store = PreferenceDataStoreFactory.create { folder.root.resolve("account-1.preferences_pb") }
        own = AccountSettings(Account(1, "https://kwesto.example.org", "Alex", null), store)
    }

    private fun answer(day: String) = """{"reminders": [], "last_auto_battle": null, "today": {"day": "$day", "until": 7200}}"""

    /** An answer from the server on [day], as Reminding keeps it. */
    private suspend fun answered(day: String) {
        own.saveServerDay(day)
        own.saveReminders(KeptReminders(answer(day), 0, emptySet(), null))
    }

    /** May a tick made on [day] wait, an hour after the last answer? */
    private suspend fun refused(day: String) = own.loadReminders().let {
        queueRefusal(day, dayClock(it.text, it.receivedAt), hour, own.newestDay())
    }

    @Test
    fun afterTheServersClockJumpedAheadTicksCanWaitAgain() = runBlocking {
        answered("2027-01-25")   // the server's clock was a month ahead for one answer
        answered("2026-12-26")   // and is right again
        assertEquals("2026-12-26", own.newestDay())
        assertNull(refused("2026-12-26"))
    }

    @Test
    fun aDayTheAppOnlyCountedNeverGoesBack() = runBlocking {
        answered("2026-12-26")
        assertEquals("2026-12-27", own.countDayNow(own.loadReminders(), 3 * hour))   // offline over the day change
        own.saveNewestDay("2026-12-26")
        assertEquals("2026-12-27", own.newestDay())
        assertEquals(QUEUE_DAY_OVER, refused("2026-12-26"))   // the phone's clock was set back
    }
}
