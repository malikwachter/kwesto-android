package de.kwesto.data

import org.json.JSONObject

/**
 * The home screen widget "Boss & Begegnung" (widget/BossWidget.kt): today's boss, the hits tonight's
 * battle would bring, the time to it and the waiting encounter, only to read. Its values are the
 * server's `boss` (asked with ?boss=1 only while such a widget is placed, servers from 0.10 on) and
 * `encounter` (data/Encounter.kt). Here only what decides what it draws; the drawing is in widget/.
 * Look: draft B1 "Arena", no moon (decided 2026-12-20).
 */

/**
 * [threatenedHits]: the quests still open today that would attack in tonight's battle. [battleAt]: the
 * phone's time of that battle, null on a pause day or once today is closed (no battle tonight any more).
 * [paused]: today is a pause day (`paused`, servers before it: false), so the widget says so like the
 * widget "right now" instead of "no battle tonight". [daysLeft]: until it flees, today included (servers from
 * 0.14 on), for the widget "Pet & boss".
 */
data class BossCard(
    val key: String, val hp: Int, val hpMax: Int, val threatenedHits: Int, val battleAt: Long?, val paused: Boolean = false,
    val daysLeft: Int? = null,
)

/** The server's `boss`. Missing values count as 0: an odd answer never breaks the widget. [receivedAt]: the phone's clock. */
internal fun parseBoss(json: JSONObject, receivedAt: Long): BossCard? {
    if (!json.has("key")) return null
    return BossCard(
        key = json.getString("key"),
        hp = json.optInt("hp", 0),
        hpMax = json.optInt("hp_max", 0),
        threatenedHits = json.optInt("threatened_hits", 0),
        battleAt = if (json.has("battle_until") && !json.isNull("battle_until")) {
            receivedAt + json.getLong("battle_until") * 1000
        } else {
            null
        },
        paused = json.optBoolean("paused", false),
        daysLeft = json.intOrNull("days_left"),
    )
}

/** The bosses' pictures (BOSSES in the server's items.py). An unknown boss (a newer server) gets the slime. */
private val BOSS_IMAGES = mapOf(
    "shuffle_slime" to "slime", "laundry_golem" to "golem", "dust_dragon" to "dragon",
    "sock_hydra" to "hydra", "grumble_ghost" to "ghost",
)

fun bossSprite(key: String): String = BOSS_IMAGES[key] ?: "slime"

/** An encounter's picture, or null for one this app doesn't know yet (then only its text shows). */
fun encounterSprite(key: String, known: Set<String>): String? = "enc_$key".takeIf { it in known }

/**
 * When the widget's countdown changes by itself, so the app wakes and draws it again: every whole hour
 * before the battle ("in 4 h" → "in 3 h"), half an hour before and at the battle ("now"). Only with a
 * boss in the answer, that is only while the widget is placed (`?boss=1`). Past times are dropped by
 * [nextAlarm]; the server's window (36 hours) bounds the list.
 */
fun bossWakeUps(boss: BossCard?): List<Long> {
    val at = boss?.battleAt ?: return emptyList()
    return (1..BOSS_WAKE_HOURS).map { at - it * HOUR_MS } + (at - HOUR_MS / 2) + at
}

private const val BOSS_WAKE_HOURS = 36

/** "in 4 h" (whole hours, rounded down), "in 40 min" below an hour, NOW once it is due. */
sealed interface Countdown {
    data class Hours(val hours: Int) : Countdown
    data class Minutes(val minutes: Int) : Countdown
    data object Now : Countdown
}

fun countdown(at: Long, now: Long): Countdown {
    val minutes = ((at - now) / 60_000).toInt()
    return when {
        minutes <= 0 -> Countdown.Now
        minutes < 60 -> Countdown.Minutes(minutes)
        else -> Countdown.Hours(minutes / 60)
    }
}

/**
 * Days until the encounter moves on: 1 = after today, as the page's "Moves on after today". [until]
 * is the phone's time of the day change after which it leaves.
 */
fun encounterDaysLeft(until: Long, now: Long): Int = maxOf(1, ((until - now + DAY_MS - 1) / DAY_MS).toInt())
