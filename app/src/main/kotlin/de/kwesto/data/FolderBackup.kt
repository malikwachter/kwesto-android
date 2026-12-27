package de.kwesto.data

import org.json.JSONObject
import java.io.IOException
import java.io.OutputStream

/**
 * The daily backup into a folder the player picked (backup/FolderBackups.kt does the Android part).
 * Here only the rules, so they can be tested without a phone.
 *
 * - One file per game day, `kwesto-<day>-auto.json`: a second run on the same day writes over it, so
 *   the file always holds the newest state of that day.
 * - Only the [BACKUP_KEEP] newest of these files stay. Files with any other name (a manual export,
 *   something of the player's) are never touched: the "-auto" in the name is what marks ours.
 * - A new game (dev-mode reset, an import: the server's `game` changes) must not push the old game's
 *   backups out: before the first backup of the new game, the old auto files are renamed to
 *   `kwesto-<day>-earlier-game.json`, which the cleanup never touches. The game is known per folder: a
 *   folder whose last game the app doesn't know (newly chosen, or chosen again after "off") but which
 *   already holds auto files counts as another game too, so foreign backups are never pushed out.
 * - The folder belongs to the account that chose it (data/AccountSettings.kt). A login that ran out (or a log
 *   out) only pauses it until the next login; another account on this phone needs a folder of its own.
 * - A game whose clock runs ahead (dev mode time travel) gets no backup: its future days in the names
 *   would count as the newest and push the real ones out.
 */
const val BACKUP_KEEP = 7

/**
 * The biggest export answer the app takes, in characters: twice the server's own import limit (backup.py,
 * IMPORT_MAX_BYTES, 5 MB). The file comes as a text inside JSON, where every quote of it is escaped, so a
 * file close to that limit grows well past it.
 */
const val EXPORT_MAX = 10_000_000

private val AUTO_NAME = Regex("""kwesto-\d{4}-\d{2}-\d{2}-auto\.json""")
private val DAY = Regex("""\d{4}-\d{2}-\d{2}""")
private val DAY_IN_NAME = Regex("""^kwesto-(\d{4}-\d{2}-\d{2})-""")

fun autoBackupName(day: String): String = "kwesto-$day-auto.json"

/**
 * The old game's auto files and their new names, before the new game's first backup. A name already
 * taken (two resets on one day) gets a number: "-earlier-game-2".
 */
fun renamesForNewGame(names: List<String>): Map<String, String> {
    val taken = names.toMutableSet()
    return names.filter { AUTO_NAME.matches(it) }.sorted().associateWith { old ->
        val base = old.removeSuffix("-auto.json") + "-earlier-game"
        val new = generateSequence(1) { it + 1 }.map { if (it == 1) "$base.json" else "$base-$it.json" }.first { it !in taken }
        taken += new
        new
    }
}

/**
 * Does today's backup start a new game in this folder? [known]: the game of the last backup written
 * into this same folder (null = none the app knows of), [now] the server's game, [names] the folder's
 * files. An older server says no game: then never (it can't be told).
 */
fun isNewGame(known: String?, now: String?, names: Collection<String>): Boolean = when {
    now == null -> false
    known != null -> known != now
    else -> names.any { AUTO_NAME.matches(it) }
}

/**
 * Of the names in the folder, the app's own backups that go: all but the [keep] newest.
 * The day is in the name as YYYY-MM-DD, so sorting the names sorts the days.
 */
fun backupsToDelete(names: Collection<String>, keep: Int = BACKUP_KEEP): List<String> =
    names.filter { AUTO_NAME.matches(it) }.distinct().sortedDescending().drop(keep)

/**
 * Writes [text] into the file behind [open], just [created] or the same day's older one. Broken off halfway (the
 * storage is full): the file is taken away ([remove]). Half a backup can't be loaded, but would count as one of the
 * newest and push a good one out. An older file that couldn't even be opened is still whole and stays.
 * False: the folder app gave nothing to write into.
 */
fun writeWhole(text: String, created: Boolean, open: () -> OutputStream?, remove: () -> Unit): Boolean {
    var broken = created
    try {
        open()?.use {
            broken = true   // opening it emptied it
            it.write(text.toByteArray())
        } ?: return false.also { if (created) runCatching(remove) }
        return true
    } catch (e: IOException) {
        if (broken) runCatching(remove)
        throw e
    }
}

/**
 * The server's export (`POST /api/export`): the file's [text] and the game [day] it belongs to, [game]
 * which game it is (servers from 0.11 on, else null), [ahead]: its clock runs ahead (dev mode).
 */
data class ExportFile(val text: String, val day: String, val game: String? = null, val ahead: Boolean = false)

/**
 * Reads the server's answer `{"text": "...", "name": "kwesto-2026-12-20-all.json"}`. The day comes
 * from the name; if a server ever names it differently, from the file itself ("day"). null: not usable.
 */
fun parseExport(answer: String): ExportFile? {
    val json = runCatching { JSONObject(answer) }.getOrNull() ?: return null
    val text = json.optString("text")
    if (text.isEmpty()) return null
    val file = runCatching { JSONObject(text) }.getOrNull()
    val day = DAY_IN_NAME.find(json.optString("name"))?.groupValues?.get(1)
        ?: file?.optString("day")?.takeIf { DAY.matches(it) }
        ?: return null
    val game = json.optString("game").takeIf { it.isNotEmpty() }
    val ahead = (file?.optJSONObject("account")?.optInt("time_offset", 0) ?: 0) != 0   // dev mode time travel
    return ExportFile(text, day, game, ahead)
}

/** Why the last backup didn't happen; the page shows a line for it (⚙ → App). */
enum class BackupProblem(val key: String) {
    /** The folder is gone or the app may no longer write there: choose it again. */
    FOLDER_GONE("folder_gone"),
    /** The server answered, but with no usable file, or writing failed. */
    FAILED("failed"),
    /** This game's clock runs ahead (dev mode time travel): no backup until it is reset. */
    TEST_TIME("test_time"),
    ;

    companion object {
        fun of(key: String?): BackupProblem? = entries.firstOrNull { it.key == key }
    }
}

/**
 * What the page's ⚙ → App shows about the backup: [folder] the folder's name (null = off), [last]
 * the game day of the newest backup written, [problem] why the last try failed (null = none).
 */
data class BackupState(val folder: String?, val last: String?, val problem: BackupProblem?) {
    fun json(): JSONObject = JSONObject()
        .put("folder", folder ?: JSONObject.NULL)
        .put("last", last ?: JSONObject.NULL)
        .put("problem", problem?.key ?: JSONObject.NULL)

    companion object {
        val OFF = BackupState(null, null, null)
    }
}
