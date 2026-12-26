package de.kwesto.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import de.kwesto.AppCapabilities
import de.kwesto.AppShortcuts
import de.kwesto.R
import de.kwesto.data.PROJECT_WIDE_MIN_WIDTH
import de.kwesto.data.ProjectShown
import de.kwesto.data.Settings
import de.kwesto.data.dayClock
import de.kwesto.data.projectOf
import de.kwesto.data.projectShown
import de.kwesto.data.schemeOrDefault
import de.kwesto.data.trailFromText
import de.kwesto.data.trailToText
import de.kwesto.data.wallOf
import de.kwesto.reminders.Reminding
import de.kwesto.ui.theme.HAMMER_STRIKE
import de.kwesto.ui.theme.KwestoColors
import de.kwesto.ui.theme.SchemeColors
import de.kwesto.ui.theme.WALL_HIGH
import de.kwesto.ui.theme.pixelBitmap
import de.kwesto.ui.theme.spriteColors
import de.kwesto.ui.theme.wallBitmap
import de.kwesto.ui.theme.wallFrame
import kotlin.math.roundToInt
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/**
 * The home screen widget "Project" (draft P1, decided 2026-12-26; rules: data/ProjectWidget.kt): the wall of one
 * project, chosen when placing it, the days left and the task in progress. Only to look at: a tap opens the game.
 */
class ProjectWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val settings = Settings(context)
        val firstKept = settings.loadReminders()
        val firstScheme = settings.loadScheme()
        val loggedOut = loggedOut(context)
        val widget = GlanceAppWidgetManager(context).getAppWidgetId(id)
        provideContent {
            val kept by remember { settings.remindersFlow() }.collectAsState(firstKept)
            val scheme by remember { settings.schemeFlow() }.collectAsState(firstScheme)
            val striking by strikes.collectAsState()
            val c = SchemeColors.getValue(schemeOrDefault(scheme))
            val projects = kept.answer?.projects
            // The answer's own account, not the active one: after a switch both change in the same moment.
            val chosen = chosen(currentState(), kept.account)
            val item = projects?.let { projectOf(it, chosen) }
            val choose = actionStartActivity(chooseIntent(context, widget))
            Frame(c) {
                when {
                    loggedOut -> LoggedOut(c)
                    // Before the first answer too: the choice needs none, its window asks by itself.
                    chosen.isEmpty() -> Words(context.getString(R.string.project_none_chosen), choose, c)
                    projects == null -> Words(context.getString(R.string.now_open_game), openGame(context, "today"), c)
                    item == null -> Words(context.getString(R.string.project_gone), choose, c)
                    else -> Project(projectShown(item, dayClock(kept.text, kept.receivedAt), System.currentTimeMillis()), striking == widget, c)
                }
            }
        }
    }

    companion object {
        /** The widget whose hammer strikes right now. Only while the app's process lives. */
        private val strikes = MutableStateFlow<Int?>(null)

        /** A widget's own project and the follow-ups it moved on to, for each account on this phone (as HabitWidgets.chosenKey). */
        fun chosenKey(account: Int) = stringPreferencesKey("project-$account")

        fun chosen(state: Preferences, account: Int): List<Long> = trailFromText(state[chosenKey(account)])

        /** The window with the choice of a project. The address only makes each widget's intent its own. */
        fun chooseIntent(context: Context, widget: Int): Intent =
            Intent(context, ProjectWidgetSettingsActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget)
                .setData("kwesto-widget:$widget".toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

        suspend fun redraw(context: Context) {
            runCatching { moveOn(context) }
            ProjectWidget().updateAll(context)
        }

        /** A shown project is finished and its series goes on: each widget remembers the next part ([projectOf]). */
        private suspend fun moveOn(context: Context) {
            val kept = Settings(context).loadReminders()
            val projects = kept.answer?.projects ?: return
            GlanceAppWidgetManager(context).getGlanceIds(ProjectWidget::class.java).forEach { id ->
                updateAppWidgetState(context, id) { state ->
                    val trail = chosen(state, kept.account)
                    val next = projectOf(projects, trail)?.id
                    if (next != null && next !in trail) state[chosenKey(kept.account)] = trailToText(trail + next)
                }
            }
        }

        /** The [account]'s game was replaced, or the account is gone: its widgets ask to choose again. */
        suspend fun forgetChoices(context: Context, account: Int) {
            runCatching {
                GlanceAppWidgetManager(context).getGlanceIds(ProjectWidget::class.java)
                    .forEach { id -> updateAppWidgetState(context, id) { it.remove(chosenKey(account)) } }
            }
            redraw(context)
        }

        /** The hammer strikes twice (about half a second). False: it already does, for an earlier tap. */
        internal suspend fun strike(context: Context, id: GlanceId): Boolean {
            if (!strikes.compareAndSet(null, GlanceAppWidgetManager(context).getAppWidgetId(id))) return false
            try {
                ProjectWidget().update(context, id)
                delay(STRIKE_EVERY * STRIKES.size.toLong())
            } finally {
                withContext(NonCancellable) {   // also when Android stops the action: else it would strike forever
                    strikes.value = null
                    ProjectWidget().update(context, id)
                }
            }
            return true
        }

        /** Is a widget "Project" placed? Only then the app asks the server for the projects (?projects=1). */
        suspend fun placed(context: Context): Boolean =
            runCatching { GlanceAppWidgetManager(context).getGlanceIds(ProjectWidget::class.java).isNotEmpty() }
                .getOrDefault(false)
    }
}

/** Android's side of the widget (manifest, res/xml/project_widget.xml). */
class ProjectWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ProjectWidget()

    /** The first widget was placed: ask the server soon, so its values come (?projects=1). */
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

