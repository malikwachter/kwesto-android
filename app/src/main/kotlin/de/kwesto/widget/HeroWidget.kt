package de.kwesto.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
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
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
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
import de.kwesto.R
import de.kwesto.data.HeroCard
import de.kwesto.data.HeroCompact
import de.kwesto.data.HeroLayout
import de.kwesto.data.Settings
import de.kwesto.data.barFill
import de.kwesto.data.heroCompactOf
import de.kwesto.data.heroLayout
import de.kwesto.data.petSprite
import de.kwesto.data.schemeOrDefault
import de.kwesto.reminders.Reminding
import de.kwesto.ui.theme.KwestoColors
import de.kwesto.ui.theme.PET_SPRITES
import de.kwesto.ui.theme.SPRITES
import de.kwesto.ui.theme.SchemeColors
import de.kwesto.ui.theme.spriteColors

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
        provideContent {
            val kept by remember { settings.remindersFlow() }.collectAsState(firstKept)
            val scheme by remember { settings.schemeFlow() }.collectAsState(firstScheme)
            val compact = heroCompactOf(currentState<Preferences>()[COMPACT])
            val colors = SchemeColors.getValue(schemeOrDefault(scheme))
            val size = LocalSize.current
            val layout = heroLayout(size.width.value, size.height.value)
            val hero = kept.answer?.hero
            Frame(colors, GlanceModifier.clickable(openGame(LocalContext.current, "today"))) {
                when {
                    hero == null -> NoHero(layout, colors)
                    layout == HeroLayout.FULL -> Full(hero, colors)
                    layout == HeroLayout.WIDE -> Wide(hero, compact, colors)
                    else -> Tile(hero, compact, colors)
                }
            }
        }
    }

    companion object {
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
}

