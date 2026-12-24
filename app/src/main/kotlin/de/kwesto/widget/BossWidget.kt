package de.kwesto.widget

import android.appwidget.AppWidgetManager
import android.content.Context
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
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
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
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.Text
import de.kwesto.AppCapabilities
import de.kwesto.R
import de.kwesto.data.BossCard
import de.kwesto.data.Countdown
import de.kwesto.data.Encounter
import de.kwesto.data.HeroLayout
import de.kwesto.data.Settings
import de.kwesto.data.bossSprite
import de.kwesto.data.countdown
import de.kwesto.data.encounterDaysLeft
import de.kwesto.data.encounterSprite
import de.kwesto.data.heroLayout
import de.kwesto.data.schemeOrDefault
import de.kwesto.reminders.Notices
import de.kwesto.reminders.Reminding
import de.kwesto.ui.theme.ALL_SPRITES
import de.kwesto.ui.theme.KwestoColors
import de.kwesto.ui.theme.SchemeColors
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The home screen widget "Boss & Begegnung" (data/BossWidget.kt): today's boss with its HP, the hits
 * tonight's battle would bring, the time to it and the waiting encounter, only to read. Look B1
 * "Arena", no moon. Its sizes follow the widget "hero"
 * (heroLayout): big = the boss on a stage, low = one line, small = a tile. Tapping opens the battle,
 * tapping the encounter its card. It redraws whenever the kept answer or the scheme changes; the
 * countdown is worked out at each redraw (the alarms and the background check bring new ones).
 */
class BossWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val settings = Settings(context)
        val firstKept = settings.loadReminders()
        val firstScheme = settings.loadScheme()
        val loggedOut = loggedOut(context)
        provideContent {
            val kept by remember { settings.remindersFlow() }.collectAsState(firstKept)
            val scheme by remember { settings.schemeFlow() }.collectAsState(firstScheme)
            val colors = SchemeColors.getValue(schemeOrDefault(scheme))
            val size = LocalSize.current
            val layout = heroLayout(size.width.value, size.height.value)
            val tick by TICK.collectAsState()
            val answer = kept.answer
            val boss = answer?.boss
            val now = maxOf(tick, System.currentTimeMillis())
            val go = if (kept.bossBeaten) "today" else "battle"   // nobody to fight: the next quest brings the next boss
            Frame(colors, GlanceModifier.clickable(openGame(LocalContext.current, go))) {
                when {
                    loggedOut -> NoBoss(layout, null, now, go, colors, loggedOut = true)
                    boss == null -> NoBoss(layout, answer?.encounter, now, go, colors)
                    layout == HeroLayout.FULL -> Full(boss, answer.encounter, now, colors)
                    layout == HeroLayout.WIDE -> Wide(boss, answer.encounter, now, colors)
                    else -> Tile(boss, answer.encounter, now, colors)
                }
            }
        }
    }

    companion object {
        private val TICK = MutableStateFlow(0L)

        /**
         * A new answer, or the time has moved on (an alarm, data/BossWidget.kt bossWakeUps): draw again.
         * Its content follows the kept answer only while Glance's session runs, which ends soon.
         */
        suspend fun redraw(context: Context) {
            TICK.value = System.currentTimeMillis()
            BossWidget().updateAll(context)
        }

        /** Is a widget "Boss & Begegnung" placed? Only then the app asks the server for the boss (?boss=1). */
        suspend fun placed(context: Context): Boolean =
            runCatching { GlanceAppWidgetManager(context).getGlanceIds(BossWidget::class.java).isNotEmpty() }
                .getOrDefault(false)
    }
}

/** Android's side of the widget (manifest, res/xml/boss_widget.xml). */
class BossWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = BossWidget()

    /** The first widget was placed: ask the server soon, so its values come (?boss=1). */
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

