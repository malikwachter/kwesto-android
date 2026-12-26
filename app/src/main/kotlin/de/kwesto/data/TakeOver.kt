package de.kwesto.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first

/** The list of accounts (Accounts.kt), in the phone's file. */
internal val ACCOUNTS_KEY = stringPreferencesKey("accounts")

/** What an app before v0.9 kept in the phone's file for its one account: it moves into that account's own file. */
private val MOVES = setOf(
    "reminders", "reminders_at", "reminders_shown", "battle_seen", "reminders_later", "reminders_boss_asked",
    "check_queue", "tap_queue", "tap_refused", "game", "newest_day", "pet_pleased", "goal_notified", "encounter_notified",
    "backup_folder", "backup_name", "backup_last", "backup_problem", "backup_game", "backup_game_folder",
)

/** Copied and also kept in the phone's file: the scheme shown last. */
private const val SCHEME = "scheme"
private const val ACCOUNT = "account"

/** Only deleted: the account itself is in the list now, and whose backup folder it was says the file it moved to. */
private val GOES = MOVES + ACCOUNT + "backup_account"

/**
 * The first start after an update from before v0.9: the one account's values go into its own file, then the
 * list of accounts is written, last of all. Interrupted in between there is no list, and it simply starts
 * again. The old values are only deleted at a later start, once the list is there. Does nothing on a fresh
 * install or when it was done before.
 */
internal suspend fun takeOver(phone: DataStore<Preferences>, account: (Int) -> DataStore<Preferences>) {
    val before = phone.data.first()
    if (before[ACCOUNTS_KEY] != null) {
        if (before.asMap().keys.any { it.name in GOES }) {
            phone.edit { prefs -> prefs.asMap().keys.filter { it.name in GOES }.forEach { prefs.remove(it) } }
        }
        return
    }
    fun text(name: String) = before[stringPreferencesKey(name)]
    val first = accountBefore(text(ACCOUNT), text("server"), text("name")) ?: return
    account(first.id).edit { target ->
        target.clear()   // a copy that was interrupted
        before.asMap().forEach { (key, value) -> if (key.name in MOVES || key.name == SCHEME) target.put(key, value) }
    }
    phone.edit { it[ACCOUNTS_KEY] = AccountList(listOf(first), first.id, first.id + 1).json() }
}

@Suppress("UNCHECKED_CAST")
private fun MutablePreferences.put(key: Preferences.Key<*>, value: Any) = set(key as Preferences.Key<Any>, value)
