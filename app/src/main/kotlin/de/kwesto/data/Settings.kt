package de.kwesto.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first

private val Context.dataStore by preferencesDataStore(name = "settings")

/**
 * What the app remembers between starts. The login itself is the cookie in the WebView's cookie store.
 * [newsSeen]: the newest app version (code) whose release notes were shown; null on a fresh install.
 */
data class Saved(val origin: String?, val name: String?, val newsSeen: Int?)

class Settings(private val context: Context) {
    private val originKey = stringPreferencesKey("server")
    private val nameKey = stringPreferencesKey("name")
    private val newsKey = intPreferencesKey("news_seen")

    suspend fun load(): Saved = context.dataStore.data.first().let { Saved(it[originKey], it[nameKey], it[newsKey]) }

    suspend fun saveNewsSeen(code: Int) {
        context.dataStore.edit { it[newsKey] = code }
    }

    suspend fun saveServer(origin: String) {
        context.dataStore.edit { it[originKey] = origin }
    }

    /** The name only, never the password: next time the login form is half filled in already. */
    suspend fun saveName(name: String) {
        context.dataStore.edit { it[nameKey] = name }
    }
}
