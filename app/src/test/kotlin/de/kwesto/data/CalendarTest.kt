package de.kwesto.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalendarTest {
    private fun answer(calendar: String?) =
        parseReminders("""{"reminders": [], ${if (calendar == null) "" else "\"calendar\": $calendar"}}""", receivedAt = 0)!!

    @Test
    fun readsTheServersCalendar() {
        val calendar = answer("""{"day": "2026-12-20", "moon": "full", "events": ["market"], "season": "winter"}""").calendar
        assertEquals(CalendarDay("2026-12-20", "full", listOf("market"), Season.WINTER), calendar)
        assertEquals(listOf("moon_full", "market"), calendarLine(calendar, "2026-12-20"))   // the season is not news
        assertEquals(CalendarDay("2026-12-21", null, emptyList()),
            answer("""{"day": "2026-12-21", "moon": null, "events": [], "season": "from_a_newer_server"}""").calendar)
    }

    @Test
    fun noneFromAnOlderServerOrAnOddOne() {
        assertNull(answer(null).calendar)   // before 0.10: no field at all
        assertNull(answer("""{"moon": "full"}""").calendar)   // no day
    }

    @Test
    fun theMorningNamesWhatTheDayHas() {
        val day = CalendarDay("2026-12-20", "full", listOf("anniversary", "market", "harvest_festival"))
        assertEquals(listOf("moon_full", "harvest_festival", "market", "anniversary"), calendarLine(day, "2026-12-20"))
        assertEquals(emptyList<String>(), calendarLine(day, "2026-12-21"))   // another day's calendar says nothing
        assertEquals(emptyList<String>(), calendarLine(null, "2026-12-20"))
        assertEquals(listOf("market"), calendarLine(CalendarDay("2026-12-20", "eclipse", listOf("market", "comet")), "2026-12-20"))   // unknown keys left out
    }
}
