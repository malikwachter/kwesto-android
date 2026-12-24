package de.kwesto.ui.theme

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The page's hard shadow: the same shape again, moved down and right, no blur. */
fun Modifier.pixelShadow(color: Color, offset: Dp = Pixel.shadow): Modifier = drawBehind {
    val o = offset.toPx()
    drawRect(color, topLeft = Offset(o, o), size = size)
}

/** Arcade's neon light around a frame: a few fading lines outside it (the page uses a blurred box-shadow). */
fun Modifier.neonGlow(color: Color): Modifier = drawBehind {
    for (i in 1..4) {
        val g = i * 1.5.dp.toPx()
        drawRect(
            color.copy(alpha = 0.4f / i), topLeft = Offset(-g, -g),
            size = Size(size.width + 2 * g, size.height + 2 * g), style = Stroke(1.5.dp.toPx()),
        )
    }
}

/** Siegel's second line: 1 dp, 2 dp outside the frame (the page's outline with outline-offset). */
fun Modifier.outerLine(color: Color): Modifier = drawBehind {
    val o = 2.5.dp.toPx()
    drawRect(color, topLeft = Offset(-o, -o), size = Size(size.width + 2 * o, size.height + 2 * o), style = Stroke(1.dp.toPx()))
}

/** A card's frame and surface in the scheme's shape (style.css: `.card` and the html[data-theme] rules). */
fun Modifier.pixelFrame(c: KwestoColors): Modifier = when (c.shape) {
    SchemeShape.STANDARD -> pixelShadow(c.border).background(c.panel).border(Pixel.frame, c.border)
    // An outer dark line, the frame itself in the lighter panel color.
    SchemeShape.RUBIN -> background(c.panel).border(2.dp, c.border).padding(2.dp).border(Pixel.frame, c.panelLight)
    // A menu window: dark edge, light frame, dark inner line, lighter at the top.
    SchemeShape.VERLIES -> border(2.dp, c.border, RoundedCornerShape(6.dp)).padding(2.dp)
        .background(Brush.verticalGradient(listOf(c.panelLight, c.panel)), RoundedCornerShape(4.dp))
        .border(2.dp, c.frame, RoundedCornerShape(4.dp)).padding(2.dp).border(1.dp, c.border)
    SchemeShape.ARCADE -> neonGlow(c.frame).background(c.panel).border(2.dp, c.frame)
    SchemeShape.HANDHELD -> background(c.panel).border(2.dp, c.border)
    SchemeShape.SIEGEL -> outerLine(c.border).background(c.panel).border(2.dp, c.border)
    SchemeShape.KOHLE -> background(c.panel).border(1.dp, c.frame)
}

/** A card like the page's `.card`, in the scheme's shape ([pixelFrame]). */
@Composable
fun PixelCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.pixelFrame(Kwesto.colors).padding(20.dp), content = content)
}

/**
 * A button like the page's `.btn`: bold capitals; gold by default (the main action), [color] for
 * others. Its shape follows the scheme: standard = frame and hard shadow, pressed it sinks into the
 * shadow; Rubin = beveled key; Verlies = a menu line with ▶; Arcade = neon outline; Handheld = small
 * shadow; Kohle = thin line.
 */
@Composable
fun PixelButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color = Kwesto.colors.gold,
    textColor: Color = Kwesto.colors.ink,
) {
    val c = Kwesto.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val down = pressed && enabled
    val shadow = when (c.shape) {
        SchemeShape.STANDARD, SchemeShape.SIEGEL -> Pixel.shadow
        SchemeShape.HANDHELD -> 2.dp
        else -> 0.dp
    }
    val sink = if (down && shadow > 0.dp) shadow - 1.dp else 0.dp
    val fill = if (enabled) color else c.panelLight
    val look = when (c.shape) {
        SchemeShape.VERLIES -> Modifier
        SchemeShape.ARCADE -> Modifier.neonGlow(if (enabled) color else c.muted).background(c.night)
            .border(2.dp, if (enabled) color else c.muted)
        SchemeShape.KOHLE -> Modifier.background(fill).border(1.dp, c.frame)
        SchemeShape.RUBIN -> Modifier.background(fill).bevel(down).border(Pixel.frame, c.border)
        else -> Modifier.pixelShadow(c.border, if (down) 1.dp else shadow).background(fill).border(Pixel.frame, c.border)
    }
    val label = when {
        !enabled -> c.muted
        c.shape == SchemeShape.VERLIES -> if (color == c.red) c.red else if (down) c.gold else c.text
        c.shape == SchemeShape.ARCADE -> color
        else -> textColor
    }
    Box(
        modifier
            .offset(sink, sink)
            .then(look)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = if (c.shape == SchemeShape.VERLIES) Alignment.CenterStart else Alignment.Center,
    ) {
        Text(
            buildAnnotatedString {
                // Verlies: the main action carries the menu arrow, like the page's ".btn::before".
                if (c.shape == SchemeShape.VERLIES && color == c.gold) withStyle(SpanStyle(color = c.gold)) { append("▶ ") }
                append(text.uppercase())
            },
            style = MaterialTheme.typography.labelLarge,
            color = label,
        )
    }
}

