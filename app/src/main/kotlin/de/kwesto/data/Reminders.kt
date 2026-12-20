package de.kwesto.data

import org.json.JSONObject

/**
 * Reminders: the server works out every time (`GET /api/widget`, `game.reminders()` there), the app
 * only plans them on the phone and shows them. No game rule here, only "when" and "is it still true?".
 *
 * How it runs (see docs/development.md, "Reminders"):
 * 1. Every few hours (and at the game's start) the app asks the server and keeps the answer.
 * 2. One alarm waits for the next time in it ([nextAlarm]).
 * 3. When the alarm goes off, the app asks again and shows only what is still in the new answer
 *    ([dueNow]): a quest done meanwhile reminds no more. Offline it trusts the kept answer.
 */

/**
 * One reminder from the server. [key] is the same in every answer for the same reminder (kind and
 * time on the account's clock), so a new answer can confirm an old one. [time]: when, on the phone's
 * clock (milliseconds since 1970), worked out from the server's "in" (seconds from its now).
 */
data class Reminder(
    val kind: String,
    val day: String,
    val at: String,
    val time: Long,
    val count: Int,
    val titles: List<String>,
    /** "evening": the streak at risk, in days (0 = none). "review": the streak now. */
    val streak: Int = 0,
    /** "morning": deadlines today, and whether a battle waits. */
    val deadlines: Int = 0,
    val battle: Boolean = false,
    /** "review": percent done of the week's settled days (null: none settled yet), the boss's HP (max 0 = no boss). */
    val rate: Int? = null,
    val bossHp: Int = 0,
    val bossHpMax: Int = 0,
    /** "hp": the hero's HP, and the most there can be. */
    val hp: Int = 0,
    val hpMax: Int = 0,
    /** Until when it makes sense (phone's clock): "later" only before it. null: not known, no "later". */
    val until: Long? = null,
    /** The one quest the "done" button may check off (the server decides), or null. */
    val check: Long? = null,
    /** Put off by the player ("later"): it comes once more at [time], whatever the server says then. */
    val later: Boolean = false,
) {
    /** A reminder put off gets its own key: the first one is "shown" already. */
    val key: String get() = if (later) "$kind@$at+$time" else "$kind@$at"
}

/** The newest auto battle, for "battle result". [event] grows with every new one. */
data class AutoBattle(val event: Long, val day: String, val result: String, val hp: Int, val hpMax: Int)

/**
 * One quest of "right now", as the server ordered it. [group]: overdue, time, due or anytime.
 * [reason]: time (a daily's own time, at [time] on the phone's clock), deadline ([days] past it, 0 =
 * today) or milestone. [check]: the quest the window may check off (7c), null = only open the game.
 */
data class StickyItem(
    val id: Long,
    val title: String,
    val group: String,
    val reason: String?,
    val time: Long? = null,
    val days: Int? = null,
    val check: Long? = null,
)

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

/**
 * [home]: the home screen widget's longer list (data/HomeWidget.kt), [hero]: the widget "hero"'s values
 * (data/HeroWidget.kt), each only when the app asked for it. [badges]: new badges not shown yet
 * (data/BadgeNews.kt), only with the account's switch "new badge" on. [goal]: the reward the player
 * saves for (data/GoalReward.kt), servers from 0.10 on. [encounter]: the random encounter waiting for an
 * answer (data/Encounter.kt), [calendar]: today's calendar (data/Calendar.kt), [boss]: the
 * widget "Boss & Begegnung"'s boss (data/BossWidget.kt), only when asked; all servers from 0.10 on.
 * [paused]: today is a pause day (data/PauseDay.kt). [phase]: rest or boost time (data/Phase.kt), servers
 * from 0.11 on. [dayChangeWake]: the day change on the phone's clock while one of them shows or the hero
 * widget is placed, so the app asks again then (the hero widget's "PAUSE" goes, the phase's days drop, a
 * phase starting today shows).
 */
data class ReminderAnswer(
    val reminders: List<Reminder>,
    val lastAutoBattle: AutoBattle?,
    val sticky: Sticky? = null,
    val home: Sticky? = null,
    val hero: HeroCard? = null,
    val badges: BadgeNews? = null,
    val goal: GoalReward? = null,
    val encounter: Encounter? = null,
    val calendar: CalendarDay? = null,
    val boss: BossCard? = null,
    val paused: Boolean = false,
    val phase: Phase? = null,
    val dayChangeWake: Long? = null,
    val habits: Habits? = null,
)