/** B1: the boss's name with ↻, the boss on a stage, HP, hits and time, the encounter as a strip below. */
@Composable
private fun ColumnScope.Full(boss: BossCard, encounter: Encounter?, now: Long, c: KwestoColors) {
    val context = LocalContext.current
    Row(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(bossName(context, boss.key).uppercase(), GlanceModifier.defaultWeight(), style = text(c.gold, 13, bold = true), maxLines = 1)
        ReloadButton(actionRunCallback<ReloadAction>(), c)
    }
    Box(GlanceModifier.fillMaxWidth().defaultWeight().background(c.border).padding(2.dp)) {
        Box(GlanceModifier.fillMaxSize().background(c.panelLight).padding(4.dp), contentAlignment = Alignment.Center) {
            Sprite(bossSprite(boss.key), 3, c)
        }
    }
    Spacer(GlanceModifier.height(4.dp))
    Bar(context.getString(R.string.hero_hp), boss.hp, boss.hpMax, c.red, c)
    Status(boss, now, c)
    if (encounter != null) EncounterStrip(encounter, now, c)
}

@Composable
private fun ColumnScope.EncounterStrip(encounter: Encounter, now: Long, c: KwestoColors) {
    val context = LocalContext.current
    Spacer(GlanceModifier.height(5.dp))
    Box(GlanceModifier.fillMaxWidth().height(2.dp).background(c.border)) {}
    Row(
        GlanceModifier.fillMaxWidth().padding(top = 5.dp).clickable(openGame(context, "encounter")),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        encounterSprite(encounter.key, ALL_SPRITES.keys)?.let {
            Sprite(it, 1, c)
            Spacer(GlanceModifier.width(6.dp))
        }
        Text(encounterWaits(context, encounter.key), GlanceModifier.defaultWeight(), style = text(c.text, 11), maxLines = 1)
        encounter.until?.let { until ->
            val days = encounterDaysLeft(until, now)
            Text(context.resources.getQuantityString(R.plurals.boss_encounter_days, days, days), style = text(c.muted, 10), maxLines = 1)
        }
    }
}

/** One line: the boss, beside it name, HP and hits; the encounter as a small picture on the right. */
@Composable
private fun Wide(boss: BossCard, encounter: Encounter?, now: Long, c: KwestoColors) {
    val context = LocalContext.current
    Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        Sprite(bossSprite(boss.key), 2, c)
        Spacer(GlanceModifier.width(8.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(bossName(context, boss.key), style = text(c.gold, 13, bold = true), maxLines = 1)
            Bar(context.getString(R.string.hero_hp), boss.hp, boss.hpMax, c.red, c)
            Status(boss, now, c)
        }
        val picture = encounter?.let { encounterSprite(it.key, ALL_SPRITES.keys) }
        if (picture != null) {
            Spacer(GlanceModifier.width(6.dp))
            Box(GlanceModifier.clickable(openGame(context, "encounter"))) { Sprite(picture, 1, c, say = encounter?.let { encounterWaits(context, it.key) }) }
        }
    }
}

/** The tile: name, the boss as big as it fits (the encounter small in the corner), a thin bar and the hits. */
@Composable
private fun ColumnScope.Tile(boss: BossCard, encounter: Encounter?, now: Long, c: KwestoColors) {
    val context = LocalContext.current
    val size = LocalSize.current
    Text(bossName(context, boss.key), style = text(c.gold, 11, bold = true), maxLines = 1)
    Box(GlanceModifier.fillMaxWidth().defaultWeight()) {
        val name = bossSprite(boss.key)
        val rows = ALL_SPRITES.getValue(name)
        // The frame and the lines above and below take about 30 dp across and 60 dp down.
        val dot = minOf((size.width.value - 30) / rows[0].length, (size.height.value - 60) / rows.size).toInt().coerceIn(1, 5)
        Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.Center) { Sprite(name, dot, c) }
        encounter?.let { encounterSprite(it.key, ALL_SPRITES.keys) }?.let {
            Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.BottomEnd) {
                Box(GlanceModifier.clickable(openGame(context, "encounter"))) { Sprite(it, 1, c, say = encounterWaits(context, encounter.key)) }
            }
        }
    }
    Bar(null, boss.hp, boss.hpMax, c.red, c, say = barWords(context, R.string.hero_hp, boss.hp, boss.hpMax))
    Text(statusText(context, boss), style = text(statusColor(boss, c), 11, bold = boss.battleAt != null), maxLines = 1)
}

