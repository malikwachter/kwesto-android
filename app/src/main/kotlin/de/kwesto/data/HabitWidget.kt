package de.kwesto.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * The home screen widgets "habits" (a list) and "one habit" (one button), widget/HabitWidget.kt: tap a
 * habit from the home screen. Their values are the server's `habits` (asked with ?habits=1 only while
 * such a widget is placed, server 0.12+). Each widget shows the habits the player chose for it. Here
 * only what decides what they draw and what a tap did; the drawing is in widget/.
 */

/**
 * One habit as the server sends it. [taps]: today's. [week]: days tapped this week (good) or taps this
 * week (bad). [goal]: the weekly goal (good, days) or the weekly limit (bad, free taps), null = none.
 */
data class HabitItem(val id: Long, val title: String, val bad: Boolean, val taps: Int, val week: Int, val goal: Int?)

/** [closed]: today is closed in the game, no tap counts any more until the day change. */
data class Habits(val closed: Boolean, val items: List<HabitItem>)

internal fun parseHabitItem(h: JSONObject): HabitItem = HabitItem(
    id = h.getLong("id"),
    title = h.optString("title"),
    bad = h.optBoolean("bad", false),
    taps = h.optInt("taps", 0),
    week = h.optInt("week", 0),
    goal = if (h.has("goal") && !h.isNull("goal")) h.getInt("goal").takeIf { it > 0 } else null,
)

/** The server's `habits`. Missing (an older server, or not asked): null. A broken item is left out. */
internal fun parseHabits(h: JSONObject?): Habits? {
    if (h == null) return null
    val list = h.optJSONArray("items") ?: JSONArray()
    val items = (0 until list.length()).mapNotNull { i -> list.optJSONObject(i)?.let { runCatching { parseHabitItem(it) }.getOrNull() } }
    return Habits(h.optBoolean("closed", false), items)
}

/** What a row says about the week: nothing, "2/3 T" (days of the goal) or "1/3 frei" (free taps left). */
sealed interface HabitWeek {
    data object None : HabitWeek
    data class Days(val done: Int, val goal: Int) : HabitWeek
    data class Free(val left: Int, val limit: Int) : HabitWeek
}

/** [waiting]: taps queued offline today, not counted by the server yet (a bad one uses up the limit too). */
fun habitWeek(item: HabitItem, waiting: Int = 0): HabitWeek {
    val goal = item.goal ?: return HabitWeek.None
    return if (item.bad) HabitWeek.Free((goal - item.week - waiting).coerceAtLeast(0), goal)
    // A good habit's week counts days: a waiting tap adds a day only if today had none yet.
    else HabitWeek.Days(item.week + if (waiting > 0 && item.taps == 0) 1 else 0, goal)
}

/**
 * The habits one widget shows: the chosen ones, in the game's order (the server's). Habits deleted in
 * the game are simply gone; one created later is not added by itself.
 */
fun shownHabits(habits: Habits?, chosen: List<Long>): List<HabitItem> =
    habits?.items.orEmpty().filter { it.id in chosen }

/** A widget's choice is kept as text ("12,7"), so an odd value never breaks it. */
fun chosenOf(text: String?): List<Long> = text.orEmpty().split(',').mapNotNull { it.trim().toLongOrNull() }.distinct()

fun chosenText(ids: List<Long>): String = ids.distinct().joinToString(",")

/** What a tap did, for the row's badge (draft fig. 4): XP earned, a free tap of the limit, or an attack. */
sealed interface TapBadge {
    data class Xp(val xp: Int) : TapBadge
    data class Free(val left: Int, val limit: Int) : TapBadge
    data object Attack : TapBadge
    data object Counted : TapBadge   // a good habit's 4th tap and more: counted, no reward
}

