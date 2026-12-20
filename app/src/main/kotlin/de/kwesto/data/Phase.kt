package de.kwesto.data

import org.json.JSONObject
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Rest time or boost time: `phase` in /api/widget (servers from 0.11 on), there only while one runs.
 * The app only shows it (hero widget chip W1, the lasting notification's header N1, decided
 * 2026-12-20); what it changes in the game is the server's.
 */
enum class PhaseKind(val key: String) { REST("rest"), BOOST("boost") }

/** [last]: its last game day (the server's `until`, inclusive). [clock]: the answer's game day, to count from. */
data class Phase(val kind: PhaseKind, val last: String, val clock: DayClock?)

/** What to show: which one and how many days are left, today counted in (the last day says 1). */
data class PhaseShown(val kind: PhaseKind, val days: Int)

/** Missing, an unknown kind or no readable day: none. Kinds a later server adds are left out, not guessed at. */
fun parsePhase(json: JSONObject?, clock: DayClock?): Phase? {
    json ?: return null
    val kind = PhaseKind.entries.firstOrNull { it.key == json.optString("kind") } ?: return null
    val last = json.optString("until").takeIf { runCatching { LocalDate.parse(it) }.isSuccess } ?: return null
    return Phase(kind, last, clock)
}

/**
 * The days left at [now], counted on from the answer's game day (data/CheckQueue.kt gameDayAt), so
 * the number also drops at the day change before the next answer comes. Over, or no day known: null.
 */
fun Phase.shownAt(now: Long): PhaseShown? {
    val today = gameDayAt(clock, now) ?: return null
    val days = ChronoUnit.DAYS.between(LocalDate.parse(today), LocalDate.parse(last)).toInt() + 1
    return if (days >= 1) PhaseShown(kind, days) else null
}