/** The kinds this app version shows. The server may know more later: those are left out, not guessed at. */
val REMINDER_KINDS = listOf(
    "daily", "evening", "battle", "result", "hp", "due", "milestone", "overdue", "week_goal", "morning", "review",
)

/** An alarm may go off a few minutes late. Older than this: the moment is gone, nothing is shown. */
const val REMINDER_LATE_MS = 15 * 60_000L          // the same as REMIND_LATE_MINUTES on the server

/** Reminders this close after each other come with the same alarm. */
const val REMINDER_TOGETHER_MS = 60_000L

/** Reads the server's answer. [receivedAt] is the phone's clock when it came. Not readable: null. */
fun parseReminders(text: String, receivedAt: Long): ReminderAnswer? = runCatching {
    val json = JSONObject(text)
    val list = json.getJSONArray("reminders")
    val reminders = List(list.length()) { list.getJSONObject(it) }.map { e ->
        val titles = e.optJSONArray("titles")
        val info = e.optJSONObject("info") ?: JSONObject()
        val boss = info.optJSONObject("boss")
        Reminder(
            kind = e.getString("kind"),
            day = e.optString("day"),
            at = e.getString("at"),
            time = receivedAt + e.getLong("in") * 1000,
            count = e.optInt("count", 1),
            titles = List(titles?.length() ?: 0) { titles!!.optString(it) },
            streak = info.optInt("streak", 0),
            hp = info.optInt("hp", 0),
            hpMax = info.optInt("hp_max", 0),
            deadlines = info.optInt("deadlines", 0),
            battle = info.optBoolean("battle", false),
            rate = if (info.has("rate") && !info.isNull("rate")) info.getInt("rate") else null,
            bossHp = boss?.optInt("hp", 0) ?: 0,
            bossHpMax = boss?.optInt("hp_max", 0) ?: 0,
            until = if (e.has("until")) receivedAt + e.getLong("until") * 1000 else null,
            check = if (e.isNull("check")) null else e.getLong("check"),
        )
    }.filter { it.kind in REMINDER_KINDS }
    val battle = json.optJSONObject("last_auto_battle")?.let {
        AutoBattle(it.getLong("event"), it.optString("day"), it.optString("result"), it.optInt("hp"), it.optInt("hp_max"))
    }
    val sticky = json.optJSONObject("sticky")?.let { parseSticky(it, receivedAt) }
    val home = json.optJSONObject("home")?.let { parseSticky(it, receivedAt) }   // servers from v0.9 on
    val hero = json.optJSONObject("hero")?.let(::parseHero)   // servers from v0.9 on
    val badges = json.optJSONObject("badges")?.let(::parseBadgeNews)   // servers from v0.9 on
    val goal = parseGoal(json.optJSONObject("goal"))   // servers from 0.10 on
    val encounter = parseEncounter(json.optJSONObject("encounter"), receivedAt, json.optBoolean("encounter_notify", true))   // servers from 0.10 on
    val calendar = parseCalendar(json.optJSONObject("calendar"))   // servers from 0.10 on
    val boss = json.optJSONObject("boss")?.let { parseBoss(it, receivedAt) }   // servers from 0.10 on, with ?boss=1
    // `paused` is always sent by newer servers; older ones say it only in the parts that were asked for.
    val paused = json.optBoolean("paused", false) || sticky?.pause == true || home?.pause == true || boss?.paused == true
    val habits = parseHabits(json.optJSONObject("habits"))   // servers from 0.12 on, with ?habits=1
    val clock = dayClock(text, receivedAt)
    val phase = parsePhase(json.optJSONObject("phase"), clock)   // servers from 0.11 on
    // The day change wakes the app: the hero widget's "PAUSE" goes and the phase's days drop on time,
    // also without the lasting notification. While the hero widget is placed always: a rest or boost
    // time started after closing the day begins tomorrow, and only the next answer brings its chip.
    // The habit widgets too: a new day starts every habit at 0 taps.
    val dayChangeWake = if (paused || phase != null || hero != null || habits != null) clock?.until else null
    ReminderAnswer(reminders, battle, sticky, home, hero, badges, goal, encounter, calendar, boss, paused, phase, dayChangeWake, habits)
}.getOrNull()

