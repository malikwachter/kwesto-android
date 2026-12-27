package de.kwesto.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Locale

/** The lasting notification's list and the day bar (data/Sticky.kt). */
class StickyTest {
    private fun read(text: String, receivedAt: Long = 0L) = parseReminders(text, receivedAt)!!

    /** One daily reminder and the lasting list [sticky], like the server sends them. */
    private fun withInfo(kind: String, info: String, sticky: String = "null") = read(
        """{"reminders": [{"kind": "$kind", "day": "2026-12-07", "at": "a", "in": 60, "until": 86400,
            "count": 5, "titles": [], "check": null, "info": $info}], "last_auto_battle": null, "sticky": $sticky}""",
    )

    /** "right now" as the server 0.8 sends it: Mon 8:00, day change in 20 h. */
    private val rightNow = withInfo(
        "daily", "{}",
        sticky = """{"count": 4, "day": "2026-12-07", "until": 72000, "more": 1, "promote": true,
            "items": [{"id": 1, "title": "Pills", "kind": "daily", "weight": 2, "group": "overdue", "reason": "time",
                       "in": -3600, "days": null, "check": 1},
                      {"id": 2, "title": "Tax", "kind": "todo", "weight": 3, "group": "overdue", "reason": "deadline",
                       "in": null, "days": 2, "check": 2},
                      {"id": 3, "title": "Walk", "kind": "daily", "weight": 2, "group": "time", "reason": "time",
                       "in": 1800, "days": null, "check": 3}],
            "next": {"id": 4, "title": "Teeth", "kind": "daily", "weight": 1, "group": null, "reason": "time",
                     "in": 46800, "days": null, "check": 4},
            "battle": {"day": "2026-12-06", "until": 7200}, "done": null}""",
    )

    @Test
    fun readsAMissedDailyToCatchUpOn() {
        val s = withInfo("daily", "{}", sticky = """{"count": 1, "day": "2026-12-07", "until": 72000, "items": [
            {"id": 5, "title": "Laundry", "kind": "daily", "weight": 2, "group": "overdue", "reason": "catch_up",
             "in": null, "days": 3, "check": 5}]}""").sticky!!
        assertEquals(StickyItem(5, "Laundry", "overdue", "catch_up", days = 3, check = 5), s.items.single())
        assertEquals(3, s.items.single().daysOver)
    }

    @Test
    fun readsRightNowWithItsGroupsAndTimes() {
        val s = rightNow.sticky!!
        assertEquals(listOf("Pills", "Tax", "Walk"), s.items.map { it.title })
        assertEquals(StickyItem(2, "Tax", "overdue", "deadline", days = 2, check = 2), s.items[1])
        assertEquals(listOf(-3_600_000L, null, 1_800_000L), s.items.map { it.time })
        assertEquals(Triple(1, 46_800_000L, 7_200_000L), Triple(s.more, s.next!!.time, s.battleUntil))
        assertTrue(s.promote)
        assertEquals("2026-12-07", s.day)   // the window checks off on this day only
        assertNull(withInfo("daily", "{}", sticky = """{"count": 3, "until": 600}""").sticky!!.day)   // older server
    }

    /** The pet's wish: a paw on its row (servers from 0.14 on). */
    @Test
    fun readsWhatThePetWishesFor() {
        val s = withInfo("daily", "{}", sticky = """{"count": 2, "until": 600, "items": [
            {"id": 5, "title": "Laundry", "group": "due", "reason": null, "in": null, "days": null, "check": 5, "wish": true},
            {"id": 6, "title": "Walk", "group": "anytime", "reason": null, "in": null, "days": null, "check": 6}]}""").sticky!!
        assertEquals(listOf(true, false), s.items.map { it.wish })
        assertTrue(rightNow.sticky!!.items.none { it.wish })
    }

