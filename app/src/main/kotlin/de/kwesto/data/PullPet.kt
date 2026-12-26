package de.kwesto.data

import kotlin.math.roundToInt

/*
 * Pull to refresh (draft P2, decided 2026-12-26): your pet hangs head down from the upper edge, as far as you pull.
 * A happy face says "let go now", while loading it swings and blinks, then it is up and away. Only its rules are here,
 * ui/web/PetRefresh.kt draws it.
 */

/** Each step of the swinging and of the leaving. */
const val PULL_STEP_MS = 90L

/** How many of its own pixels the lowest row hangs to the side, step by step: once to the right, once to the left. */
val PULL_SWING: List<Int> = listOf(0, 1, 2, 2, 1, 0, -1, -2, -2, -1)

/** Every so many steps it blinks for one. Not a multiple of the swing, so it isn't always at the same place. */
const val PULL_BLINK_STEPS = 14

/** How much of it still shows while it leaves; after the last one it is gone. */
val PULL_LEAVING: List<Float> = listOf(0.65f, 0.3f)

/** One picture: [seen] = how much of the pet shows (0..1), [lean] = see [PULL_SWING], [ready] = pulled far enough. */
data class PullFrame(val seen: Float, val lean: Int = 0, val ready: Boolean = true, val blinks: Boolean = false)

/** The finger pulls: [share] of the way until letting go loads again. More than all of it stays at 1. */
fun pullFrame(share: Float): PullFrame? = if (share <= 0f) null else PullFrame(share.coerceAtMost(1f), ready = share >= 1f)

/** Loading for [ms]. [calm] (Android's animations are off): it only hangs there. */
fun loadingFrame(ms: Long, calm: Boolean): PullFrame {
    if (calm) return PullFrame(1f)
    val step = (ms / PULL_STEP_MS).toInt()
    return PullFrame(1f, PULL_SWING[step % PULL_SWING.size], blinks = step % PULL_BLINK_STEPS == PULL_BLINK_STEPS - 1)
}

/** Loaded since [ms]: the pet pulls itself up. Null: gone. */
fun leavingFrame(ms: Long, calm: Boolean): PullFrame? =
    if (calm) null else PULL_LEAVING.getOrNull((ms / PULL_STEP_MS).toInt())?.let { PullFrame(it) }

/** What hangs there. [sprite]: its picture without a face; [low]: lonely, [grey]: sad; both have no happy face. */
data class PullLook(val sprite: String, val low: Boolean = false, val grey: Boolean = false, val joyful: Boolean = false) {
    /** An egg has no feet to hang from, so it comes down the right way up. */
    val upright: Boolean get() = sprite == EGG

    val animal: Boolean get() = sprite != EGG && sprite != PET_TO_COME
}

private const val EGG = "egg"

/** Without a pet it is the egg, before that (or while the app doesn't know, [hero] null) the paw, as on the widgets. */
fun pullLook(hero: HeroCard?, known: Set<String>): PullLook {
    val pet = hero?.pet
    return PullLook(
        petSprite(pet, known, if (hero == null) false else hero.egg),
        low = pet?.mood == PET_LONELY, grey = petGrey(pet), joyful = pet?.mood == PET_OVERJOYED,
    )
}

/** The ending of the picture's name for its face in [frame]: "_low", "_joy" or none. */
fun pullFace(look: PullLook, frame: PullFrame): String = when {
    !look.animal -> ""
    look.low -> PetMood.LONELY.look
    look.grey || frame.blinks -> ""
    look.joyful || frame.ready -> PetMood.OVERJOYED.look
    else -> ""
}

/**
 * The picture [rows] as it hangs from the edge: turned upside down (not [upright]), and row by row further to the
 * side, up to [lean] pixels at the bottom. Always as wide as the furthest swing needs, so its middle stays put.
 */
fun hanging(rows: List<String>, lean: Int, upright: Boolean = false): List<String> {
    val room = PULL_SWING.max()
    val width = rows.maxOf { it.length }
    val hung = if (upright) rows else rows.reversed()
    return hung.mapIndexed { y, row ->
        val side = if (hung.size < 2) 0 else (lean * y / (hung.size - 1f)).roundToInt()
        ".".repeat(room + side) + row.padEnd(width, '.') + ".".repeat(room - side)
    }
}