/** Rubin's key bevel: light at the top and left, dark at the bottom and right; pressed, the other way round. */
private fun Modifier.bevel(pressed: Boolean): Modifier = drawBehind {
    val w = 2.dp.toPx()
    val inset = Pixel.frame.toPx()
    val light = Color.White.copy(alpha = 0.28f)
    val dark = Color.Black.copy(alpha = 0.35f)
    val (topLeft, bottomRight) = if (pressed) dark to light else light to dark
    val inner = Size(size.width - 2 * inset, size.height - 2 * inset)
    drawRect(topLeft, Offset(inset, inset), Size(inner.width, w))
    drawRect(topLeft, Offset(inset, inset), Size(w, inner.height))
    drawRect(bottomRight, Offset(inset, size.height - inset - w), Size(inner.width, w))
    drawRect(bottomRight, Offset(size.width - inset - w, inset), Size(w, inner.height))
}

/** A small text link in gold, like the page's links (imprint, "change"). */
@Composable
fun PixelLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier
            .clickable(role = Role.Button, onClick = onClick)
            // About 48 dp tall to tap, the text looks the same (draft "tap areas" V2).
            .padding(horizontal = 6.dp, vertical = 14.dp),
        style = MaterialTheme.typography.labelMedium,
        color = Kwesto.colors.gold,
    )
}

/**
 * Pixel art from rows of letters, like the server's sprites: every letter is one square in the
 * color [palette] gives it, "." stays empty. A scheme with only four tones (Handheld) gets the
 * picture in those tones, like every picture on the page.
 */
@Composable
fun PixelArt(rows: List<String>, palette: Map<Char, Color>, modifier: Modifier = Modifier) {
    val tones = Kwesto.colors.pixelTones
    val colors = remember(palette, tones) { if (tones.size == 4) toTones(palette, tones) else palette }
    PixelGrid(rows, colors, modifier)
}

/** A picture in one color of the scheme, which needs no change for four tones. */
@Composable
fun PixelArt(rows: List<String>, color: Color, modifier: Modifier = Modifier) =
    PixelGrid(rows, remember(rows, color) { rows.joinToString("").toSet().minus('.').associateWith { color } }, modifier)

@Composable
private fun PixelGrid(rows: List<String>, palette: Map<Char, Color>, modifier: Modifier) {
    val width = rows.maxOf { it.length }
    Canvas(modifier.aspectRatio(width.toFloat() / rows.size)) {
        val dot = size.width / width
        rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, char ->
                palette[char]?.let { color ->
                    // A hair bigger than the dot, so no thin seams show between the squares.
                    drawRect(color, Offset(x * dot, y * dot), Size(dot + 0.5f, dot + 0.5f))
                }
            }
        }
    }
}

/**
 * Every color takes one of four [tones] (darkest first) by its brightness, like the screen of an
 * old handheld console. Same limits as toTones() in the server's sprites.js, so a picture looks
 * the same in the app and on the page. 'r' (red) stays the third tone, so wounds still stand out.
 * [darker]: every tone one step darker (sprites.js's class "dim": a sad pet), instead of greying out.
 */
internal fun toTones(palette: Map<Char, Color>, tones: List<Color>, darker: Boolean = false): Map<Char, Color> {
    val step = if (darker) 1 else 0
    val out = palette.mapValues { (_, color) ->
        val l = luminance(color)
        tones[maxOf(0, (if (l < 0.03) 0 else if (l < 0.12) 1 else if (l < 0.4) 2 else 3) - step)]
    }
    return if ('r' in out) out + ('r' to tones[2 - step]) else out
}

/** Relative brightness of a color (WCAG), the same formula as luminance() in sprites.js. */
internal fun luminance(color: Color): Double {
    fun linear(c: Float): Double = if (c <= 0.03928f) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
    return 0.2126 * linear(color.red) + 0.7152 * linear(color.green) + 0.0722 * linear(color.blue)
}

/** The game's hero (SPRITES, copied from sprites.js), bobbing a little like in the game. */
@Composable
fun Hero(modifier: Modifier = Modifier, animate: Boolean = true) {
    val bob = if (animate) {
        val transition = rememberInfiniteTransition(label = "hero")
        transition.animateFloat(0f, -6f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "bob").value
    } else {
        0f
    }
    PixelArt(SPRITES.getValue("hero"), spritePalette("hero"), modifier.offset(y = bob.dp))
}

/** A pixel eye for "show password"; crossed out while the password is shown. */
@Composable
fun PixelEye(open: Boolean, color: Color, modifier: Modifier = Modifier) {
    PixelArt(if (open) EYE else EYE_CROSSED, mapOf('x' to color), modifier)
}

private val EYE = listOf(
    "...........", "...xxxxx...", "..x.....x..", ".x...xx..x.", "x...xxxx..x",
    ".x...xx..x.", "..x.....x..", "...xxxxx...", "...........",
)
private val EYE_CROSSED = listOf(
    "x..........", ".x.xxxxx...", "..x.....x..", ".x.x.xx..x.", "x...xxxx..x",
    ".x...xxx.x.", "..x.....x..", "...xxxxx.x.", "..........x",
)
