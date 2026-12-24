package de.kwesto.data

import org.json.JSONObject

/**
 * Today's calendar: `calendar` in `GET /api/widget`, servers from 0.10 on. [day] is the game day it
 * belongs to. [moon] ("full", "new") comes only on days it changes the game, the server decides that,
 * so the app shows whatever comes. [events]: a festival, "market", "resolution", "anniversary". The
 * [season] is only for the ground of the widget "Pet & boss"; the notification leaves it out on purpose: it
 * is there every day and changes nothing by itself (decided 2026-12-20).
 */
data class CalendarDay(val day: String, val moon: String?, val events: List<String>, val season: Season? = null)

/** Missing or odd: none, so the morning notification simply has no calendar line. */
internal fun parseCalendar(json: JSONObject?): CalendarDay? {
    if (json == null || !json.has("day")) return null
    val moon = if (json.isNull("moon")) null else json.optString("moon").ifEmpty { null }
    val events = json.optJSONArray("events")
    val season = Season.entries.firstOrNull { it.name.equals(json.optString("season"), ignoreCase = true) }
    return CalendarDay(json.getString("day"), moon, List(events?.length() ?: 0) { events!!.optString(it) }, season)
}

/** The words the app knows, in the order shown: the moon, then the events. */
val CALENDAR_KEYS = listOf(
    "moon_full", "moon_new", "spring_festival", "midsummer", "harvest_festival", "night_of_lights",
    "market", "resolution", "anniversary",
)

/**
 * What the morning notification of game day [day] names, e.g. ["moon_full", "market"]. Only when the
 * calendar is that day's (an older answer says nothing about it); keys the app doesn't know yet are left out.
 */
fun calendarLine(calendar: CalendarDay?, day: String): List<String> {
    if (calendar == null || calendar.day != day) return emptyList()
    val found = listOfNotNull(calendar.moon?.let { "moon_$it" }) + calendar.events
    return CALENDAR_KEYS.filter { it in found }
}
