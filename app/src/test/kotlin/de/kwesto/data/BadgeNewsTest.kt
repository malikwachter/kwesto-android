package de.kwesto.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BadgeNewsTest {
    private fun answer(badges: String?) =
        parseReminders("""{"reminders": [], "badges": ${badges ?: "null"}}""", receivedAt = 0)!!

    @Test
    fun readsTheServersList() {
        val news = answer(
            """{"steps": 7, "count": 2, "new": [
                {"key": "boss", "step": 10, "day": "2026-12-18", "tier": 2},
                {"key": "level", "step": 5, "day": "2026-12-17", "tier": 1}]}""",
        ).badges!!
        assertEquals(7, news.steps)
        assertEquals(2, news.count)
        assertEquals(NewBadge("boss", 10, "2026-12-18", 2), news.new[0])
    }

    @Test
    fun nothingNewIsNoNews() {
        assertNull(answer(null).badges)   // switched off, or all seen
        assertNull(answer("""{"steps": 3, "count": 0, "new": []}""").badges)
        assertNull(parseReminders("""{"reminders": []}""", 0)!!.badges)   // a server before v0.9
    }

    @Test
    fun countIsNeverBelowTheList() {
        val news = answer("""{"steps": 1, "new": [{"key": "boss", "step": 1, "day": "", "tier": 0}]}""").badges!!
        assertEquals(1, news.count)
    }

    @Test
    fun theSummaryShowsTheHighestSealTheNewestOnATie() {
        val news = BadgeNews(
            9, 3,
            listOf(NewBadge("a", 1, "", 2), NewBadge("b", 1, "", 4), NewBadge("c", 1, "", 4)),
        )
        assertEquals("b", topBadge(news).key)
    }
}
