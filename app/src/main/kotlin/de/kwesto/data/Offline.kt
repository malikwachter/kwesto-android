package de.kwesto.data

import org.json.JSONObject
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * The page's own calls to the server ("reach" from PAGE_SCRIPT): [ok] false when one failed for
 * lack of network or server, [since] then the time of the last answer the page got (ms since 1970,
 * null if it never got one since it loaded). The app shows its offline bar while it isn't ok.
 */
data class Reach(val ok: Boolean, val since: Long? = null)

/** The "reach" message; anything unreadable counts as reachable, so a broken message shows no bar. */
fun reach(message: JSONObject): Reach {
    val ok = message.optBoolean("ok", true)
    val since = message.optLong("since", 0L).takeIf { it > 0 }
    return Reach(ok, if (ok) null else since)
}

/**
 * Did something else answer a call to `/api/…` in Kwesto's place? While Kwesto restarts (an update), the
 * proxy in front of it still answers: 502, 503, 504, or a 404 page of its own. That counts like no answer
 * at all, so the offline bar shows and ticks wait. Kwesto's own answers are always JSON ([json]), and its
 * errors carry a key ("error.not_found"), in every version. Other refusals (a proxy's 401 or 413) say
 * nothing about Kwesto being gone. PAGE_SCRIPT has the same rule for the page's calls.
 */
fun noServer(status: Int, json: JSONObject?): Boolean = when {
    status == 200 -> json == null
    status == 404 || status >= 500 -> !json?.optString("error").orEmpty().startsWith("error.")
    else -> false
}

/**
 * How long to wait before asking the server again while it can't be reached: soon at first (a
 * short gap in the network), then less often, at most every [OFFLINE_RETRY_MAX_MS] (battery).
 * Only while the game is in front.
 */
fun offlineRetryDelay(attempt: Int): Long =
    (OFFLINE_RETRY_FIRST_MS shl attempt.coerceIn(0, 6)).coerceAtMost(OFFLINE_RETRY_MAX_MS)

/**
 * Counts the tries for [offlineRetryDelay]. "Back" doesn't always last: with a slow server the page starts from its stored
 * copy after 5 seconds (server 0.16+) and is offline again at once, although the server answers. Then the count goes on,
 * or the page would load anew every few seconds under the player's fingers. Times: any clock that only goes on.
 */
class OfflineRetries {
    private var attempt = 0
    private var backAt: Long? = null

    /** The server can't be reached (any more). */
    fun lost(now: Long) {
        val back = backAt
        if (back != null && now - back >= OFFLINE_RETRY_MAX_MS) attempt = 0
        backAt = null
    }

    /** The server can be reached again, whoever noticed it: the app or the page. */
    fun back(now: Long) { backAt = now }

    fun nextDelay(): Long = offlineRetryDelay(attempt++)
}

const val OFFLINE_RETRY_FIRST_MS = 3_000L
const val OFFLINE_RETRY_MAX_MS = 60_000L

/**
 * "As of …" in the bar: the time of the last answer, with the date in front if it wasn't today.
 * Short style of the phone's language ("9:12", "Dec 19, 9:12").
 */
fun offlineSince(since: Long, now: Long, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String {
    val then = LocalDateTime.ofInstant(Instant.ofEpochMilli(since), zone)
    val today = LocalDateTime.ofInstant(Instant.ofEpochMilli(now), zone).toLocalDate()
    val style = if (then.toLocalDate() == today) {
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
    } else {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
    }
    return then.format(style.withLocale(locale))
}

/** "Back online" (ui/web/OfflineBar.kt) in hard steps: 1.2 seconds in all, its edge is green after the first half. */
const val ONLINE_STEPS = 20
const val ONLINE_STEP_MS = 60L

/** How much of the edge is green after [step] steps, 0 to 1. */
fun onlineShare(step: Int): Float = (step / (ONLINE_STEPS / 2f)).coerceIn(0f, 1f)
