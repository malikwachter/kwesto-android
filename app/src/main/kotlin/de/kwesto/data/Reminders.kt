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
    /** "review" of the finished week; null from a server that still reviews the running one. Never put off, so not in [reminderToJson]. */
    val week: WeekReview? = null,
    /** "hp": the hero's HP, and the most there can be. */
    val hp: Int = 0,
    val hpMax: Int = 0,
    /** "lonely": the pet's name, null if it has none. */
    val pet: String? = null,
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

/** The newest auto battle, for "battle result". [event] grows with every new one. [report]: null from older servers. */
data class AutoBattle(
    val event: Long, val day: String, val result: String, val hp: Int, val hpMax: Int, val report: BattleReport? = null,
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
 * phase starting today shows). [firstDay]: a new game's first day, without boss and battle; null: a server
 * before 0.14, which doesn't say.
 * [nextBossWake]: the day change while there is no boss, it brings the next one.
 * [outage]: nobody could reach the server for most of today (servers from 0.16 on): no battle and nothing is at risk, but
 * ticks and taps count as always, so it is no pause day ([paused] is false). The server leaves out the reminders that
 * would only press; what comes tomorrow is in the list already, so the app never drops a kind itself.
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
    val game: String? = null,
    val firstDay: Boolean? = null,
    val nextBossWake: Long? = null,
    val streak: StreakCard? = null,
    val projects: List<ProjectItem>? = null,
    val outage: Boolean = false,
)

/** The kinds this app version shows. The server may know more later: those are left out, not guessed at. */
val REMINDER_KINDS = listOf(
    "daily", "evening", "battle", "result", "hp", "lonely", "due", "milestone", "overdue", "week_goal", "morning", "review",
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
            pet = if (info.isNull("name")) null else info.optString("name").ifEmpty { null },
            deadlines = info.optInt("deadlines", 0),
            battle = info.optBoolean("battle", false),
            rate = if (info.has("rate") && !info.isNull("rate")) info.getInt("rate") else null,
            bossHp = boss?.optInt("hp", 0) ?: 0,
            bossHpMax = boss?.optInt("hp_max", 0) ?: 0,
            week = if (e.getString("kind") == "review") parseWeekReview(info) else null,
            until = if (e.has("until")) receivedAt + e.getLong("until") * 1000 else null,
            check = if (e.isNull("check")) null else e.getLong("check"),
        )
    }.filter { it.kind in REMINDER_KINDS }
    val battle = json.optJSONObject("last_auto_battle")?.let {
        AutoBattle(it.getLong("event"), it.optString("day"), it.optString("result"), it.optInt("hp"), it.optInt("hp_max"),
            parseBattleReport(it.optJSONObject("report")))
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
    val outage = json.optBoolean("outage", false)   // servers from 0.16 on
    val habits = parseHabits(json.optJSONObject("habits"))   // servers from 0.12 on, with ?habits=1
    val streak = parseStreak(json.optJSONObject("streak"))   // servers from 0.15 on, with ?streak=1
    val projects = parseProjects(json.optJSONArray("projects"))   // the same, with ?projects=1
    val clock = dayClock(text, receivedAt)
    val phase = parsePhase(json.optJSONObject("phase"), clock)   // servers from 0.11 on
    // The day change wakes the app: the hero widget's "PAUSE" goes and the phase's days drop on time,
    // also without the lasting notification. While the hero widget is placed always: a rest or boost
    // time started after closing the day begins tomorrow, and only the next answer brings its chip.
    // The habit widgets too: a new day starts every habit at 0 taps. And the streak's flame goes grey again,
    // and a project has one day less. And after an outage day there is a battle again.
    val dayChangeWake = if (paused || outage || phase != null || hero != null || habits != null || streak != null || projects != null) clock?.until else null
    // The game's id (servers from 0.12 on): new after an import or a new game, see [gameReplaced].
    val game = gameOf(json)
    val firstDay = if (json.has("first_day")) json.optBoolean("first_day") else null
    ReminderAnswer(reminders, battle, sticky, home, hero, badges, goal, encounter, calendar, boss, paused, phase, dayChangeWake, habits, game,
        firstDay = firstDay, nextBossWake = if (boss == null && firstDay != null) clock?.until else null, streak = streak, projects = projects,
        outage = outage)
}.getOrNull()

/** "in" (seconds from the answer) as the phone's clock, like the reminders' times. */
internal fun JSONObject.timeOf(key: String, receivedAt: Long): Long? =
    if (has(key) && !isNull(key)) receivedAt + getLong(key) * 1000 else null

internal fun JSONObject.intOrNull(key: String): Int? = if (has(key) && !isNull(key)) getInt(key) else null

/**
 * When the one alarm should go off: the next reminder after [now], or null if there is none.
 * [later]: the reminders the player put off, they need the same alarm. The day change too, if the
 * lasting notification is on: its count must be the new day's (the alarm asks the server again).
 * The same for the home screen widget's list, if there is one, the boss widget's countdown and the
 * end of a pause day (the hero widget's tag). [countdown]: is there a boss widget? The widget "Pet & boss" asks for
 * the boss too, but has no countdown the phone would have to wake up for.
 */
fun nextAlarm(answer: ReminderAnswer, now: Long, later: List<Reminder> = emptyList(), countdown: Boolean = true): Long? =
    ((answer.reminders + later).map { it.time } + stickyWakeUps(answer.sticky) + stickyWakeUps(answer.home) +
        bossWakeUps(answer.boss.takeIf { countdown }) + listOfNotNull(answer.dayChangeWake, answer.nextBossWake.takeIf { countdown }))
        .filter { it > now }.minOrNull()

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
    .put("pet", r.pet ?: JSONObject.NULL)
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
        pet = if (e.isNull("pet")) null else e.getString("pet"),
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
