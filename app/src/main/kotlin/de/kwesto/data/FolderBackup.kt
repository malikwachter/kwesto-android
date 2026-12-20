package de.kwesto.data

import org.json.JSONObject

/**
 * The daily backup into a folder the player picked (backup/FolderBackups.kt does the Android part).
 * Here only the rules, so they can be tested without a phone.
 *
 * - One file per game day, `kwesto-<day>-auto.json`: a second run on the same day writes over it, so
 *   the file always holds the newest state of that day.
 * - Only the [BACKUP_KEEP] newest of these files stay. Files with any other name (a manual export,
 *   something of the player's) are never touched: the "-auto" in the name is what marks ours.
 */
const val BACKUP_KEEP = 7

/** The biggest export the app takes: the server's own import limit (backup.py, IMPORT_MAX_BYTES) plus room. */
const val EXPORT_MAX = 6_000_000

private val AUTO_NAME = Regex("""kwesto-\d{4}-\d{2}-\d{2}-auto\.json""")
private val DAY_IN_NAME = Regex("""^kwesto-(\d{4}-\d{2}-\d{2})-""")

fun autoBackupName(day: String): String = "kwesto-$day-auto.json"

/**
 * Of the names in the folder, the app's own backups that go: all but the [keep] newest.
 * The day is in the name as YYYY-MM-DD, so sorting the names sorts the days.
 */
fun backupsToDelete(names: List<String>, keep: Int = BACKUP_KEEP): List<String> =
    names.filter { AUTO_NAME.matches(it) }.sortedDescending().drop(keep)

/** The server's export (`POST /api/export`): the file's [text] and the game [day] it belongs to. */
data class ExportFile(val text: String, val day: String)

/**
 * Reads the server's answer `{"text": "...", "name": "kwesto-2026-12-20-all.json"}`. The day comes
 * from the name; if a server ever names it differently, from the file itself ("day"). null: not usable.
 */
fun parseExport(answer: String): ExportFile? {
    val json = runCatching { JSONObject(answer) }.getOrNull() ?: return null
    val text = json.optString("text")
    if (text.isEmpty()) return null
    val day = DAY_IN_NAME.find(json.optString("name"))?.groupValues?.get(1)
        ?: runCatching { JSONObject(text).optString("day") }.getOrNull()?.takeIf { DAY.matches(it) }
        ?: return null
    return ExportFile(text, day)
}

private val DAY = Regex("""\d{4}-\d{2}-\d{2}""")

/** Why the last backup didn't happen; the page shows a line for it (⚙ → App). */
enum class BackupProblem(val key: String) {
    /** The folder is gone or the app may no longer write there: choose it again. */
    FOLDER_GONE("folder_gone"),
    /** The server answered, but with no usable file, or writing failed. */
    FAILED("failed"),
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
