package de.kwesto.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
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
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.Text
import de.kwesto.AppCapabilities
import de.kwesto.R
import de.kwesto.data.BossCard
import de.kwesto.data.Countdown
import de.kwesto.data.Encounter
import de.kwesto.data.FLAG_FRAMES
import de.kwesto.data.FLAG_HIGH
import de.kwesto.data.FLAG_MS
import de.kwesto.data.FLAG_WIDE
import de.kwesto.data.HeroLayout
import de.kwesto.data.ReminderAnswer
import de.kwesto.data.Season
import de.kwesto.data.Settings
import de.kwesto.data.arenaBossDot
import de.kwesto.data.arenaPlaces
import de.kwesto.data.arenaTurf
import de.kwesto.data.bossSprite
import de.kwesto.data.countdown
import de.kwesto.data.encounterDaysLeft
import de.kwesto.data.encounterSprite
import de.kwesto.data.heroLayout
import de.kwesto.data.landIsYours
import de.kwesto.data.schemeOrDefault
import de.kwesto.reminders.Notices
import de.kwesto.reminders.Reminding
import de.kwesto.ui.theme.ALL_SPRITES
import de.kwesto.ui.theme.ARENA_WIDE
import de.kwesto.ui.theme.FLAG_PICTURES
import de.kwesto.ui.theme.KwestoColors
import de.kwesto.ui.theme.PixelSheet
import de.kwesto.ui.theme.SchemeColors
import de.kwesto.ui.theme.arenaBitmap
import de.kwesto.ui.theme.landArena
import de.kwesto.ui.theme.meadowScale
import de.kwesto.ui.theme.nightArena
import de.kwesto.ui.theme.pixelBitmap
import de.kwesto.ui.theme.spriteColors
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The home screen widget "Boss & Begegnung" (data/BossWidget.kt): today's boss with its HP, the hits
 * tonight's battle would bring, the time to it and the waiting encounter, only to read. Look B1
 * "Arena", no moon; while there is no boss your land. Its sizes follow the widget "hero"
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
            val yours = landIsYours(kept, now)
            val go = if (yours) "today" else "battle"   // nobody to fight: the next quest brings the next boss
            Frame(colors, GlanceModifier.clickable(openGame(LocalContext.current, go))) {
                when {
                    loggedOut -> NoBoss(layout, null, now, colors, loggedOut = true)
                    answer != null && yours -> Land(layout, answer, now, colors)
                    boss == null -> NoBoss(layout, answer?.encounter, now, colors)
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
    Header(bossName(context, boss.key), c)
    // Below the box: a gap, the bar, the hits, and the encounter's strip with its small picture.
    val strip = encounter?.let { 12 + maxOf(lines(1), encounterRows(it)?.second?.toFloat() ?: 0f) } ?: 0f
    val (width, height) = arenaSize(c, HEADER + 18 * fontScale() + 4 + lines(1) + 4 + lines(1) + strip)
    BossArena(boss, width, height, 2f, GlanceModifier.fillMaxWidth().defaultWeight(), c)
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
            Sprite(it, 1f, c)
            Spacer(GlanceModifier.width(6.dp))
        }
        Text(encounterWaits(context, encounter.key), GlanceModifier.defaultWeight(), style = text(c.text, 11), maxLines = 1)
        EncounterDays(encounter, now, c)
    }
}

/** One line: the boss, beside it name, HP and hits; the encounter as a small picture on the right. */
@Composable
private fun Wide(boss: BossCard, encounter: Encounter?, now: Long, c: KwestoColors) {
    val context = LocalContext.current
    Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        // A narrow widget keeps the room for the bar.
        val (width, height) = slotSize(if (LocalSize.current.width.value < 240) 40 else 58, c)
        BossArena(boss, width, height, 1.5f, GlanceModifier.size((width + 4).dp, (height + 4).dp), c)
        Spacer(GlanceModifier.width(8.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(bossName(context, boss.key), style = text(c.gold, 13, bold = true), maxLines = 1)
            Bar(context.getString(R.string.hero_hp), boss.hp, boss.hpMax, c.red, c)
            Status(boss, now, c)
        }
        val picture = encounter?.let { encounterSprite(it.key, ALL_SPRITES.keys) }
        if (picture != null) {
            Spacer(GlanceModifier.width(6.dp))
            Box(GlanceModifier.clickable(openGame(context, "encounter"))) { Sprite(picture, 1f, c, say = encounter?.let { encounterWaits(context, it.key) }) }
        }
    }
}