/**
 * A tap on a widget with a task in progress: the hammer first, then the game. Android lets an app open its screen for a
 * few seconds after a tap that came from the visible launcher, so the short wait is allowed.
 */
class ProjectTapAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        // Whatever happens to the picture, the tap opens the game.
        val first = runCatching { ProjectWidget.strike(context, glanceId) }.getOrDefault(true)
        if (first) context.startActivity(AppShortcuts.innerJumpIntent(context, "today").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/** One picture of the hammer, in milliseconds, and how they follow each other: up, down, twice. */
private const val STRIKE_EVERY = 120
private val STRIKES = listOf(0, 1, 0, 1)

@Composable
private fun ColumnScope.Project(p: ProjectShown, strikes: Boolean, c: KwestoColors) {
    val context = LocalContext.current
    val item = p.item
    val width = LocalSize.current.width.value - 2 * framePadding(c).value
    val scale = context.resources.configuration.fontScale
    // What fits below the title and the wall: first the days, then the task in progress.
    val room = LocalSize.current.height.value - 2 * framePadding(c).value - 18 * scale - WALL_HIGH
    val wide = LocalSize.current.width.value >= PROJECT_WIDE_MIN_WIDTH
    val works = item.working?.takeIf { wide && room >= 34 * scale }
    val tap: Action = if (works != null && !calm()) actionRunCallback<ProjectTapAction>() else openGame(context, "today")
    Column(GlanceModifier.fillMaxSize().clickable(tap), verticalAlignment = Alignment.CenterVertically) {
        Row(GlanceModifier.fillMaxWidth()) {
            Text(item.title, GlanceModifier.defaultWeight(), style = text(c.gold, 13, bold = true), maxLines = 1)
            if (wide) Text("${item.done}/${item.total}", GlanceModifier.padding(start = 6.dp), style = text(c.muted, 12), maxLines = 1)
        }
        ProjectWall(p, width, c)
        if (room >= 14 * scale) Days(p, wide, c)
        if (works != null) {
            Row(GlanceModifier.fillMaxWidth().padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Hammer(strikes, c)
                Text(works, GlanceModifier.defaultWeight().padding(start = 6.dp), style = text(c.text, 12), maxLines = 1)
            }
        }
    }
}

/** The wall, or a plain bar without a deadline (or without tasks). */
@Composable
private fun ProjectWall(p: ProjectShown, width: Float, c: KwestoColors) {
    val dp = LocalContext.current.resources.displayMetrics.density
    val pixels = (width * dp).toInt()
    val wall = wallOf(p, pixels - 2 * wallFrame(dp), dp)
    val say = LocalContext.current.resources.getQuantityString(R.plurals.project_done_of, p.item.total, p.item.done, p.item.total)
    if (wall == null) {
        Box(GlanceModifier.fillMaxWidth().padding(vertical = 5.dp)) { Bar(null, p.item.done, p.item.total, c.green, c, say = say) }
    } else {
        Image(
            ImageProvider(wallBitmap(wall, pixels, dp, late = p.onPlan == false || (p.daysLeft ?: 0) < 0, c)), say,
            GlanceModifier.fillMaxWidth().height(WALL_HIGH.dp), contentScale = ContentScale.FillBounds,
        )
    }
}

/** "12 days left · on track"; on a narrow widget "8/14 · 12 days". */
@Composable
private fun Days(p: ProjectShown, wide: Boolean, c: KwestoColors) {
    val res = LocalContext.current.resources
    val left = p.daysLeft
    val days = when {
        left == null -> res.getString(R.string.project_no_deadline)
        left == 0 -> res.getString(R.string.project_due_today)
        left < 0 -> res.getQuantityString(R.plurals.project_days_over, -left, -left)
        wide -> res.getQuantityString(R.plurals.project_days_left, left, left)
        else -> res.getQuantityString(R.plurals.stage_days, left, left)
    }
    val color = if (left == null) c.muted else if (left < 0) c.red else c.text
    Row(GlanceModifier.fillMaxWidth()) {
        if (!wide) Text("${p.item.done}/${p.item.total} · ", style = text(c.text, 11), maxLines = 1)
        Text(days, style = text(color, if (wide) 12 else 11), maxLines = 1)
        if (wide && p.onPlan != null) {
            val plan = if (p.onPlan) res.getString(R.string.project_on_track)
                else res.getQuantityString(R.plurals.project_days_behind, p.item.behindDays, p.item.behindDays)
            Text(" · ", style = text(c.text, 12))
            Text(plan, style = text(if (p.onPlan) c.green else c.red, 12), maxLines = 1)
        }
    }
}

/** The task in progress has a hammer in front, as on the page. */
@Composable
private fun Hammer(strikes: Boolean, c: KwestoColors) {
    val context = LocalContext.current
    val density = context.resources.displayMetrics.density
    val dot = wholePixels(1.4f, density)
    val colors = spriteColors(c.pixelTones, name = "hammer")
    val pictures = HAMMER_STRIKE.map { pixelBitmap(it, colors, (dot * density).roundToInt()) }
    AndroidRemoteViews(
        flipper(context, if (strikes) STRIKES.map(pictures::get) else pictures.take(1), STRIKE_EVERY),
        GlanceModifier.size((HAMMER_STRIKE[0][0].length * dot).dp, (HAMMER_STRIKE[0].size * dot).dp),
    )
}

/** Only words in the middle, a tap does [action]. */
@Composable
private fun Words(words: String, action: Action, c: KwestoColors) {
    Box(GlanceModifier.fillMaxSize().clickable(action), contentAlignment = Alignment.Center) {
        Text(words, style = text(c.muted, 13, align = TextAlign.Center), maxLines = 4)
    }
}
