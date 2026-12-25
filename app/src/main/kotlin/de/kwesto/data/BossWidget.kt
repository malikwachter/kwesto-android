package de.kwesto.data

import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * The home screen widget "Boss & Begegnung" (widget/BossWidget.kt): today's boss, the hits tonight's
 * battle would bring, the time to it and the waiting encounter, only to read. Its values are the
 * server's `boss` (asked with ?boss=1 only while such a widget is placed, servers from 0.10 on) and
 * `encounter` (data/Encounter.kt). Here only what decides what it draws; the drawing is in widget/.
 * Look: draft B1 "Arena", no moon (decided 2026-12-20). Behind the boss his night, and while there is none your land
 * with your flag, where a waiting encounter stands too (drafts V2, E2, T1 and M2, decided 2026-12-24).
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
    "shuffle_slime" to "slime", "laundry_golem" to "golem", "dust_dragon" to "dragon", "sock_hydra" to "hydra",
    "dish_kraken" to "kraken", "snooze_clock" to "snooze_clock", "cable_spider" to "cable_spider",
    "bin_troll" to "bin_troll", "couch_ogre" to "couch_ogre", "mail_mimic" to "mail_mimic",
    "crumb_king" to "crumb_king", "doomscroll_eye" to "doomscroll_eye", "thirsty_plant" to "thirsty_plant",
    "grumble_ghost" to "ghost",   // only servers before 0.14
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

// ---- The box with the boss or your land. Measures in dp, one of them is one pixel of the picture, only the boss's are finer.

/** The strip of ground in a box of this [height]; a very low one keeps the room for who stands on it. */
fun arenaTurf(height: Int): Int = if (height < 34) 4 else STAGE_TURF

/**
 * How big the boss's pixels are, in whole screen pixels ([scale] of them per dp): at most [most] dp, but he stays inside
 * the box. [columns] × [rows]: his picture.
 */
fun arenaBossDot(width: Int, height: Int, columns: Int, rows: Int, most: Float, scale: Float): Int =
    (minOf(width.toFloat() / columns, (height - arenaTurf(height)).toFloat() / rows, most) * scale).toInt().coerceAtLeast(1)

/** Who stands where on your land: the left edges and how big their pixels are. [visitorAt] null: nobody waits. */
data class ArenaPlaces(val flagAt: Int, val flagDot: Int, val visitorAt: Int?, val visitorDot: Int, val visitorWide: Int) {
    /** Where nothing may grow. */
    val taken: List<IntRange>
        get() = listOfNotNull(flagAt until flagAt + FLAG_WIDE * flagDot, visitorAt?.let { it until it + visitorWide })
}

const val FLAG_WIDE = 6
const val FLAG_HIGH = 9

/**
 * The flag, and beside it the waiting encounter if there is a picture of it ([visitor]: its columns and rows). The
 * [small] boxes have room for less: the flag further left, everything a size smaller.
 */
fun arenaPlaces(width: Int, height: Int, small: Boolean, visitor: Pair<Int, Int>?): ArenaPlaces {
    val room = height - arenaTurf(height)
    val flagDot = minOf(if (small) 4 else 5, (room - 2) / FLAG_HIGH).coerceAtLeast(1)
    if (visitor == null) return ArenaPlaces((width * (if (small) 0.4 else 0.46)).roundToInt(), flagDot, null, 0, 0)
    val (columns, rows) = visitor
    val dot = minOf(if (small) 2 else 3, (room - 4) / rows).coerceAtLeast(1)
    val left = (width * (if (small) 0.64 else 0.62) - columns * dot / 2.0).roundToInt()
    return ArenaPlaces((width * (if (small) 0.06 else 0.24)).roundToInt(), flagDot, left, dot, columns * dot)
}

/** The flag's pictures one after the other (0 = still, 1 = in the wind): three flaps, then it hangs still for a while (M2). */
val FLAG_FRAMES = List(9) { 0 } + listOf(1, 0, 1, 0, 1)
const val FLAG_MS = 300
