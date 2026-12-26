package de.kwesto.data

/**
 * How the hero hops on the start screen (ui/start/StartHero.kt), in hard steps: how many of its own
 * pixels it is in the air, each for [START_STEP_MS], then it rests on the ground for [START_REST_MS].
 */
val START_HOP: List<Int> = listOf(1, 2, 3, 3, 2, 1)
const val START_STEP_MS = 90L
const val START_REST_MS = 540L

/** So long it only stands there: with a page that is quick, nothing hops at all. */
const val START_STILL_MS = 400L

/** The shadow's width in the hero's pixels: the higher the hero, the smaller. */
fun startShadow(up: Int): Int = if (up > 1) 6 else if (up == 1) 8 else 10

/**
 * The page has loaded, but doesn't say that the game shows (a page the app doesn't understand, or
 * one that got stuck): after this the start screen goes anyway, so what the page says can be read.
 */
const val START_MAX_AFTER_LOAD_MS = 5_000L

/** Unlocked (ui/lock/LockScreen.kt): two quick hops, half a second in all, then the game is there. */
val UNLOCK_HOPS: List<Int> = listOf(2, 3, 2, 0, 2, 3, 2, 0)
const val UNLOCK_STEP_MS = 60L

/**
 * Waiting at the login (draft W2, decided 2026-12-26; ui/login/LoginHero.kt): the hero walks on the spot, one step of
 * [WALK] at a time, while the ground moves along below. Each for [WALK_STEP_MS].
 */
enum class Leg { NONE, LEFT, RIGHT }
val WALK: List<Leg> = listOf(Leg.LEFT, Leg.LEFT, Leg.NONE, Leg.RIGHT, Leg.RIGHT, Leg.NONE)
const val WALK_STEP_MS = 90L

/** It didn't work: the hero shakes from side to side, so many of its own pixels. */
val SHAKE: List<Int> = listOf(-2, 0, 2, 0, -2, 0, 2, 0)

/** The legs are the hero's lowest rows, a lifted one is so many pixels shorter. */
private const val LEG_ROWS = 4
private const val LIFT = 2

/** The hero's picture [rows] with one [leg] lifted (left and right as you see it). */
fun legUp(rows: List<String>, leg: Leg): List<String> {
    if (leg == Leg.NONE) return rows
    val half = rows[0].length / 2
    return rows.mapIndexed { y, row ->
        if (y < rows.size - LEG_ROWS) return@mapIndexed row
        val higher = rows.getOrElse(y + LIFT) { ".".repeat(row.length) }
        if (leg == Leg.LEFT) higher.take(half) + row.drop(half) else row.take(half) + higher.drop(half)
    }
}

/** The ground: [GROUND_DASHES] short lines, each two of the hero's pixels wide with as much room between them. */
const val GROUND_DASHES = 9
private const val GROUND_WIDE = GROUND_DASHES * 4

/** Where they start after [step] steps, in the hero's pixels: one further to the left each time, and round again. */
fun groundAt(step: Int): List<Int> = List(GROUND_DASHES) { (it * 4 - step).mod(GROUND_WIDE) }
