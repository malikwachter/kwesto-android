package de.kwesto.data

import org.json.JSONObject

/**
 * The window "right now" (reminders/RightNowActivity.kt): tapping the lasting notification shows its
 * list, to check dailies and to-dos off without opening the game. Which quests and in which order is
 * the server's (`sticky.items`); here only what the window needs to draw them.
 */

/** The window only opens when it has something to show: a list, or the celebration. Else the game opens. */
fun windowOpens(view: StickyView?): Boolean = when (view?.mood) {
    StickyMood.OPEN -> view.sticky.items.isNotEmpty()
    StickyMood.CELEBRATE -> true
    else -> false
}

/** Quests of one group in a row, under one small separator ("overdue", "soon", …). */
data class ItemGroup(val group: String, val items: List<StickyItem>)

/** The server sends the items sorted by group: neighbours of the same group share one separator. */
fun groupRuns(items: List<StickyItem>): List<ItemGroup> = buildList {
    for (item in items) {
        val last = lastOrNull()
        if (last != null && last.group == item.group) set(size - 1, last.copy(items = last.items + item))
        else add(ItemGroup(item.group, listOf(item)))
    }
}

/** What the window writes at a row's right edge. [late]: red (missed or past the deadline), else gold. */
sealed class RowTime(val late: Boolean) {
    data class Since(val time: Long) : RowTime(true)       // "since 14:00"
    data class DaysOver(val days: Int) : RowTime(true)     // "2 d."
    data class InMinutes(val minutes: Int) : RowTime(false) // "in 20 min", within the hour
    data class At(val time: Long) : RowTime(false)         // "22:00"
}

/** [countdown] = false (the home screen widget): always the clock time, it can't redraw every minute. */
fun rowTime(item: StickyItem, now: Long, countdown: Boolean = true): RowTime? {
    val time = item.time
    return when {
        item.reason == "time" && time != null && time <= now -> RowTime.Since(time)
        countdown && item.reason == "time" && time != null && time - now <= STICKY_COUNTDOWN_MS ->
            // rounded up: 30 seconds left still says "in 1 min", never "in 0 min"
            RowTime.InMinutes(((time - now + 59_999) / 60_000).toInt())
        item.reason == "time" && time != null -> RowTime.At(time)
        item.reason == "deadline" && (item.days ?: 0) > 0 -> RowTime.DaysOver(item.days!!)
        else -> null
    }
}

/** The stripe at a row's left edge, like the game's quest cards. */
enum class RowStripe { NONE, OVERDUE, DUE }

fun rowStripe(item: StickyItem): RowStripe = when (item.group) {
    "overdue" -> RowStripe.OVERDUE
    "due" -> RowStripe.DUE
    else -> RowStripe.NONE
}

/**
 * The XP a check-off brought, for the small badge "+12 XP": the server's messages (`msg.quest_done`
 * and the streak bonus `msg.streak_bonus`) added up. Other messages (level up, drops) stay in the game.
 */
fun earnedXp(answer: JSONObject?): Int {
    val messages = answer?.optJSONArray("messages") ?: return 0
    return (0 until messages.length()).sumOf { i ->
        val m = messages.optJSONObject(i)
        if (m?.optString("key") in setOf("msg.quest_done", "msg.streak_bonus")) m?.optJSONObject("params")?.optInt("xp") ?: 0 else 0
    }
}
