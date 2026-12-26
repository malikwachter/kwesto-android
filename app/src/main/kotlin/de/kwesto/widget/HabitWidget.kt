package de.kwesto.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalGlanceId
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import de.kwesto.AppCapabilities
import de.kwesto.R
import de.kwesto.data.HabitItem
import de.kwesto.data.HabitWeek
import de.kwesto.data.RefusedTap
import de.kwesto.data.Settings
import de.kwesto.data.TapBadge
import de.kwesto.data.chosenOf
import de.kwesto.data.dayClock
import de.kwesto.data.gameDayAt
import de.kwesto.data.habitWeek
import de.kwesto.data.pausedNow
import de.kwesto.data.refusedNow
import de.kwesto.data.schemeOrDefault
import de.kwesto.data.shownHabits
import de.kwesto.data.waitingTaps
import de.kwesto.reminders.CheckQueueing
import de.kwesto.reminders.Reminding
import de.kwesto.ui.theme.KwestoColors
import de.kwesto.ui.theme.SchemeColors

/**
 * The home screen widgets "habits" (a list, draft L1) and "one habit" (one button, draft L3), rules in
 * data/HabitWidget.kt: tap a habit without opening the game. Each placed widget keeps the habits the
 * player chose for it (HabitWidgetSettings.kt). After a tap the row shows what it did ("+12 XP",
 * "free 0/3", "attack") and ↶ for a few seconds. Without a server the tap waits on the phone
 * (reminders/CheckQueueing.kt) and counts for its own day once it is sent. Here the drawing and Android's
 * side; what a tap does is in HabitTaps.kt.
 */

/** A row's height, like the widget "right now". */
private val ROW = 28.dp

/** The list's + / − / ↶: as tall as the row, wide enough to hit with a thumb (draft "tap areas" V2). */
private val LIST_BUTTON = 48.dp

/** Everything one habit widget needs to draw, read once per drawing. */
private class HabitScreen(
    val account: Int,
    val rows: List<HabitItem>,
    val waiting: Map<Long, Int>,
    val blocked: Int?,   // pause day or closed day: the words, and no tapping
    val refused: RefusedTap?,   // a waiting tap of one of this widget's habits that the server refused
    val known: Boolean,  // the server sent habits at all
    val chosen: Boolean, // the widget has a choice
)

@Composable
private fun habitScreen(context: Context, state: Preferences): HabitScreen {
    val settings = remember { Settings(context) }
    val kept by remember { settings.remindersFlow() }.collectAsState(null)
    val account = kept?.account ?: 0
    val taps by remember { settings.tapsFlow() }.collectAsState(emptyList())
    val marks by HabitWidgets.marks.collectAsState()
    val lastRefused by remember { settings.tapRefusedFlow() }.collectAsState(null)
    val now = System.currentTimeMillis()
    val habits = kept?.answer?.habits
    val chosen = chosenOf(HabitWidgets.chosen(state, account))
    val clock = kept?.let { dayClock(it.text, it.receivedAt) }
    val today = gameDayAt(clock, now)
    val rows = shownHabits(habits, chosen).map { marks.fresh[it.id] ?: it }
    val blocked = when {
        kept?.let { pausedNow(it, now) } == true -> R.string.remind_sticky_paused
        // Closed is the answer's day only: after the day change the taps count again.
        habits?.closed == true && today != null && today == clock?.day -> R.string.remind_sticky_closed
        else -> null
    }
    val refused = refusedNow(lastRefused, today)?.takeIf { it.quest in chosen }
    return HabitScreen(account, rows, rows.associate { it.id to waitingTaps(taps, it.id, today) }, blocked, refused, habits != null, chosen.isNotEmpty())
}

