package de.kwesto.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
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
import androidx.glance.currentState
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
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.Text
import de.kwesto.AppCapabilities
import de.kwesto.R
import de.kwesto.data.HeroCard
import de.kwesto.data.HeroCompact
import de.kwesto.data.HeroLayout
import de.kwesto.data.PetAge
import de.kwesto.data.PhaseKind
import de.kwesto.data.PhaseShown
import de.kwesto.data.Settings
import de.kwesto.data.heroCompactOf
import de.kwesto.data.heroLayout
import de.kwesto.data.heroNow
import de.kwesto.data.pausedNow
import de.kwesto.data.petGrey
import de.kwesto.data.petLook
import de.kwesto.data.schemeOrDefault
import de.kwesto.data.shownAt
import de.kwesto.reminders.Reminding
import de.kwesto.ui.theme.ALL_SPRITES
import de.kwesto.ui.theme.KwestoColors
import de.kwesto.ui.theme.PET_SPRITES
import de.kwesto.ui.theme.PHASE_SPRITES
import de.kwesto.ui.theme.SchemeColors
import de.kwesto.ui.theme.pixelBitmap

/**
 * The home screen widget "hero" (data/HeroWidget.kt): level, HP, XP, gold and the pet, only to read.
 * Its look follows its size (SizeMode.Exact: Glance tells it the real size): big = hero and pet with
 * the bars, low = one line, small = a tile. The small looks show the pet or the hero, as chosen in
 * the widget's own settings (HeroWidgetSettings.kt), kept in Glance's state of this one widget.
 * It redraws by itself when the kept answer, the scheme or its setting changes.
 */
class HeroWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    // Every placed widget has its own little store (its setting "pet or hero").
    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val settings = Settings(context)
        val firstKept = settings.loadReminders()
        val firstScheme = settings.loadScheme()
        val loggedOut = loggedOut(context)
        provideContent {
            val kept by remember { settings.remindersFlow() }.collectAsState(firstKept)
            val scheme by remember { settings.schemeFlow() }.collectAsState(firstScheme)
            val compact = heroCompactOf(currentState<Preferences>()[COMPACT])
            val colors = SchemeColors.getValue(schemeOrDefault(scheme))
            val size = LocalSize.current
            val layout = heroLayout(size.width.value, size.height.value)
            val now = System.currentTimeMillis()
            val hero = heroNow(kept, now)
            val paused = pausedNow(kept, now)   // the "PAUSE" tag (draft H1)
            val phase = kept.answer?.phase?.shownAt(now)   // rest or boost time, the chip (draft W1)
            Frame(colors, GlanceModifier.clickable(openGame(LocalContext.current, "today"))) {
                when {
                    loggedOut -> NoHero(layout, colors, loggedOut = true)
                    hero == null -> NoHero(layout, colors)
                    layout == HeroLayout.FULL -> Full(hero, paused, phase, colors)
                    layout == HeroLayout.WIDE -> Wide(hero, compact, paused, phase, colors)
                    else -> Tile(hero, compact, paused, phase, colors)
                }
            }
        }
    }

    companion object {
        /**
         * A new answer is kept: draw again. Its content follows the kept answer only while Glance's
         * session runs; that ends soon after a redraw, so without this the widget kept old values.
         */
        suspend fun redraw(context: Context) = HeroWidget().updateAll(context)

        /** The widget's setting: which picture the small looks show (HeroCompact's name). */
        val COMPACT = stringPreferencesKey("compact")

        /** Is a widget "hero" placed? Only then the app asks the server for its values (?hero=1). */
        suspend fun placed(context: Context): Boolean =
            runCatching { GlanceAppWidgetManager(context).getGlanceIds(HeroWidget::class.java).isNotEmpty() }
                .getOrDefault(false)
    }
}

/** Android's side of the widget (manifest, res/xml/hero_widget.xml). */
class HeroWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = HeroWidget()

    /** The first widget was placed: ask the server soon, so its values come (?hero=1). */
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Reminding.soon(context)
    }

    /** Placed (also each further one) or updated: the page's ⚙ "App" may show it as placed now. */
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        AppCapabilities.widgetsChanged()
    }

    /** Removed: the page's ⚙ "App" offers "Add" again once the last one is gone. */
    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        AppCapabilities.widgetsChanged()
    }
}

