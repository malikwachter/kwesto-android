package de.kwesto.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockTest {
    @Test
    fun onlyTheOfferedTimes() {
        assertEquals(300, lockAfterOf(300))
        assertEquals(0, lockAfterOf(0))
        assertEquals(LOCK_AFTER_DEFAULT, lockAfterOf(42))
        assertEquals(LOCK_AFTER_DEFAULT, lockAfterOf(null))
    }

    @Test
    fun locksAgainAfterTheChosenTime() {
        assertFalse(lockedAgain(on = true, after = 60, stoppedAt = 1_000, now = 60_999))
        assertTrue(lockedAgain(on = true, after = 60, stoppedAt = 1_000, now = 61_000))
        assertTrue(lockedAgain(on = true, after = 0, stoppedAt = 1_000, now = 1_000))   // immediately
        assertFalse(lockedAgain(on = false, after = 0, stoppedAt = 1_000, now = 99_000))
        assertFalse(lockedAgain(on = true, after = 0, stoppedAt = null, now = 99_000))   // never left
    }

    @Test
    fun aNewStartIsLocked() {
        assertTrue(lockedAtStart(on = true, can = true))
        assertFalse(lockedAtStart(on = false, can = true))
        assertFalse(lockedAtStart(on = true, can = false))   // the phone's screen lock is gone: nothing could unlock
    }

    @Test
    fun thePageSeesItOffWithoutAScreenLock() {
        fun fields(state: LockState) = state.json().let { Triple(it.getBoolean("can"), it.getBoolean("on"), it.getInt("after")) }
        assertEquals(Triple(false, false, 60), fields(LockState(can = false, on = true)))
        assertEquals(Triple(true, true, 300), fields(LockState(can = true, on = true, after = 300)))
    }

    @Test
    fun anOwnScreenGetsAGraceTime() {
        // "Immediately": back from the file picker within two minutes asks nothing, later it does.
        assertFalse(lockedAgain(on = true, after = 0, stoppedAt = 0, now = 119_999, ownScreen = true))
        assertTrue(lockedAgain(on = true, after = 0, stoppedAt = 0, now = 120_000, ownScreen = true))
        // A longer chosen time stays as it is.
        assertFalse(lockedAgain(on = true, after = 300, stoppedAt = 0, now = 299_999, ownScreen = true))
        assertTrue(lockedAgain(on = true, after = 300, stoppedAt = 0, now = 300_000, ownScreen = true))
    }

    @Test
    fun thePageGetsTheChoices() {
        val json = LockState(can = true, on = true, after = 60).json()
        assertEquals(LOCK_AFTER_CHOICES, List(json.getJSONArray("choices").length()) { json.getJSONArray("choices").getInt(it) })
    }
}
