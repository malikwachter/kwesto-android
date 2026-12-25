package de.kwesto.data

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/**
 * The home screen widget "Pet & boss" (widget/StageWidget.kt): the stage of the quest page (stage.js on the
 * server). Your land on the left, the boss's night on the right, the pet at the border between them. The border
 * is the boss's HP, the sky the pet's care, the ground the season. Its values are the server's `hero`, `boss`
 * and `calendar`. Here what it shows and where things stand; the picture is in ui/theme/StageScene.kt.
 * Look: drafts G1, F1, T2 and M2 (decided 2026-12-24).
 */

/** The seasons, by the server's words. */
enum class Season { SPRING, SUMMER, AUTUMN, WINTER }

/** What decorates the land. The pet's birthday comes before the festivals. */
enum class StageParty(val event: String? = null) {
    BIRTHDAY, SPRING_FESTIVAL("spring_festival"), MIDSUMMER("midsummer"),
    HARVEST_FESTIVAL("harvest_festival"), NIGHT_OF_LIGHTS("night_of_lights")
}

/**
 * What the stage shows. [pet] null: none yet, [egg]: its egg waits to be opened. [daysLeft]: 1 = the boss's last day.
 * [boss] null: just beaten or not there yet ([firstDay]), all the land is yours until the next one comes.
 * [asleep]: a pause day, both sleep. [night]: late on the clock, only the pet does.
 */
data class StageView(
    val boss: BossCard?, val pet: HeroPet?, val daysLeft: Int, val season: Season,
    val party: StageParty? = null, val fireworks: Boolean = false, val asleep: Boolean = false,
    val egg: Boolean = false, val firstDay: Boolean = false, val night: Boolean = false,
)

/** No boss, all the land is yours. Only today: tomorrow there is a next one, and the app first has to ask who. */
fun landIsYours(kept: KeptReminders, now: Long): Boolean {
    val clock = dayClock(kept.text, kept.receivedAt)
    return kept.bossGone && (clock == null || now < clock.until)
}

/**
 * The stage of the kept answer as it is [now]. Null: nothing asked yet, or a server before 0.14, which sends
 * neither the care nor the days left. Offline over the day change the days count down by themselves, and
 * the day's decorations go; the care stays as it was, only the server knows it.
 */
fun stageNow(kept: KeptReminders, now: Long, zone: ZoneId = ZoneId.systemDefault()): StageView? {
    val answer = kept.answer ?: return null
    val boss = answer.boss
    if (boss == null && !landIsYours(kept, now)) return null
    val left = if (boss == null) 0 else boss.daysLeft ?: return null
    val hero = heroNow(kept, now) ?: return null
    if (hero.pet != null && hero.pet.care == null) return null
    val clock = dayClock(kept.text, kept.receivedAt)
    val today = gameDayAt(clock, now) ?: clock?.day
    val passed = if (clock == null || today == null) 0 else ChronoUnit.DAYS.between(LocalDate.parse(clock.day), LocalDate.parse(today)).toInt()
    val events = answer.calendar?.events.orEmpty().takeIf { passed == 0 }.orEmpty()
    return StageView(
        boss = boss,
        pet = hero.pet,
        daysLeft = if (boss == null) 0 else maxOf(1, left - passed),
        season = answer.calendar?.season ?: Season.SPRING,
        party = if (hero.pet?.birthday == true && passed == 0) StageParty.BIRTHDAY else StageParty.entries.firstOrNull { it.event in events },
        fireworks = "anniversary" in events || today?.endsWith("-12-31") == true,
        asleep = pausedNow(kept, now),
        egg = hero.pet == null && hero.egg == true,
        firstDay = answer.firstDay == true,
        night = stageNight(now, zone),
    )
}

/**
 * The pet's night on the stage, the hours of PET_NIGHT in stage.js, on the phone's own clock. The widget "pet" is older and
 * lets it sleep an hour longer.
 */
val STAGE_SLEEP: LocalTime = LocalTime.of(22, 0)
val STAGE_WAKE: LocalTime = LocalTime.of(6, 0)

fun stageNight(now: Long, zone: ZoneId): Boolean =
    Instant.ofEpochMilli(now).atZone(zone).toLocalTime().let { it >= STAGE_SLEEP || it < STAGE_WAKE }

/** When the pet goes to sleep or wakes up next. */
fun stageChangesAt(now: Long, zone: ZoneId): Long = nextClock(listOf(STAGE_SLEEP, STAGE_WAKE), now, zone)

/** At night it lies under its blanket; on a pause day it sleeps without one, as on the page. */
fun stageInBed(stage: StageView): Boolean = stage.night && !stage.asleep && stageMood(stage) == PetMood.ASLEEP

/**
 * The pet's mood here follows the page: it sleeps on a pause day and at night. A lonely or sad one stays awake at night, so
 * its trouble is seen.
 */
fun stageMood(stage: StageView): PetMood = when {
    stage.pet == null -> PetMood.HAPPY   // an egg has no moods
    stage.asleep -> PetMood.ASLEEP
    stage.pet.mood == PET_LONELY -> PetMood.LONELY
    stage.pet.sad -> PetMood.SAD
    stage.night -> PetMood.ASLEEP
    stage.pet.mood == PET_OVERJOYED -> PetMood.OVERJOYED
    else -> PetMood.HAPPY
}

