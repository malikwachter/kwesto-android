package de.kwesto.widget

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.RowScope
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import de.kwesto.AppShortcuts
import de.kwesto.R
import de.kwesto.data.CheckOff
import de.kwesto.data.DayDone
import de.kwesto.data.RowStripe
import de.kwesto.data.RowTime
import de.kwesto.data.Settings
import de.kwesto.data.StickyItem
import de.kwesto.data.StickyMood
import de.kwesto.data.StickyView
import de.kwesto.data.WidgetLine
import de.kwesto.data.WidgetMood
import de.kwesto.data.homeState
import de.kwesto.data.openCount
import de.kwesto.data.rowStripe
import de.kwesto.data.rowTime
import de.kwesto.data.schemeOrDefault
import de.kwesto.data.widgetLines
import de.kwesto.reminders.Reminding
import de.kwesto.ui.theme.KwestoColors
import de.kwesto.ui.theme.SchemeColors
import de.kwesto.ui.theme.SchemeShape
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.util.Date

/**
 * What the widget remembers for a moment, only while the app's process lives: the rows being
 * checked off ([busy]), the badge "+12 XP" ([badges]: id → XP), the rows checked off and already
 * shown ([gone], until the server's next list) and a line that something didn't work ([error]).
 */
data class WidgetMarks(
    val busy: Set<Long> = emptySet(),
    val badges: Map<Long, Int> = emptyMap(),
    val gone: Set<Long> = emptySet(),
    val error: Int? = null,
)

/**
 * The home screen widget "right now" (data/HomeWidget.kt): the window "right now" on the home screen.
 * Glance writes it like Compose, Android draws it in the launcher. It redraws by itself when the kept
 * answer or the scheme changes (DataStore's flows), and when Reminding says the time has moved on
 * (an alarm: a quest's time has passed, the new day).
 */
class RightNowWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val settings = Settings(context)
        val firstKept = settings.loadReminders()
        val firstScheme = settings.loadScheme()
        provideContent {
            val kept by remember { settings.remindersFlow() }.collectAsState(firstKept)
            val scheme by remember { settings.schemeFlow() }.collectAsState(firstScheme)
            val marks by MARKS.collectAsState()
            val tick by TICK.collectAsState()
            val now = maxOf(tick, System.currentTimeMillis())
            val colors = SchemeColors.getValue(schemeOrDefault(scheme))
            val state = homeState(kept.answer, now)
            Frame(colors) {
                when (state.mood) {
                    WidgetMood.LIST -> QuestList(state.view!!, marks, now, colors)
                    WidgetMood.CELEBRATE -> Celebration(state.view!!.sticky.done!!, colors)
                    WidgetMood.NOTHING -> Nothing(state.view, colors)
                    WidgetMood.OPEN_GAME -> OpenGame(colors)
                }
            }
        }
    }

    companion object {
        private val MARKS = MutableStateFlow(WidgetMarks())
        private val TICK = MutableStateFlow(0L)

        /** Is a widget placed? Only then the app asks the server for its list (?home=1). */
        suspend fun placed(context: Context): Boolean =
            runCatching { GlanceAppWidgetManager(context).getGlanceIds(RightNowWidget::class.java).isNotEmpty() }
                .getOrDefault(false)

        /** The time has moved on: draw again (no widget placed: nothing happens). */
        suspend fun redraw(context: Context) {
            TICK.value = System.currentTimeMillis()
            RightNowWidget().updateAll(context)
        }

        /** The server's new list has come: what was checked off here is in it now (or not any more). */
        suspend fun freshList(context: Context) {
            MARKS.update { it.copy(gone = emptySet(), error = null) }
            redraw(context)
        }

        /**
         * A row's box was tapped: check the quest off on the list's game [day], like the window. Done:
         * the badge for a moment, then the row goes and WorkManager asks the server for the next list.
         */
        suspend fun check(context: Context, quest: Long, day: String?) {
            val marks = MARKS.value
            if (quest in marks.busy || quest in marks.badges || quest in marks.gone) return   // one request per row
            MARKS.update { it.copy(busy = it.busy + quest, error = null) }
            redraw(context)
            val answer = Reminding.checkFromWindow(context, quest, day, refresh = false)
            MARKS.update { it.copy(busy = it.busy - quest) }
            when (answer.result) {
                CheckOff.DONE -> {
                    MARKS.update { it.copy(badges = it.badges + (quest to answer.xp)) }
                    redraw(context)
                    delay(BADGE_MS)
                    MARKS.update { it.copy(badges = it.badges - quest, gone = it.gone + quest) }
                    Reminding.soon(context)
                }
                // The alarm at the day change brings the new day's list anyway.
                CheckOff.DAY_OVER -> MARKS.update { it.copy(error = R.string.remind_done_day_over) }
                CheckOff.FAILED -> MARKS.update { it.copy(error = R.string.now_failed) }
            }
            redraw(context)
        }
    }
}

