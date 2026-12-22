package de.kwesto.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalGlanceId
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
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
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
import de.kwesto.data.KwestoServer
import de.kwesto.data.RefusedTap
import de.kwesto.data.Settings
import de.kwesto.data.TapAnswer
import de.kwesto.data.TapBadge
import de.kwesto.data.TapResult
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
import de.kwesto.ui.web.SessionCookie
import de.kwesto.ui.web.appUserAgent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * The home screen widgets "habits" (a list, draft L1) and "one habit" (one button, draft L3), rules in
 * data/HabitWidget.kt: tap a habit without opening the game. Each placed widget keeps the habits the
 * player chose for it (HabitWidgetSettings.kt). After a tap the row shows what it did ("+12 XP",
 * "free 0/3", "attack") and ↶ for a few seconds. Without a server the tap waits on the phone
 * (reminders/CheckQueueing.kt) and counts for its own day once it is sent.
 */

/** A tap that can still be taken back: [day] = the day it waits for offline, null = the server has it. */
data class TapUndo(val day: String?, val at: Long)

/**
 * What the habit widgets remember for a moment, only while the app's process lives: the rows being
 * sent ([busy]), each row's badge and ↶ ([badges], [undo]), the habit as the last tap's answer said
 * ([fresh], until the server's next list) and a line that something didn't work ([error]).
 * A waiting tap refused later is kept on the phone instead (Settings.tapRefusedFlow): the list that
 * follows its answer would wipe a mark here at once.
 */
data class HabitMarks(
    val busy: Set<Long> = emptySet(),
    val badges: Map<Long, TapBadge> = emptyMap(),
    val undo: Map<Long, TapUndo> = emptyMap(),
    val fresh: Map<Long, HabitItem> = emptyMap(),
    val error: Int? = null,
    val errorQuest: Long? = null,   // whose tap [error] is about: the one-button widget only speaks for its own habit
)

/** Both habit widgets together: they share the server's list, the marks and the taps. */
object HabitWidgets {
    private val MARKS = MutableStateFlow(HabitMarks())
    internal val marks get() = MARKS

    /** A placed widget's own choice of habits (data/HabitWidget.kt chosenText). */
    val CHOSEN = stringPreferencesKey("habits")

    /** Is any habit widget placed? Only then the app asks the server for the habits (?habits=1). */
    suspend fun placed(context: Context): Boolean = placedList(context) || placedButton(context)

    suspend fun placedList(context: Context): Boolean = runCatching {
        GlanceAppWidgetManager(context).getGlanceIds(HabitListWidget::class.java).isNotEmpty()
    }.getOrDefault(false)

    suspend fun placedButton(context: Context): Boolean = runCatching {
        GlanceAppWidgetManager(context).getGlanceIds(HabitButtonWidget::class.java).isNotEmpty()
    }.getOrDefault(false)

    /** A new answer is kept: draw again. [freshList]: the server's list is the truth now, the taps' answers go. */
    suspend fun redraw(context: Context, freshList: Boolean = false) {
        if (freshList) MARKS.update { it.copy(fresh = emptyMap(), error = null, errorQuest = null) }
        HabitListWidget().updateAll(context)
        HabitButtonWidget().updateAll(context)
    }

    /** The game was replaced (data/HabitWidget.kt gameReplaced): every widget asks to choose again. */
    suspend fun forgetChoices(context: Context) {
        runCatching {
            val manager = GlanceAppWidgetManager(context)
            val ids = manager.getGlanceIds(HabitListWidget::class.java) + manager.getGlanceIds(HabitButtonWidget::class.java)
            ids.forEach { id -> updateAppWidgetState(context, id) { it.remove(CHOSEN) } }
        }
        MARKS.value = HabitMarks()
    }

    /** One tap on [quest]: sent at once, or kept for later without a server. */
    suspend fun tap(context: Context, quest: Long) {
        if (quest in MARKS.value.busy) return   // one request per row at a time
        MARKS.update { it.copy(busy = it.busy + quest, error = null, errorQuest = quest) }
        Settings(context).saveTapRefused(null)   // a new tap: the note about an older one has been seen
        redraw(context)
        val answer = send(context, quest, undo = false)
        MARKS.update { it.copy(busy = it.busy - quest) }
        val at = System.currentTimeMillis()
        when (answer.result) {
            TapResult.DONE -> MARKS.update {
                it.copy(
                    badges = it.badges + (quest to answer.badge), undo = it.undo + (quest to TapUndo(null, at)),
                    fresh = answer.item?.let { item -> it.fresh + (quest to item) } ?: it.fresh,
                )
            }
            TapResult.OFFLINE -> {
                val day = CheckQueueing.addTap(context, quest)
                MARKS.update {
                    if (day == null) it.copy(error = R.string.habits_failed)
                    else it.copy(undo = it.undo + (quest to TapUndo(day, at)), error = R.string.habits_queued)
                }
            }
            TapResult.PAUSED -> MARKS.update { it.copy(error = R.string.remind_sticky_paused) }
            TapResult.CLOSED -> MARKS.update { it.copy(error = R.string.remind_sticky_closed) }
            TapResult.FAILED -> MARKS.update { it.copy(error = R.string.habits_failed) }
        }
        redraw(context)
        if (answer.result != TapResult.DONE && answer.result != TapResult.OFFLINE) return
        delay(UNDO_MS)
        // Only this tap's ↶: a newer tap of the same row keeps its own.
        MARKS.update { m -> if (m.undo[quest]?.at == at) m.copy(badges = m.badges - quest, undo = m.undo - quest) else m }
        redraw(context)
        if (answer.result == TapResult.DONE) Reminding.soon(context)   // XP and gold changed: the hero widget, the lists
    }

