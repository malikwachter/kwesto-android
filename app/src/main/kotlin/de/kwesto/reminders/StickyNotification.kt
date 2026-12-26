package de.kwesto.reminders

import android.content.Context
import android.os.Build
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.graphics.drawable.IconCompat
import de.kwesto.R
import de.kwesto.data.PhaseKind
import de.kwesto.data.StickyItem
import de.kwesto.data.StickyMood
import de.kwesto.data.StickyView
import de.kwesto.data.battleEnd
import de.kwesto.data.dayBar
import java.util.Date

/**
 * The words and the look of the lasting notification "right now" (Notifications.sticky builds and
 * posts it). Which quests and in which order is the server's; here they only get their texts.
 * Android 16+: the day bar (ProgressStyle), older ones a list (InboxStyle).
 */
internal class StickyNotification(private val context: Context, private val view: StickyView, private val now: Long) {
    private val sticky = view.sticky
    private val res = context.resources

    private fun clock(time: Long): String = DateFormat.getTimeFormat(context).format(Date(time))

    /** One quest as a line: "Water · 14:00", "Water · since 14:00", "Tax · 2 days over", "Tax · due today". */
    fun line(item: StickyItem): String = when {
        item.reason == "time" && item.time != null && item.time <= now ->
            context.getString(R.string.remind_sticky_since, item.title, clock(item.time))
        item.reason == "time" && item.time != null -> context.getString(R.string.remind_sticky_at, item.title, clock(item.time))
        item.daysOver != null ->
            res.getQuantityString(R.plurals.remind_sticky_days_over, item.daysOver!!, item.title, item.daysOver)
        item.reason == "deadline" -> context.getString(R.string.remind_sticky_due, item.title)
        item.reason == "milestone" -> context.getString(R.string.remind_sticky_milestone, item.title)
        else -> item.title
    }

    private val battleLine = view.battleUntil?.let { context.getString(R.string.remind_sticky_battle, battleEnd(it, now, clock(it))) }
    private val nextLine = sticky.next?.time?.let { context.getString(R.string.remind_sticky_next, clock(it), sticky.next.title) }
    private val moreLine = sticky.more.takeIf { it > 0 }?.let { res.getQuantityString(R.plurals.remind_sticky_more, it, it) }

    /** All lines, the battle first; with nothing pressing, the next daily ("Next: 21:15 …"). */
    val lines: List<String> = when (view.mood) {
        StickyMood.OPEN -> listOfNotNull(battleLine) + sticky.items.map(::line).ifEmpty { listOfNotNull(nextLine) }
        StickyMood.CELEBRATE -> listOfNotNull(battleLine) + doneLines()
        StickyMood.CLOSED -> listOfNotNull(battleLine, doneQuests())
        StickyMood.EMPTY, StickyMood.PAUSED -> listOfNotNull(battleLine)
    }

    private fun doneQuests() = sticky.done?.let { context.getString(R.string.remind_sticky_quests, it.quests, it.of) }

    /** The celebration: quests, XP and gold, good deeds, streak, the boss tomorrow. No saying. */
    private fun doneLines(): List<String> {
        val d = sticky.done ?: return emptyList()
        return listOfNotNull(
            doneQuests(),
            context.getString(R.string.remind_sticky_earned, d.xp, d.gold),
            d.taps.takeIf { it > 0 }?.let { res.getQuantityString(R.plurals.remind_sticky_taps, it, it) },
            d.streak.takeIf { it > 0 }?.let { context.getString(R.string.remind_sticky_streak, it) },
            d.bossHpMax.takeIf { it > 0 }?.let {
                context.getString(
                    if (d.perfect) R.string.remind_sticky_boss_safe else R.string.remind_sticky_boss, d.bossHp, d.bossHpMax,
                )
            },
        )
    }

    /** Unlocked: the first line. Locked (public version): only numbers, no quest titles. */
    val title: String = when (view.mood) {
        StickyMood.OPEN -> lines.firstOrNull() ?: publicTitle()
        StickyMood.CELEBRATE -> context.getString(R.string.remind_sticky_all_done)
        StickyMood.CLOSED -> context.getString(R.string.remind_sticky_closed)
        StickyMood.EMPTY -> context.getString(R.string.remind_sticky_nothing)
        StickyMood.PAUSED -> context.getString(R.string.remind_sticky_paused)
    }

    /** The second line and "and 3 more" (open), or the rest of the lines. */
    val text: String? = when (view.mood) {
        StickyMood.OPEN -> (lines.drop(1).take(1) + listOfNotNull(moreLine)).joinToString(" · ").ifEmpty { null }
        else -> lines.joinToString(" · ").ifEmpty { null }
    }

    fun publicTitle(): String = when (view.mood) {
        StickyMood.OPEN -> res.getQuantityString(R.plurals.remind_sticky_text, sticky.count, sticky.count)
        else -> title
    }

    /** Rest or boost time with its days left, "Rest time 5 d" (draft N1): only words, a notification has no own pictures. */
    private val phaseText: String? = view.phase?.let {
        val name = context.getString(if (it.kind == PhaseKind.REST) R.string.phase_rest else R.string.phase_boost)
        context.getString(R.string.phase_header, name, context.getString(R.string.phase_days_short, it.days))
    }

    /** The header next to "Kwesto": how many are open, then the rest or boost time. */
    val subText: String? = listOfNotNull(
        sticky.count.takeIf { view.mood == StickyMood.OPEN && sticky.items.isNotEmpty() }
            ?.let { res.getQuantityString(R.plurals.remind_sticky_open, it, it) },
        phaseText,
    ).joinToString(" · ").ifEmpty { null }

    /** The status bar chip of a live update: short. Only while something is open or the battle waits. */
    val chip: String? = when {
        view.mood == StickyMood.OPEN -> res.getQuantityString(R.plurals.remind_sticky_open, sticky.count, sticky.count)
        view.battleUntil != null -> context.getString(R.string.remind_sticky_chip_battle)
        else -> null
    }

    /** Android 16+: the game day as a bar, filled up to now, points at the quests' times. */
    fun dayStyle(): NotificationCompat.Style? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return null
        val bar = dayBar(view, now) ?: return null
        val celebrate = view.mood == StickyMood.CELEBRATE
        return NotificationCompat.ProgressStyle()
            .setStyledByProgress(true)   // the part before "now" full color, the rest pale
            .setProgressSegments(listOf(NotificationCompat.ProgressStyle.Segment(bar.length).setColor(if (celebrate) GREEN else BLUE)))
            .setProgressPoints(bar.points.map { NotificationCompat.ProgressStyle.Point(it.at).setColor(if (it.missed) RED else GOLD) })
            .setProgress(bar.now)
            .setProgressTrackerIcon(IconCompat.createWithResource(context, if (celebrate) R.drawable.ic_day_star else R.drawable.ic_day_tracker))
    }

    /** Older Android: the list, up to 9 quests (Android shows what fits). */
    fun listStyle(): NotificationCompat.Style = NotificationCompat.InboxStyle().also { style ->
        style.setBigContentTitle(publicTitle())   // folded out the first line is in the list, the count goes on top
        lines.forEach { style.addLine(it) }
        if (view.mood == StickyMood.OPEN) moreLine?.let { style.setSummaryText(it) }
    }

    private companion object {
        // The game's colors (ui/theme): emerald, gold, red, and blue for the part of the day gone by.
        const val GREEN = 0xFF2FBF71.toInt()
        const val GOLD = 0xFFF5C542.toInt()
        const val RED = 0xFFE2492F.toInt()
        const val BLUE = 0xFF4A7FB5.toInt()
    }
}