/** H2: "HERO · LV 12" with ↻, the stage with hero and pet, then HP, XP and gold. */
@Composable
private fun ColumnScope.Full(hero: HeroCard, c: KwestoColors) {
    val context = LocalContext.current
    Row(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            context.getString(R.string.hero_widget_title, hero.level), GlanceModifier.defaultWeight(),
            style = text(c.gold, 13, bold = true), maxLines = 1,
        )
        Box(GlanceModifier.background(c.border).padding(2.dp).clickable(actionRunCallback<ReloadAction>())) {
            Text("↻", GlanceModifier.background(c.panelLight).padding(horizontal = 5.dp), style = text(c.gold, 13, bold = true))
        }
    }
    Box(GlanceModifier.fillMaxWidth().defaultWeight().background(c.border).padding(2.dp)) {
        Row(
            GlanceModifier.fillMaxSize().background(c.panelLight).padding(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalAlignment = Alignment.Bottom,
        ) {
            Sprite("hero", 4, c)
            Spacer(GlanceModifier.width(10.dp))
            Sprite(petSprite(hero.pet, PET_SPRITES), 3, c, dim = hero.pet?.sad == true)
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
private fun Wide(hero: HeroCard, compact: HeroCompact, c: KwestoColors) {
    val context = LocalContext.current
    Row(GlanceModifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        CompactSprite(hero, compact, 3, c)
        Spacer(GlanceModifier.width(8.dp))
        Column(GlanceModifier.defaultWeight()) {
            LevelAndGold(hero, c)
            Bar(context.getString(R.string.hero_hp), hero.hp, hero.hpMax, c.red, c)
            Bar(context.getString(R.string.hero_xp), hero.xp, hero.xpNeeded, c.green, c)
        }
    }
}

/** H3: level and gold on top, the picture as big as it fits, two thin bars without numbers. */
@Composable
private fun ColumnScope.Tile(hero: HeroCard, compact: HeroCompact, c: KwestoColors) {
    val size = LocalSize.current
    LevelAndGold(hero, c)
    Box(GlanceModifier.fillMaxWidth().defaultWeight(), contentAlignment = Alignment.Center) {
        // The frame and the lines above and below take about 30 dp across and 60 dp down.
        val rows = SPRITES.getValue(compactName(hero, compact))
        val dot = minOf((size.width.value - 30) / rows[0].length, (size.height.value - 60) / rows.size).toInt().coerceIn(1, 6)
        CompactSprite(hero, compact, dot, c)
    }
    Bar(null, hero.hp, hero.hpMax, c.red, c)
    Bar(null, hero.xp, hero.xpNeeded, c.green, c)
}

/** An older server (no `hero`), logged out, or not asked yet: only the way into the game. */
@Composable
private fun ColumnScope.NoHero(layout: HeroLayout, c: KwestoColors) {
    val context = LocalContext.current
    if (layout == HeroLayout.FULL) {
        Text(context.getString(R.string.widget_hero_name).uppercase(), style = text(c.gold, 13, bold = true), maxLines = 1)
        Box(GlanceModifier.fillMaxWidth().defaultWeight(), contentAlignment = Alignment.Center) { Sprite("hero", 4, c) }
    } else {
        Box(GlanceModifier.fillMaxWidth().defaultWeight()) {}
    }
    GameButton(context.getString(R.string.now_open_game), "today", c)
}

@Composable
private fun LevelAndGold(hero: HeroCard, c: KwestoColors) {
    val context = LocalContext.current
    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(context.getString(R.string.hero_level, hero.level), GlanceModifier.defaultWeight(), style = text(c.gold, 13, bold = true), maxLines = 1)
        Gold(hero.gold, c)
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

/**
 * One bar: [label] in front ("HP"), the numbers behind it. Without a label (the tile) it is thin and
 * has no numbers. Glance has no boxes of any width, so the bar is Android's progress bar in a frame.
 */
@Composable
private fun Bar(label: String?, value: Int, max: Int, color: Color, c: KwestoColors) {
    Row(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        if (label != null) Text(label, GlanceModifier.width(24.dp), style = text(c.muted, 10, bold = true))
        Box(GlanceModifier.defaultWeight().background(c.border).padding(2.dp)) {
            LinearProgressIndicator(
                progress = barFill(value, max),
                modifier = GlanceModifier.fillMaxWidth().height(if (label != null) 7.dp else 5.dp),
                color = color.provider(), backgroundColor = c.night.provider(),
            )
        }
        if (label != null) {
            Text("$value/$max", GlanceModifier.padding(start = 4.dp), style = text(c.text, 10), maxLines = 1)
        }
    }
}

private fun compactName(hero: HeroCard, compact: HeroCompact): String =
    if (compact == HeroCompact.HERO) "hero" else petSprite(hero.pet, PET_SPRITES)

@Composable
private fun CompactSprite(hero: HeroCard, compact: HeroCompact, dot: Int, c: KwestoColors) {
    Sprite(compactName(hero, compact), dot, c, dim = compact == HeroCompact.PET && hero.pet?.sad == true)
}

/**
 * A pixel picture from sprites.js. Glance can't draw by itself (no Canvas in a widget), so the app
 * paints the picture into a small bitmap first: exactly [dot] dp per pixel on this screen, so the
 * launcher never has to stretch it (stretching would blur the hard pixel edges).
 */
@Composable
private fun Sprite(name: String, dot: Int, c: KwestoColors, dim: Boolean = false) {
    val rows = SPRITES.getValue(name)
    val density = LocalContext.current.resources.displayMetrics.density
    val bitmap = pixelBitmap(rows, spriteColors(c.pixelTones, dim), maxOf(1, (dot * density).toInt()))
    Image(
        ImageProvider(bitmap), contentDescription = null,
        modifier = GlanceModifier.size((rows[0].length * dot).dp, (rows.size * dot).dp),
    )
}

/** Every letter becomes a square of [dot] screen pixels in its color; "." stays see-through. */
private fun pixelBitmap(rows: List<String>, colors: Map<Char, Color>, dot: Int): Bitmap {
    val width = rows.maxOf { it.length }
    val bitmap = createBitmap(width * dot, rows.size * dot)
    val canvas = Canvas(bitmap)
    val paint = Paint()
    rows.forEachIndexed { y, row ->
        row.forEachIndexed { x, char ->
            colors[char]?.let {
                paint.color = it.toArgb()
                canvas.drawRect((x * dot).toFloat(), (y * dot).toFloat(), ((x + 1) * dot).toFloat(), ((y + 1) * dot).toFloat(), paint)
            }
        }
    }
    return bitmap
}