/** A pet's pixels beside the hero's 3 dp: finer, in the page's proportion (3 to 5 in the battle). */
private const val PET_DOT = 1.8f

/** H2: "HERO · LV 12" with ↻, the stage with hero and pet, then HP, XP and gold. */
@Composable
private fun ColumnScope.Full(hero: HeroCard, paused: Boolean, phase: PhaseShown?, c: KwestoColors) {
    val context = LocalContext.current
    Row(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            context.getString(R.string.hero_widget_title, hero.level), GlanceModifier.defaultWeight(),
            style = text(c.gold, 13, bold = true), maxLines = 1,
        )
        if (paused) {
            PauseTag(c)
            Spacer(GlanceModifier.width(6.dp))
        }
        if (phase != null) {   // with a pause too: the big look has room for both
            PhaseChip(phase, c)
            Spacer(GlanceModifier.width(6.dp))
        }
        ReloadButton(actionRunCallback<ReloadAction>(), c)
    }
    Box(GlanceModifier.fillMaxWidth().defaultWeight().background(c.border).padding(2.dp)) {
        Row(
            GlanceModifier.fillMaxSize().background(c.panelLight).padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.Bottom,
        ) {
            Sprite("hero", 3f, c)
            Spacer(GlanceModifier.width(10.dp))
            Sprite(petLook(hero.pet, PET_SPRITES, hero.egg), PET_DOT, c, dim = petGrey(hero.pet), say = hero.pet?.name)
        }
    }
    Spacer(GlanceModifier.height(4.dp))
    Bar(context.getString(R.string.hero_hp), hero.hp, hero.hpMax, c.red, c)
    Bar(context.getString(R.string.hero_xp), hero.xp, hero.xpNeeded, c.green, c)
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(context.getString(R.string.hero_gold), GlanceModifier.defaultWeight(), style = text(c.muted, 11))
        Gold(hero.gold, c)
    }
}

/** H1: one picture, beside it level and gold, then HP and XP with numbers. */
@Composable
private fun Wide(hero: HeroCard, compact: HeroCompact, paused: Boolean, phase: PhaseShown?, c: KwestoColors) {
    val context = LocalContext.current
    Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        CompactSprite(hero, compact, if (compact == HeroCompact.HERO) 2f else PET_DOT, c)   // the hero is taller than a pet
        Spacer(GlanceModifier.width(8.dp))
        Column(GlanceModifier.defaultWeight()) {
            LevelAndGold(hero, paused, phase, c)
            Bar(context.getString(R.string.hero_hp), hero.hp, hero.hpMax, c.red, c)
            Bar(context.getString(R.string.hero_xp), hero.xp, hero.xpNeeded, c.green, c)
        }
    }
}

/** H3: level and gold on top, the picture as big as it fits, two thin bars without numbers. */
@Composable
private fun ColumnScope.Tile(hero: HeroCard, compact: HeroCompact, paused: Boolean, phase: PhaseShown?, c: KwestoColors) {
    val size = LocalSize.current
    LevelAndGold(hero, paused, phase, c)
    Box(GlanceModifier.fillMaxWidth().defaultWeight(), contentAlignment = Alignment.Center) {
        // The frame and the lines above and below take about 30 dp across and 60 dp down.
        // A baby gets the pixels a grown one would have here, else it would be as big as that.
        val sized = if (hero.pet?.age == PetAge.BABY) hero.copy(pet = hero.pet.copy(age = PetAge.GROWN)) else hero
        val rows = ALL_SPRITES.getValue(compactName(sized, compact))
        val most = if (compact == HeroCompact.HERO) 6f else 2 * PET_DOT
        val dot = minOf((size.width.value - 30) / rows[0].length, (size.height.value - 60) / rows.size).coerceIn(most / 6, most)
        CompactSprite(hero, compact, wholePixels(dot, LocalContext.current.resources.displayMetrics.density), c)
    }
    val context = LocalContext.current
    Bar(null, hero.hp, hero.hpMax, c.red, c, say = barWords(context, R.string.hero_hp, hero.hp, hero.hpMax))
    Bar(null, hero.xp, hero.xpNeeded, c.green, c, say = barWords(context, R.string.hero_xp, hero.xp, hero.xpNeeded))
}