/** "in" (seconds from the answer) as the phone's clock, like the reminders' times. */
private fun JSONObject.timeOf(key: String, receivedAt: Long): Long? =
    if (has(key) && !isNull(key)) receivedAt + getLong(key) * 1000 else null

private fun JSONObject.intOrNull(key: String): Int? = if (has(key) && !isNull(key)) getInt(key) else null

private fun parseStickyItem(e: JSONObject, receivedAt: Long) = StickyItem(
    id = e.getLong("id"),
    title = e.optString("title"),
    group = e.optString("group"),
    reason = if (e.isNull("reason")) null else e.optString("reason"),
    time = e.timeOf("in", receivedAt),
    days = e.intOrNull("days"),
    check = if (e.has("check") && !e.isNull("check")) e.getLong("check") else null,
)

private fun parseSticky(s: JSONObject, receivedAt: Long): Sticky {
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

/**
 * When the one alarm should go off: the next reminder after [now], or null if there is none.
 * [later]: the reminders the player put off, they need the same alarm. The day change too, if the
 * lasting notification is on: its count must be the new day's (the alarm asks the server again).
 * The same for the home screen widget's list, if there is one, the boss widget's countdown and the
 * end of a pause day (the hero widget's tag).
 */
fun nextAlarm(answer: ReminderAnswer, now: Long, later: List<Reminder> = emptyList()): Long? =
    ((answer.reminders + later).map { it.time } + stickyWakeUps(answer.sticky) + stickyWakeUps(answer.home) +
        bossWakeUps(answer.boss) + listOfNotNull(answer.dayChangeWake))
        .filter { it > now }.minOrNull()

/** Below this the lasting notification counts down to the next time ("in 20 min"). */
const val STICKY_COUNTDOWN_MS = 60 * 60_000L

/** How far ahead the server lists timed dailies (STICKY_AHEAD_HOURS): then `next` gets a place. */
const val STICKY_AHEAD_MS = 3 * 60 * 60_000L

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
    val start = end - 24 * 60 * 60_000L
    fun minutes(t: Long) = ((t.coerceIn(start, end) - start) / 60_000L).toInt()
    if (view.mood == StickyMood.CELEBRATE) return DayBar(minutes(end), minutes(end), emptyList())
    val times = (view.sticky.items + listOfNotNull(view.sticky.next)).mapNotNull { it.time }.filter { it in start..end }
    return DayBar(minutes(end), minutes(now), times.distinct().sorted().map { BarPoint(minutes(it), it <= now) })
}

/** Kinds that only tell something: nothing to do later. */
private val NEWS_KINDS = setOf("result", "review")

/** The choices of "later", in minutes. */
val LATER_MINUTES = listOf(15, 60, 180)

/**
 * Which "later" choices make sense now: only those before the reminder's end ([Reminder.until]),
 * e.g. never past the battle's deadline. A battle result or the week review is news, not a to-do: no "later".
 */
fun laterChoices(r: Reminder, now: Long): List<Int> =
    if (r.kind in NEWS_KINDS) emptyList() else LATER_MINUTES.filter { r.until != null && now + it * 60_000L < r.until }

/** The reminder again, [minutes] from [now]. */
fun putOff(r: Reminder, now: Long, minutes: Int): Reminder = r.copy(time = now + minutes * 60_000L, later = true)

/**
 * The reminders put off: which come now (their time has come, up to [REMINDER_LATE_MS] ago) and which
 * still wait. Past their end or too late: gone. They are not asked about again: the player chose them.
 */
fun laterDue(later: List<Reminder>, now: Long): Pair<List<Reminder>, List<Reminder>> {
    val alive = later.filter { it.time >= now - REMINDER_LATE_MS && (it.until == null || now < it.until) }
    return alive.partition { it.time <= now + REMINDER_TOGETHER_MS }
}