/** Android's side of the widget: the launcher talks to this receiver (manifest, res/xml/right_now_widget.xml). */
class RightNowWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RightNowWidget()

    /** The first widget was placed: ask the server soon, so its list comes (?home=1). */
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Reminding.soon(context)
    }
}

/** A box tapped: [QUEST] off on [DAY]. Runs in a short broadcast: the server's quick timeouts fit in. */
class CheckQuestAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val quest = parameters[QUEST] ?: return
        RightNowWidget.check(context, quest, parameters[DAY])
    }
}

/** ↻: ask the server now. */
class ReloadAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        Reminding.refresh(context)
    }
}

private val QUEST = ActionParameters.Key<Long>("quest")
private val DAY = ActionParameters.Key<String>("day")

/** How long the checked row keeps its badge "+12 XP", like the window. */
private const val BADGE_MS = 1_500L

/** A row's height: fixed, so the striped edge (blocks of 4 dp) always fits. */
private val ROW = 28.dp

// The stripes in the game's own colors in every scheme, like the window and the game's quest cards.
private val RED = Color(0xFFE2492F)
private val GOLD = Color(0xFFF5C542)
private val DARK = Color(0xFF0E1024)

/** Glance takes colors as providers (day and night): the scheme is the account's, so both the same. */
private fun Color.provider() = ColorProvider(day = this, night = this)

private fun text(color: Color, size: Int = 13, bold: Boolean = false, align: TextAlign = TextAlign.Start) = TextStyle(
    color = color.provider(), fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
    fontFamily = FontFamily.Monospace, textAlign = align,
)

private fun openGame(context: Context, go: String): Action = actionStartActivity(AppShortcuts.innerJumpIntent(context, go))

/**
 * The widget's window in the scheme's shape, without real shadows or dotted lines (a widget can't draw
 * them): boxes inside boxes. Standard: thick frame and a hard shadow; Siegel: a double line; Kohle,
 * Arcade, Verlies: a thin line in the scheme's frame color; Rubin, Handheld: a thinner frame.
 */
@Composable
private fun Frame(c: KwestoColors, content: @Composable ColumnScope.() -> Unit) {
    val (edge, width) = when (c.shape) {
        SchemeShape.STANDARD -> c.border to 3.dp
        SchemeShape.KOHLE -> c.frame to 1.dp
        SchemeShape.ARCADE, SchemeShape.VERLIES -> c.frame to 2.dp
        else -> c.border to 2.dp
    }
    val shadow = if (c.shape == SchemeShape.STANDARD) 4.dp else 0.dp
    Box(GlanceModifier.fillMaxSize()) {
        if (shadow > 0.dp) {
            Box(GlanceModifier.fillMaxSize().padding(start = shadow, top = shadow)) {
                Box(GlanceModifier.fillMaxSize().background(c.border)) {}
            }
        }
        Box(GlanceModifier.fillMaxSize().padding(end = shadow, bottom = shadow)) {
            Box(GlanceModifier.fillMaxSize().background(edge).padding(width)) {
                val inner = GlanceModifier.fillMaxSize().background(c.panel)
                if (c.shape == SchemeShape.SIEGEL) {
                    // Siegel: a second line inside, like style.css's outline with a gap
                    Box(inner.padding(2.dp)) {
                        Box(GlanceModifier.fillMaxSize().background(c.border).padding(1.dp)) {
                            Column(GlanceModifier.fillMaxSize().background(c.panel).padding(7.dp)) { content() }
                        }
                    }
                } else {
                    Column(inner.padding(8.dp)) { content() }
                }
            }
        }
    }
}

