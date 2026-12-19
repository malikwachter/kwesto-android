package de.kwesto.data

/**
 * The home screen widget "right now" (widget/RightNowWidget.kt): the window "right now" on the home
 * screen, for everyone, also without the lasting notification. Its list is the server's `home` (asked
 * with ?home=1 only while a widget is placed): the same groups as the notification, just longer, so a
 * big widget shows more and a small one scrolls. Here only what decides what it draws.
 */

/** What the widget shows as a whole. */
enum class WidgetMood {
    LIST,        // quests open
    CELEBRATE,   // all done today
    NOTHING,     // nothing open: nothing planned, or the day closed with quests left
    PAUSED,      // today is a pause day
    OPEN_GAME,   // no list known: logged out, a server older than v0.9, or a new day not asked yet
}

data class HomeState(val mood: WidgetMood, val view: StickyView?)

fun homeState(answer: ReminderAnswer?, now: Long): HomeState {
    val home = answer?.home ?: return HomeState(WidgetMood.OPEN_GAME, null)
    // Yesterday's list would be wrong. The alarm at the day change asks again, until then: just the game.
    if (home.until != null && now >= home.until) return HomeState(WidgetMood.OPEN_GAME, null)
    val view = viewOf(home, now) ?: return HomeState(if (home.pause) WidgetMood.PAUSED else WidgetMood.NOTHING, null)
    val mood = when (view.mood) {
        StickyMood.OPEN -> WidgetMood.LIST
        StickyMood.CELEBRATE -> WidgetMood.CELEBRATE
        StickyMood.CLOSED, StickyMood.EMPTY -> WidgetMood.NOTHING
        StickyMood.PAUSED -> WidgetMood.PAUSED
    }
    return HomeState(mood, view)
}

/**
 * One line of the widget's list. Glance's list draws one flat row after the other, so the groups'
 * separators become lines of their own. [line]: the dotted line above it (not for the first group).
 */
sealed interface WidgetLine {
    data class Group(val group: String, val line: Boolean) : WidgetLine
    data class Quest(val item: StickyItem) : WidgetLine
}

/** [gone]: checked off from the widget just now, hidden until the server's next list leaves them out too. */
fun widgetLines(items: List<StickyItem>, gone: Set<Long> = emptySet()): List<WidgetLine> =
    groupRuns(items.filter { it.id !in gone }).flatMapIndexed { index, run ->
        listOf(WidgetLine.Group(run.group, line = index > 0)) + run.items.map { WidgetLine.Quest(it) }
    }

/** The number in the header ("RIGHT NOW · 9"): open today, without what was just checked off here. */
fun openCount(sticky: Sticky, gone: Set<Long> = emptySet()): Int =
    (sticky.count - sticky.items.count { it.id in gone }).coerceAtLeast(0)