/** Five levels of care, 0 (worst) to 4 (perfect), as careLevel() on the page. Before the pet the sky is grey. */
fun careLevel(care: Int?): Int = when {
    care == null -> 1
    care >= 100 -> 4
    care >= 75 -> 3
    care >= 50 -> 2
    care >= 25 -> 1
    else -> 0
}

// Measures in the page's pixels, one of them is one dp here. The land is never narrower than HOME (else the
// pet has no room), the night never than NIGHT.
const val STAGE_HOME = 120
const val STAGE_NIGHT = 104
/** The widest pet. A narrower one keeps its distance to the flag. */
const val STAGE_PET = 72
/** The tallest boss and pet, and the boss with his distance to the right edge. */
const val STAGE_TALL = 84
const val STAGE_FOE = 90
/** How high the page's picture is: with the sign above the boss. */
const val STAGE_VIEW = 106
/** The strip of ground below the picture. */
const val STAGE_TURF = 8
/** One pixel of the pet, the boss and the bowl. */
const val STAGE_DOT = 3

/** Where the border stands on a stage [width] wide: the less HP the boss has, the more land is yours. */
fun stageBorder(width: Int, hp: Int, hpMax: Int): Int =
    ((STAGE_HOME + (width - STAGE_HOME - STAGE_NIGHT) * (1 - barFill(hp, hpMax))) / 2).roundToInt() * 2

/** The same for the boss of the stage; without one the land goes on to the edge. */
fun stageBorder(width: Int, boss: BossCard?): Int = if (boss == null) width else stageBorder(width, boss.hp, boss.hpMax)

/**
 * Where the pet's left edge is: at the flag, or with all the land to itself in the middle. The egg lies where the
 * boss dropped it, on the right, or at the flag once the next one is there.
 */
fun stagePetAt(width: Int, stage: StageView): Int =
    if (stage.boss == null && stage.pet != null) minOf(width - STAGE_PET - 8, (width * 0.2).roundToInt() * 2)
    else stageBorder(width, stage.boss) - 4 - STAGE_PET - 6

/** How wide the pet's bowl is. */
const val STAGE_BOWL = 42

/**
 * Where the bowl's left edge is, null without one: it stands there while there is food, but not on a pause day. A special
 * day's decoration keeps its place if there is room beside it.
 */
fun stageBowlAt(width: Int, stage: StageView): Int? {
    if (stage.asleep || (stage.pet?.food ?: 0) <= 0) return null
    return if (stage.party != null && stagePetAt(width, stage) >= 76 + STAGE_BOWL) 76 else 4
}

/** The pixels of the paw in the pet's thought bubble. */
const val STAGE_THOUGHT_DOT = 2

/** The thought bubble above the pet: its left and lower edge in page pixels, the lower one from the ground. [tail]: with the small block below it. */
data class StageThought(val left: Int, val bottom: Int, val tail: Boolean)

/**
 * Where it is above a pet [rows] pixels high whose left edge is at [petLeft], in a picture [view] high; [high] and [low]: the
 * bubble's own height with and without its block. It leaves room for the left heart of an overjoyed pet. In a low
 * widget it goes without the block and touches the pet's ears.
 */
fun stageThoughtAt(view: Int, petLeft: Int, rows: Int, high: Int, low: Int): StageThought {
    val head = rows * STAGE_DOT + 2
    val tail = head + high * STAGE_THOUGHT_DOT <= view
    return StageThought(petLeft + 14, if (tail) head else maxOf(0, minOf(head, view - low * STAGE_THOUGHT_DOT - 1)), tail)
}

/** How high the sun stands above the ground. From 75 % care on it is clear of the hills. */
fun stageSunAt(care: Int?): Int {
    val value = care ?: 93
    return ((if (value <= 75) -30 + value * 68 / 75.0 else 38 + (value - 75) * 0.88) / 2).let { Math.round(it).toInt() } * 2
}

/**
 * The stage in a widget. [width] and [view]: the picture inside the frame, [bars]: the numbers' height, 0
 * when flat (F1). [unit]: dp per page pixel, 1 unless the widget is too small for both of them.
 */
data class StageLayout(val unit: Float, val line: Int, val width: Int, val view: Int, val bars: Int) {
    /** The whole picture with its frame. */
    val fullWidth get() = width + 2 * line
    val fullHeight get() = view + STAGE_TURF + bars + 2 * line
    val flat get() = bars == 0
}

/** [line]: how thick the frame is. Without room for the page's picture above the numbers they go, lower than the boss everything shrinks. */
fun stageLayout(widthDp: Float, heightDp: Float, line: Int, fontScale: Float): StageLayout {
    val unit = minOf(1f, widthDp / (STAGE_HOME + STAGE_NIGHT + 2 * line), heightDp / (STAGE_TALL + 2 + STAGE_TURF + 2 * line))
    // Rounded first: the division leaves 223.99998 where 224 is meant.
    val width = (widthDp / unit + 0.01f).toInt() - 2 * line
    val room = (heightDp / unit + 0.01f).toInt() - 2 * line - STAGE_TURF
    val bars = (29 * stageFont(fontScale)).roundToInt()
    return if (room - bars >= STAGE_VIEW) StageLayout(unit, line, width, room - bars, bars) else StageLayout(unit, line, width, room, 0)
}

/** The writing grows with Android's text size, as far as the picture has room for it. */
fun stageFont(fontScale: Float): Float = fontScale.coerceIn(1f, 1.3f)