/** "RIGHT NOW · 9" (opens the game) and ↻ (asks the server again). */
@Composable
private fun Header(title: String, c: KwestoColors, reload: Boolean = true) {
    val context = LocalContext.current
    Row(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title, GlanceModifier.defaultWeight().clickable(openGame(context, "today")),
            style = text(c.gold, 13, bold = true), maxLines = 1,
        )
        if (reload) {
            Box(GlanceModifier.background(c.border).padding(2.dp).clickable(actionRunCallback<ReloadAction>())) {
                Text("↻", GlanceModifier.background(c.panelLight).padding(horizontal = 5.dp), style = text(c.gold, 13, bold = true))
            }
        }
    }
}

@Composable
private fun ColumnScope.QuestList(view: StickyView, marks: WidgetMarks, now: Long, c: KwestoColors) {
    val context = LocalContext.current
    val title = context.getString(R.string.widget_now_name).uppercase()
    Header("$title · ${openCount(view.sticky, marks.gone)}", c)
    view.battleUntil?.let { BattleRow(it, c) }
    val lines = widgetLines(view.sticky.items, marks.gone)
    // The list in its own frame; it takes the room that is left and scrolls (a small widget shows less).
    Box(GlanceModifier.fillMaxWidth().defaultWeight().background(c.border).padding(2.dp)) {
        LazyColumn(GlanceModifier.fillMaxSize().background(c.panelLight)) {
            items(lines.size, itemId = { lines[it].let { l -> if (l is WidgetLine.Quest) l.item.id else -1L - it } }) { index ->
                when (val line = lines[index]) {
                    is WidgetLine.Group -> Separator(line, c)
                    is WidgetLine.Quest -> QuestRow(
                        line.item, view.sticky.day, now, c,
                        busy = line.item.id in marks.busy, xp = marks.badges[line.item.id],
                    )
                }
            }
            view.sticky.more.takeIf { it > 0 }?.let { more ->
                item {
                    Text(
                        context.resources.getQuantityString(R.plurals.now_more, more, more),
                        GlanceModifier.fillMaxWidth().padding(4.dp), style = text(c.muted, 11, align = TextAlign.Center),
                    )
                }
            }
        }
    }
    marks.error?.let { Text(context.getString(it), GlanceModifier.padding(top = 4.dp), style = text(c.red, 11), maxLines = 2) }
}

/** The battle as its own line above the list, red like the game's battle banner. */
@Composable
private fun BattleRow(until: Long, c: KwestoColors) {
    val context = LocalContext.current
    Row(
        GlanceModifier.fillMaxWidth().background(c.red).padding(horizontal = 6.dp, vertical = 4.dp)
            .clickable(openGame(context, "battle")),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            context.getString(R.string.remind_sticky_battle, clock(context, until)), GlanceModifier.defaultWeight(),
            style = text(c.ink, 12, bold = true), maxLines = 1,
        )
        Text(
            context.getString(R.string.remind_button_fight).uppercase(), GlanceModifier.background(c.gold).padding(horizontal = 4.dp),
            style = text(c.ink, 11, bold = true),
        )
    }
    Box(GlanceModifier.height(6.dp)) {}
}

