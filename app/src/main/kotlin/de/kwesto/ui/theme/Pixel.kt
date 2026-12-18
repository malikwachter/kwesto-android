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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The page's hard shadow: the same shape again, moved down and right, no blur. */
fun Modifier.pixelShadow(color: Color, offset: Dp = Pixel.shadow): Modifier = drawBehind {
    val o = offset.toPx()
    drawRect(color, topLeft = Offset(o, o), size = size)
}

/** A card like the page's `.card`: panel color, dark frame, hard shadow. */
@Composable
fun PixelCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val c = Kwesto.colors
    Column(
        modifier
            .pixelShadow(c.border)
            .background(c.panel)
            .border(Pixel.frame, c.border)
            .padding(20.dp),
        content = content,
    )
}

/**
 * A button like the page's `.btn`: bold capitals, frame and hard shadow; pressed, it sinks into
 * its shadow. Gold by default (the main action), [color] for others.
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
    val sink = if (pressed && enabled) 3.dp else 0.dp
    Box(
        modifier
            .offset(sink, sink)
            .pixelShadow(c.border, if (pressed && enabled) 1.dp else Pixel.shadow)
            .background(if (enabled) color else c.panelLight)
            .border(Pixel.frame, c.border)
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text.uppercase(),
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) textColor else c.muted,
        )
    }
}

/** A small text link in gold, like the page's links (imprint, "change"). */
@Composable
fun PixelLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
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
 */
internal fun toTones(palette: Map<Char, Color>, tones: List<Color>): Map<Char, Color> {
    val out = palette.mapValues { (_, color) ->
        val l = luminance(color)
        tones[if (l < 0.03) 0 else if (l < 0.12) 1 else if (l < 0.4) 2 else 3]
    }
    return if ('r' in out) out + ('r' to tones[2]) else out
}

/** Relative brightness of a color (WCAG), the same formula as luminance() in sprites.js. */
internal fun luminance(color: Color): Double {
    fun linear(c: Float): Double = if (c <= 0.03928f) c / 12.92 else Math.pow((c + 0.055) / 1.055, 2.4)
    return 0.2126 * linear(color.red) + 0.7152 * linear(color.green) + 0.0722 * linear(color.blue)
}

/** The hero from the app icon (the server's tools/icons.py), bobbing a little like in the game. */
@Composable
fun Hero(modifier: Modifier = Modifier, animate: Boolean = true) {
    val bob = if (animate) {
        val transition = rememberInfiniteTransition(label = "hero")
        transition.animateFloat(0f, -6f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "bob").value
    } else {
        0f
    }
    PixelArt(HERO, HERO_COLORS, modifier.offset(y = bob.dp))
}

private val HERO = listOf(
    "......kkkk......", "....kknnnnkk....", "...knnnnnnnnk...", "...knssssssnk...",
    "...kskssssksk...", "...kssssssssk...", "...kssrrrrssk...", "....kksssskk....",
    "...kbbbbbbbbk...", "..kbbbbyybbbbk..", "..ksbbbbbbbbsk..", "...kbbbbbbbbk...",
    "...kNNNkkNNNk...", "...kNNk..kNNk...", "..kkkkk..kkkkk..",
)
private val HERO_COLORS = mapOf(
    'k' to Color(0xFF0E1024), 's' to Color(0xFFF2C29B), 'n' to Color(0xFF8A5A3B), 'N' to Color(0xFF5A3A24),
    'r' to Color(0xFFE2492F), 'b' to Color(0xFF4A7FB5), 'y' to Color(0xFFF5C542), 'w' to Color(0xFFE8E8F0),
)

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
