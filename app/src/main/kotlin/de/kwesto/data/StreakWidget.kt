package de.kwesto.data

import org.json.JSONObject

/**
 * The home screen tile "Streak" (widget/StreakWidget.kt): the profile streak and what today still needs to
 * count. Its values are the server's `streak` (asked with ?streak=1 only while such a tile is placed,
 * server 0.15+). Here only what decides what it draws.
 */

/**
 * [days]: the streak as the server keeps it. [done] of [needed] quests make the day count ([met]); [needed] 0 = nothing
 * is due. Today joins [days] in the battle. [counted]: nothing is added any more: the battle was fought early (won or
 * lost), it is a pause day, an outage day, or a new game's trial day.
 * [closed]: the player closed the day, its battle is still to come: no quest can be made up for any more.
 */
data class StreakCard(val days: Int, val done: Int, val needed: Int, val met: Boolean, val counted: Boolean, val closed: Boolean = false)

internal fun parseStreak(s: JSONObject?): StreakCard? = s?.let {
    StreakCard(it.optInt("days", 0), it.optInt("done", 0), it.optInt("needed", 0), it.optBoolean("met", false), it.optBoolean("counted", false),
        it.optBoolean("closed", false))
}

/** The flame burns ([COUNTS], [PAUSED], [FREE] = nothing is due, [SAFE] = an outage day, nothing can break it) or is grey: today has to count first ([OPEN]), or there is only the number ([UNKNOWN]). */
enum class StreakState(val burns: Boolean) { COUNTS(true), OPEN(false), PAUSED(true), FREE(true), SAFE(true), UNKNOWN(false) }

/** What the tile shows. [bricks]: one for each quest the day needs, [done] of them full; 0 = none. */
data class StreakShown(val days: Int, val state: StreakState, val done: Int = 0, val bricks: Int = 0) {
    /** How many quests are still missing for today. */
    val missing: Int get() = bricks - done
}

/** More bricks than this don't fit into the tile: then only the words say it. */
const val STREAK_BRICKS_MAX = 6

/**
 * The streak of the kept answer as it is [now]. Offline past the day change only the number is left: whether the
 * new day counts, or the last battle took the streak, only the server knows. Null: an older server, or not asked yet.
 */
fun streakNow(kept: KeptReminders, now: Long): StreakShown? {
    val answer = kept.answer ?: return null
    val s = answer.streak ?: return null
    val days = s.days + if (s.met && !s.counted) 1 else 0
    val clock = dayClock(kept.text, kept.receivedAt)
    return when {
        clock != null && gameDayAt(clock, now) != clock.day -> StreakShown(days, StreakState.UNKNOWN)
        pausedNow(kept, now) -> StreakShown(days, StreakState.PAUSED)
        s.met && days > 0 -> StreakShown(days, StreakState.COUNTS, s.needed, s.needed)
        // Lost in the battle, or a new game's trial day: whatever is done now, today adds nothing.
        // The same once the day was closed without enough: only a win still counts it.
        s.closed || s.counted && (s.needed > 0 || days == 0) -> StreakShown(days, StreakState.UNKNOWN)
        // Something may well be due on an outage day, it just isn't asked for: no words, instead of wrong ones.
        answer.outage -> StreakShown(days, StreakState.SAFE)
        // Also once such a day was closed in the evening.
        s.needed <= 0 -> StreakShown(days, StreakState.FREE)
        else -> StreakShown(days, StreakState.OPEN, s.done.coerceIn(0, s.needed), s.needed)
    }
}

/** Did today start to count between these two answers of one game? Then the flame flares up once. */
fun streakLit(before: StreakShown?, after: StreakShown?): Boolean =
    before?.state == StreakState.OPEN && after?.state == StreakState.COUNTS

/** Below this width (dp) the tile stands upright, else the words are beside the flame. */
const val STREAK_WIDE_MIN_WIDTH = 140
