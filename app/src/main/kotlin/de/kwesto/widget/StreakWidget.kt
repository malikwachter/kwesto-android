package de.kwesto.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import de.kwesto.AppCapabilities
import de.kwesto.R
import de.kwesto.data.STREAK_BRICKS_MAX
import de.kwesto.data.STREAK_WIDE_MIN_WIDTH
import de.kwesto.data.Settings
import de.kwesto.data.StreakShown
import de.kwesto.data.StreakState
import de.kwesto.data.schemeOrDefault
import de.kwesto.data.streakNow
import de.kwesto.reminders.Reminding
import de.kwesto.ui.theme.FLAME
import de.kwesto.ui.theme.FLAME_FLARE
import de.kwesto.ui.theme.KwestoColors
import de.kwesto.ui.theme.SchemeColors
import de.kwesto.ui.theme.pixelBitmap
import de.kwesto.ui.theme.spriteColors
import kotlin.math.roundToInt
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

/**
 * The home screen tile "Streak" (draft T3, decided 2026-12-26; rules: data/StreakWidget.kt): a flame, the days
 * and one brick for each quest today needs. Grey until today counts, then the flame flares up once.
 */
class StreakWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val settings = Settings(context)
        val firstKept = settings.loadReminders()
        val firstScheme = settings.loadScheme()
        val loggedOut = loggedOut(context)
        provideContent {
            val kept by remember { settings.remindersFlow() }.collectAsState(firstKept)
            val scheme by remember { settings.schemeFlow() }.collectAsState(firstScheme)
            val flares by flaring.collectAsState()
            val c = SchemeColors.getValue(schemeOrDefault(scheme))
            val streak = streakNow(kept, System.currentTimeMillis())
            val words = if (loggedOut) null else streak?.let { sayStreak(context, it) }
            Frame(c, GlanceModifier.clickable(openGame(LocalContext.current, "today")).say(words)) {
                when {
                    // Too small for the button: a tap anywhere opens the login or the game.
                    loggedOut -> Only(context.getString(R.string.widget_logged_out), c)
                    streak == null -> Only(context.getString(R.string.now_open_game), c)
                    LocalSize.current.width.value < STREAK_WIDE_MIN_WIDTH -> Tile(streak, flares, c)
                    else -> Wide(streak, flares, c)
                }
            }
        }
    }

    companion object {
        /** The flame flares up right now. Only while the app's process lives: a forgotten flare is no loss. */
        private val flaring = MutableStateFlow(false)

        suspend fun redraw(context: Context) = StreakWidget().updateAll(context)

        /** Today counts now: three pictures, once. The launcher turns them over by itself, so they are taken away again. */
        internal suspend fun flare(context: Context) {
            if (calm() || !flaring.compareAndSet(expect = false, update = true)) return
            try {
                redraw(context)
                delay(FLARE_EVERY * FLAME_FLARE.size.toLong())
            } finally {
                withContext(NonCancellable) {   // also when the job is stopped: else it would flare forever
                    flaring.value = false
                    redraw(context)
                }
            }
        }

        /** Is a tile placed? Only then the app asks the server for the streak (?streak=1). */
        suspend fun placed(context: Context): Boolean =
            runCatching { GlanceAppWidgetManager(context).getGlanceIds(StreakWidget::class.java).isNotEmpty() }
                .getOrDefault(false)
    }
}

/** Android's side of the tile (manifest, res/xml/streak_widget.xml). */
class StreakWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StreakWidget()

    /** The first tile was placed: ask the server soon, so its values come (?streak=1). */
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

/** One picture of the flare, in milliseconds. */
private const val FLARE_EVERY = 160