/** "3 Treffer drohen" (red) or "Keine Treffer" (green), the countdown on the right; no battle tonight: grey. */
@Composable
private fun Status(boss: BossCard, now: Long, c: KwestoColors) {
    val context = LocalContext.current
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            statusText(context, boss), GlanceModifier.defaultWeight(),
            style = text(statusColor(boss, c), 11, bold = boss.battleAt != null), maxLines = 1,
        )
        boss.battleAt?.let { Text(countdownText(context, countdown(it, now)), style = text(c.muted, 10), maxLines = 1) }
    }
}

/**
 * No boss for a while after a win, an older server or not asked yet: the way into the game ([go]) and the waiting
 * encounter, which doesn't leave with the boss. [loggedOut]: asks for a login.
 */
@Composable
private fun ColumnScope.NoBoss(layout: HeroLayout, encounter: Encounter?, now: Long, go: String, c: KwestoColors, loggedOut: Boolean = false) {
    val context = LocalContext.current
    if (layout == HeroLayout.FULL) {
        Text(context.getString(R.string.widget_boss_name).uppercase(), style = text(c.gold, 13, bold = true), maxLines = 1)
    }
    if (loggedOut) return LoggedOut(c)
    if (layout == HeroLayout.FULL) {
        Box(GlanceModifier.fillMaxWidth().defaultWeight(), contentAlignment = Alignment.Center) { Sprite("slime", 3, c) }
        GameButton(context.getString(R.string.now_open_game), go, c)
        if (encounter != null) EncounterStrip(encounter, now, c)
        return
    }
    Box(GlanceModifier.fillMaxWidth().defaultWeight()) {}
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(GlanceModifier.defaultWeight()) { GameButton(context.getString(R.string.now_open_game), go, c) }
        encounter?.let { encounterSprite(it.key, ALL_SPRITES.keys) }?.let {
            Spacer(GlanceModifier.width(6.dp))
            Box(GlanceModifier.clickable(openGame(context, "encounter"))) { Sprite(it, 1, c, say = encounterWaits(context, encounter.key)) }
        }
    }
}

private fun statusText(context: Context, boss: BossCard): String = when {
    boss.paused -> context.getString(R.string.remind_sticky_paused)   // the same words as "right now"
    boss.battleAt == null -> context.getString(R.string.boss_no_battle)
    boss.threatenedHits > 0 -> context.resources.getQuantityString(R.plurals.boss_hits, boss.threatenedHits, boss.threatenedHits)
    else -> context.getString(R.string.boss_no_hits)
}

private fun statusColor(boss: BossCard, c: KwestoColors) = when {
    boss.battleAt == null -> c.muted
    boss.threatenedHits > 0 -> c.red
    else -> c.green
}

private fun countdownText(context: Context, left: Countdown): String = when (left) {
    is Countdown.Hours -> context.getString(R.string.boss_in_hours, left.hours)
    is Countdown.Minutes -> context.getString(R.string.boss_in_minutes, left.minutes)
    Countdown.Now -> context.getString(R.string.boss_now)
}

/** The boss's name (the page's boss.<key>); a boss this app doesn't know yet: "Boss". Also for the battle report. */
internal fun bossName(context: Context, key: String): String =
    BOSS_NAMES[key]?.let(context::getString) ?: context.getString(R.string.boss_unknown)

private val BOSS_NAMES = mapOf(
    "shuffle_slime" to R.string.boss_shuffle_slime, "laundry_golem" to R.string.boss_laundry_golem,
    "dust_dragon" to R.string.boss_dust_dragon, "sock_hydra" to R.string.boss_sock_hydra,
    "grumble_ghost" to R.string.boss_grumble_ghost,
)

/** "Räuber wartet", the same words as the encounter's notification. */
private fun encounterWaits(context: Context, key: String): String =
    Notices.encounterTitle(context, key)