/** One reminder as text, to keep it (put off) or to hand it to a button. Only what the texts need. */
fun reminderToJson(r: Reminder): String = JSONObject()
    .put("kind", r.kind).put("day", r.day).put("at", r.at).put("time", r.time).put("count", r.count)
    .put("titles", org.json.JSONArray(r.titles)).put("streak", r.streak).put("hp", r.hp).put("hp_max", r.hpMax)
    .put("until", r.until ?: JSONObject.NULL).put("check", r.check ?: JSONObject.NULL).put("later", r.later)
    .put("deadlines", r.deadlines).put("battle", r.battle).put("rate", r.rate ?: JSONObject.NULL)
    .put("boss_hp", r.bossHp).put("boss_hp_max", r.bossHpMax)
    .toString()

fun reminderFromJson(text: String): Reminder? = runCatching {
    val e = JSONObject(text)
    val titles = e.getJSONArray("titles")
    Reminder(
        kind = e.getString("kind"), day = e.getString("day"), at = e.getString("at"), time = e.getLong("time"),
        count = e.getInt("count"), titles = List(titles.length()) { titles.getString(it) },
        streak = e.optInt("streak"), hp = e.optInt("hp"), hpMax = e.optInt("hp_max"),
        until = if (e.isNull("until")) null else e.getLong("until"),
        check = if (e.isNull("check")) null else e.getLong("check"),
        later = e.optBoolean("later"),
        // optional: a reminder kept by app 0.2 before these were added still reads
        deadlines = e.optInt("deadlines"), battle = e.optBoolean("battle"),
        rate = if (e.has("rate") && !e.isNull("rate")) e.getInt("rate") else null,
        bossHp = e.optInt("boss_hp"), bossHpMax = e.optInt("boss_hp_max"),
    )
}.getOrNull()

/**
 * What to show now, when the alarm went off. [kept]: the answer the alarm was planned from.
 * [fresh]: the server's answer just now, or null when it couldn't be asked (offline): then the kept
 * one counts. A reminder shows if its time has come (up to [REMINDER_LATE_MS] ago) and it wasn't
 * shown yet ([shown] keys). With a fresh answer only what it still has, with the newest count and
 * titles: a quest done meanwhile reminds no more.
 * "battle result" works differently: after the auto battle its entry is gone. It shows when the fresh
 * answer has an auto battle of that day that is newer than [seenBattle], the last one known. Offline
 * the result is unknown: nothing.
 */
fun dueNow(kept: ReminderAnswer, fresh: ReminderAnswer?, now: Long, shown: Set<String>, seenBattle: Long?): List<Reminder> {
    fun due(r: Reminder) = r.time in (now - REMINDER_LATE_MS)..(now + REMINDER_TOGETHER_MS) && r.key !in shown
    val battle = fresh?.lastAutoBattle
    val results = (kept.reminders + fresh?.reminders.orEmpty())
        .filter { it.kind == "result" && due(it) }
        .distinctBy { it.key }
        .filter { battle != null && battle.day == it.day && seenBattle != null && battle.event > seenBattle }
    val others = (fresh ?: kept).reminders.filter { it.kind != "result" && due(it) }
    return others + results
}

/**
 * The auto battle the app knows of after a new answer. The first answer ever only remembers the
 * newest one (an old battle is no news); a shown result moves it on (see [dueNow]).
 */
fun knownBattle(seenBattle: Long?, answer: ReminderAnswer): Long? = seenBattle ?: answer.lastAutoBattle?.event ?: 0L

/** The shown keys worth keeping: a reminder older than [REMINDER_LATE_MS] can't come again anyway. */
fun keepShown(shown: Set<String>, answer: ReminderAnswer, now: Long): Set<String> {
    val recent = answer.reminders.filter { it.time >= now - REMINDER_LATE_MS }.map { it.key }.toSet()
    return shown intersect recent
}

/** The notification's main button: check the quest off, fight, or open the page. */
enum class ReminderButton { DONE, FIGHT, OPEN }

fun reminderButton(r: Reminder): ReminderButton = when {
    r.check != null -> ReminderButton.DONE
    r.kind == "battle" -> ReminderButton.FIGHT
    else -> ReminderButton.OPEN
}

/** Where tapping a reminder leads in the page: a `#go=…` jump (data/Jump.kt). */
fun reminderJump(kind: String): String = if (kind == "battle" || kind == "result") "battle" else "today"
