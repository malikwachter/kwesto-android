package de.kwesto.data

import androidx.datastore.core.CorruptionException
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** A settings file that can't be read any more must not lock the player out of the app. */
class DamagedSettingsTest {
    @get:Rule val folder = TemporaryFolder()

    private val key = stringPreferencesKey("name")

    /** What a phone that went off while writing leaves behind: zeros, or something else entirely. */
    private val damage = mapOf("zeros" to ByteArray(200), "rubbish" to ByteArray(200) { 0xFF.toByte() })

    private fun damaged(name: String, bytes: ByteArray) = folder.root.resolve("$name.preferences_pb").apply { writeBytes(bytes) }

    @Test
    fun aDamagedFileStartsEmptyAndWorksAgain() = runBlocking {
        for ((name, bytes) in damage) {
            val file = damaged(name, bytes)
            val store = PreferenceDataStoreFactory.create(startEmpty()) { file }
            assertTrue(name, store.data.first().asMap().isEmpty())
            store.edit { it[key] = "Alex" }
            assertEquals(name, "Alex", store.data.first()[key])
        }
    }

    /** So the test above tests something: without the handler these files can't be read. */
    @Test
    fun withoutTheHandlerItCannotBeRead() {
        for ((name, bytes) in damage) {
            val file = damaged("plain-$name", bytes)
            val store = PreferenceDataStoreFactory.create { file }
            assertThrows(name, CorruptionException::class.java) { runBlocking { store.data.first() } }
        }
    }
}