/** The badge from the server's messages (msg.quest_done, msg.habit_free, msg.habit_bad, msg.habit_no_reward). */
fun tapBadge(answer: JSONObject?): TapBadge {
    val messages = answer?.optJSONArray("messages") ?: return TapBadge.Counted
    val byKey = (0 until messages.length()).mapNotNull { messages.optJSONObject(it) }.associateBy { it.optString("key") }
    byKey["msg.habit_bad"]?.let { return TapBadge.Attack }
    byKey["msg.habit_free"]?.optJSONObject("params")?.let { return TapBadge.Free(it.optInt("left"), it.optInt("limit")) }
    val xp = earnedXp(answer)
    return if (xp > 0) TapBadge.Xp(xp) else TapBadge.Counted
}

/**
 * A tap that found no server (server 0.12+): it waits on the phone and is sent later with
 * `"queued": true`, counting for its own game [day]. [id] makes it count once, however often it is
 * sent (the app retries, and the first, direct try carries it too). Like the queued ticks (data/CheckQueue.kt) it only queues for the game day
 * it is now; the server takes up to 3 days back.
 */
data class QueuedTap(val quest: Long, val day: String, val id: String)

/** Taps of [quest] waiting for [day]: the widget counts them already, marked "waiting". */
fun waitingTaps(queue: List<QueuedTap>, quest: Long, day: String?): Int = queue.count { it.quest == quest && it.day == day }

/** ↶ on a tap that still waits: the newest of that quest and day goes, nothing is sent. */
fun withoutLastTap(queue: List<QueuedTap>, quest: Long, day: String): List<QueuedTap> {
    val last = queue.indexOfLast { it.quest == quest && it.day == day }
    return if (last < 0) queue else queue.filterIndexed { i, _ -> i != last }
}

fun tapsToJson(queue: List<QueuedTap>): String =
    JSONArray(queue.map { JSONObject().put("quest", it.quest).put("day", it.day).put("id", it.id) }).toString()

fun tapsFromJson(text: String?): List<QueuedTap> = runCatching {
    val list = JSONArray(text ?: return emptyList())
    List(list.length()) { list.getJSONObject(it) }.map { QueuedTap(it.getLong("quest"), it.getString("day"), it.getString("id")) }
}.getOrDefault(emptyList())

/**
 * A waiting tap the server refused once it arrived (a pause day, the day closed meanwhile, too old,
 * the habit deleted): it is gone from the queue, so the widget says so instead of just counting back.
 * [seen]: the game day the answer came on; the note stays for that day, or until the next tap.
 */
data class RefusedTap(val quest: Long, val seen: String?, val error: String)

/** Still worth showing on game day [today]? A day unknown on either side: shown, better once too often. */
fun refusedNow(refused: RefusedTap?, today: String?): RefusedTap? =
    refused?.takeIf { it.seen == null || today == null || it.seen == today }

fun refusedToJson(refused: RefusedTap): String =
    JSONObject().put("quest", refused.quest).put("seen", refused.seen ?: JSONObject.NULL).put("error", refused.error).toString()

fun refusedFromJson(text: String?): RefusedTap? = runCatching {
    val json = JSONObject(text ?: return null)
    RefusedTap(json.getLong("quest"), if (json.isNull("seen")) null else json.getString("seen"), json.getString("error"))
}.getOrNull()

/**
 * The game behind the login is another one than the last answer's (an import, also of the own backup,
 * or a new game): every quest has a new id then. What the phone keeps by id (the habit widgets'
 * choices, the waiting ticks and taps) would point at nothing or, since ids are handed out again, at
 * another quest. An older server sends no id ([now] null), a first answer knows none ([known] null):
 * nothing is replaced then.
 */
fun gameReplaced(known: String?, now: String?): Boolean = known != null && now != null && known != now

/** The game's id in the server's answer (`game`, servers from 0.12 on), null = none sent. */
fun gameOf(json: JSONObject): String? = if (json.isNull("game")) null else json.optString("game").takeIf { it.isNotEmpty() }

/**
 * A waiting tick or tap carries the game's id it was made in (`game`); a server that knows another
 * game by now refuses it with this error instead of counting it for whatever quest has that id today.
 */
const val ERROR_OTHER_GAME = "error.other_game"
