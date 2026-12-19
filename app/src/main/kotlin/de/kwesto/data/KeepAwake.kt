package de.kwesto.data

/**
 * The screen stays on during a battle, so it doesn't go dark between two taps. The page sends
 * "keep-awake" when a battle opens and at every turn; after the last one the screen stays on for
 * this long. A battle left lying around doesn't keep the screen on until the battery is empty.
 */
const val KEEP_AWAKE_MILLIS = 2 * 60 * 1000L

/**
 * Until when (in [now]'s clock, milliseconds) the screen stays on after a "keep-awake" message:
 * [on] true starts the time anew, false (the battle closed) ends it right away.
 */
fun keepAwakeUntil(on: Boolean, now: Long): Long = if (on) now + KEEP_AWAKE_MILLIS else now

/** How long the screen still stays on at [now]; 0 means: let it go dark as usual. */
fun keepAwakeLeft(until: Long, now: Long): Long = (until - now).coerceAtLeast(0)
