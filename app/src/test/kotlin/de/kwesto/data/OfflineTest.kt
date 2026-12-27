package de.kwesto.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

class OfflineTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private fun at(day: Int, hour: Int, minute: Int) =
        ZonedDateTime.of(2026, 12, day, hour, minute, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun aFailedCallShowsTheBarWithTheLastAnswer() {
        val r = reach(JSONObject("""{"type":"reach","ok":false,"since":1766000000000}"""))
        assertFalse(r.ok)
        assertEquals(1766000000000L, r.since)
    }

    @Test
    fun anAnswerHidesTheBar() {
        val r = reach(JSONObject("""{"type":"reach","ok":true,"since":1766000000000}"""))
        assertTrue(r.ok)
        assertEquals(null, r.since)   // nothing to show while reachable
    }

    @Test
    fun noAnswerYetMeansNoTime() {
        assertEquals(null, reach(JSONObject("""{"type":"reach","ok":false}""")).since)
        assertEquals(null, reach(JSONObject("""{"type":"reach","ok":false,"since":0}""")).since)
    }

    @Test
    fun aProxyInKwestosPlaceIsNoServer() {
        for (status in listOf(502, 503, 504, 500, 530, 404)) {
            assertTrue("$status", noServer(status, null))   // an error page
            assertTrue("$status", noServer(status, JSONObject("""{"message": "no route"}""")))   // JSON, but not Kwesto's
        }
        assertTrue(noServer(200, null))   // a hotel's login page
    }

    @Test
    fun kwestosOwnAnswersAreTheServer() {
        assertFalse(noServer(200, JSONObject("""{"ok": true}""")))
        assertFalse(noServer(404, JSONObject("""{"error": "error.not_found", "params": {}}""")))
        assertFalse(noServer(500, JSONObject("""{"error": "error.internal", "params": {}}""")))
        // A refusal by something in front (its own login, too big) doesn't mean Kwesto is gone.
        for (status in listOf(401, 403, 413, 429)) assertFalse("$status", noServer(status, null))
    }

    @Test
    fun aBrokenMessageShowsNoBar() {
        assertTrue(reach(JSONObject("""{"type":"reach"}""")).ok)
    }

    @Test
    fun askingAgainSlowsDownToAMinute() {
        assertEquals(OFFLINE_RETRY_FIRST_MS, offlineRetryDelay(0))
        assertEquals(2 * OFFLINE_RETRY_FIRST_MS, offlineRetryDelay(1))
        assertEquals(OFFLINE_RETRY_MAX_MS, offlineRetryDelay(5))
        assertEquals(OFFLINE_RETRY_MAX_MS, offlineRetryDelay(1000))   // no overflow
        assertEquals(OFFLINE_RETRY_FIRST_MS, offlineRetryDelay(-1))
    }

    /** A slow server: "back" and offline again right after each new load must not reload the page every few seconds. */
    @Test
    fun aServerBackForAMomentDoesNotStartTheCountAnew() {
        val retries = OfflineRetries()
        retries.back(0)
        retries.lost(1_000)
        assertEquals(OFFLINE_RETRY_FIRST_MS, retries.nextDelay())
        retries.back(4_000)
        retries.lost(9_000)
        assertEquals(2 * OFFLINE_RETRY_FIRST_MS, retries.nextDelay())
        retries.lost(15_000)   // still gone (the page itself failed to load, too): goes on as well
        assertEquals(4 * OFFLINE_RETRY_FIRST_MS, retries.nextDelay())
        retries.back(30_000)
        retries.lost(30_000 + OFFLINE_RETRY_MAX_MS)   // it was really back: soon again
        assertEquals(OFFLINE_RETRY_FIRST_MS, retries.nextDelay())
    }

    @Test
    fun todayOnlyTheTime() {
        assertEquals("09:12", offlineSince(at(20, 9, 12), at(20, 10, 0), zone, Locale.GERMAN))
    }

    @Test
    fun anOlderAnswerWithItsDate() {
        val text = offlineSince(at(19, 23, 50), at(20, 0, 10), zone, Locale.GERMAN)
        assertTrue(text, text.startsWith("19.12.") && text.endsWith("23:50"))
    }

    @Test
    fun theEdgeTurnsGreenInTheFirstHalf() {
        assertEquals(0f, onlineShare(0))
        assertEquals(0.5f, onlineShare(ONLINE_STEPS / 4))
        assertEquals(1f, onlineShare(ONLINE_STEPS / 2))
        assertEquals(1f, onlineShare(ONLINE_STEPS))
        assertEquals(1200L, ONLINE_STEPS * ONLINE_STEP_MS)
    }
}
