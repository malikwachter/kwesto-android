package de.kwesto.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.LinearProgressIndicator
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.background
import androidx.glance.color.ColorProvider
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
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import de.kwesto.AppShortcuts
import de.kwesto.R
import de.kwesto.data.Settings
import de.kwesto.data.barFill
import de.kwesto.ui.theme.ALL_SPRITES
import de.kwesto.ui.theme.KwestoColors
import de.kwesto.ui.theme.SchemeShape
import de.kwesto.ui.theme.pixelBitmap
import de.kwesto.ui.theme.spriteColors
import de.kwesto.ui.web.SessionCookie
import kotlin.math.roundToInt

/*
 * The look the home screen widgets share ("right now", "hero", "Boss & Begegnung"): the window in the
 * scheme's shape, the text style, a tap that opens the game, the bars and the pixel pictures.
 */

/** Glance takes colors as providers (day and night): the scheme is the account's, so both the same. */
internal fun Color.provider() = ColorProvider(day = this, night = this)

internal fun text(color: Color, size: Int = 13, bold: Boolean = false, align: TextAlign = TextAlign.Start) = TextStyle(
    color = color.provider(), fontSize = size.sp, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
    fontFamily = FontFamily.Monospace, textAlign = align,
)

internal fun openGame(context: Context, go: String): Action = actionStartActivity(AppShortcuts.innerJumpIntent(context, go))

/**
 * Is the app logged out (no server chosen, or no login cookie)? Then the widgets ask for a login
 * instead of an empty frame (draft L1). Asked each time a widget draws: Reminding redraws them all
 * after logging in and out.
 */
internal suspend fun loggedOut(context: Context): Boolean {
    val account = Settings(context).accounts().current ?: return true
    return runCatching { SessionCookie.header(account) }.getOrNull() == null
}

/** Logged out (draft L1): "Not logged in" in the middle, the button "Log in" (the app opens its login). */
@Composable
internal fun ColumnScope.LoggedOut(c: KwestoColors) {
    val context = LocalContext.current
    Box(GlanceModifier.fillMaxWidth().defaultWeight(), contentAlignment = Alignment.Center) {
        Text(context.getString(R.string.widget_logged_out), style = text(c.muted, 13, align = TextAlign.Center))
    }
    GameButton(context.getString(R.string.widget_log_in), "today", c)
}

/** Words for TalkBack on a part that has none of its own (a symbol, a picture, a bar without numbers). */
internal fun GlanceModifier.say(words: String?): GlanceModifier =
    if (words == null) this else semantics { contentDescription = words }

/**
 * ↻ in a widget's header: [action] asks the server again. TalkBack says "Refresh" (the arrow alone
 * means nothing read aloud).
 */
@Composable
internal fun ReloadButton(action: Action, c: KwestoColors) {
    val context = LocalContext.current
    // The tappable area reaches around the visible button (36 dp, draft "tap areas" V2): it looks the same.
    Box(GlanceModifier.padding(start = 14.dp, top = 8.dp, bottom = 8.dp).clickable(action).say(context.getString(R.string.widget_refresh))) {
        Box(GlanceModifier.background(c.border).padding(2.dp)) {
            Text("↻", GlanceModifier.background(c.panelLight).padding(horizontal = 5.dp), style = text(c.gold, 13, bold = true))
        }
    }
}

/** "HP 37/50": a bar read aloud, also the thin ones without numbers. */
internal fun barWords(context: Context, label: Int, value: Int, max: Int): String = "${context.getString(label)} $value/$max"

/** A gold button that opens the game at the jump [go]. */
@Composable
internal fun GameButton(label: String, go: String, c: KwestoColors) {
    val context = LocalContext.current
    Box(GlanceModifier.fillMaxWidth().background(c.border).padding(2.dp).clickable(openGame(context, go))) {
        Text(
            label, GlanceModifier.fillMaxWidth().background(c.gold).padding(5.dp),
            style = text(c.ink, 13, bold = true, align = TextAlign.Center),
        )
    }
}

/**
 * The widget's corners, cut in pixel steps (draft C1): launchers round every widget off, which sliced
 * through a square frame. Each pair is how far one box stays away from the sides and from top and
 * bottom (dp); together the boxes make the stepped shape, just inside a rounding of 16 dp (the most
 * Android's own launcher cuts off).
 */
private val CORNER_STEPS = listOf(12.dp to 0.dp, 4.dp to 4.dp, 0.dp to 12.dp)

