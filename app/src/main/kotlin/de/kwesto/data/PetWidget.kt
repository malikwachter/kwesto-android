package de.kwesto.data

import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/**
 * The home screen widget "pet" (widget/PetWidget.kt, draft P3 "Meadow", decided 2026-12-22): the pet
 * alone on a small meadow. Its values are the hero's ([HeroCard], ?hero=1). Here only what decides
 * which mood it shows and how it moves; the drawing is in widget/.
 */
enum class PetMood(
    /** What the name of its picture ends with (ui/theme/Sprites.kt). */
    val look: String = "",
) { HAPPY, PLEASED, ASLEEP, SAD, LONELY("_low"), OVERJOYED("_joy") }

/** How long the pet stays pleased after the hero gained XP, mostly by a finished quest. */
const val PET_PLEASED_MS = 30 * MINUTE_MS

/**
 * The pet's night, here and in the widget "Pet & boss": the hours of PET_NIGHT in the page's stage.js. On the phone's own clock, so it
 * needs no server for it. The page goes by the account's clock: while travelling, or without a time zone in the account, the
 * two can fall asleep at different times. Only pictures, so left like that (decided 2026-12-25).
 */
val PET_SLEEP: LocalTime = LocalTime.of(22, 0)
val PET_WAKE: LocalTime = LocalTime.of(6, 0)

/**
 * On a pause day it sleeps all day, a lonely one too, as on the page and in "Pet & boss" (stageMood). Else lonely and sad
 * win over everything (like in the game), and new XP late in the evening wakes the pet for a while: only here, the page
 * lets it sleep. An overjoyed one sleeps at night too.
 */
fun petMood(pet: HeroPet?, pleasedUntil: Long, paused: Boolean, now: Long, zone: ZoneId): PetMood = when {
    pet == null -> PetMood.HAPPY   // the egg has no moods
    paused -> PetMood.ASLEEP
    pet.mood == PET_LONELY -> PetMood.LONELY
    pet.sad -> PetMood.SAD
    // Not further ahead than it can be: the phone's clock was set back.
    now < pleasedUntil && pleasedUntil <= now + PET_PLEASED_MS ->
        if (pet.mood == PET_OVERJOYED) PetMood.OVERJOYED else PetMood.PLEASED
    petNight(now, zone) -> PetMood.ASLEEP
    pet.mood == PET_OVERJOYED -> PetMood.OVERJOYED
    else -> PetMood.HAPPY
}

/** Is it night? On the meadow with stars instead of clouds, whatever the mood. */
fun petNight(now: Long, zone: ZoneId): Boolean =
    Instant.ofEpochMilli(now).atZone(zone).toLocalTime().let { it >= PET_SLEEP || it < PET_WAKE }

/** When the picture changes by itself next: evening, morning, or the end of being pleased. */
fun petChangesAt(pleasedUntil: Long, now: Long, zone: ZoneId): Long =
    listOfNotNull(petSleepChangesAt(now, zone), pleasedUntil.takeIf { it > now && it <= now + PET_PLEASED_MS }).min()

/** When the pet falls asleep or wakes up next. */
fun petSleepChangesAt(now: Long, zone: ZoneId): Long = listOf(PET_SLEEP, PET_WAKE).minOf { time ->
    val at = Instant.ofEpochMilli(now).atZone(zone).with(time)
    (if (at.toInstant().toEpochMilli() > now) at else at.plusDays(1)).toInstant().toEpochMilli()
}

/**
 * Did the hero gain XP between two answers? Mostly a finished quest, wherever it was ticked (page, widget,
 * notification), but also a boss beaten by the auto battle or a late tick: the app can't tell them apart,
 * and the pet may be pleased about each. Taking a tick back lowers the XP: no reason to be pleased.
 */
fun xpRose(before: HeroCard?, after: HeroCard?): Boolean =
    before != null && after != null && (after.level > before.level || (after.level == before.level && after.xp > before.xp))

/** Does the thought bubble stand beside the pet? While its wish is open, but not asleep, lonely or on a pause day (draft W1). */
fun petThinks(pet: HeroPet?, mood: PetMood, paused: Boolean): Boolean =
    pet?.wish?.done == false && !paused && mood != PetMood.ASLEEP && mood != PetMood.LONELY

/** Did the pet's wish come true between two answers? Then it hops once to say thank you (draft M1). */
fun wishCameTrue(before: HeroCard?, after: HeroCard?): Boolean {
    val wish = before?.pet?.wish ?: return false
    return !wish.done && after?.pet?.wish?.let { it.id == wish.id && it.done } == true
}

