package de.kwesto.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "settings")

/**
 * What the app remembers between starts. The login itself is the cookie in the WebView's cookie store.
 * [newsSeen]: the newest app version (code) whose release notes were shown; null on a fresh install.
 */
/** One account: the server and the name as typed at the login (names are told apart by case there too). */
fun accountId(origin: String, name: String): String = "$origin\n$name"

data class Saved(val origin: String?, val name: String?, val newsSeen: Int?)

/**
 * What the reminders keep between alarms (see [Settings.loadReminders]). [text] null: nothing planned.
 * [later]: the reminders the player put off ("later" button). [bossAsked]: [text] was asked for with ?boss=1.
 */
data class KeptReminders(
    val text: String?,
    val receivedAt: Long,
    val shown: Set<String>,
    val seenBattle: Long?,
    val later: List<Reminder> = emptyList(),
    val bossAsked: Boolean = false,
) {
    val answer: ReminderAnswer? get() = text?.let { parseReminders(it, receivedAt) }

    /**
     * Asked for the boss and there is none: just beaten, or a new game's first day. The next one comes with the next
     * quest, at the latest with the next day. Servers before 0.14 had no such time: there it means nothing.
     */
    val bossGone: Boolean get() = bossAsked && answer?.let { it.boss == null && it.firstDay != null } == true
}

class Settings(private val context: Context) {
    private val originKey = stringPreferencesKey("server")
    private val nameKey = stringPreferencesKey("name")
    private val newsKey = intPreferencesKey("news_seen")
    private val schemeKey = stringPreferencesKey("scheme")
    private val remindersKey = stringPreferencesKey("reminders")
    private val remindersAtKey = longPreferencesKey("reminders_at")
    private val shownKey = stringSetPreferencesKey("reminders_shown")
    private val battleKey = longPreferencesKey("battle_seen")
    private val laterKey = stringSetPreferencesKey("reminders_later")
    private val bossAskedKey = booleanPreferencesKey("reminders_boss_asked")
    private val askedKey = booleanPreferencesKey("notify_asked")
    private val exactKey = booleanPreferencesKey("exact_asked")
    private val queueKey = stringPreferencesKey("check_queue")
    private val tapsKey = stringPreferencesKey("tap_queue")
    private val tapRefusedKey = stringPreferencesKey("tap_refused")
    private val gameKey = stringPreferencesKey("game")
    private val iconKey = booleanPreferencesKey("icon_follows_scheme")
    private val lockOnKey = booleanPreferencesKey("lock_on")
    private val lockAfterKey = intPreferencesKey("lock_after")
    private val newestDayKey = stringPreferencesKey("newest_day")
    private val petPleasedKey = longPreferencesKey("pet_pleased")
    private val goalKey = longPreferencesKey("goal_notified")
    private val encounterKey = longPreferencesKey("encounter_notified")
    private val backupFolderKey = stringPreferencesKey("backup_folder")
    private val backupNameKey = stringPreferencesKey("backup_name")
    private val backupLastKey = stringPreferencesKey("backup_last")
    private val backupProblemKey = stringPreferencesKey("backup_problem")
    private val backupGameKey = stringPreferencesKey("backup_game")
    private val backupGameFolderKey = stringPreferencesKey("backup_game_folder")
    private val backupAccountKey = stringPreferencesKey("backup_account")
    private val accountKey = stringPreferencesKey("account")

    suspend fun load(): Saved = context.dataStore.data.first().let { Saved(it[originKey], it[nameKey], it[newsKey]) }

    /** The page's color scheme, kept for the screens before the sign-in (null = never seen one). */
    suspend fun loadScheme(): String? = context.dataStore.data.first()[schemeKey]

    suspend fun saveScheme(id: String) {
        context.dataStore.edit { it[schemeKey] = id }
    }

    /**
     * Reminders (data/Reminders.kt): the server's last answer as it came and when it came (the times
     * in it count from then), the keys already shown and the newest auto battle known.
     * Only on this phone: allowBackup is off, so quest titles in it don't go to a cloud backup either.
     */
    suspend fun loadReminders(): KeptReminders = keptOf(context.dataStore.data.first())

    /** The same as they change: the home screen widget redraws itself with every new answer. */
    fun remindersFlow(): Flow<KeptReminders> = context.dataStore.data.map(::keptOf).distinctUntilChanged()