/** A filled area with stepped corners, [inset] smaller on every side: a smaller one on top leaves a line around it. */
@Composable
private fun SteppedArea(color: Color, inset: Dp) {
    CORNER_STEPS.forEach { (side, top) ->
        // The outer box only keeps the distance: in Glance a box's own background also fills its padding.
        Box(GlanceModifier.fillMaxSize().padding(horizontal = inset + side, vertical = inset + top)) {
            Box(GlanceModifier.fillMaxSize().background(color)) {}
        }
    }
}

private fun frameWidth(c: KwestoColors): Dp = when (c.shape) {
    SchemeShape.STANDARD -> 3.dp
    SchemeShape.KOHLE -> 1.dp
    else -> 2.dp
}

/** The frame from outside to inside: each line's color and thickness in dp. Siegel has a second line inside, like style.css's outline with a gap. */
internal fun frameRings(c: KwestoColors): List<Pair<Color, Int>> {
    val edge = if (c.shape in setOf(SchemeShape.KOHLE, SchemeShape.ARCADE, SchemeShape.VERLIES)) c.frame else c.border
    val line = edge to frameWidth(c).value.toInt()
    return if (c.shape == SchemeShape.SIEGEL) listOf(line, c.panel to 2, c.border to 1) else listOf(line)
}

/** From the widget's edge to its content: far enough in to stay clear of the corners' steps. */
internal fun framePadding(c: KwestoColors): Dp = frameWidth(c) + if (c.shape == SchemeShape.SIEGEL) 10.dp else 8.dp

/**
 * The widget's window in the scheme's shape, without shadows or dotted lines (a widget can't draw
 * real ones, and in a corner the launcher cuts a hard one): stepped areas on top of each other.
 * Standard: a thick frame; Siegel: a double line; Kohle, Arcade, Verlies: a thin line in the scheme's
 * frame color; Rubin, Handheld: a thinner frame. [modifier]: for the whole window, e.g. a tap.
 */
@Composable
internal fun Frame(c: KwestoColors, modifier: GlanceModifier = GlanceModifier, content: @Composable ColumnScope.() -> Unit) {
    val rings = frameRings(c)
    Box(GlanceModifier.fillMaxSize().then(modifier)) {
        // Each layer in a box of its own: Glance allows at most 10 children in one.
        rings.forEachIndexed { i, (color, _) ->
            Box(GlanceModifier.fillMaxSize()) { SteppedArea(color, rings.take(i).sumOf { it.second }.dp) }
        }
        Box(GlanceModifier.fillMaxSize()) { SteppedArea(c.panel, rings.sumOf { it.second }.dp) }
        Column(GlanceModifier.fillMaxSize().padding(framePadding(c))) { content() }
    }
}

/**
 * One bar: [label] in front ("HP"), the numbers behind it. Without a label (the tile) it is thin and
 * has no numbers. Glance has no boxes of any width, so the bar is Android's progress bar in a frame.
 */
@Composable
internal fun Bar(label: String?, value: Int, max: Int, color: Color, c: KwestoColors, say: String? = null) {
    // A thin bar has no words of its own: [say] ("HP 37/50") is what TalkBack reads.
    Row(GlanceModifier.fillMaxWidth().padding(vertical = 2.dp).say(say), verticalAlignment = Alignment.CenterVertically) {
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

/**
 * A pixel picture from sprites.js. Glance can't draw by itself (no Canvas in a widget), so the app
 * paints the picture into a small bitmap first: about [dot] dp per pixel, but whole pixels of this screen, so
 * the launcher never has to stretch it (stretching would blur the hard pixel edges).
 */
@Composable
internal fun Sprite(name: String, dot: Float, c: KwestoColors, dim: Boolean = false, say: String? = null) {
    val rows = ALL_SPRITES.getValue(name)
    val density = LocalContext.current.resources.displayMetrics.density
    val bitmap = pixelBitmap(rows, spriteColors(c.pixelTones, dim, name), maxOf(1, (dot * density).roundToInt()))
    Image(
        ImageProvider(bitmap), contentDescription = say,   // null: only decoration, the words are beside it
        modifier = GlanceModifier.size((bitmap.width / density).dp, (bitmap.height / density).dp),
    )
}

/** At most [dot] dp, but a whole number of this screen's pixels: for a picture that must fit into its place. */
internal fun wholePixels(dot: Float, density: Float): Float = maxOf(1, (dot * density).toInt()) / density
