package de.kwesto.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * What the reminders keep between alarms (see [Settings.loadReminders]). [text] null: nothing planned.
 * [later]: the reminders the player put off ("later" button). [bossAsked]: [text] was asked for with ?boss=1.
 * [account]: whose they are (its id, 0 = nobody): a widget's row goes back to exactly this one.
 */
data class KeptReminders(
    val text: String?,
    val receivedAt: Long,
    val shown: Set<String>,
    val seenBattle: Long?,
    val later: List<Reminder> = emptyList(),
    val bossAsked: Boolean = false,
    val account: Int = 0,
) {
    val answer: ReminderAnswer? get() = text?.let { parseReminders(it, receivedAt) }

    /**
     * Asked for the boss and there is none: just beaten, or a new game's first day. The next one comes with the next
     * quest, at the latest with the next day. Servers before 0.14 had no such time: there it means nothing.
     */
    val bossGone: Boolean get() = bossAsked && answer?.let { it.boss == null && it.firstDay != null } == true
}

/**
 * What the phone keeps for one [account], in a file of its own ([store]): its reminders, its waiting ticks and
 * taps, its backup folder. Whoever starts something for an account (a job, a tap, an open window) gets this
 * once and keeps it: when the player switches accounts in the middle, it still reads and writes only here,
 * so nothing of one account can end up at another. [account] null: nobody is logged in, nothing is kept.
 */
class AccountSettings(val account: Account?, private val store: DataStore<Preferences>) {
    private val schemeKey = stringPreferencesKey("scheme")
    private val remindersKey = stringPreferencesKey("reminders")
    private val remindersAtKey = longPreferencesKey("reminders_at")
    private val shownKey = stringSetPreferencesKey("reminders_shown")
    private val battleKey = longPreferencesKey("battle_seen")
    private val laterKey = stringSetPreferencesKey("reminders_later")
    private val bossAskedKey = booleanPreferencesKey("reminders_boss_asked")
    private val queueKey = stringPreferencesKey("check_queue")
    private val tapsKey = stringPreferencesKey("tap_queue")
    private val tapRefusedKey = stringPreferencesKey("tap_refused")
    private val gameKey = stringPreferencesKey("game")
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

    /** The page's color scheme of this account (null = never seen one): switching to it colors the app at once. */
    suspend fun loadScheme(): String? = store.data.first()[schemeKey]

    suspend fun saveScheme(id: String) {
        store.edit { it[schemeKey] = id }
    }

    /** Is there anything still waiting for the server (ticks and taps)? How much, for the switcher. */
    suspend fun waitingCount(): Int = loadQueue().size + loadTaps().size

    /** The account was removed from this phone: nothing of it stays. */
    suspend fun forgetAll() {
        store.edit { it.clear() }
    }

    /**
     * Reminders (data/Reminders.kt): the server's last answer as it came and when it came (the times
     * in it count from then), the keys already shown and the newest auto battle known.
     * Only on this phone: allowBackup is off, so quest titles in it don't go to a cloud backup either.
     */
    suspend fun loadReminders(): KeptReminders = keptOf(store.data.first())

    /** The same as they change: the home screen widget redraws itself with every new answer. */
    fun remindersFlow(): Flow<KeptReminders> = store.data.map(::keptOf).distinctUntilChanged()

    private fun keptOf(it: Preferences) = KeptReminders(
        it[remindersKey], it[remindersAtKey] ?: 0L, it[shownKey].orEmpty(), it[battleKey],
        it[laterKey].orEmpty().mapNotNull(::reminderFromJson), it[bossAskedKey] ?: false, account?.id ?: 0,
    )

    suspend fun saveReminders(kept: KeptReminders) {
        store.edit {
            if (kept.text == null) it.remove(remindersKey) else it[remindersKey] = kept.text
            it[remindersAtKey] = kept.receivedAt
            it[shownKey] = kept.shown
            it[bossAskedKey] = kept.bossAsked
            if (kept.seenBattle == null) it.remove(battleKey) else it[battleKey] = kept.seenBattle
        }
    }

    /** Until when the widget "pet" is pleased about new XP (data/PetWidget.kt); 0 = not. */
    suspend fun petPleased(): Long = petPleasedFlow().first()

    fun petPleasedFlow(): Flow<Long> = store.data.map { it[petPleasedKey] ?: 0L }.distinctUntilChanged()

    suspend fun savePetPleased(until: Long) {
        store.edit { it[petPleasedKey] = until }
    }

    /**
     * Changes the reminders put off, in one step (read and write together): the "later" button and an
     * alarm at the same moment must not lose each other's change. saveReminders() leaves them alone.
     */
    suspend fun editLater(change: (List<Reminder>) -> List<Reminder>) {
        store.edit {
            it[laterKey] = change(it[laterKey].orEmpty().mapNotNull(::reminderFromJson)).map(::reminderToJson).toSet()
        }
    }

    /** Ticks waiting for the server (data/CheckQueue.kt). Only on this phone, like the reminders. */
    suspend fun loadQueue(): List<QueuedCheck> = queueFromJson(store.data.first()[queueKey])

    /** Changes the waiting ticks in one step: a tap and the sending at the same moment keep both. */
    suspend fun editQueue(change: (List<QueuedCheck>) -> List<QueuedCheck>) {
        store.edit {
            val queue = change(queueFromJson(it[queueKey]))
            if (queue.isEmpty()) it.remove(queueKey) else it[queueKey] = queueToJson(queue)
        }
    }

