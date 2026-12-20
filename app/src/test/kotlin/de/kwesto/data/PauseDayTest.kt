package de.kwesto.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PauseDayTest {
    private val hour = 3_600_000L

    /** An answer received at 0 about game day 2027-01-30, which ends in 5 hours. */
    private fun kept(extra: String) = KeptReminders(
        """{"reminders": [], "today": {"day": "2027-01-30", "until": ${5 * 3600}}$extra}""",
        receivedAt = 0, shown = emptySet(), seenBattle = null,
    )

    @Test
    fun aPauseDayUntilTheDayChange() {
        val paused = kept(""", "paused": true""")
        assertTrue(pausedNow(paused, 4 * hour))
        assertFalse(pausedNow(paused, 6 * hour))   // the next day: not known yet, no pause
        assertEquals(5 * hour, pauseEnds(paused))
        assertEquals(5 * hour, nextAlarm(paused.answer!!, now = hour))   // the tag goes at the day change
        assertEquals(null, nextAlarm(kept("").answer!!, now = hour))     // no pause: no alarm for it
    }

    @Test
    fun noPauseOrAnOlderServer() {
        assertFalse(pausedNow(kept(""), hour))   // older server without `paused`, nothing else asked
        assertFalse(pausedNow(kept(""", "paused": false"""), hour))
        assertTrue(pausedNow(kept(""", "boss": {"key": "slime", "paused": true}"""), hour))   // the boss widget's part says it
    }
}