    /** The scheme as it changes: the widget follows the page's scheme too. */
    fun schemeFlow(): Flow<String?> = context.dataStore.data.map { it[schemeKey] }.distinctUntilChanged()

    private fun keptOf(it: Preferences) = KeptReminders(
        it[remindersKey], it[remindersAtKey] ?: 0L, it[shownKey].orEmpty(), it[battleKey],
        it[laterKey].orEmpty().mapNotNull(::reminderFromJson), it[bossAskedKey] ?: false,
    )

    suspend fun saveReminders(kept: KeptReminders) {
        context.dataStore.edit {
            if (kept.text == null) it.remove(remindersKey) else it[remindersKey] = kept.text
            it[remindersAtKey] = kept.receivedAt
            it[shownKey] = kept.shown
            it[bossAskedKey] = kept.bossAsked
            if (kept.seenBattle == null) it.remove(battleKey) else it[battleKey] = kept.seenBattle
        }
    }

    /** Until when the widget "pet" is pleased about new XP (data/PetWidget.kt); 0 = not. */
    suspend fun petPleased(): Long = petPleasedFlow().first()

    fun petPleasedFlow(): Flow<Long> = context.dataStore.data.map { it[petPleasedKey] ?: 0L }.distinctUntilChanged()

    suspend fun savePetPleased(until: Long) {
        context.dataStore.edit { it[petPleasedKey] = until }
    }

    /**
     * Changes the reminders put off, in one step (read and write together): the "later" button and an
     * alarm at the same moment must not lose each other's change. saveReminders() leaves them alone.
     */
    suspend fun editLater(change: (List<Reminder>) -> List<Reminder>) {
        context.dataStore.edit {
            it[laterKey] = change(it[laterKey].orEmpty().mapNotNull(::reminderFromJson)).map(::reminderToJson).toSet()
        }
    }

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

    /** Ticks waiting for the server (data/CheckQueue.kt). Only on this phone, like the reminders. */
    suspend fun loadQueue(): List<QueuedCheck> = queueFromJson(context.dataStore.data.first()[queueKey])

    /** Changes the waiting ticks in one step: a tap and the sending at the same moment keep both. */
    suspend fun editQueue(change: (List<QueuedCheck>) -> List<QueuedCheck>) {
        context.dataStore.edit {
            val queue = change(queueFromJson(it[queueKey]))
            if (queue.isEmpty()) it.remove(queueKey) else it[queueKey] = queueToJson(queue)
        }
    }

    /** Habit taps waiting for the server (data/HabitWidget.kt). Only on this phone, like the ticks. */
    suspend fun loadTaps(): List<QueuedTap> = tapsFromJson(context.dataStore.data.first()[tapsKey])

    /** The waiting taps as they change: the habit widgets count them and mark them "waiting". */
    fun tapsFlow(): Flow<List<QueuedTap>> = context.dataStore.data.map { tapsFromJson(it[tapsKey]) }.distinctUntilChanged()

    /** Changes the waiting taps in one step, like [editQueue]. */
    suspend fun editTaps(change: (List<QueuedTap>) -> List<QueuedTap>) {
        context.dataStore.edit {
            val taps = change(tapsFromJson(it[tapsKey]))
            if (taps.isEmpty()) it.remove(tapsKey) else it[tapsKey] = tapsToJson(taps)
        }
    }

    /** The last waiting tap the server refused (data/HabitWidget.kt RefusedTap), as it changes; null = none. */
    fun tapRefusedFlow(): Flow<RefusedTap?> = context.dataStore.data.map { refusedFromJson(it[tapRefusedKey]) }.distinctUntilChanged()

    suspend fun saveTapRefused(refused: RefusedTap?) {
        context.dataStore.edit { if (refused == null) it.remove(tapRefusedKey) else it[tapRefusedKey] = refusedToJson(refused) }
    }

    /**
     * The game's id of the last answer (data/HabitWidget.kt gameReplaced), null = none seen. Kept over a
     * log out: another account is another game, its ids mean other quests too.
     */
    suspend fun game(): String? = context.dataStore.data.first()[gameKey]