/** An older server (no `hero`) or not asked yet: only the way into the game. [loggedOut]: asks for a login. */
@Composable
private fun ColumnScope.NoHero(layout: HeroLayout, c: KwestoColors, loggedOut: Boolean = false) {
    val context = LocalContext.current
    if (layout == HeroLayout.FULL) {
        Text(context.getString(R.string.widget_hero_name).uppercase(), style = text(c.gold, 13, bold = true), maxLines = 1)
    }
    if (loggedOut) return LoggedOut(c)
    if (layout == HeroLayout.FULL) {
        Box(GlanceModifier.fillMaxWidth().defaultWeight(), contentAlignment = Alignment.Center) { Sprite("hero", 3f, c) }
    } else {
        Box(GlanceModifier.fillMaxWidth().defaultWeight()) {}
    }
    GameButton(context.getString(R.string.now_open_game), "today", c)
}

@Composable
private fun LevelAndGold(hero: HeroCard, paused: Boolean, phase: PhaseShown?, c: KwestoColors) {
    val context = LocalContext.current
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(context.getString(R.string.hero_level, hero.level), GlanceModifier.defaultWeight(), style = text(c.gold, 13, bold = true), maxLines = 1)
        // Small looks: a tag takes the gold's place; on a pause day only "PAUSE" (no battle today anyway).
        when {
            paused -> PauseTag(c)
            phase != null -> PhaseChip(phase, c)
            else -> Gold(hero.gold, c)
        }
    }
}

/** "PAUSE" on a pause day (draft H1): grey, framed. */
@Composable
private fun PauseTag(c: KwestoColors) {
    Box(GlanceModifier.background(c.border).padding(2.dp)) {
        Text(
            LocalContext.current.getString(R.string.hero_pause_tag),
            GlanceModifier.background(c.muted).padding(horizontal = 4.dp),
            style = text(c.night, 9, bold = true), maxLines = 1,
        )
    }
}

/**
 * Rest or boost time (draft W1): the page header's chip,
 * the shield on jade or the bolt on gold, then the days left. Jade and gold are the scheme's green and gold.
 */
@Composable
private fun PhaseChip(phase: PhaseShown, c: KwestoColors) {
    val context = LocalContext.current
    val rest = phase.kind == PhaseKind.REST
    val rows = PHASE_SPRITES.getValue(if (rest) "phase_rest" else "phase_boost")
    val dot = maxOf(1, context.resources.displayMetrics.density.toInt())   // 1 dp per pixel: as tall as the text
    val icon = pixelBitmap(rows, mapOf('x' to c.ink), dot)
    Box(GlanceModifier.background(c.border).padding(2.dp)) {
        Row(GlanceModifier.background(if (rest) c.green else c.gold).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(
                ImageProvider(icon), contentDescription = context.getString(if (rest) R.string.phase_rest else R.string.phase_boost),
                modifier = GlanceModifier.size(rows[0].length.dp, rows.size.dp),
            )
            Spacer(GlanceModifier.width(3.dp))
            Text(context.getString(R.string.phase_days_short, phase.days), style = text(c.ink, 9, bold = true), maxLines = 1)
        }
    }
}

/** Gold, in red with its minus while it is a debt (like the game's arcade line). */
@Composable
private fun Gold(gold: Int, c: KwestoColors) {
    Text(
        LocalContext.current.getString(R.string.hero_gold_value, gold),
        style = text(if (gold < 0) c.red else c.gold, 12, bold = true), maxLines = 1,
    )
}

private fun compactName(hero: HeroCard, compact: HeroCompact): String =
    if (compact == HeroCompact.HERO) "hero" else petLook(hero.pet, PET_SPRITES, hero.egg)

@Composable
private fun CompactSprite(hero: HeroCard, compact: HeroCompact, dot: Float, c: KwestoColors) {
    // The pet by its name; the hero needs no words (the level beside it says whose it is).
    Sprite(compactName(hero, compact), dot, c, dim = compact == HeroCompact.PET && petGrey(hero.pet), say = if (compact == HeroCompact.PET) hero.pet?.name else null)
}
