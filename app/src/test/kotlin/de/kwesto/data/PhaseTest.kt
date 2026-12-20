package de.kwesto.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhaseTest {
    private val hour = 3_600_000L

    /** An answer received at 0 about game day 2027-01-30, which ends in 5 hours. */
    private fun answer(extra: String) = parseReminders(
        """{"reminders": [], "today": {"day": "2027-01-30", "until": ${5 * 3600}}$extra}""", receivedAt = 0,
    )!!

    @Test
    fun theDaysLeftCountTodayIn() {
        val rest = answer(""", "phase": {"kind": "rest", "until": "2027-02-05"}""").phase!!
        assertEquals(PhaseShown(PhaseKind.REST, 7), rest.shownAt(hour))   // a fresh phase: 7
        assertEquals(PhaseShown(PhaseKind.REST, 6), rest.shownAt(6 * hour))   // after the day change, before a new answer
        val boost = answer(""", "phase": {"kind": "boost", "until": "2027-01-30"}""").phase!!
        assertEquals(PhaseShown(PhaseKind.BOOST, 1), boost.shownAt(hour))   // its last day says 1
        assertNull(boost.shownAt(6 * hour))   // over
    }

    @Test
    fun missingOrUnknownIsNone() {
        assertNull(answer("").phase)   // older server, or no phase running
        assertNull(answer(""", "phase": null""").phase)
        assertNull(answer(""", "phase": {"kind": "storm", "until": "2027-02-05"}""").phase)   // a kind this app doesn't know
        assertNull(answer(""", "phase": {"kind": "rest", "until": "soon"}""").phase)
        assertNull(answer(""", "phase": {"kind": "rest"}""").phase)
    }

    @Test
    fun theDayChangeWakesTheAppWhileOneRuns() {
        assertEquals(5 * hour, nextAlarm(answer(""", "phase": {"kind": "boost", "until": "2027-02-02"}"""), now = hour))
        assertNull(nextAlarm(answer(""), now = hour))
        // the hero widget is placed: a phase that starts tomorrow shows then, not only with the next answer
        assertEquals(5 * hour, nextAlarm(answer(""", "hero": {"level": 3}"""), now = hour))
    }

    @Test
    fun theLastingNotificationGetsIt() {
        val sticky = """, "sticky": {"count": 1, "items": [{"id": 1, "title": "Read", "reason": "open"}], "until": ${5 * 3600}}"""
        val view = stickyView(answer(sticky + """, "phase": {"kind": "rest", "until": "2027-02-01"}"""), hour)!!
        assertEquals(PhaseShown(PhaseKind.REST, 3), view.phase)
        assertNull(stickyView(answer(sticky), hour)!!.phase)
    }
}