    /** Habit taps waiting for the server (data/HabitWidget.kt). Only on this phone, like the ticks. */
    suspend fun loadTaps(): List<QueuedTap> = tapsFromJson(store.data.first()[tapsKey])

    /** The waiting taps as they change: the habit widgets count them and mark them "waiting". */
    fun tapsFlow(): Flow<List<QueuedTap>> = store.data.map { tapsFromJson(it[tapsKey]) }.distinctUntilChanged()

    /** Changes the waiting taps in one step, like [editQueue]. */
    suspend fun editTaps(change: (List<QueuedTap>) -> List<QueuedTap>) {
        store.edit {
            val taps = change(tapsFromJson(it[tapsKey]))
            if (taps.isEmpty()) it.remove(tapsKey) else it[tapsKey] = tapsToJson(taps)
        }
    }

    /** The last waiting tap the server refused (data/HabitWidget.kt RefusedTap), as it changes; null = none. */
    fun tapRefusedFlow(): Flow<RefusedTap?> = store.data.map { refusedFromJson(it[tapRefusedKey]) }.distinctUntilChanged()

    suspend fun saveTapRefused(refused: RefusedTap?) {
        store.edit { if (refused == null) it.remove(tapRefusedKey) else it[tapRefusedKey] = refusedToJson(refused) }
    }

    /**
     * The game's id of the last answer (data/HabitWidget.kt gameReplaced), null = none seen. Kept over a
     * log out: it is still this account's.
     */
    suspend fun game(): String? = store.data.first()[gameKey]

    suspend fun saveGame(id: String) {
        store.edit { it[gameKey] = id }
    }

    /** The latest game day the app has seen (a clock set back never goes before it). */
    suspend fun newestDay(): String? = store.data.first()[newestDayKey]

    suspend fun saveNewestDay(day: String) {
        store.edit { prefs -> newestDay(prefs[newestDayKey], day)?.let { prefs[newestDayKey] = it } }
    }

    /**
     * The game day in a live answer: it always replaces the newest one, also a later one. The server's clock may have
     * been wrong for a while (weeks ahead): else no tick could wait offline until the real date has caught up.
     */
    suspend fun saveServerDay(day: String) {
        store.edit { it[newestDayKey] = day }
    }

    /**
     * The game day at [now] as the app counts it on from the [kept] answer (data/CheckQueue.kt gameDayAt),
     * also kept as the newest: a day the app counted on by itself (offline over the day change) is seen
     * too, so a clock set back afterwards can't queue a tick for the day before. Null: not known.
     */
    suspend fun countDayNow(kept: KeptReminders, now: Long): String? =
        gameDayAt(dayClock(kept.text, kept.receivedAt), now)?.also { saveNewestDay(it) }

    /** Logged out: the next login starts its own days. */
    suspend fun forgetNewestDay() {
        store.edit { it.remove(newestDayKey) }
    }

    /** The goal reward the app last said "enough gold" for (data/GoalReward.kt), null = none. */
    suspend fun goalNotified(): Long? = store.data.first()[goalKey]

    suspend fun saveGoalNotified(id: Long?) {
        store.edit { if (id == null) it.remove(goalKey) else it[goalKey] = id }
    }

    /** The random encounter the app last told about (data/Encounter.kt), null = none. */
    suspend fun encounterNotified(): Long? = store.data.first()[encounterKey]

    suspend fun saveEncounterNotified(id: Long?) {
        store.edit { if (id == null) it.remove(encounterKey) else it[encounterKey] = id }
    }

    /** The folder of the daily backup (backup/FolderBackups.kt): its address (a SAF tree URI), null = off. */
    suspend fun backupFolder(): String? = store.data.first()[backupFolderKey]

    /**
     * The server's `game` of the last backup written into [folder] (data/FolderBackup.kt isNewGame),
     * null = none known there. Kept after "off": choosing the same folder again knows its game.
     */
    suspend fun backupGame(folder: String): String? = store.data.first().let {
        if (it[backupGameFolderKey] == folder) it[backupGameKey] else null
    }

    /** What the page shows about the backup: folder name, newest backup's day, the last try's problem. */
    suspend fun backupState(): BackupState = store.data.first().let {
        if (it[backupFolderKey] == null) BackupState.OFF
        else BackupState(it[backupNameKey]?.ifBlank { null } ?: "/", it[backupLastKey], BackupProblem.of(it[backupProblemKey]))
    }

    /** A new folder: nothing written there yet, no problem. null = backup off. */
    suspend fun saveBackupFolder(uri: String?, name: String?) {
        store.edit {
            if (uri == null) it.remove(backupFolderKey) else it[backupFolderKey] = uri
            if (name == null) it.remove(backupNameKey) else it[backupNameKey] = name
            it.remove(backupLastKey)
            it.remove(backupProblemKey)
        }
    }

    /**
     * After a try: [last] the day just written (null = nothing written, the old day stays), [problem] or
     * none, [game] the game just written into [folder] (null = the old one stays).
     */
    suspend fun saveBackupResult(last: String?, problem: BackupProblem?, game: String? = null, folder: String? = null) {
        store.edit {
            if (last != null) it[backupLastKey] = last
            if (game != null && folder != null) {
                it[backupGameKey] = game
                it[backupGameFolderKey] = folder
            }
            if (problem == null) it.remove(backupProblemKey) else it[backupProblemKey] = problem.key
        }
    }
}