    suspend fun saveGame(id: String) {
        context.dataStore.edit { it[gameKey] = id }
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

    /** The latest game day the app has seen (a clock set back never goes before it). */
    suspend fun newestDay(): String? = context.dataStore.data.first()[newestDayKey]

    suspend fun saveNewestDay(day: String) {
        context.dataStore.edit { prefs -> newestDay(prefs[newestDayKey], day)?.let { prefs[newestDayKey] = it } }
    }

    /**
     * The game day at [now] as the app counts it on from the [kept] answer (data/CheckQueue.kt gameDayAt),
     * also kept as the newest: a day the app counted on by itself (offline over the day change) is seen
     * too, so a clock set back afterwards can't queue a tick for the day before. Null: not known.
     */
    suspend fun countDayNow(kept: KeptReminders, now: Long): String? =
        gameDayAt(dayClock(kept.text, kept.receivedAt), now)?.also { saveNewestDay(it) }

    /** Logged out: the next login (another account, a server with another clock) starts its own days. */
    suspend fun forgetNewestDay() {
        context.dataStore.edit { it.remove(newestDayKey) }
    }

    /** The goal reward the app last said "enough gold" for (data/GoalReward.kt), null = none. */
    suspend fun goalNotified(): Long? = context.dataStore.data.first()[goalKey]

    suspend fun saveGoalNotified(id: Long?) {
        context.dataStore.edit { if (id == null) it.remove(goalKey) else it[goalKey] = id }
    }

    /** The random encounter the app last told about (data/Encounter.kt), null = none. */
    suspend fun encounterNotified(): Long? = context.dataStore.data.first()[encounterKey]

    suspend fun saveEncounterNotified(id: Long?) {
        context.dataStore.edit { if (id == null) it.remove(encounterKey) else it[encounterKey] = id }
    }

    /** The folder of the daily backup (backup/FolderBackups.kt): its address (a SAF tree URI), null = off. */
    suspend fun backupFolder(): String? = context.dataStore.data.first()[backupFolderKey]

    /**
     * The server's `game` of the last backup written into [folder] (data/FolderBackup.kt isNewGame),
     * null = none known there. Kept after "off": choosing the same folder again knows its game.
     */
    suspend fun backupGame(folder: String): String? = context.dataStore.data.first().let {
        if (it[backupGameFolderKey] == folder) it[backupGameKey] else null
    }

    /** Who chose the backup folder ([accountId]), null = off. */
    suspend fun backupAccount(): String? = context.dataStore.data.first()[backupAccountKey]

    /** What the page shows about the backup: folder name, newest backup's day, the last try's problem. */
    suspend fun backupState(): BackupState = context.dataStore.data.first().let {
        if (it[backupFolderKey] == null) BackupState.OFF
        else BackupState(it[backupNameKey]?.ifBlank { null } ?: "/", it[backupLastKey], BackupProblem.of(it[backupProblemKey]))
    }

    /** A new folder of [account]: nothing written there yet, no problem. null = backup off. */
    suspend fun saveBackupFolder(uri: String?, name: String?, account: String? = null) {
        context.dataStore.edit {
            if (uri == null) it.remove(backupFolderKey) else it[backupFolderKey] = uri
            if (name == null) it.remove(backupNameKey) else it[backupNameKey] = name
            if (uri == null || account == null) it.remove(backupAccountKey) else it[backupAccountKey] = account
            it.remove(backupLastKey)
            it.remove(backupProblemKey)
        }
    }

    /**
     * After a try: [last] the day just written (null = nothing written, the old day stays), [problem] or
     * none, [game] the game just written into [folder] (null = the old one stays).
     */
    suspend fun saveBackupResult(last: String?, problem: BackupProblem?, game: String? = null, folder: String? = null) {
        context.dataStore.edit {
            if (last != null) it[backupLastKey] = last
            if (game != null && folder != null) {
                it[backupGameKey] = game
                it[backupGameFolderKey] = folder
            }
            if (problem == null) it.remove(backupProblemKey) else it[backupProblemKey] = problem.key
        }
    }

    suspend fun saveNewsSeen(code: Int) {
        context.dataStore.edit { it[newsKey] = code }
    }

    suspend fun saveServer(origin: String) {
        context.dataStore.edit { it[originKey] = origin }
    }

    /**
     * The account whose things the phone keeps (waiting ticks, newest game day, reminders): [accountId]
     * of the last login, null = none yet (or an app from before v0.5).
     */
    suspend fun account(): String? = context.dataStore.data.first()[accountKey]

    suspend fun saveAccount(id: String) {
        context.dataStore.edit { it[accountKey] = id }
    }

    /** The name only, never the password: next time the login form is half filled in already. */
    suspend fun saveName(name: String) {
        context.dataStore.edit { it[nameKey] = name }
    }
}