/** One picture of a movement: [up] and [side] in steps, [hearts]: how high they are (null: none). */
data class PetFrame(val eyesClosed: Boolean = false, val up: Int = 0, val side: Int = 0, val hearts: Int? = null)

/** How the pet moves: the pictures one after the other, each for [every] milliseconds, then from the start. */
data class PetMotion(val frames: List<PetFrame>, val every: Int)

/** The pictures of [petMotion] go round by themselves; one hop is over when the widget takes it away again. */
const val PET_TAP_MS = 1_000L

/**
 * By itself (M1) the pet blinks twice every four seconds, in hard steps; asleep, sad or lonely it stays still,
 * so does the egg. [tapped] (T2): it hops with hearts, like in the game. A sad or lonely one only stirs, like
 * there; the egg wobbles. Hearts only come with a tap, a pleased pet has none standing above it. Only an
 * overjoyed one has, like on the page; its happy eyes are closed anyway, so it doesn't blink.
 * [calm]: Android's animations are off, so nothing moves; a tap only shows the hearts.
 */
fun petMotion(mood: PetMood, egg: Boolean, tapped: Boolean, calm: Boolean = false): PetMotion {
    val still = PetFrame(eyesClosed = mood == PetMood.ASLEEP && !egg)
    val down = mood == PetMood.SAD || mood == PetMood.LONELY
    val rest = PetFrame(hearts = if (mood == PetMood.OVERJOYED && !egg) 1 else null)
    if (calm) return PetMotion(listOf(if (tapped && !egg && !down) PetFrame(hearts = 1) else if (tapped) rest else still.copy(hearts = rest.hearts)), 0)
    if (tapped) {
        val steps = if (egg || down) {
            listOf(PetFrame(side = -1), PetFrame(), PetFrame(side = 1))
        } else {
            listOf(PetFrame(up = 1, hearts = 0), PetFrame(hearts = 1), PetFrame(up = 1, hearts = 1), PetFrame(hearts = 2), PetFrame(hearts = 2))
        }
        // Standing still for long enough that the hop doesn't begin again before the widget is redrawn.
        return PetMotion(steps + List(20) { rest }, 120)
    }
    if (egg || mood == PetMood.ASLEEP || down) return PetMotion(listOf(still), 0)
    if (mood == PetMood.OVERJOYED) return PetMotion(listOf(rest), 0)
    val shut = still.copy(eyesClosed = true)
    return PetMotion(List(13) { still } + listOf(shut, still, shut), 250)
}

/** The small bowl on the meadow (draft N1): its left edge and its pixels, both in screen pixels. */
data class PetBowl(val left: Int, val dot: Int)

/**
 * Where the bowl (14 pixels) stands on a meadow [width] screen pixels wide: left of the pet (about 22 pixels of [dot], in
 * the middle), half as big. On a narrow meadow smaller, and at most four of the pet's pixels in front of it.
 */
fun petBowl(width: Int, dot: Int): PetBowl {
    val pet = (width - 22 * dot) / 2
    val pixel = minOf((dot * 3 + 2) / 4, (pet + 4 * dot) / 15).coerceAtLeast(1)
    return PetBowl(maxOf(pixel, pet - 15 * pixel), pixel)
}

/** Where the thought bubble's picture stands: its left and lower edge, and the pixels of the paw in it, in screen pixels. */
data class PetThought(val left: Int, val bottom: Int, val dot: Int)

/** The thought bubble's picture in the paw's pixels (THOUGHT in ui/theme/PetScene.kt). */
const val THOUGHT_WIDE = 22
const val THOUGHT_HIGH = 21

/**
 * The bubble beside the pet's head, on a meadow [width] × [height] screen pixels. The pet is [columns] × [rows] pixels of
 * [dot], in the middle, [ground] above the lower edge. The smallest block is at its ear, or beside it where the meadow
 * is too low to have the bubble above. It never leaves the meadow.
 */
fun petThought(width: Int, height: Int, ground: Int, columns: Int, rows: Int, dot: Int): PetThought {
    val pixel = ((dot + 1) / 2).coerceAtLeast(1)
    val ear = (width + columns * dot) / 2
    val above = ground + (rows - 2) * dot
    val highest = height - THOUGHT_HIGH * pixel - pixel
    val left = if (above - highest > 2 * dot) ear else ear - dot * 9 / 2
    return PetThought(left.coerceIn(0, maxOf(0, width - THOUGHT_WIDE * pixel - pixel)), minOf(above, highest).coerceAtLeast(0), pixel)
}