/** Upright: flame, number, bricks (or "PAUSE"). */
@Composable
private fun ColumnScope.Tile(s: StreakShown, flares: Boolean, c: KwestoColors) {
    val scale = LocalContext.current.resources.configuration.fontScale
    // The number and the line below it take about 40 dp; the flame gets the rest.
    val room = LocalSize.current.height.value - 2 * framePadding(c).value - 22 * scale - 14 * maxOf(1f, scale)
    Column(GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.CenterVertically) {
        Flame(s.state.burns, flares, minOf(room, LocalSize.current.width.value - 2 * framePadding(c).value), c)
        Number(s, c)
        if (s.bricks in 1..STREAK_BRICKS_MAX) Bricks(s, c)
        else if (s.state == StreakState.PAUSED) Text(LocalContext.current.getString(R.string.hero_pause_tag), style = text(c.muted, 10, bold = true), maxLines = 1)
    }
}

/** Beside the flame there is room for words. */
@Composable
private fun Wide(s: StreakShown, flares: Boolean, c: KwestoColors) {
    val context = LocalContext.current
    Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Flame(s.state.burns, flares, minOf(LocalSize.current.height.value - 2 * framePadding(c).value, 72f), c)
        Spacer(GlanceModifier.width(8.dp))
        Column(GlanceModifier.defaultWeight()) {
            Row(verticalAlignment = Alignment.Bottom) {
                Number(s, c)
                Text(" " + context.resources.getQuantityString(R.plurals.streak_days, s.days), style = text(c.text, 12), maxLines = 1)
            }
            if (s.bricks in 1..STREAK_BRICKS_MAX) Bricks(s, c)
            streakWords(context.resources, s)?.let { Text(it, style = text(c.muted, 11), maxLines = 2) }
        }
    }
}

@Composable
private fun Number(s: StreakShown, c: KwestoColors) =
    Text("${s.days}", style = text(if (s.state.burns) c.gold else c.text, 18, bold = true), maxLines = 1)

/** The flame, at most [room] dp high. */
@Composable
private fun Flame(burns: Boolean, flares: Boolean, room: Float, c: KwestoColors) {
    val context = LocalContext.current
    val density = context.resources.displayMetrics.density
    val dot = wholePixels((room / FLAME.size).coerceIn(1f, 8f), density)
    val colors = spriteColors(c.pixelTones, dim = !burns)
    val pictures = (if (flares && burns) FLAME_FLARE else listOf(FLAME)).map { pixelBitmap(it, colors, (dot * density).roundToInt()) }
    AndroidRemoteViews(flipper(context, pictures, FLARE_EVERY), GlanceModifier.size((FLAME[0].length * dot).dp, (FLAME.size * dot).dp))
}

/** One brick for each quest the day needs. */
@Composable
private fun Bricks(s: StreakShown, c: KwestoColors) {
    Row(GlanceModifier.background(c.border).padding(start = 2.dp, top = 2.dp, bottom = 2.dp)) {
        repeat(s.bricks) { i ->
            Box(GlanceModifier.padding(end = 2.dp)) {
                Box(GlanceModifier.width(8.dp).height(7.dp).background(if (i < s.done) c.green else c.night)) {}
            }
        }
    }
}

/** Only words, in the middle. */
@Composable
private fun Only(words: String, c: KwestoColors) {
    Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(words, style = text(c.muted, 11, align = TextAlign.Center), maxLines = 3)
    }
}

private fun streakWords(res: Resources, s: StreakShown): String? = when (s.state) {
    StreakState.COUNTS -> res.getString(R.string.streak_counts)
    StreakState.OPEN -> res.getQuantityString(R.plurals.streak_missing, s.missing, s.missing)
    StreakState.PAUSED -> res.getString(R.string.streak_paused)
    StreakState.FREE -> res.getString(R.string.streak_free)
    StreakState.SAFE, StreakState.UNKNOWN -> null
}

/** For TalkBack: "Streak: 23 days, today counts". */
private fun sayStreak(context: Context, s: StreakShown): String {
    val days = "${s.days} " + context.resources.getQuantityString(R.plurals.streak_days, s.days)
    return listOfNotNull(context.getString(R.string.widget_streak_name) + ": " + days, streakWords(context.resources, s)).joinToString(", ")
}
