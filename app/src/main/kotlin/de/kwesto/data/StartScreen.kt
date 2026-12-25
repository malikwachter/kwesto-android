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
