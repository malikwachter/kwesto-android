package de.kwesto.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderBackupTest {
    @Test
    fun oneFilePerDay() {
        assertEquals("kwesto-2026-12-20-auto.json", autoBackupName("2026-12-20"))
    }

    @Test
    fun keepsTheSevenNewest() {
        val names = (1..9).map { autoBackupName("2026-12-0$it") }.shuffled()
        assertEquals(listOf("kwesto-2026-12-02-auto.json", "kwesto-2026-12-01-auto.json"), backupsToDelete(names))
    }

    @Test
    fun neverTouchesOtherFiles() {
        // Manual exports, files of the player's, a copy the folder app made: all stay.
        val names = (1..9).map { autoBackupName("2026-12-0$it") } + listOf(
            "kwesto-2026-01-01-all.json", "kwesto-2026-01-01-game.json", "notes.txt",
            "kwesto-2026-01-01-auto (1).json", "kwesto-2026-01-01-auto.json.bak",
        )
        assertEquals(listOf("kwesto-2026-12-02-auto.json", "kwesto-2026-12-01-auto.json"), backupsToDelete(names))
    }

    @Test
    fun fewFilesStay() {
        assertTrue(backupsToDelete(listOf(autoBackupName("2026-12-20"))).isEmpty())
    }

    @Test
    fun theDayComesFromTheName() {
        val answer = JSONObject().put("text", """{"day": "2026-12-19"}""").put("name", "kwesto-2026-12-20-all.json")
        assertEquals("2026-12-20", parseExport(answer.toString())?.day)
    }

    @Test
    fun otherwiseFromTheFile() {
        val answer = JSONObject().put("text", """{"day": "2026-12-19"}""").put("name", "export.json")
        assertEquals("2026-12-19", parseExport(answer.toString())?.day)
    }

    @Test
    fun theTextStaysExactlyAsSent() {
        // The signature covers the text: 2.0 must not become 2.
        val text = """{"kwesto": 1, "day": "2026-12-20", "x": 2.0}"""
        val answer = JSONObject().put("text", text).put("name", "kwesto-2026-12-20-all.json")
        assertEquals(text, parseExport(answer.toString())?.text)
    }

    @Test
    fun unusableAnswers() {
        assertNull(parseExport("not json"))
        assertNull(parseExport("""{"name": "kwesto-2026-12-20-all.json"}"""))
        assertNull(parseExport("""{"text": "{}", "name": "export.json"}"""))
    }

    @Test
    fun thePageSeesNullsWhenOff() {
        val json = BackupState.OFF.json()
        assertTrue(json.isNull("folder"))
        assertTrue(json.isNull("last"))
        assertTrue(json.isNull("problem"))
    }

    @Test
    fun problemsByKey() {
        val json = BackupState("Kwesto", "2026-12-20", BackupProblem.FOLDER_GONE).json()
        assertEquals("folder_gone", json.getString("problem"))
        assertEquals(BackupProblem.FAILED, BackupProblem.of("failed"))
        assertNull(BackupProblem.of("something new"))
    }
}