    /** ↶: the tap just made goes back. A waiting one is simply taken out, else the server takes it back. */
    suspend fun undo(context: Context, quest: Long) {
        val undo = MARKS.value.undo[quest] ?: return
        if (quest in MARKS.value.busy) return
        MARKS.update { it.copy(busy = it.busy + quest, badges = it.badges - quest, undo = it.undo - quest, error = null, errorQuest = quest) }
        redraw(context)
        val unqueued = undo.day != null && CheckQueueing.undoTap(context, quest, undo.day)
        if (!unqueued) {
            val answer = send(context, quest, undo = true)
            MARKS.update {
                when (answer.result) {
                    TapResult.DONE -> answer.item?.let { item -> it.copy(fresh = it.fresh + (quest to item)) } ?: it
                    TapResult.CLOSED -> it.copy(error = R.string.remind_sticky_closed)
                    else -> it.copy(error = R.string.habits_failed)
                }
            }
            if (answer.result == TapResult.DONE) Reminding.soon(context)
        }
        MARKS.update { it.copy(busy = it.busy - quest) }
        redraw(context)
    }

    private suspend fun send(context: Context, quest: Long, undo: Boolean): TapAnswer = try {
        val origin = Settings(context).load().origin
        val cookie = origin?.let { SessionCookie.header(it) }
        if (origin == null || cookie == null) TapAnswer(TapResult.FAILED)
        else KwestoServer(appUserAgent(context)).tap(origin, cookie, quest, undo)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        TapAnswer(TapResult.FAILED)
    }

    /** Opens the widget's own choice of habits (also from the widget itself when nothing is chosen). */
    internal fun chooseIntent(context: Context, widget: Int): Intent =
        Intent(context, HabitWidgetSettingsActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/** How long a tap's badge and ↶ stay (draft fig. 4). Short: a widget's action may not run much longer. */
private const val UNDO_MS = 5_000L

/** A row's height, like the widget "right now". */
private val ROW = 28.dp

/** The list's + / − / ↶: as tall as the row, wide enough to hit with a thumb (draft "tap areas" V2). */
private val LIST_BUTTON = 48.dp

/** Everything one habit widget needs to draw, read once per drawing. */
private class HabitScreen(
    val rows: List<HabitItem>,
    val waiting: Map<Long, Int>,
    val blocked: Int?,   // pause day or closed day: the words, and no tapping
    val refused: RefusedTap?,   // a waiting tap of one of this widget's habits that the server refused
    val known: Boolean,  // the server sent habits at all
    val chosen: Boolean, // the widget has a choice
)

@Composable
private fun habitScreen(context: Context, chosenText: String?): HabitScreen {
    val settings = remember { Settings(context) }
    val kept by remember { settings.remindersFlow() }.collectAsState(null)
    val taps by remember { settings.tapsFlow() }.collectAsState(emptyList())
    val marks by HabitWidgets.marks.collectAsState()
    val lastRefused by remember { settings.tapRefusedFlow() }.collectAsState(null)
    val now = System.currentTimeMillis()
    val habits = kept?.answer?.habits
    val chosen = chosenOf(chosenText)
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
    return HabitScreen(rows, rows.associate { it.id to waitingTaps(taps, it.id, today) }, blocked, refused, habits != null, chosen.isNotEmpty())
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
            val screen = habitScreen(context, currentState<Preferences>()[HabitWidgets.CHOSEN])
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
                                    HabitRow(item, screen.waiting[item.id] ?: 0, marks, screen.blocked != null, colors)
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
            val screen = habitScreen(context, currentState<Preferences>()[HabitWidgets.CHOSEN])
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
private fun HabitRow(item: HabitItem, waiting: Int, marks: HabitMarks, blocked: Boolean, c: KwestoColors) {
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
        TapButton(item, canUndo, busy || blocked, c, LIST_BUTTON, ROW)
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
private fun TapButton(item: HabitItem, canUndo: Boolean, off: Boolean, c: KwestoColors, width: Dp, height: Dp = width) {
    val params = actionParametersOf(QUEST to item.id)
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
            TapButton(item, item.id in marks.undo, item.id in marks.busy || blocked, c, 44.dp)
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

/** A habit's button: one tap. Runs in a short broadcast, like the "right now" widget's box. */
class HabitTapAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        HabitWidgets.tap(context, parameters[QUEST] ?: return)
    }
}

/** ↶: the tap just made goes back. */
class HabitUndoAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        HabitWidgets.undo(context, parameters[QUEST] ?: return)
    }
}

private val QUEST = ActionParameters.Key<Long>("habit")

/** Android's side of the list widget (manifest, res/xml/habit_list_widget.xml). */
class HabitListWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HabitListWidget()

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

/** Android's side of the one-button widget (manifest, res/xml/habit_button_widget.xml). */
class HabitButtonWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HabitButtonWidget()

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