/** The group's name; a thin line above it (not for the first group). Solid: a widget draws no dots. */
@Composable
private fun Separator(group: WidgetLine.Group, c: KwestoColors) {
    val context = LocalContext.current
    val name = when (group.group) {
        "overdue" -> R.string.now_group_overdue
        "time" -> R.string.now_group_time
        "due" -> R.string.now_group_due
        "anytime" -> R.string.now_group_anytime
        else -> null
    }
    Column(GlanceModifier.fillMaxWidth()) {
        if (group.line) Box(GlanceModifier.fillMaxWidth().height(1.dp).background(c.muted.copy(alpha = 0.35f))) {}
        name?.let { Text(context.getString(it), GlanceModifier.padding(start = 7.dp, top = 2.dp), style = text(c.muted, 11)) }
    }
}

/**
 * One quest: the whole row taps. A box to check it off (daily, to-do), or ▶ to open the game
 * (projects, milestones). Its clock time on the right, or the badge "+12 XP" once checked.
 */
@Composable
private fun QuestRow(item: StickyItem, day: String?, now: Long, c: KwestoColors, busy: Boolean, xp: Int?) {
    val context = LocalContext.current
    val checked = xp != null
    val tap = when {
        busy || checked -> GlanceModifier
        item.check != null -> GlanceModifier.clickable(
            actionRunCallback<CheckQuestAction>(actionParametersOf(QUEST to item.check, DAY to (day ?: ""))),
        )
        else -> GlanceModifier.clickable(openGame(context, "today"))
    }
    Row(GlanceModifier.fillMaxWidth().height(ROW).then(tap), verticalAlignment = Alignment.CenterVertically) {
        Stripe(rowStripe(item))
        Row(GlanceModifier.defaultWeight().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (item.check != null) CheckBox(checked, c) else Text("▶", GlanceModifier.width(14.dp), style = text(c.gold, 12, bold = true))
            Text(
                item.title, GlanceModifier.defaultWeight().padding(start = 7.dp, end = 4.dp), maxLines = 1,
                style = text(if (checked || busy) c.muted else c.text),
            )
            when {
                xp == null -> rowTime(item, now, countdown = false)?.let { TimeText(it, c) }
                xp > 0 -> Text(   // no XP known (done before): no number, like the window
                    context.getString(R.string.now_xp, xp), GlanceModifier.background(c.gold).padding(horizontal = 4.dp),
                    style = text(c.ink, 10, bold = true),
                )
            }
        }
    }
}

@Composable
private fun TimeText(time: RowTime, c: KwestoColors) {
    val context = LocalContext.current
    val words = when (time) {
        is RowTime.Since -> context.getString(R.string.now_since, clock(context, time.time))
        is RowTime.DaysOver -> context.resources.getQuantityString(R.plurals.now_days_over, time.days, time.days)
        is RowTime.InMinutes -> context.resources.getQuantityString(R.plurals.now_in_minutes, time.minutes, time.minutes)
        is RowTime.At -> clock(context, time.time)
    }
    Text(words, style = text(if (time.late) c.red else c.gold, 11, bold = true), maxLines = 1)
}

/** The edge like the game's cards: red striped = overdue, gold = due today, else nothing. */
@Composable
private fun Stripe(stripe: RowStripe) {
    when (stripe) {
        RowStripe.NONE -> Box(GlanceModifier.width(4.dp)) {}
        RowStripe.DUE -> Box(GlanceModifier.width(4.dp).height(ROW).background(GOLD)) {}
        RowStripe.OVERDUE -> Column(GlanceModifier.width(4.dp).height(ROW)) {
            repeat(7) { Box(GlanceModifier.size(4.dp).background(if (it % 2 == 0) RED else DARK)) {} }
        }
    }
}

