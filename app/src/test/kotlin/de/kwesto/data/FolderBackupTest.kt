package de.kwesto.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.FileNotFoundException
import java.io.IOException
import java.io.OutputStream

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

    @Test
    fun aNewGameKeepsTheOldGamesFiles() {
        val names = listOf("kwesto-2026-12-19-auto.json", "kwesto-2026-12-20-auto.json", "notes.txt", "kwesto-2026-12-01-all.json")
        assertEquals(
            mapOf(
                "kwesto-2026-12-19-auto.json" to "kwesto-2026-12-19-earlier-game.json",
                "kwesto-2026-12-20-auto.json" to "kwesto-2026-12-20-earlier-game.json",
            ),
            renamesForNewGame(names),
        )
        // the renamed ones are no longer the app's own: the cleanup leaves them, however many there are
        assertEquals(emptyList<String>(), backupsToDelete(List(10) { "kwesto-2026-11-${10 + it}-earlier-game.json" }))
    }

    @Test
    fun twoResetsOnOneDayGetNumbers() {
        val names = listOf("kwesto-2026-12-20-earlier-game.json", "kwesto-2026-12-20-auto.json")
        assertEquals(mapOf("kwesto-2026-12-20-auto.json" to "kwesto-2026-12-20-earlier-game-2.json"), renamesForNewGame(names))
    }

    @Test
    fun aNewGameIsKnownPerFolder() {
        val auto = listOf("kwesto-2026-12-19-auto.json", "notes.txt")
        assertTrue(isNewGame("a", "b", auto))
        assertFalse(isNewGame("a", "a", auto))
        assertFalse(isNewGame("a", null, auto))   // an older server says nothing
        assertFalse(isNewGame(null, null, auto))
        // nothing known in this folder (new, or chosen again after "off"): its auto files are another game's
        assertTrue(isNewGame(null, "a", auto))
        assertFalse(isNewGame(null, "a", listOf("notes.txt", "kwesto-2026-12-19-earlier-game.json")))   // nothing to keep apart
    }

    @Test
    fun todaysNameTwiceStillKeepsSevenDays() {
        // a second run on one game day: today's file is already in the folder and is added again
        val days = (14..20).map { autoBackupName("2026-12-$it") }
        assertEquals(emptyList<String>(), backupsToDelete(days + autoBackupName("2026-12-20")))
        assertEquals(listOf(autoBackupName("2026-12-13")), backupsToDelete(listOf(autoBackupName("2026-12-13")) + days + days.last()))
    }

    @Test
    fun theGameAndTheClockComeAlong() {
        val file = JSONObject().put("day", "2026-12-20").put("account", JSONObject().put("time_offset", 1440)).toString()
        val ahead = parseExport(JSONObject().put("text", file).put("name", "kwesto-2026-12-20-all.json").put("game", "g1").toString())!!
        assertEquals("g1", ahead.game)
        assertTrue(ahead.ahead)
        val plain = parseExport(JSONObject().put("text", """{"day": "2026-12-20", "account": {"time_offset": 0}}""").toString())!!
        assertNull(plain.game)
        assertFalse(plain.ahead)
        assertEquals(BackupProblem.TEST_TIME, BackupProblem.of("test_time"))
    }

    /** A file in the folder; [room]: how many bytes fit before the storage is full. */
    private class Paper(var text: String?, val room: Int = Int.MAX_VALUE) {
        fun open(): OutputStream {
            text = ""
            return object : OutputStream() {
                override fun write(b: Int) {
                    if (text!!.length >= room) throw IOException("no space left")
                    text += b.toChar()
                }
            }
        }
    }

    @Test
    fun aBackupIsWrittenWholeOrNotAtAll() {
        val good = Paper(null)
        assertTrue(writeWhole("""{"day": 1}""", created = true, good::open) { good.text = null })
        assertEquals("""{"day": 1}""", good.text)

        for (before in listOf(null, "this morning's")) {   // a new file, and one written over
            val full = Paper(before, room = 4)
            assertThrows(IOException::class.java) { writeWhole("""{"day": 1}""", created = before == null, full::open) { full.text = null } }
            assertNull("Half a file stayed: ${full.text}", full.text)
        }
    }

    @Test
    fun aFileThatCouldNotBeOpenedKeepsItsBackup() {
        val old = Paper("this morning's")
        assertThrows(IOException::class.java) { writeWhole("new", created = false, { throw FileNotFoundException() }) { old.text = null } }
        assertFalse(writeWhole("new", created = false, { null }) { old.text = null })
        assertEquals("this morning's", old.text)

        val new = Paper("")   // just made, still empty: it goes again
        assertFalse(writeWhole("new", created = true, { null }) { new.text = null })
        assertNull(new.text)
    }

    /** A folder app that can't delete either: the reason for the failure still comes through. */
    @Test
    fun aHalfFileThatCannotBeRemovedHidesNothing() {
        val full = Paper(null, room = 1)
        assertThrows(IOException::class.java) { writeWhole("new", created = true, full::open) { error("can't delete") } }
    }
}
