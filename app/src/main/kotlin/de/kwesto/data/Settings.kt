package de.kwesto.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap

/**
 * A damaged file (the phone went off while writing, a broken storage) starts empty. Without this every look into it
 * fails, so the app would crash at each start until its data is cleared by hand. Lost with the phone's file: the list
 * of accounts, so the app asks for the login again. The games themselves are on the server.
 */
internal fun startEmpty() = ReplaceFileCorruptionHandler { emptyPreferences() }

private val Context.dataStore by preferencesDataStore(name = "settings", corruptionHandler = startEmpty())

/** One file per account, opened once per process (DataStore allows no second one on the same file). */
private val accountStores = ConcurrentHashMap<Int, DataStore<Preferences>>()

private fun accountStore(context: Context, id: Int): DataStore<Preferences> = accountStores.computeIfAbsent(id) {
    val app = context.applicationContext
    PreferenceDataStoreFactory.create(startEmpty()) { app.preferencesDataStoreFile(accountFile(id)) }
}

private const val NOBODY = 0   // no account: a file that stays empty

private fun accountFile(id: Int) = "account-$id"

/**
 * What the login offers when no account is there: the last server and name typed.
 * [newsSeen]: the newest app version (code) whose release notes were shown; null on a fresh install.
 */
data class Saved(val origin: String?, val name: String?, val newsSeen: Int?)

