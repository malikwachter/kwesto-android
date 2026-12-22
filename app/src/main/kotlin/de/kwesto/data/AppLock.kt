package de.kwesto.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * The app lock (optional): opening the game asks for the fingerprint, the face or the phone's PIN
 * (Android's own dialog, ui/lock/). Switched in the page's ⚙ → App (server 0.12+), kept on this phone
 * only: it protects this phone, not the account. Widgets and notifications stay as they are, the
 * phone's own lock screen guards them. Here only the rules; the dialog and the screen are in ui/lock/.
 */

/** "Lock again after" in seconds, as the page offers them: immediately, 1, 5 and 30 minutes. */
val LOCK_AFTER_CHOICES = listOf(0, 60, 300, 1800)

/** One minute: a quick look at another app doesn't ask again, a phone left lying does. */
const val LOCK_AFTER_DEFAULT = 60

/** A stored or sent value that is no choice (an older page, a broken value) becomes the default. */
fun lockAfterOf(seconds: Int?): Int = seconds?.takeIf { it in LOCK_AFTER_CHOICES } ?: LOCK_AFTER_DEFAULT

/**
 * The lock as the page's ⚙ → App shows it. [can]: the phone has a screen lock (PIN, pattern,
 * fingerprint); without one there is nothing to unlock with, so the page greys the switch.
 */
data class LockState(val can: Boolean, val on: Boolean, val after: Int = LOCK_AFTER_DEFAULT) {
    /** [LOCK_AFTER_CHOICES] go along as "choices", so the page draws the app's list instead of keeping its own. */
    fun json(): JSONObject = JSONObject().put("can", can).put("on", on && can).put("after", after)
        .put("choices", JSONArray(LOCK_AFTER_CHOICES))
}

/**
 * Back in front: locked again? Only if the lock is on and the game was in the background (left at
 * [stoppedAt], elapsedRealtime) for [after] seconds or more. Null: it never left, e.g. the phone
 * turned, or Android's unlock dialog itself. [ownScreen]: it left for a screen the app opened itself
 * (file picker, folder picker, share sheet); that counts as away only after [OWN_SCREEN_GRACE], so
 * "immediately" doesn't ask twice for one import, but a phone left lying in the picker still locks.
 */
fun lockedAgain(on: Boolean, after: Int, stoppedAt: Long?, now: Long, ownScreen: Boolean = false): Boolean =
    on && stoppedAt != null && now - stoppedAt >= (if (ownScreen) maxOf(after, OWN_SCREEN_GRACE) else after) * 1000L

/** Seconds a screen the app opened itself may take before coming back asks to unlock. */
const val OWN_SCREEN_GRACE = 120

/** A screen the app opens is in front within moments; a "leaving" later than this is the player's own. */
const val OWN_SCREEN_OPENS_MS = 5_000L

/**
 * Locked at the start of the app? With the lock on, yes: a new process knows of no unlock. A screen
 * lock removed from the phone since then opens it: nothing could unlock it any more.
 */
fun lockedAtStart(on: Boolean, can: Boolean): Boolean = on && can