/** The tile: name, the boss as big as it fits (the encounter small in the corner), a thin bar and the hits. */
@Composable
private fun ColumnScope.Tile(boss: BossCard, encounter: Encounter?, now: Long, c: KwestoColors) {
    val context = LocalContext.current
    Text(bossName(context, boss.key), style = text(c.gold, 11, bold = true), maxLines = 1)
    val (width, height) = arenaSize(c, lines(1) + 13 + lines(1))
    BossArena(boss, width, height, 3f, GlanceModifier.fillMaxWidth().defaultWeight(), c) {
        encounter?.let { encounterSprite(it.key, ALL_SPRITES.keys) }?.let {
            Box(GlanceModifier.fillMaxSize().padding(end = 2.dp, bottom = arenaTurf(height).dp), contentAlignment = Alignment.BottomEnd) {
                Box(GlanceModifier.clickable(openGame(context, "encounter"))) { Sprite(it, 1f, c, say = encounterWaits(context, encounter.key)) }
            }
        }
    }
    Bar(null, boss.hp, boss.hpMax, c.red, c, say = barWords(context, R.string.hero_hp, boss.hp, boss.hpMax))
    Text(statusText(context, boss), style = text(statusColor(boss, c), 11, bold = boss.battleAt != null), maxLines = 1)
}

/** The large look's first line: the boss's name (or your win) and ↻. */
@Composable
private fun Header(title: String, c: KwestoColors) {
    Row(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title.uppercase(), GlanceModifier.defaultWeight(), style = text(c.gold, 13, bold = true), maxLines = 1)
        ReloadButton(actionRunCallback<ReloadAction>(), c)
    }
}

/** The header's height without its line of text: ↻ with its room for the finger, and the gap below. */
private const val HEADER = 26

@Composable
private fun fontScale(): Float = LocalContext.current.resources.configuration.fontScale

/** About how high [count] lines of small text are, in dp. */
@Composable
private fun lines(count: Int): Float = 15f * count * fontScale()

/** The room inside the box, in whole dp, when [others] dp of the window's height are taken. Only about right, see [Arena]. */
@Composable
private fun arenaSize(c: KwestoColors, others: Float): Pair<Int, Int> {
    val size = LocalSize.current
    val frame = 2 * framePadding(c).value + 4
    return (size.width.value - frame).toInt().coerceAtLeast(20) to (size.height.value - frame - others).toInt().coerceAtLeast(20)
}

/** The same for the box at the left of the one-line look, [wide] dp with its line. */
@Composable
private fun slotSize(wide: Int, c: KwestoColors): Pair<Int, Int> =
    wide - 4 to (LocalSize.current.height.value - 2 * framePadding(c).value).toInt().coerceIn(24, 58) - 4

/**
 * The box with its [picture] from edge to edge, as the [bitmap] for this screen. The height around it is only an estimate, so the picture stands on the
 * lower edge and keeps its own height (else the launcher would stretch it); what is left above is sky, in the
 * picture's color there.
 */
@Composable
private fun Arena(picture: PixelSheet, bitmap: Bitmap, modifier: GlanceModifier, c: KwestoColors, content: @Composable () -> Unit = {}) {
    Box(modifier.background(c.border).padding(2.dp)) {
        Box(GlanceModifier.fillMaxSize().background(Color(picture[0, 0])), contentAlignment = Alignment.BottomStart) {
            Image(ImageProvider(bitmap), null, GlanceModifier.fillMaxWidth().height(picture.height.dp), contentScale = ContentScale.FillBounds)
            content()
        }
    }
}

/** How many screen pixels a dp gets in a box of this size. */
@Composable
private fun arenaScale(width: Int, height: Int): Float =
    meadowScale(width.toFloat(), height.toFloat(), LocalContext.current.resources.displayMetrics.density)