/**
 * What the app remembers for this phone, whoever plays: the list of accounts, the app lock, the icon, what was
 * asked and shown once. What belongs to one account is in [AccountSettings]: get the active one's with
 * [active], or read it here (the widgets always show the active account). The login itself is the cookie in
 * the WebView's store.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Settings(private val context: Context) {
    private val originKey = stringPreferencesKey("server")
    private val nameKey = stringPreferencesKey("name")
    private val newsKey = intPreferencesKey("news_seen")
    private val schemeKey = stringPreferencesKey("scheme")
    private val askedKey = booleanPreferencesKey("notify_asked")
    private val exactKey = booleanPreferencesKey("exact_asked")
    private val iconKey = booleanPreferencesKey("icon_follows_scheme")
    private val lockOnKey = booleanPreferencesKey("lock_on")
    private val lockAfterKey = intPreferencesKey("lock_after")

    suspend fun load(): Saved = context.dataStore.data.first().let { Saved(it[originKey], it[nameKey], it[newsKey]) }

    // ------------------------------------------------------------------ accounts

    /** The accounts on this phone. The first look of a process takes over what an older app kept. */
    suspend fun accounts(): AccountList {
        ready()
        return AccountList.of(context.dataStore.data.first()[ACCOUNTS_KEY]) ?: AccountList()
    }

    private fun accountsFlow(): Flow<AccountList> = flow {
        ready()
        emitAll(context.dataStore.data.map { AccountList.of(it[ACCOUNTS_KEY]) ?: AccountList() }.distinctUntilChanged())
    }

    /** Changes the list in one step and returns the new one; [change] returns null: it stays as it was. */
    suspend fun editAccounts(change: (AccountList) -> AccountList?): AccountList? {
        ready()
        var changed: AccountList? = null
        context.dataStore.edit { prefs ->
            changed = change(AccountList.of(prefs[ACCOUNTS_KEY]) ?: AccountList())
            changed?.let { prefs[ACCOUNTS_KEY] = it.json() }
        }
        return changed
    }

    /** What the phone keeps for the active account. Hold on to it for one piece of work (see [AccountSettings]). */
    suspend fun active(): AccountSettings = of(accounts().current)

    fun of(account: Account?): AccountSettings = AccountSettings(account, accountStore(context, account?.id ?: NOBODY))

    /** Is [settings]' account still the active one? What it found out may only be shown then. */
    suspend fun isActive(settings: AccountSettings): Boolean = accounts().active == settings.account?.id

    /** Once per process: the old values into the first account's file, and files of removed accounts away. */
    private suspend fun ready() {
        if (prepared) return
        preparing.withLock {
            if (prepared) return
            takeOver(context.dataStore) { accountStore(context, it) }
            val ids = AccountList.of(context.dataStore.data.first()[ACCOUNTS_KEY])?.list.orEmpty().map { it.id }.toSet() + NOBODY
            val wanted = ids.map { context.preferencesDataStoreFile(accountFile(it)).name }
            context.preferencesDataStoreFile(accountFile(NOBODY)).parentFile?.listFiles().orEmpty()
                .filter { it.name.startsWith(accountFile(0).dropLast(1)) && it.name !in wanted }.forEach { it.delete() }
            prepared = true
        }
    }

    // The active account's values, read here for whoever only shows them. They follow a switch by themselves.

    private fun <T> ofActive(read: (AccountSettings) -> Flow<T>): Flow<T> =
        accountsFlow().map { it.current }.distinctUntilChanged().flatMapLatest { read(of(it)) }.distinctUntilChanged()

    suspend fun loadReminders(): KeptReminders = active().loadReminders()

    fun remindersFlow(): Flow<KeptReminders> = ofActive { it.remindersFlow() }

    fun tapsFlow(): Flow<List<QueuedTap>> = ofActive { it.tapsFlow() }

    fun tapRefusedFlow(): Flow<RefusedTap?> = ofActive { it.tapRefusedFlow() }

    suspend fun petPleased(): Long = active().petPleased()

    fun petPleasedFlow(): Flow<Long> = ofActive { it.petPleasedFlow() }

    // ------------------------------------------------------------------ this phone

    /** The color scheme shown last, for the screens before the sign-in, the widgets and the start (null = never seen one). */
    suspend fun loadScheme(): String? = context.dataStore.data.first()[schemeKey]

    /** The page of [settings]' account said its scheme: shown now, and kept for it when the player comes back to it. */
    suspend fun saveScheme(id: String, settings: AccountSettings? = null) {
        settings?.saveScheme(id)
        context.dataStore.edit { it[schemeKey] = id }
    }

    /** The scheme as it changes: the widget follows the page's scheme too. */
    fun schemeFlow(): Flow<String?> = context.dataStore.data.map { it[schemeKey] }.distinctUntilChanged()

    /** Asked for the notification permission once already (Android 13+): never again by itself. */
    suspend fun notifyAsked(): Boolean = context.dataStore.data.first()[askedKey] == true

    suspend fun saveNotifyAsked() {
        context.dataStore.edit { it[askedKey] = true }
    }

    /** Asked for exact alarms ("Alarms & reminders", Android 12+) once already: never again by itself. */
    suspend fun exactAsked(): Boolean = context.dataStore.data.first()[exactKey] == true

    suspend fun saveExactAsked() {
        context.dataStore.edit { it[exactKey] = true }
    }

    /** The app icon in the scheme's color (AppIcon.kt). Of this phone, like the app lock: it is this launcher's icon. */
    suspend fun iconFollowsScheme(): Boolean = context.dataStore.data.first()[iconKey] == true

    suspend fun saveIconFollowsScheme(on: Boolean) {
        context.dataStore.edit { it[iconKey] = on }
    }

    /** The app lock (data/AppLock.kt): on, and after how many seconds in the background it locks again. */
    suspend fun lockOn(): Boolean = context.dataStore.data.first()[lockOnKey] == true

    suspend fun lockAfter(): Int = lockAfterOf(context.dataStore.data.first()[lockAfterKey])

    suspend fun saveLockOn(on: Boolean) {
        context.dataStore.edit { it[lockOnKey] = on }
    }

    suspend fun saveLockAfter(seconds: Int) {
        context.dataStore.edit { it[lockAfterKey] = lockAfterOf(seconds) }
    }

    suspend fun saveNewsSeen(code: Int) {
        context.dataStore.edit { it[newsKey] = code }
    }

    /** The login's server and name (never the password), so without an account it is half filled in next time. */
    suspend fun saveServer(origin: String) {
        context.dataStore.edit { it[originKey] = origin }
    }

    suspend fun saveName(name: String) {
        context.dataStore.edit { it[nameKey] = name }
    }

    private companion object {
        val preparing = Mutex()
        @Volatile var prepared = false
    }
}
