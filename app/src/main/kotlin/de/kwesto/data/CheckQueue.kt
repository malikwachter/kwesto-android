package de.kwesto.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/**
 * Offline check-offs (server 0.10+): a tick that found no server waits on the phone and is sent later
 * with `"queued": true`. It counts for the game day it was made on, however late it arrives; the
 * server takes up to 3 days back (its LATE_CHECK_MAX_DAYS), for a day nobody could reach it up to 7 (0.16+). Only the
 * server knows these numbers: a tick waits until it says yes or no. The app's rule: the app ends the
 * game day offline too, so a tick only queues for the day it is *now*, and a clock set back is no
 * way into an earlier day (once a day was seen, nothing for an earlier one). Seen means: the server
 * said it, a tick waited for it, or the app counted on to it (an alarm, the page opening, a tick;
 * Settings.countDayNow). A guard against honest mistakes only: the server takes late ticks up to 3 days.
 */
data class QueuedCheck(val quest: Long, val day: String)

/** The game day [day] as the server last said, and when it ends on the phone's clock (ms). */
data class DayClock(val day: String, val until: Long)

/**
 * The game day and its end from a kept /api/widget answer: "today" (server 0.10+, always there),
 * else the lasting notification's or the widget's list, if one of them was sent. Null: not known.
 */
fun dayClock(text: String?, receivedAt: Long): DayClock? = runCatching {
    val json = JSONObject(text ?: return null)
    listOf("today", "sticky", "home").firstNotNullOfOrNull { key ->
        val part = json.optJSONObject(key) ?: return@firstNotNullOfOrNull null
        if (part.isNull("day") || part.isNull("until") || !part.has("day") || !part.has("until")) null
        else DayClock(part.getString("day"), receivedAt + part.getLong("until") * 1000)
    }
}.getOrNull()

/**
 * The game day at [now], counted on from the last known one: past its end, a day per 24 hours (a
 * day with a clock change is an hour off: harmless, the server checks the day again). Null: not known,
 * or the phone's clock is earlier than the day this answer was for (set back).
 */
fun gameDayAt(clock: DayClock?, now: Long): String? {
    if (clock == null) return null
    val day = runCatching { LocalDate.parse(clock.day) }.getOrNull() ?: return null
    if (now < clock.until - DAY_MS) return null
    if (now < clock.until) return clock.day
    return day.plusDays(1 + (now - clock.until) / DAY_MS).toString()
}

/** Why a tick can't wait: the key goes to the page, which knows its text (server's i18n). */
const val QUEUE_DAY_OVER = "error.day_over"

/**
 * May a tick on [day] (the page's or a notification's day) wait for the server? Null: yes. Else the
 * error key. [newest]: the latest game day the app has seen, a clock set back never goes before it.
 */
fun queueRefusal(day: String, clock: DayClock?, now: Long, newest: String?): String? {
    val today = gameDayAt(clock, now) ?: return QUEUE_DAY_OVER
    if (newest != null && today < newest) return QUEUE_DAY_OVER   // ISO dates sort like days
    return if (day == today) null else QUEUE_DAY_OVER
}

/** The later of two game days (null = none seen). */
fun newestDay(a: String?, b: String?): String? = listOfNotNull(a, b).maxOrNull()

/** Adds [check] unless the same tick waits already (a second tap). */
fun queueWith(queue: List<QueuedCheck>, check: QueuedCheck): List<QueuedCheck> =
    if (check in queue) queue else queue + check

fun queueToJson(queue: List<QueuedCheck>): String =
    JSONArray(queue.map { JSONObject().put("quest", it.quest).put("day", it.day) }).toString()

fun queueFromJson(text: String?): List<QueuedCheck> = runCatching {
    val list = JSONArray(text ?: return emptyList())
    List(list.length()) { list.getJSONObject(it) }.map { QueuedCheck(it.getLong("quest"), it.getString("day")) }
}.getOrDefault(emptyList())

/**
 * What came of one sent tick. [Refused.error]: the server's key when it said no, [Refused.params] its
 * values as they came (JSON text, e.g. {"days": 3}); then it doesn't wait any more.
 */
sealed interface QueueSend {
    data object Counted : QueueSend
    data class Refused(val error: String, val params: String? = null) : QueueSend
    /**
     * Too old, but the server's admin could still mark that day as one nobody could reach it (`"again": true` in the
     * refusal, servers from 0.16 on), and then it counts: it keeps waiting ([NotYetDays]).
     */
    data object NotYet : QueueSend
    data object NoServer : QueueSend   // still unreachable (or logged out for now): it keeps waiting
}

/** So long the ticks and taps of a day the server doesn't take yet are left alone. */
const val NOT_YET_MS = HOUR_MS

/**
 * The days the server answered with [QueueSend.NotYet], by account. The answer holds for the whole day, so its other ticks
 * and taps needn't ask, and that day only every [NOT_YET_MS]: they are sent before each answer the reminders wait for.
 * Only in memory: after a new start of the app one more question does no harm. Times: any clock that only goes on.
 */
class NotYetDays {
    private val until = mutableMapOf<Pair<Int, String>, Long>()

    fun add(account: Int, day: String, now: Long) { until[account to day] = now + NOT_YET_MS }

    fun has(account: Int, day: String, now: Long): Boolean = now < (until[account to day] ?: Long.MIN_VALUE)
}

/** For the page: globalThis.kwestoQueueDone({id, day, ok, error, params}) (params: server 0.10 from dc3e01b). */
fun queueDoneScript(check: QueuedCheck, send: QueueSend): String {
    val answer = JSONObject().put("id", check.quest).put("day", check.day).put("ok", send == QueueSend.Counted)
    if (send is QueueSend.Refused) {
        answer.put("error", send.error)
        send.params?.let { runCatching { JSONObject(it) }.getOrNull() }?.let { answer.put("params", it) }
    }
    return "globalThis.kwestoQueueDone?.($answer);"
}

/**
 * For the page after each load: globalThis.kwestoQueueWaiting([{id, day}, …]) (server 0.10
 * from 4d2249d; an older page ignores it). The ticks still waiting here get their "waiting for sync"
 * mark back, which the page keeps only in memory (a reopened app, a reload). Only those of [today]: a
 * tick from an earlier day still counts for that day, but marking the quest today would be wrong.
 * Null: nothing to send.
 */
fun queueWaitingScript(queue: List<QueuedCheck>, today: String?): String? {
    val todays = queue.filter { it.day == today }
    if (todays.isEmpty()) return null
    val list = JSONArray(todays.map { JSONObject().put("id", it.quest).put("day", it.day) })
    return "globalThis.kwestoQueueWaiting?.($list);"
}
