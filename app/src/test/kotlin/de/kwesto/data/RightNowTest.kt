package de.kwesto.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RightNowTest {
    private fun item(id: Long, group: String, reason: String? = null, time: Long? = null, days: Int? = null) =
        StickyItem(id, "Quest $id", group, reason, time, days, check = id)

    private fun view(mood: StickyMood, items: List<StickyItem> = emptyList()) =
        StickyView(mood, Sticky(count = items.size, until = null, items = items), null, null)

    @Test
    fun theWindowOpensOnlyWithAListOrTheCelebration() {
        assertTrue(windowOpens(view(StickyMood.OPEN, listOf(item(1, "time")))))
        assertFalse(windowOpens(view(StickyMood.OPEN)))   // an older server: only the count, the game opens
        assertTrue(windowOpens(view(StickyMood.CELEBRATE)))
        assertFalse(windowOpens(view(StickyMood.CLOSED)))
        assertFalse(windowOpens(view(StickyMood.EMPTY)))
        assertFalse(windowOpens(null))
    }

    @Test
    fun neighboursOfOneGroupShareASeparator() {
        val runs = groupRuns(listOf(item(1, "overdue"), item(2, "overdue"), item(3, "time"), item(4, "anytime")))
        assertEquals(listOf("overdue" to 2, "time" to 1, "anytime" to 1), runs.map { it.group to it.items.size })
        assertEquals(emptyList<ItemGroup>(), groupRuns(emptyList()))
    }

    @Test
    fun theTimeAtTheRightEdge() {
        val now = 10 * 3_600_000L
        assertEquals(RowTime.Since(now - 60_000), rowTime(item(1, "overdue", "time", now - 60_000), now))
        assertEquals(RowTime.InMinutes(20), rowTime(item(2, "time", "time", now + 20 * 60_000), now))
        assertEquals(RowTime.InMinutes(1), rowTime(item(3, "time", "time", now + 30_000), now))   // never "in 0 min"
        assertEquals(RowTime.At(now + 2 * 3_600_000), rowTime(item(4, "time", "time", now + 2 * 3_600_000), now))
        assertEquals(RowTime.DaysOver(2), rowTime(item(5, "overdue", "deadline", days = 2), now))
        assertEquals(RowTime.DaysOver(1), rowTime(item(8, "overdue", "catch_up", days = 1), now))   // a missed daily, back again
        assertNull(rowTime(item(9, "overdue", "something_new", days = 1), now))   // a newer server's reason: title only
        assertNull(rowTime(item(6, "due", "deadline", days = 0), now))   // due today: the gold stripe says it
        assertNull(rowTime(item(7, "anytime"), now))
        assertTrue(RowTime.Since(0).late && RowTime.DaysOver(1).late && !RowTime.At(0).late)
    }

    @Test
    fun stripesLikeTheGame() {
        assertEquals(RowStripe.OVERDUE, rowStripe(item(1, "overdue")))
        assertEquals(RowStripe.DUE, rowStripe(item(2, "due")))
        assertEquals(RowStripe.NONE, rowStripe(item(3, "time")))
    }

    @Test
    fun theBadgeAddsTheQuestAndItsStreakBonus() {
        val answer = JSONObject(
            """{"messages": [{"key": "msg.quest_done", "params": {"xp": 10, "gold": 4}},
                            {"key": "msg.streak_bonus", "params": {"xp": 2, "gold": 1, "days": 5}},
                            {"key": "msg.level_up", "params": {"level": 3, "xp": 99}}]}""",
        )
        assertEquals(12, earnedXp(answer))   // the level up's numbers are no XP earned
        assertEquals(0, earnedXp(JSONObject("{}")))
        assertEquals(0, earnedXp(null))
    }
}
