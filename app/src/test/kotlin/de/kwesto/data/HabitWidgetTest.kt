package de.kwesto.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitWidgetTest {
    private fun answer(habits: String?) =
        parseReminders("""{"reminders": []${habits?.let { ", \"habits\": $it" }.orEmpty()}}""", receivedAt = 0)!!

    private fun item(id: Long, bad: Boolean = false, taps: Int = 0, week: Int = 0, goal: Int? = null) =
        HabitItem(id, "h$id", bad, taps, week, goal)

    @Test
    fun readsTheServersHabits() {
        val habits = answer(
            """{"closed": true, "items": [
                {"id": 3, "title": "Water", "bad": false, "taps": 2, "week": 4, "goal": 5},
                {"id": 7, "title": "Snacks", "bad": true, "taps": 1, "week": 2, "goal": null},
                {"title": "broken"}]}""",
        ).habits!!
        assertTrue(habits.closed)
        assertEquals(listOf(HabitItem(3, "Water", false, 2, 4, 5), HabitItem(7, "Snacks", true, 1, 2, null)), habits.items)
    }

    @Test
    fun anOlderServerSendsNoHabits() {
        assertNull(answer(null).habits)
        assertEquals(Habits(false, emptyList()), answer("{}").habits)
    }

    @Test
    fun theWeek() {
        assertEquals(HabitWeek.None, habitWeek(item(1)))
        assertEquals(HabitWeek.Days(2, 3), habitWeek(item(1, week = 2, goal = 3)))
        assertEquals(HabitWeek.Free(1, 3), habitWeek(item(1, bad = true, week = 2, goal = 3)))
        assertEquals(HabitWeek.Free(0, 3), habitWeek(item(1, bad = true, week = 5, goal = 3)))
    }

    @Test
    fun waitingTapsCountAlready() {
        // A good habit's day counts once: a waiting tap adds it only if today had none yet.
        assertEquals(HabitWeek.Days(3, 3), habitWeek(item(1, week = 2, goal = 3), waiting = 1))
        assertEquals(HabitWeek.Days(2, 3), habitWeek(item(1, taps = 1, week = 2, goal = 3), waiting = 2))
        // A bad one uses up the limit with every tap.
        assertEquals(HabitWeek.Free(0, 3), habitWeek(item(1, bad = true, week = 1, goal = 3), waiting = 2))
    }

    @Test
    fun showsTheChosenInTheGamesOrder() {
        val habits = Habits(false, listOf(item(5), item(2), item(9)))
        assertEquals(listOf(5L, 9L), shownHabits(habits, listOf(9, 5)).map { it.id })
        assertEquals(emptyList<HabitItem>(), shownHabits(habits, listOf(4)))   // deleted in the game
        assertEquals(emptyList<HabitItem>(), shownHabits(null, listOf(5)))
    }

    @Test
    fun theChoiceAsText() {
        assertEquals(listOf(12L, 7L), chosenOf("12,7,12"))
        assertEquals(listOf(3L), chosenOf("x, 3,"))
        assertEquals(emptyList<Long>(), chosenOf(null))
        assertEquals("12,7", chosenText(listOf(12, 7, 12)))
    }

    @Test
    fun theBadges() {
        fun badge(messages: String) = tapBadge(JSONObject("""{"messages": $messages}"""))
        assertEquals(TapBadge.Xp(12), badge("""[{"key": "msg.quest_done", "params": {"xp": 12, "gold": 3}}]"""))
        assertEquals(TapBadge.Free(0, 3), badge("""[{"key": "msg.habit_free", "params": {"left": 0, "limit": 3}}]"""))
        assertEquals(TapBadge.Attack, badge("""[{"key": "msg.habit_bad", "params": {"attacks": 1, "max": 3}}]"""))
        assertEquals(TapBadge.Counted, badge("""[{"key": "msg.habit_no_reward", "params": {"max": 3}}]"""))
        assertEquals(TapBadge.Counted, tapBadge(null))
    }

    @Test
    fun theTapQueue() {
        val queue = listOf(QueuedTap(1, "2026-12-20", "a"), QueuedTap(1, "2026-12-20", "b"), QueuedTap(2, "2026-12-20", "c"))
        assertEquals(queue, tapsFromJson(tapsToJson(queue)))
        assertEquals(emptyList<QueuedTap>(), tapsFromJson("broken"))
        assertEquals(emptyList<QueuedTap>(), tapsFromJson(null))
        assertEquals(2, waitingTaps(queue, 1, "2026-12-20"))
        assertEquals(0, waitingTaps(queue, 1, "2026-12-19"))
        assertEquals(listOf("a", "c"), withoutLastTap(queue, 1, "2026-12-20").map { it.id })
        assertEquals(queue, withoutLastTap(queue, 3, "2026-12-20"))
    }

    @Test
    fun aNewDayWakesTheHabitWidgets() {
        val text = """{"reminders": [], "day": "2026-12-20", "day_ends_in": 600, "habits": {"items": []}}"""
        assertFalse(answer(null).let { it.habits != null })
        assertTrue(parseReminders(text, receivedAt = 0)!!.habits != null)
    }

    @Test
    fun aRefusedTapIsKeptForItsDay() {
        val refused = RefusedTap(7, "2026-12-20", "error.day_paused")
        assertEquals(refused, refusedFromJson(refusedToJson(refused)))
        assertEquals(RefusedTap(7, null, "error.x"), refusedFromJson(refusedToJson(RefusedTap(7, null, "error.x"))))
        assertNull(refusedFromJson("broken"))
        assertNull(refusedFromJson(null))
        assertEquals(refused, refusedNow(refused, "2026-12-20"))
        assertNull(refusedNow(refused, "2026-12-21"))   // the next day: old news
        assertEquals(refused, refusedNow(refused, null))
        assertNull(refusedNow(null, "2026-12-20"))
    }

    @Test
    fun anotherGameIsSeenByItsId() {
        fun game(text: String) = parseReminders(text, receivedAt = 0)!!.game
        assertEquals("0123456789abcdef", game("""{"reminders": [], "game": "0123456789abcdef"}"""))
        assertNull(game("""{"reminders": []}"""))   // an older server
        assertNull(game("""{"reminders": [], "game": null}"""))
        assertTrue(gameReplaced("a", "b"))
        assertFalse(gameReplaced("a", "a"))
        assertFalse(gameReplaced(null, "b"))   // the first answer with an id
        assertFalse(gameReplaced("a", null))   // an older server in between
    }
}
