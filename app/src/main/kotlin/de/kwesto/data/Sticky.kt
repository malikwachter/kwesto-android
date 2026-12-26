package de.kwesto.data

import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/**
 * The lasting notification "right now" and the widget of the same name: the server's `sticky` list
 * (what is next today), how it is shown at a moment ([viewOf]) and the day bar (Android 16). Read
 * from the same answer as the reminders (data/Reminders.kt).
 */

/**
 * One quest of "right now", as the server ordered it. [group]: overdue, time, due or anytime.
 * [reason]: time (a daily's own time, at [time] on the phone's clock), deadline ([days] past it, 0 =
 * today), catch_up (a missed daily that came back, [days] since its date; servers from v0.13 on) or
 * milestone. A reason this version doesn't know shows the title alone. [check]: the quest the window may check off (7c), null = only open the game.
 * [wish]: the pet wishes for it today (servers from 0.14 on), a paw says so until it is done.
 */
data class StickyItem(
    val id: Long,
    val title: String,
    val group: String,
    val reason: String?,
    val time: Long? = null,
    val days: Int? = null,
    val check: Long? = null,
    val wish: Boolean = false,
) {
    /** Days past its date, null if it isn't: a to-do past its deadline or a missed daily to catch up on. */
    val daysOver: Int? get() = days?.takeIf { it > 0 && (reason == "deadline" || reason == "catch_up") }
}

/** The day's numbers once nothing is open (or the day is closed): for the celebration. */
data class DayDone(
    val quests: Int,
    val of: Int,
    val xp: Int,
    val gold: Int,
    val taps: Int,
    val streak: Int,
    val perfect: Boolean,
    val bossHp: Int,
    val bossHpMax: Int,
    val closed: Boolean,
)

/**
 * The lasting notification "right now": [count] quests open today. [until]: the day change (phone's
 * clock), then it all belongs to a new day; null from servers before it was sent. [items], [more],
 * [next], [battleUntil], [done], [promote]: since server 0.8, older ones only send the count.
 * [day]: the game day of the list, the window checks off only on it (null: a server before it).
 */
data class Sticky(
    val count: Int,
    val until: Long?,
    val day: String? = null,
    val items: List<StickyItem> = emptyList(),
    val more: Int = 0,
    val next: StickyItem? = null,
    val battleUntil: Long? = null,
    val done: DayDone? = null,
    val promote: Boolean = false,
    val pause: Boolean = false,   // today is a pause day (servers from v0.9 on; older ones: false)
)

private fun parseStickyItem(e: JSONObject, receivedAt: Long) = StickyItem(
    id = e.getLong("id"),
    title = e.optString("title"),
    group = e.optString("group"),
    reason = if (e.isNull("reason")) null else e.optString("reason"),
    time = e.timeOf("in", receivedAt),
    days = e.intOrNull("days"),
    check = if (e.has("check") && !e.isNull("check")) e.getLong("check") else null,
    wish = e.optBoolean("wish", false),
)

internal fun parseSticky(s: JSONObject, receivedAt: Long): Sticky {
    val items = s.optJSONArray("items")
    val done = s.optJSONObject("done")?.let {
        val boss = it.optJSONObject("boss")
        DayDone(
            it.optInt("quests"), it.optInt("of"), it.optInt("xp"), it.optInt("gold"), it.optInt("taps"),
            it.optInt("streak"), it.optBoolean("perfect"), boss?.optInt("hp") ?: 0, boss?.optInt("hp_max") ?: 0,
            it.optBoolean("closed"),
        )
    }
    return Sticky(
        count = s.optInt("count", 0),
        until = s.timeOf("until", receivedAt),
        day = if (s.has("day") && !s.isNull("day")) s.getString("day") else null,
        items = List(items?.length() ?: 0) { parseStickyItem(items!!.getJSONObject(it), receivedAt) },
        more = s.optInt("more", 0),
        next = s.optJSONObject("next")?.let { parseStickyItem(it, receivedAt) },
        battleUntil = s.optJSONObject("battle")?.timeOf("until", receivedAt),
        done = done,
        promote = s.optBoolean("promote", false),
        pause = s.optBoolean("pause", false),
    )
}

/** Below this the lasting notification counts down to the next time ("in 20 min"). */
const val STICKY_COUNTDOWN_MS = HOUR_MS

/** How far ahead the server lists timed dailies (STICKY_AHEAD_HOURS): then `next` gets a place. */
const val STICKY_AHEAD_MS = 3 * HOUR_MS