/** The boss in his night, as on the quest page. His name stands beside it, so the picture needs no words. */
@Composable
private fun BossArena(boss: BossCard, width: Int, height: Int, most: Float, modifier: GlanceModifier, c: KwestoColors, content: @Composable () -> Unit = {}) {
    val name = bossSprite(boss.key)
    val rows = ALL_SPRITES.getValue(name)
    val scale = arenaScale(width, height)
    val dot = arenaBossDot(width, height, rows[0].length, rows.size, most, scale)
    val night = nightArena(width, height, name, (rows[0].length * dot / scale).roundToInt(), c.pixelTones)
    Arena(night, arenaBitmap(night, scale, name, dot, c.pixelTones), modifier, c, content)
}

/** Your land with the flag, and the waiting encounter on it: a tap on it opens its card. */
@Composable
private fun LandArena(answer: ReminderAnswer, width: Int, height: Int, small: Boolean, modifier: GlanceModifier, c: KwestoColors) {
    val context = LocalContext.current
    val visitor = answer.encounter
    val places = arenaPlaces(width, height, small, visitor?.let(::encounterRows))
    val turf = arenaTurf(height).dp
    val land = landArena(width, height, answer.calendar?.season ?: Season.SPRING, places, c.pixelTones)
    Arena(land, arenaBitmap(land, arenaScale(width, height)), modifier, c) {
        Box(GlanceModifier.fillMaxSize().padding(start = places.flagAt.dp, bottom = turf), contentAlignment = Alignment.BottomStart) {
            val pixels = maxOf(1, (places.flagDot * context.resources.displayMetrics.density).toInt())
            val pictures = FLAG_PICTURES.map { pixelBitmap(it, spriteColors(c.pixelTones), pixels) }
            AndroidRemoteViews(
                if (calm()) flipper(context, pictures.take(1), 0) else flipper(context, FLAG_FRAMES.map(pictures::get), FLAG_MS),
                GlanceModifier.size((FLAG_WIDE * places.flagDot).dp, (FLAG_HIGH * places.flagDot).dp),
            )
        }
        if (visitor != null && places.visitorAt != null) {
            Box(GlanceModifier.fillMaxSize().padding(start = places.visitorAt.dp, bottom = turf), contentAlignment = Alignment.BottomStart) {
                Box(GlanceModifier.clickable(openGame(context, "encounter")).say(encounterWaits(context, visitor.key))) {
                    encounterSprite(visitor.key, ALL_SPRITES.keys)?.let { Sprite(it, places.visitorDot.toFloat(), c) }
                }
            }
        }
    }
}

/** Columns and rows of an encounter's picture, null for one this app doesn't know yet. */
private fun encounterRows(encounter: Encounter): Pair<Int, Int>? =
    encounterSprite(encounter.key, ALL_SPRITES.keys)?.let { ALL_SPRITES.getValue(it) }?.let { it[0].length to it.size }

