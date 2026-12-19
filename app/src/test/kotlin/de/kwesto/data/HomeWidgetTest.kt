package de.kwesto.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HomeWidgetTest {
    private val now = 10 * 3_600_000L

    private fun item(id: Long, group: String) = StickyItem(id, "Quest $id", group, null, check = id)

    private fun answer(home: Sticky?) = ReminderAnswer(emptyList(), null, home = home)

    private fun home(count: Int, items: List<StickyItem> = emptyList(), done: DayDone? = null, until: Long? = now + 3_600_000) =
        Sticky(count = count, until = until, day = "2026-12-19", items = items, done = done)

    private fun day(quests: Int, of: Int, closed: Boolean = false) = DayDone(quests, of, 0, 0, 0, 0, false, 0, 0, closed)

    @Test
    fun whatTheWidgetShows() {
        assertEquals(WidgetMood.LIST, homeState(answer(home(1, listOf(item(1, "due")))), now).mood)
        assertEquals(WidgetMood.CELEBRATE, homeState(answer(home(0, done = day(5, 5))), now).mood)
        assertEquals(WidgetMood.NOTHING, homeState(answer(home(0, done = day(3, 5, closed = true))), now).mood)
        assertEquals(WidgetMood.NOTHING, homeState(answer(home(0)), now).mood)   // nothing planned, or an older server's pause day
        val paused = home(0).copy(pause = true)   // server 0.9+: a pause day, planned or paused in the game today
        assertEquals(WidgetMood.PAUSED, homeState(answer(paused), now).mood)
        assertEquals(WidgetMood.PAUSED, homeState(answer(paused.copy(battleUntil = now + 3_600_000)), now).mood)
        // No list known: logged out, an older server, or the app has not asked with ?home=1 yet
        assertEquals(WidgetMood.OPEN_GAME, homeState(null, now).mood)
        assertEquals(WidgetMood.OPEN_GAME, homeState(answer(null), now).mood)
    }

    @Test
    fun yesterdaysListIsNeverShown() {
        val state = homeState(answer(home(2, listOf(item(1, "due")), until = now)), now)
        assertEquals(WidgetMood.OPEN_GAME, state.mood)
        assertNull(state.view)
    }

    @Test
    fun separatorsBecomeLinesOfTheirOwn() {
        val lines = widgetLines(listOf(item(1, "overdue"), item(2, "overdue"), item(3, "anytime")))
        assertEquals(
            listOf(
                WidgetLine.Group("overdue", line = false), WidgetLine.Quest(item(1, "overdue")),
                WidgetLine.Quest(item(2, "overdue")), WidgetLine.Group("anytime", line = true),
                WidgetLine.Quest(item(3, "anytime")),
            ),
            lines,
        )
        // Checked off just now: gone, and a group left empty goes with it
        assertEquals(
            listOf(WidgetLine.Group("overdue", line = false), WidgetLine.Quest(item(1, "overdue"))),
            widgetLines(listOf(item(1, "overdue"), item(3, "anytime")), gone = setOf(3)),
        )
    }

    @Test
    fun theHeaderCountsWithoutWhatWasJustCheckedOff() {
        val sticky = home(12, listOf(item(1, "due"), item(2, "due")))
        assertEquals(12, openCount(sticky))
        assertEquals(11, openCount(sticky, setOf(1, 99)))   // 99 is not in the list: not counted
        assertEquals(0, openCount(home(0, listOf(item(1, "due"))), setOf(1)))
    }

    @Test
    fun theWidgetShowsClockTimesNotACountdown() {
        val soon = StickyItem(1, "Teeth", "time", "time", time = now + 20 * 60_000)
        assertEquals(RowTime.InMinutes(20), rowTime(soon, now))
        assertEquals(RowTime.At(now + 20 * 60_000), rowTime(soon, now, countdown = false))
    }

    @Test
    fun theWidgetsListIsReadAndWakesTheAlarm() {
        val text = """{"reminders": [], "last_auto_battle": null, "sticky": null,
            "home": {"count": 1, "day": "2026-12-19", "until": 7200, "items": [{"id": 4, "title": "Read",
            "group": "time", "reason": "time", "in": 1800, "days": null, "check": 4}], "more": 0}}"""
        val parsed = parseReminders(text, now)!!
        assertEquals(listOf(4L), parsed.home!!.items.map { it.id })
        assertNull(parsed.sticky)
        assertEquals(now + 1_800_000, nextAlarm(parsed, now))   // "Read" turns overdue: the widget redraws
    }

    @Test
    fun aPauseDayIsReadAndOlderServersHaveNone() {
        val text = """{"reminders": [], "last_auto_battle": null, "sticky": {"count": 0, "until": 7200, "pause": true},
            "home": {"count": 0, "until": 7200}}"""
        val parsed = parseReminders(text, now)!!
        assertEquals(true, parsed.sticky!!.pause)
        assertEquals(false, parsed.home!!.pause)
        // The lasting notification: no battle waiting, nothing to say (as before); with one, "paused today".
        assertNull(stickyView(parsed, now))
        val battle = parsed.copy(sticky = parsed.sticky.copy(battleUntil = now + 3_600_000))
        assertEquals(StickyMood.PAUSED, stickyView(battle, now)!!.mood)
    }
}