/**
 * When the lasting notification changes on its own, so the app asks again: the day change, a shown
 * quest's time (then it is overdue) and an hour before (the countdown starts), the next daily entering
 * the window, the battle's deadline and an hour before.
 */
fun stickyWakeUps(sticky: Sticky?): List<Long> {
    sticky ?: return emptyList()
    val times = sticky.items.mapNotNull { it.time } + listOfNotNull(sticky.battleUntil)
    return listOfNotNull(sticky.until) + times + times.map { it - STICKY_COUNTDOWN_MS } +
        listOfNotNull(sticky.next?.time?.minus(STICKY_AHEAD_MS))
}

/**
 * Until when the battle waits: the time alone ([clock], written the phone's way), with the weekday in front once that is a
 * day or more away ("Sun 12:00"). So long it only waits after an outage of the server (0.16+), else until tomorrow at most.
 */
fun battleEnd(until: Long, now: Long, clock: String, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
    if (until - now < DAY_MS) clock
    else Instant.ofEpochMilli(until).atZone(zone).dayOfWeek.getDisplayName(TextStyle.SHORT_STANDALONE, locale) + " " + clock

/** What kind of day the lasting notification shows. */
enum class StickyMood {
    OPEN,        // quests open: what's next
    CELEBRATE,   // all done (quests == of): green bar with a star
    CLOSED,      // the day was closed with quests left: plain, no celebration
    EMPTY,       // nothing planned today: "nothing open"
    PAUSED,      // today is a pause day (planned, or paused in the game today, which closes the day)
}

/**
 * What the lasting notification shows at [now], worked out from the kept answer (also offline):
 * [countdown] = the time it counts down to (the next quest or the battle, within the hour), else null.
 */
data class StickyView(
    val mood: StickyMood,
    val sticky: Sticky,
    val battleUntil: Long?,
    val countdown: Long?,
    val phase: PhaseShown? = null,   // rest or boost time, in the header (data/Phase.kt)
)

/**
 * null = no notification: switched off, a pause day, or the day has changed since the answer
 * (yesterday's list would be wrong). Old servers send no "done": with nothing open it goes, as before.
 */
fun stickyView(answer: ReminderAnswer?, now: Long): StickyView? =
    viewOf(answer?.sticky, now)?.copy(phase = answer?.phase?.shownAt(now))

/** The same for any list of this shape: the notification's ([ReminderAnswer.sticky]) or the widget's. */
fun viewOf(sticky: Sticky?, now: Long): StickyView? {
    sticky ?: return null
    if (sticky.until != null && now >= sticky.until) return null
    val battle = sticky.battleUntil?.takeIf { it > now }
    val done = sticky.done
    val mood = when {
        sticky.count > 0 -> StickyMood.OPEN
        // Like any day with nothing to say: without a battle waiting, no notification at all.
        sticky.pause -> if (battle != null) StickyMood.PAUSED else return null
        done == null -> if (battle != null) StickyMood.EMPTY else return null
        done.of > 0 && done.quests >= done.of -> StickyMood.CELEBRATE
        done.closed -> StickyMood.CLOSED
        else -> StickyMood.EMPTY
    }
    val soon = (sticky.items.mapNotNull { it.time } + listOfNotNull(battle))
        .filter { it > now && it - now <= STICKY_COUNTDOWN_MS }.minOrNull()
    return StickyView(mood, sticky, battle, soon)
}

/** A point on the day bar: [at] minutes into the game day, [missed] = its time has passed (red, else gold). */
data class BarPoint(val at: Int, val missed: Boolean)

/** The day bar (Android 16): [length] minutes from day change to day change, filled up to [now]. */
data class DayBar(val length: Int, val now: Int, val points: List<BarPoint>)

/**
 * The game day as a time axis: it ends at the day change ([Sticky.until]) and began a day before
 * (a day with a clock change is an hour off, harmless for a bar). Points at the shown quests' times
 * and the next daily's; all done = full. No day change known (old server): no bar.
 */
fun dayBar(view: StickyView, now: Long): DayBar? {
    val end = view.sticky.until ?: return null
    val start = end - DAY_MS
    fun minutes(t: Long) = ((t.coerceIn(start, end) - start) / 60_000L).toInt()
    if (view.mood == StickyMood.CELEBRATE) return DayBar(minutes(end), minutes(end), emptyList())
    val times = (view.sticky.items + listOfNotNull(view.sticky.next)).mapNotNull { it.time }.filter { it in start..end }
    return DayBar(minutes(end), minutes(now), times.distinct().sorted().map { BarPoint(minutes(it), it <= now) })
}