/** The game's quest box, small, in the scheme's shape: round for Siegel (Android 12+), thin for Kohle. */
@Composable
private fun CheckBox(checked: Boolean, c: KwestoColors) {
    val round = if (c.shape == SchemeShape.SIEGEL) 7.dp else 0.dp
    val edge = when (c.shape) {
        SchemeShape.KOHLE -> c.muted
        SchemeShape.VERLIES -> c.frame
        else -> c.border
    }
    val fill = when {
        checked -> c.green
        c.shape == SchemeShape.KOHLE -> Color.Black
        c.shape == SchemeShape.VERLIES -> c.panelLight
        else -> c.panel
    }
    val line: Dp = if (c.shape == SchemeShape.KOHLE) 1.dp else 2.dp
    Box(GlanceModifier.size(14.dp).background(edge).cornerRadius(round).padding(line)) {
        Box(GlanceModifier.fillMaxSize().background(fill).cornerRadius(round), contentAlignment = Alignment.Center) {
            if (checked) Text("✓", style = text(c.ink, 9, bold = true))
        }
    }
}

/** "All done": the window's numbers, smaller. Closing the day is one tap into the game. */
@Composable
private fun Celebration(done: DayDone, c: KwestoColors) {
    val context = LocalContext.current
    Header(context.getString(R.string.now_all_done).uppercase(), c)
    Row(GlanceModifier.fillMaxWidth()) {
        Tile("${done.quests}/${done.of}", context.getString(R.string.now_tile_quests), c.gold, c)
        Tile("${done.streak}", context.getString(R.string.now_tile_streak), c.gold, c)
        if (done.bossHpMax > 0) {
            val label = if (done.perfect) R.string.now_tile_boss_safe else R.string.now_tile_boss
            Tile("${done.bossHp}/${done.bossHpMax}", context.getString(label), if (done.perfect) c.green else c.red, c)
        }
    }
    Text(
        context.getString(R.string.remind_sticky_earned, done.xp, done.gold), GlanceModifier.fillMaxWidth().padding(vertical = 6.dp),
        style = text(c.gold, 13, bold = true, align = TextAlign.Center),
    )
    // Closed already (in the game): nothing left to do here.
    if (!done.closed) GameButton(context.getString(R.string.now_close_day), "close", c)
}

@Composable
private fun RowScope.Tile(value: String, label: String, color: Color, c: KwestoColors) {
    Box(GlanceModifier.defaultWeight().padding(end = 4.dp)) {
        Box(GlanceModifier.fillMaxWidth().background(c.border).padding(2.dp)) {
            Column(GlanceModifier.fillMaxWidth().background(c.panelLight).padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(value, style = text(color, 15, bold = true), maxLines = 1)
                Text(label, style = text(c.text, 10), maxLines = 1)
            }
        }
    }
}

/** Nothing open: a pause day, nothing planned, or the day closed. */
@Composable
private fun ColumnScope.Nothing(view: StickyView?, c: KwestoColors) {
    val context = LocalContext.current
    Header(context.getString(R.string.widget_now_name).uppercase(), c)
    val words = if (view?.mood == StickyMood.CLOSED) R.string.remind_sticky_closed else R.string.remind_sticky_nothing
    Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(context.getString(words), style = text(c.muted, 13, align = TextAlign.Center))
    }
}

/** No list known (logged out, an older server, a new day not asked yet): only the way into the game. */
@Composable
private fun ColumnScope.OpenGame(c: KwestoColors) {
    val context = LocalContext.current
    Header(context.getString(R.string.widget_now_name).uppercase(), c)
    Box(GlanceModifier.fillMaxWidth().defaultWeight()) {}
    GameButton(context.getString(R.string.now_open_game), "today", c)
}

@Composable
private fun GameButton(label: String, go: String, c: KwestoColors) {
    val context = LocalContext.current
    Box(GlanceModifier.fillMaxWidth().background(c.border).padding(2.dp).clickable(openGame(context, go))) {
        Text(
            label, GlanceModifier.fillMaxWidth().background(c.gold).padding(5.dp),
            style = text(c.ink, 13, bold = true, align = TextAlign.Center),
        )
    }
}

private fun clock(context: Context, time: Long): String = DateFormat.getTimeFormat(context).format(Date(time))
