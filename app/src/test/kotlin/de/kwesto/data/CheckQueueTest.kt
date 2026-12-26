package de.kwesto.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckQueueTest {
    private val hour = 60 * 60_000L
    // The answer came at 0; the game day 2026-12-20 ends 2 hours later.
    private val clock = DayClock("2026-12-20", 2 * hour)

    @Test
    fun theDayComesFromTodayFirst() {
        val text = """{"today":{"day":"2026-12-20","until":7200},"sticky":{"day":"2026-12-19","until":5}}"""
        assertEquals(DayClock("2026-12-20", 1_000 + 7_200_000), dayClock(text, 1_000))
    }

    @Test
    fun anOlderServerGivesItInTheLists() {
        assertEquals(DayClock("2026-12-20", 60_000), dayClock("""{"sticky":null,"home":{"day":"2026-12-20","until":60}}""", 0))
        assertNull(dayClock("""{"reminders":[]}""", 0))
        assertNull(dayClock("""{"sticky":{"count":2,"until":null}}""", 0))
        assertNull(dayClock(null, 0))
        assertNull(dayClock("not json", 0))
    }

    @Test
    fun theAppEndsTheDayOffline() {
        assertEquals("2026-12-20", gameDayAt(clock, hour))
        assertEquals("2026-12-21", gameDayAt(clock, 2 * hour))        // the day change
        assertEquals("2026-12-21", gameDayAt(clock, 25 * hour))
        assertEquals("2026-12-22", gameDayAt(clock, 26 * hour))
    }

    @Test
    fun aClockBeforeTheKnownDayKnowsNothing() {
        assertEquals("2026-12-20", gameDayAt(clock, -21 * hour))     // still that day's start
        assertNull(gameDayAt(clock, -23 * hour))
        assertNull(gameDayAt(null, 0))
    }

    @Test
    fun aTickWaitsOnlyForTheDayItIsNow() {
        assertNull(queueRefusal("2026-12-20", clock, hour, newest = "2026-12-20"))
        // The page still shows yesterday after the day change: that tick would land on the wrong day.
        assertEquals(QUEUE_DAY_OVER, queueRefusal("2026-12-20", clock, 3 * hour, newest = "2026-12-20"))
        assertNull(queueRefusal("2026-12-21", clock, 3 * hour, newest = "2026-12-20"))
    }

    @Test
    fun noDayKnownNoQueue() {
        assertEquals(QUEUE_DAY_OVER, queueRefusal("2026-12-20", null, 0, null))
    }

    @Test
    fun aClockSetBackIsNoWayIntoAnEarlierDay() {
        // The app already saw the 21st (a tick then); the phone's clock now says the 20th again.
        assertEquals(QUEUE_DAY_OVER, queueRefusal("2026-12-20", clock, hour, newest = "2026-12-21"))
        assertEquals("2026-12-21", newestDay("2026-12-20", "2026-12-21"))
        assertEquals("2026-12-20", newestDay(null, "2026-12-20"))
        assertNull(newestDay(null, null))
    }

    @Test
    fun aDayCountedOnOfflineIsSeenToo() {
        // Offline over the day change: the app counts on to the 21st (Settings.countDayNow keeps it as
        // the newest), then the clock is set back to the evening of the 20th.
        val counted = gameDayAt(clock, 3 * hour)!!
        assertEquals("2026-12-21", counted)
        val newest = newestDay("2026-12-20", counted)
        assertEquals(QUEUE_DAY_OVER, queueRefusal("2026-12-20", clock, hour, newest))
        assertNull(queueRefusal("2026-12-21", clock, 3 * hour, newest))   // the day it is now still waits
    }

    @Test
    fun aSecondTapDoesNotQueueTwice() {
        val one = queueWith(emptyList(), QueuedCheck(7, "2026-12-20"))
        assertEquals(one, queueWith(one, QueuedCheck(7, "2026-12-20")))
        assertEquals(2, queueWith(one, QueuedCheck(8, "2026-12-20")).size)
    }

    @Test
    fun theQueueSurvivesAsText() {
        val queue = listOf(QueuedCheck(7, "2026-12-20"), QueuedCheck(9, "2026-12-21"))
        assertEquals(queue, queueFromJson(queueToJson(queue)))
        assertEquals(emptyList<QueuedCheck>(), queueFromJson(null))
        assertEquals(emptyList<QueuedCheck>(), queueFromJson("broken"))
    }

    @Test
    fun thePageHearsWhatCameOfIt() {
        val check = QueuedCheck(7, "2026-12-20")
        val ok = queueDoneScript(check, QueueSend.Counted)
        assertTrue(ok.startsWith("globalThis.kwestoQueueDone?.("))
        val okJson = JSONObject(ok.substringAfter("(").substringBeforeLast(")"))
        assertEquals(true, okJson.getBoolean("ok"))
        assertEquals(7L, okJson.getLong("id"))
        val no = JSONObject(queueDoneScript(check, QueueSend.Refused("error.late_too_old", """{"days":3}""")).substringAfter("(").substringBeforeLast(")"))
        assertEquals(false, no.getBoolean("ok"))
        assertEquals("error.late_too_old", no.getString("error"))
        assertEquals(3, no.getJSONObject("params").getInt("days"))
        val plain = JSONObject(queueDoneScript(check, QueueSend.Refused("error.day_over")).substringAfter("(").substringBeforeLast(")"))
        assertTrue(!plain.has("params"))
    }

    /** One answer holds for a day's ticks and taps, for an hour, and only for that account. */
    @Test
    fun aDayTheServerDoesNotTakeYetIsLeftAloneForAnHour() {
        val days = NotYetDays()
        assertTrue(!days.has(1, "2026-12-20", 0))
        days.add(1, "2026-12-20", 5_000)
        assertTrue(days.has(1, "2026-12-20", 5_000 + NOT_YET_MS - 1))
        assertTrue(!days.has(1, "2026-12-20", 5_000 + NOT_YET_MS))
        assertTrue(!days.has(1, "2026-12-21", 5_000))
        assertTrue(!days.has(2, "2026-12-20", 5_000))
    }

    @Test
    fun theWaitingTicksGoBackIntoThePage() {
        val queue = listOf(QueuedCheck(7, "2027-01-30"), QueuedCheck(8, "2027-01-29"), QueuedCheck(9, "2027-01-30"))
        assertEquals(
            """globalThis.kwestoQueueWaiting?.([{"id":7,"day":"2027-01-30"},{"id":9,"day":"2027-01-30"}]);""",
            queueWaitingScript(queue, "2027-01-30"),   // yesterday's tick still waits, but isn't marked today
        )
        assertNull(queueWaitingScript(queue, "2027-01-31"))
        assertNull(queueWaitingScript(queue, null))   // the game day isn't known
    }
}
