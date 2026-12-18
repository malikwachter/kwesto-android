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
    /** "evening": the streak at risk, in days (0 = none). */
    val streak: Int = 0,
    /** "hp": the hero's HP, and the most there can be. */
    val hp: Int = 0,
    val hpMax: Int = 0,
) {
    val key: String get() = "$kind@$at"
}

/** The newest auto battle, for "battle result". [event] grows with every new one. */
data class AutoBattle(val event: Long, val day: String, val result: String, val hp: Int, val hpMax: Int)

data class ReminderAnswer(val reminders: List<Reminder>, val lastAutoBattle: AutoBattle?)

/**
 * The kinds this app version shows. The server may know more (morning overview, week review,
 * lasting notification come in a later version): those are left out, not guessed at.
 */
val REMINDER_KINDS = listOf("daily", "evening", "battle", "result", "hp", "due", "milestone", "overdue", "week_goal")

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
        )
    }.filter { it.kind in REMINDER_KINDS }
    val battle = json.optJSONObject("last_auto_battle")?.let {
        AutoBattle(it.getLong("event"), it.optString("day"), it.optString("result"), it.optInt("hp"), it.optInt("hp_max"))
    }
    ReminderAnswer(reminders, battle)
}.getOrNull()

/** When the one alarm should go off: the next reminder after [now], or null if there is none. */
fun nextAlarm(answer: ReminderAnswer, now: Long): Long? = answer.reminders.map { it.time }.filter { it > now }.minOrNull()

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

/** Where tapping a reminder leads in the page: a `#go=…` jump (data/Jump.kt). */
fun reminderJump(kind: String): String = if (kind == "battle" || kind == "result") "battle" else "today"