/** No boss: just beaten, or a new game's first day. All the land is yours, in the three sizes. */
@Composable
private fun ColumnScope.Land(layout: HeroLayout, answer: ReminderAnswer, now: Long, c: KwestoColors) {
    val context = LocalContext.current
    val firstDay = answer.firstDay == true
    val won = context.getString(R.string.stage_won)
    val first = context.getString(R.string.stage_first_day)
    val waits = answer.encounter?.let { encounterWaits(context, it.key) }
    when (layout) {
        HeroLayout.FULL -> {
            Header(if (firstDay) context.getString(R.string.widget_boss_name) else won, c)
            val below = (if (firstDay) 2 else 0) + (if (waits != null) 1 else 0)
            val (width, height) = arenaSize(c, HEADER + 18 * fontScale() + (if (below > 0) 4 else 0) + lines(below))
            LandArena(answer, width, height, small = false, GlanceModifier.fillMaxWidth().defaultWeight(), c)
            if (below > 0) Spacer(GlanceModifier.height(4.dp))
            if (firstDay) Text(first, style = text(c.text, 11), maxLines = 2)
            if (waits != null) Row(GlanceModifier.fillMaxWidth().clickable(openGame(context, "encounter")), verticalAlignment = Alignment.CenterVertically) {
                Text(waits, GlanceModifier.defaultWeight(), style = text(c.text, 11), maxLines = 1)
                EncounterDays(answer.encounter, now, c)
            }
        }
        HeroLayout.WIDE -> Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            val (width, height) = slotSize(if (answer.encounter?.let(::encounterRows) != null) 84 else 58, c)
            LandArena(answer, width, height, small = true, GlanceModifier.size((width + 4).dp, (height + 4).dp), c)
            Spacer(GlanceModifier.width(8.dp))
            Column(GlanceModifier.defaultWeight()) {
                if (firstDay) Text(first, style = text(c.text, 11), maxLines = if (waits == null) 4 else 3)
                else Text(won, style = text(c.gold, 13, bold = true), maxLines = 1)
                if (waits != null) Text(waits, GlanceModifier.clickable(openGame(context, "encounter")), style = text(c.text, 11), maxLines = if (firstDay) 1 else 2)
            }
        }
        HeroLayout.TILE -> {
            Text(if (firstDay) context.getString(R.string.stage_first_day_short) else won, style = text(c.gold, 11, bold = true), maxLines = 1)
            val (width, height) = arenaSize(c, lines(1))
            LandArena(answer, width, height, small = width < ARENA_WIDE, GlanceModifier.fillMaxWidth().defaultWeight(), c)
        }
    }
}

/** "2 more days", as long as it is known. */
@Composable
private fun EncounterDays(encounter: Encounter, now: Long, c: KwestoColors) {
    val until = encounter.until ?: return
    val days = encounterDaysLeft(until, now)
    Text(LocalContext.current.resources.getQuantityString(R.plurals.boss_encounter_days, days, days), style = text(c.muted, 10), maxLines = 1)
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

/** An older server (no `boss`), not asked yet, or a new day without an answer: the way into the game and the waiting encounter. [loggedOut]: asks for a login. */
@Composable
private fun ColumnScope.NoBoss(layout: HeroLayout, encounter: Encounter?, now: Long, c: KwestoColors, loggedOut: Boolean = false) {
    val context = LocalContext.current
    if (layout == HeroLayout.FULL) {
        Text(context.getString(R.string.widget_boss_name).uppercase(), style = text(c.gold, 13, bold = true), maxLines = 1)
    }
    if (loggedOut) return LoggedOut(c)
    if (layout == HeroLayout.FULL) {
        Box(GlanceModifier.fillMaxWidth().defaultWeight(), contentAlignment = Alignment.Center) { Sprite("slime", 1.8f, c) }
        GameButton(context.getString(R.string.now_open_game), "battle", c)
        if (encounter != null) EncounterStrip(encounter, now, c)
        return
    }
    Box(GlanceModifier.fillMaxWidth().defaultWeight()) {}
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(GlanceModifier.defaultWeight()) { GameButton(context.getString(R.string.now_open_game), "battle", c) }
        encounter?.let { encounterSprite(it.key, ALL_SPRITES.keys) }?.let {
            Spacer(GlanceModifier.width(6.dp))
            Box(GlanceModifier.clickable(openGame(context, "encounter"))) { Sprite(it, 1f, c, say = encounterWaits(context, encounter.key)) }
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
    "dish_kraken" to R.string.boss_dish_kraken, "snooze_clock" to R.string.boss_snooze_clock,
    "cable_spider" to R.string.boss_cable_spider, "bin_troll" to R.string.boss_bin_troll,
    "couch_ogre" to R.string.boss_couch_ogre, "mail_mimic" to R.string.boss_mail_mimic,
    "crumb_king" to R.string.boss_crumb_king, "doomscroll_eye" to R.string.boss_doomscroll_eye,
    "thirsty_plant" to R.string.boss_thirsty_plant, "grumble_ghost" to R.string.boss_grumble_ghost,
)

/** "Räuber wartet", the same words as the encounter's notification. */
private fun encounterWaits(context: Context, key: String): String =
    Notices.encounterTitle(context, key)
