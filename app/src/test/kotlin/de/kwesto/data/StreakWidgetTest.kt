package de.kwesto.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreakWidgetTest {
    private val hour = 3_600_000L

    private fun kept(streak: String?, paused: Boolean = false) = KeptReminders(
        """{"reminders": [], "today": {"day": "2026-12-26", "until": 7200}, "paused": $paused${streak?.let { """, "streak": $it""" }.orEmpty()}}""",
        0, emptySet(), null,
    )

    private fun shown(days: Int, done: Int, needed: Int, met: Boolean = false, counted: Boolean = false, paused: Boolean = false, now: Long = 0) =
        streakNow(kept("""{"days": $days, "done": $done, "needed": $needed, "met": $met, "counted": $counted}""", paused), now)

    @Test
    fun todayJoinsTheStreakOnceItCounts() {
        assertEquals(StreakShown(22, StreakState.OPEN, 1, 3), shown(22, 1, 3))
        assertEquals(2, shown(22, 1, 3)!!.missing)
        assertEquals(StreakShown(23, StreakState.COUNTS, 3, 3), shown(22, 3, 3, met = true))
        // Fought early: the server has counted today already, the app must not do it again.
        assertEquals(23, shown(23, 3, 3, met = true, counted = true)!!.days)
    }

    @Test
    fun nothingToLoseOnAPauseDayOrWithoutQuests() {
        assertEquals(StreakShown(22, StreakState.PAUSED), shown(22, 0, 3, paused = true))
        assertEquals(StreakShown(22, StreakState.FREE), shown(22, 0, 0))
        assertEquals(StreakShown(22, StreakState.FREE), shown(22, 0, 0, counted = true))   // closed with nothing due
        assertEquals(StreakShown(0, StreakState.UNKNOWN), shown(0, 0, 0, counted = true))   // … or died that evening
        assertTrue(StreakState.PAUSED.burns && StreakState.FREE.burns)
        assertFalse(StreakState.OPEN.burns)
    }

    /** An outage day: the server asks for nothing (0 of 0), although quests may be due. Nothing is said, the flame burns. */
    @Test
    fun anOutageDayBreaksNothing() {
        fun outage(days: Int, now: Long = 0) = streakNow(KeptReminders(
            """{"reminders": [], "today": {"day": "2026-12-26", "until": 7200}, "paused": false, "outage": true,
                "streak": {"days": $days, "done": 0, "needed": 0, "met": false, "counted": true, "closed": false}}""", 0, emptySet(), null), now)
        assertEquals(StreakShown(22, StreakState.SAFE), outage(22))
        assertEquals(StreakShown(0, StreakState.UNKNOWN), outage(0))
        assertEquals(StreakShown(22, StreakState.UNKNOWN), outage(22, now = 3 * hour))
        assertTrue(StreakState.SAFE.burns)
    }

    /** The server says counted: true on these days too, although nothing was added. */
    @Test
    fun aDayThatAddsNothingPromisesNothing() {
        assertEquals(StreakShown(22, StreakState.PAUSED), shown(22, 3, 3, met = true, counted = true, paused = true))
        assertEquals(StreakShown(0, StreakState.UNKNOWN), shown(0, 3, 3, counted = true))               // died in an early battle
        assertEquals(StreakShown(0, StreakState.UNKNOWN), shown(0, 3, 3, met = true, counted = true))   // the trial day
    }

    /** Closed without enough quests, the battle still to come: no tick helps any more, so nothing is "missing". */
    @Test
    fun aClosedDayAsksForNothing() {
        fun closed(done: Int, met: Boolean, now: Long = 0) =
            streakNow(kept("""{"days": 22, "done": $done, "needed": 2, "met": $met, "counted": false, "closed": true}"""), now)
        assertEquals(StreakShown(22, StreakState.UNKNOWN), closed(1, met = false))
        assertEquals(StreakShown(23, StreakState.COUNTS, 2, 2), closed(2, met = true))
        assertEquals(StreakShown(22, StreakState.OPEN, 1, 2), shown(22, 1, 2))   // a server that doesn't say it
    }

    @Test
    fun offlineAfterTheDayChangeOnlyTheNumberIsLeft() {
        assertEquals(StreakShown(23, StreakState.UNKNOWN), shown(22, 3, 3, met = true, now = 3 * hour))
        assertEquals(StreakShown(22, StreakState.UNKNOWN), shown(22, 0, 3, paused = true, now = 3 * hour))
    }

    @Test
    fun olderServers() {
        assertNull(streakNow(kept(null), 0))
        assertNull(streakNow(kept("null"), 0))
        assertEquals("?hero=1&streak=1&projects=1", widgetQuery(hero = true, streak = true, projects = true))
    }

    @Test
    fun theDayChangeWakesTheTile() {
        assertEquals(2 * hour, kept("""{"days": 1}""").answer!!.dayChangeWake)
        assertNull(kept(null).answer!!.dayChangeWake)
    }

    @Test
    fun theFlameFlaresOnlyWhenTodayStartsToCount() {
        val open = shown(22, 2, 3)
        val counts = shown(22, 3, 3, met = true)
        assertTrue(streakLit(open, counts))
        assertFalse(streakLit(counts, counts))
        assertFalse(streakLit(counts, open))
        assertFalse(streakLit(null, counts))   // the tile was just placed
        assertFalse(streakLit(shown(22, 3, 3, met = true, now = 3 * hour), counts))
    }
}