/** The list (draft L1): one row per chosen habit, it scrolls. */
class HabitListWidget : GlanceAppWidget() {
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val settings = Settings(context)
        val firstScheme = settings.loadScheme()
        val loggedOut = loggedOut(context)
        provideContent {
            val scheme by remember { settings.schemeFlow() }.collectAsState(firstScheme)
            val colors = SchemeColors.getValue(schemeOrDefault(scheme))
            val screen = habitScreen(context, currentState())
            val marks by HabitWidgets.marks.collectAsState()
            Frame(colors) {
                Header(colors, reload = !loggedOut)
                when {
                    loggedOut -> LoggedOut(colors)
                    else -> Body(screen, marks, colors) {
                        Box(GlanceModifier.fillMaxWidth().defaultWeight().background(colors.border).padding(2.dp)) {
                            LazyColumn(GlanceModifier.fillMaxSize().background(colors.panelLight)) {
                                items(screen.rows.size, itemId = { screen.rows[it].id }) { index ->
                                    val item = screen.rows[index]
                                    HabitRow(screen.account, item, screen.waiting[item.id] ?: 0, marks, screen.blocked != null, colors)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** One habit as one big button (draft L3), for a 1×1 spot next to the apps. */
class HabitButtonWidget : GlanceAppWidget() {
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val settings = Settings(context)
        val firstScheme = settings.loadScheme()
        val loggedOut = loggedOut(context)
        provideContent {
            val scheme by remember { settings.schemeFlow() }.collectAsState(firstScheme)
            val colors = SchemeColors.getValue(schemeOrDefault(scheme))
            val screen = habitScreen(context, currentState())
            val marks by HabitWidgets.marks.collectAsState()
            Frame(colors) {
                when {
                    loggedOut -> Small(context.getString(R.string.widget_logged_out), colors, openGame(context, "today"))
                    else -> SmallBody(screen, colors) { item -> OneButton(item, screen.waiting[item.id] ?: 0, marks, screen, colors) }
                }
            }
        }
    }
}

/** "HABITS" (opens the game) and ↻ (asks the server again). */
@Composable
private fun Header(c: KwestoColors, reload: Boolean) {
    val context = LocalContext.current
    Row(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            context.getString(R.string.widget_habits_name).uppercase(), GlanceModifier.defaultWeight().clickable(openGame(context, "today")),
            style = text(c.gold, 13, bold = true), maxLines = 1,
        )
        if (reload) ReloadButton(actionRunCallback<ReloadAction>(), c)
    }
}

/** The list, or why there is none: an older server, nothing chosen (tap to choose), all chosen ones gone. */
@Composable
private fun ColumnScope.Body(screen: HabitScreen, marks: HabitMarks, c: KwestoColors, list: @Composable ColumnScope.() -> Unit) {
    val context = LocalContext.current
    val widget = GlanceAppWidgetManager(context).getAppWidgetId(LocalGlanceId.current)
    when {
        !screen.known -> Note(context.getString(R.string.habits_old_server), c)
        screen.rows.isEmpty() -> Box(
            GlanceModifier.fillMaxSize().clickable(actionStartActivity(HabitWidgets.chooseIntent(context, widget))),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                context.getString(if (screen.chosen) R.string.habits_all_gone else R.string.habits_none_chosen),
                style = text(c.muted, 13, align = TextAlign.Center),
            )
        }
        else -> {
            list()
            val line = screen.blocked ?: marks.error ?: screen.refused?.let(::refusedLine)
            line?.let {
                Text(context.getString(it), GlanceModifier.padding(top = 4.dp), style = text(if (screen.blocked != null) c.muted else c.red, 11), maxLines = 2)
            }
        }
    }
}

@Composable
private fun ColumnScope.Note(words: String, c: KwestoColors) {
    Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(words, style = text(c.muted, 12, align = TextAlign.Center))
    }
}

/**
 * One habit: stripe jade (good) or red (bad), title, the week ("2/3 d" / "1/3 free"), today's taps and
 * the button (+ or −). Right after a tap: its badge and ↶. A tap waiting offline: "waiting".
 */
@Composable
private fun HabitRow(account: Int, item: HabitItem, waiting: Int, marks: HabitMarks, blocked: Boolean, c: KwestoColors) {
    val context = LocalContext.current
    val busy = item.id in marks.busy
    val badge = marks.badges[item.id]
    val canUndo = item.id in marks.undo
    val tone = if (blocked) c.muted else if (item.bad) c.red else c.green
    Row(GlanceModifier.fillMaxWidth().height(ROW), verticalAlignment = Alignment.CenterVertically) {
        Box(GlanceModifier.width(4.dp).height(ROW).background(tone)) {}
        Text(
            item.title, GlanceModifier.defaultWeight().padding(start = 6.dp, end = 4.dp), maxLines = 1,
            style = text(if (blocked || busy) c.muted else c.text, 12),
        )
        when {
            badge != null -> BadgeText(badge, c)
            waiting > 0 -> Text(
                context.getString(R.string.habits_waiting), GlanceModifier.padding(end = 4.dp),
                style = text(c.gold, 10, bold = true), maxLines = 1,
            )
            else -> weekText(habitWeek(item, waiting))?.let { Text(it, GlanceModifier.padding(end = 4.dp), style = text(c.muted, 10), maxLines = 1) }
        }
        Text("×${item.taps + waiting}", GlanceModifier.padding(end = 4.dp), style = text(c.gold, 12, bold = true), maxLines = 1)
        TapButton(account, item, canUndo, busy || blocked, c, LIST_BUTTON, ROW)
    }
}

/** The week's words, or null without a goal or limit. */
@Composable
private fun weekText(week: HabitWeek): String? {
    val context = LocalContext.current
    return when (week) {
        HabitWeek.None -> null
        is HabitWeek.Days -> context.getString(R.string.habits_week_days, week.done, week.goal)
        is HabitWeek.Free -> context.getString(R.string.habits_week_free, week.left, week.limit)
    }
}

/** "+12 XP" (gold), "free 0/3" (grey), "attack" (red), or nothing for a tap without reward. */
@Composable
private fun BadgeText(badge: TapBadge, c: KwestoColors) {
    val context = LocalContext.current
    val (words, back) = when (badge) {
        is TapBadge.Xp -> context.getString(R.string.now_xp, badge.xp) to c.gold
        is TapBadge.Free -> context.getString(R.string.habits_badge_free, badge.left, badge.limit) to c.muted
        TapBadge.Attack -> context.getString(R.string.habits_badge_attack) to c.red
        TapBadge.Counted -> return
    }
    Text(words, GlanceModifier.background(back).padding(horizontal = 4.dp), style = text(c.ink, 10, bold = true), maxLines = 1)
    Box(GlanceModifier.width(4.dp)) {}
}

/** Why a waiting tap did not count, as far as the widgets have words for it. */
private fun refusedLine(refused: RefusedTap): Int = when (refused.error) {
    "error.day_paused" -> R.string.habits_refused_paused
    "error.day_closed" -> R.string.habits_refused_closed
    else -> R.string.habits_refused
}

/** + (good, jade), − (bad, red) or ↶ right after a tap. [off]: busy or no taps today. */
@Composable
private fun TapButton(account: Int, item: HabitItem, canUndo: Boolean, off: Boolean, c: KwestoColors, width: Dp, height: Dp = width) {
    val params = actionParametersOf(HABIT to item.id, ACCOUNT to account)
    val (label, back, action) = when {
        canUndo -> Triple("↶", c.panel, actionRunCallback<HabitUndoAction>(params))
        item.bad -> Triple("−", c.red, actionRunCallback<HabitTapAction>(params))
        else -> Triple("+", c.green, actionRunCallback<HabitTapAction>(params))
    }
    val context = LocalContext.current
    // TalkBack: "Count: Water" / "Undo: Water" instead of the bare symbol.
    val words = context.getString(if (canUndo) R.string.habits_undo else R.string.habits_count, item.title)
    val tap = (if (off && !canUndo) GlanceModifier else GlanceModifier.clickable(action)).say(words)
    Box(
        GlanceModifier.size(width, height).background(c.border).padding(start = 2.dp).then(tap),
        contentAlignment = Alignment.Center,
    ) {
        Box(GlanceModifier.fillMaxSize().background(if (off && !canUndo) c.night else back), contentAlignment = Alignment.Center) {
            Text(
                label, style = text(if (canUndo) c.gold else c.ink, if (height > ROW) 26 else 16, bold = true, align = TextAlign.Center),
                maxLines = 1,
            )
        }
    }
}

/** The one-button widget's content: its habit, or why there is none. */
@Composable
private fun ColumnScope.SmallBody(screen: HabitScreen, c: KwestoColors, button: @Composable ColumnScope.(HabitItem) -> Unit) {
    val context = LocalContext.current
    val widget = GlanceAppWidgetManager(context).getAppWidgetId(LocalGlanceId.current)
    val item = screen.rows.firstOrNull()
    when {
        !screen.known -> Small(context.getString(R.string.habits_old_server_short), c, openGame(context, "today"))
        item == null -> Small(
            context.getString(if (screen.chosen) R.string.habits_all_gone else R.string.habits_none_chosen_short), c,
            actionStartActivity(HabitWidgets.chooseIntent(context, widget)),
        )
        else -> button(item)
    }
}

@Composable
private fun ColumnScope.Small(words: String, c: KwestoColors, action: Action) {
    Box(GlanceModifier.fillMaxSize().clickable(action), contentAlignment = Alignment.Center) {
        Text(words, style = text(c.muted, 10, align = TextAlign.Center), maxLines = 4)
    }
}

/** Draft L3: the title, one big button, today's taps and the week below. */
@Composable
private fun ColumnScope.OneButton(item: HabitItem, waiting: Int, marks: HabitMarks, screen: HabitScreen, c: KwestoColors) {
    val context = LocalContext.current
    val badge = marks.badges[item.id]
    val blocked = screen.blocked != null
    // No room for a line here: one word below the button says why a tap doesn't or didn't count.
    val problem = when (screen.blocked ?: marks.error?.takeIf { marks.errorQuest == item.id }) {
        R.string.remind_sticky_paused -> R.string.habits_short_paused
        R.string.remind_sticky_closed -> R.string.habits_short_closed
        R.string.habits_failed -> R.string.habits_short_failed
        else -> if (screen.refused?.quest == item.id) R.string.habits_short_refused else null   // "saved, waits" shows as "waiting"
    }
    Column(GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(item.title, GlanceModifier.fillMaxWidth(), style = text(if (blocked) c.muted else c.text, 10, align = TextAlign.Center), maxLines = 1)
        Box(GlanceModifier.fillMaxWidth().defaultWeight(), contentAlignment = Alignment.Center) {
            TapButton(screen.account, item, item.id in marks.undo, item.id in marks.busy || blocked, c, 44.dp)
        }
        val under = when {
            badge != null && badge != TapBadge.Counted -> when (badge) {
                is TapBadge.Xp -> context.getString(R.string.now_xp, badge.xp)
                is TapBadge.Free -> context.getString(R.string.habits_badge_free, badge.left, badge.limit)
                else -> context.getString(R.string.habits_badge_attack)
            }
            problem != null -> context.getString(problem)
            waiting > 0 -> context.getString(R.string.habits_waiting)
            else -> listOfNotNull("×${item.taps + waiting}", weekText(habitWeek(item, waiting))).joinToString(" ")
        }
        val tone = when {
            badge != null && badge != TapBadge.Counted -> if (badge == TapBadge.Attack) c.red else c.gold
            problem != null -> if (blocked) c.muted else c.red
            else -> c.gold
        }
        Text(under, GlanceModifier.fillMaxWidth(), style = text(tone, 10, bold = true, align = TextAlign.Center), maxLines = 1)
    }
}

/** Android's side of both habit widgets: the same three moments, only the widget differs. */
abstract class HabitWidgetReceiver : GlanceAppWidgetReceiver() {
    /** The first widget was placed: ask the server soon, so the habits come (?habits=1). */
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Reminding.soon(context)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        AppCapabilities.widgetsChanged()
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        AppCapabilities.widgetsChanged()
    }
}

/** The list widget's receiver (manifest, res/xml/habit_list_widget.xml). */
class HabitListWidgetReceiver : HabitWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HabitListWidget()
}

/** The one-button widget's receiver (manifest, res/xml/habit_button_widget.xml). */
class HabitButtonWidgetReceiver : HabitWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HabitButtonWidget()
}
