package de.kwesto.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeepAwakeTest {
    @Test
    fun everyTurnStartsTheTimeAnew() {
        val opened = keepAwakeUntil(on = true, now = 1_000)
        assertEquals(KEEP_AWAKE_MILLIS, keepAwakeLeft(opened, now = 1_000))
        val turn = keepAwakeUntil(on = true, now = 61_000)   // a tap a minute later
        assertEquals(KEEP_AWAKE_MILLIS, keepAwakeLeft(turn, now = 61_000))
    }

    @Test
    fun aForgottenBattleLetsTheScreenGoDark() {
        val until = keepAwakeUntil(on = true, now = 0)
        assertEquals(0L, keepAwakeLeft(until, now = KEEP_AWAKE_MILLIS))
        assertEquals(0L, keepAwakeLeft(until, now = KEEP_AWAKE_MILLIS + 5_000))   // never negative
    }

    @Test
    fun closingTheBattleEndsItAtOnce() {
        assertEquals(0L, keepAwakeLeft(keepAwakeUntil(on = false, now = 5_000), now = 5_000))
    }

    @Test
    fun thePageHearsThatTheAppCanVibrate() {
        // The server's app.js only vibrates inside the app when it reads vibrate: true.
        assertTrue(JSONObject(pageInfo("0.2.0", emptyList(), emptyList())).getBoolean("vibrate"))
    }
}