    @Test
    fun countsDownWithinTheHourAndTheBattleGoesAtItsDeadline() {
        val view = stickyView(rightNow, now = 0)!!
        assertEquals(Pair(StickyMood.OPEN, 1_800_000L), Pair(view.mood, view.countdown))   // Walk in 30 min
        assertEquals(7_200_000L, view.battleUntil)
        assertNull(stickyView(rightNow, now = 1_900_000)!!.countdown)   // Walk is due now, the battle is 1.5 h away
        assertNull(stickyView(rightNow, now = 7_200_000)!!.battleUntil)   // fought or over: no row, no "Fight"
    }

    @Test
    fun wakesAtTheShownTimesAnHourBeforeAndWhenTheNextComesNear() {
        val at = generateSequence(0L) { nextAlarm(rightNow, it) }.drop(1).toList()
        // The daily reminder (1 min), Walk (30 min), the battle's countdown (1 h) and deadline (2 h),
        // Teeth enters the window (13 h - 3 h), the day change.
        assertEquals(listOf(60_000L, 1_800_000L, 3_600_000L, 7_200_000L, 36_000_000L, 72_000_000L), at)
    }

    @Test
    fun theDayBarRunsFromDayChangeToDayChange() {
        val bar = dayBar(stickyView(rightNow, now = 0)!!, now = 0)!!
        assertEquals(Pair(24 * 60, 4 * 60), Pair(bar.length, bar.now))   // the day began at 4:00, now is 8:00
        assertEquals(listOf(BarPoint(3 * 60, true), BarPoint(4 * 60 + 30, false), BarPoint(17 * 60, false)), bar.points)
    }

    /** The day without open quests: [done] as the server sends it. */
    private fun doneDay(done: String, battle: String = "null") = stickyView(
        withInfo("daily", "{}", sticky = """{"count": 0, "until": 72000, "items": [], "more": 0, "next": null,
            "battle": $battle, "done": $done}"""),
        now = 0,
    )

    /** After an outage of the server the last battle waits longer than until tomorrow. */
    @Test
    fun aBattleMoreThanADayAwayNamesItsDay() {
        val zone = ZoneId.of("Europe/Berlin")
        fun at(day: Int, hour: Int) = ZonedDateTime.of(2026, 12, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli()
        val until = at(27, 12)   // a Sunday
        assertEquals("12:00", battleEnd(until, at(26, 21), "12:00", zone, Locale.GERMANY))   // the usual evening
        assertEquals("12:00", battleEnd(until, at(26, 13), "12:00", zone, Locale.GERMANY))
        assertEquals("So 12:00", battleEnd(until, at(26, 8), "12:00", zone, Locale.GERMANY))
        assertEquals("Sun 12:00", battleEnd(until, at(25, 21), "12:00", zone, Locale.US))
    }

    @Test
    fun celebratesOnlyAllDoneElsePlain() {
        val all = doneDay("""{"quests": 6, "of": 6, "xp": 120, "gold": 30, "taps": 2, "streak": 12, "perfect": true,
            "boss": {"hp": 80, "hp_max": 300}, "closed": false}""")!!
        assertEquals(StickyMood.CELEBRATE, all.mood)
        assertEquals(DayDone(6, 6, 120, 30, 2, 12, true, 80, 300, false), all.sticky.done)
        assertEquals(DayBar(24 * 60, 24 * 60, emptyList()), dayBar(all, now = 0))   // the whole bar green
        val closed = """{"quests": 4, "of": 6, "xp": 0, "gold": 0, "taps": 0, "streak": 0, "perfect": false, "boss": null, "closed": true}"""
        assertEquals(StickyMood.CLOSED, doneDay(closed)!!.mood)
        val nothing = """{"quests": 0, "of": 0, "xp": 0, "gold": 0, "taps": 0, "streak": 3, "perfect": true, "boss": null, "closed": false}"""
        assertEquals(StickyMood.EMPTY, doneDay(nothing)!!.mood)   // 0 of 0 is nothing to celebrate
        assertNull(doneDay("null"))   // a pause day
        assertEquals(StickyMood.EMPTY, doneDay("null", battle = """{"day": "x", "until": 600}""")!!.mood)   // … but the battle waits
    }
}
