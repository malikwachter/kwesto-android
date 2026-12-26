package de.kwesto.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.kwesto.data.DEFAULT_SCHEME
import de.kwesto.data.schemeOrDefault

/**
 * The server's colors (style.css, html[data-theme=…]), so the native screens look like the page
 * that follows them. One set per scheme (SchemeColors below); which one shows is the account's scheme.
 */
@Immutable
data class KwestoColors(
    val night: Color,      // background
    val panel: Color,      // cards
    val panelLight: Color,
    val border: Color,     // borders and the hard pixel shadow
    val text: Color,
    val muted: Color,
    val green: Color,
    val gold: Color,
    val red: Color,
    val blue: Color,       // only for account pictures
    val ink: Color,        // text on gold and green
    val isDark: Boolean,
    // Only these tones for pixel art, darkest first (style.css --px-tones); empty = the pictures' own colors.
    val pixelTones: List<Color> = emptyList(),
    // How cards and buttons are drawn (the html[data-theme] rules near the end of style.css), and the
    // line color some shapes need (style.css --frame, Kohle's --line).
    val shape: SchemeShape = SchemeShape.STANDARD,
    val frame: Color = border,
    // The boss's bar on the stage (style.css .stage-bars .his: --boss, else a darkened --purple). White stands on it.
    val bossBar: Color = Color(0xFF6F5D89),
)

/**
 * The schemes don't only differ in color: the page draws cards and buttons in a few shapes. The
 * standard one is a thick frame with a hard shadow; the others come from the Designkonzept.
 */
enum class SchemeShape {
    STANDARD,   // thick frame, hard shadow (Glut, Night, Light, Contrast, Forest, Ocean)
    RUBIN,      // no shadow, beveled buttons like console keys
    VERLIES,    // a role-playing menu: framed window, buttons are lines with ▶
    ARCADE,     // thin neon frames that glow
    HANDHELD,   // flat, thinner frame
    SIEGEL,     // double lines, no shadow
    KOHLE,      // thin lines on black, no shadow
}

val NightColors = KwestoColors(
    night = Color(0xFF1B1F3A), panel = Color(0xFF262B52), panelLight = Color(0xFF31376A),
    border = Color(0xFF0E1024), text = Color(0xFFE8E8F0), muted = Color(0xFF9AA0C8),
    green = Color(0xFF2FBF71), gold = Color(0xFFF5C542), red = Color(0xFFE2492F), blue = Color(0xFF4A7FB5),
    ink = Color(0xFF0E1024), isDark = true,
)

val ParchmentColors = KwestoColors(
    night = Color(0xFFEFE2BF), panel = Color(0xFFFBF3DC), panelLight = Color(0xFFE4D2A6),
    border = Color(0xFF1B1F3A), text = Color(0xFF1B1F3A), muted = Color(0xFF6A5636),
    green = Color(0xFF1A7A46), gold = Color(0xFF8F6100), red = Color(0xFFC0331B), blue = Color(0xFF2F6AA3),
    ink = Color(0xFFFBF3DC), isDark = false,
    bossBar = Color(0xFF462F6B),
)

// The other schemes: the same values as style.css (html[data-theme=…]). Glut is the server's default.
val GlutColors = KwestoColors(
    night = Color(0xFF1C0A0E), panel = Color(0xFF2E1117), panelLight = Color(0xFF451A22),
    border = Color(0xFF0A0305), text = Color(0xFFF6E7E2), muted = Color(0xFFC99A98),
    green = Color(0xFF3FCFAE), gold = Color(0xFFFFC53D), red = Color(0xFFFF4130), blue = Color(0xFF7AA7FF),
    ink = Color(0xFF0A1F1A), isDark = true,
    bossBar = Color(0xFFFF4130),
)
val ContrastColors = KwestoColors(
    night = Color(0xFF000000), panel = Color(0xFF000000), panelLight = Color(0xFF2A2A2A),
    border = Color(0xFFFFFFFF), text = Color(0xFFFFFFFF), muted = Color(0xFFD8D8D8),
    green = Color(0xFF3DFF8F), gold = Color(0xFFFFE000), red = Color(0xFFFF5A3C), blue = Color(0xFF6CB6FF),
    ink = Color(0xFF000000), isDark = true,
    bossBar = Color(0xFF807098),
)
val ForestColors = KwestoColors(
    night = Color(0xFF16261C), panel = Color(0xFF1F3527), panelLight = Color(0xFF2A4633),
    border = Color(0xFF0A140E), text = Color(0xFFE6EEDC), muted = Color(0xFF9DB59F),
    green = Color(0xFF6FD36A), gold = Color(0xFFE8B64A), red = Color(0xFFE05A3A), blue = Color(0xFF4F9BB5),
    ink = Color(0xFF0A140E), isDark = true,
    bossBar = Color(0xFF745F82),
)
val OceanColors = KwestoColors(
    night = Color(0xFF0F2433), panel = Color(0xFF163447), panelLight = Color(0xFF1F455C),
    border = Color(0xFF06121B), text = Color(0xFFE3F1F5), muted = Color(0xFF8FB3C2),
    green = Color(0xFF2FD1B0), gold = Color(0xFFF5C542), red = Color(0xFFEF5B4C), blue = Color(0xFF5AA9E6),
    ink = Color(0xFF06121B), isDark = true,
    bossBar = Color(0xFF6B5F8E),
)
val RubinColors = KwestoColors(
    night = Color(0xFF170B11), panel = Color(0xFF25111C), panelLight = Color(0xFF3A1A2B),
    border = Color(0xFF07030A), text = Color(0xFFF8EAF0), muted = Color(0xFFBF95A8),
    green = Color(0xFFD61F5B), gold = Color(0xFFFFCD3C), red = Color(0xFFFF5A2E), blue = Color(0xFFB48CFF),
    ink = Color(0xFFFFFFFF), isDark = true, shape = SchemeShape.RUBIN,
    bossBar = Color(0xFFFF5A2E),
)
val VerliesColors = KwestoColors(
    night = Color(0xFF13060A), panel = Color(0xFF2C0A13), panelLight = Color(0xFF5A1424),
    border = Color(0xFF050103), text = Color(0xFFFFF5EA), muted = Color(0xFFD9AAA2),
    green = Color(0xFFFFD34D), gold = Color(0xFFFFD34D), red = Color(0xFFFF5747), blue = Color(0xFFB9A3FF),
    ink = Color(0xFF13060A), isDark = true, shape = SchemeShape.VERLIES, frame = Color(0xFFF3E3D3),
    bossBar = Color(0xFF6F5D98),
)
val ArcadeColors = KwestoColors(
    night = Color(0xFF050507), panel = Color(0xFF0D0A10), panelLight = Color(0xFF1A1220),
    border = Color(0xFF000000), text = Color(0xFFFBE9EF), muted = Color(0xFF9A8A96),
    green = Color(0xFFFF2D55), gold = Color(0xFFFFE600), red = Color(0xFFFF3B3B), blue = Color(0xFFB26BFF),
    ink = Color(0xFF050507), isDark = true, shape = SchemeShape.ARCADE, frame = Color(0xFFFF2D55),
    bossBar = Color(0xFF6B3E98),
)
// Handheld: only four tones (the page draws its pictures in them too), so text on gold is the light tone.
val HandheldColors = KwestoColors(
    night = Color(0xFFF3D6C1), panel = Color(0xFFF3D6C1), panelLight = Color(0xFFC4503F),
    border = Color(0xFF2A0E10), text = Color(0xFF2A0E10), muted = Color(0xFF6E1F25),
    green = Color(0xFF6E1F25), gold = Color(0xFF6E1F25), red = Color(0xFFC4503F), blue = Color(0xFF6E1F25),
    ink = Color(0xFFF3D6C1), isDark = false,
    pixelTones = listOf(Color(0xFF2A0E10), Color(0xFF6E1F25), Color(0xFFC4503F), Color(0xFFF3D6C1)),
    shape = SchemeShape.HANDHELD,
    bossBar = Color(0xFF6E1F25),
)
val SiegelColors = KwestoColors(
    night = Color(0xFFEFE1C6), panel = Color(0xFFFAF1DE), panelLight = Color(0xFFE6D3AD),
    border = Color(0xFF3B1E15), text = Color(0xFF2A1610), muted = Color(0xFF7A5A44),
    green = Color(0xFF9E1B2A), gold = Color(0xFFA46B08), red = Color(0xFFE0321E), blue = Color(0xFF2F5F9E),
    ink = Color(0xFFFFFFFF), isDark = false, shape = SchemeShape.SIEGEL,
    bossBar = Color(0xFF462F6B),
)
val KohleColors = KwestoColors(
    night = Color(0xFF000000), panel = Color(0xFF000000), panelLight = Color(0xFF1A0B0E),
    border = Color(0xFF000000), text = Color(0xFFE6D8D4), muted = Color(0xFF9A7F7B),
    green = Color(0xFF35C4A2), gold = Color(0xFFF2B632), red = Color(0xFFFF4130), blue = Color(0xFF6D9BFF),
    ink = Color(0xFF00120D), isDark = true, shape = SchemeShape.KOHLE, frame = Color(0xFF3A1A20),
    bossBar = Color(0xFFFF4130),
)

/** Every scheme by the server's id (data-theme). The keys are the list in data/Scheme.kt. */
val SchemeColors: Map<String, KwestoColors> = mapOf(
    "glut" to GlutColors, "dark" to NightColors, "light" to ParchmentColors,
    "contrast" to ContrastColors, "forest" to ForestColors, "ocean" to OceanColors,
    "rubin" to RubinColors, "verlies" to VerliesColors, "arcade" to ArcadeColors,
    "handheld" to HandheldColors, "siegel" to SiegelColors, "kohle" to KohleColors,
)

/** Sizes of the pixel look: frame width and the hard shadow's offset (style.css --pixel, --shadow). */
object Pixel {
    val frame = 3.dp
    val shadow = 4.dp
}

val LocalKwestoColors = staticCompositionLocalOf { NightColors }

/** Like the page: monospace everywhere, headings in capitals with wide letters. */
private val Mono = FontFamily.Monospace

private fun typography() = Typography().let { base ->
    Typography(
        displaySmall = base.displaySmall.copy(fontFamily = Mono, fontWeight = FontWeight.Bold, letterSpacing = 3.sp),
        headlineSmall = base.headlineSmall.copy(fontFamily = Mono, fontWeight = FontWeight.Bold, letterSpacing = 2.sp),
        titleMedium = base.titleMedium.copy(fontFamily = Mono, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp),
        bodyLarge = base.bodyLarge.copy(fontFamily = Mono),
        bodyMedium = base.bodyMedium.copy(fontFamily = Mono),
        bodySmall = base.bodySmall.copy(fontFamily = Mono),
        labelLarge = base.labelLarge.copy(fontFamily = Mono, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp),
        labelMedium = base.labelMedium.copy(fontFamily = Mono),
        labelSmall = base.labelSmall.copy(fontFamily = Mono),
    )
}

/**
 * [scheme] is the page's scheme (the account's, data/Scheme.kt). Null = not known yet, e.g. before the
 * first sign-in on a new phone: a dark phone gets Glut, a light one Parchment.
 */
@Composable
fun KwestoTheme(scheme: String? = null, content: @Composable () -> Unit) {
    val id = scheme ?: if (isSystemInDarkTheme()) DEFAULT_SCHEME else "light"
    val colors = SchemeColors.getValue(schemeOrDefault(id))
    // Material components (text fields, ripples, snackbars) get the same colors.
    val material = (if (colors.isDark) darkColorScheme() else lightColorScheme()).copy(
        primary = colors.gold, onPrimary = colors.ink,
        secondary = colors.green, onSecondary = colors.ink,
        background = colors.night, onBackground = colors.text,
        surface = colors.panel, onSurface = colors.text,
        surfaceVariant = colors.panelLight, onSurfaceVariant = colors.muted,
        outline = colors.border, error = colors.red,
        inverseSurface = colors.text, inverseOnSurface = colors.night,
    )
    CompositionLocalProvider(LocalKwestoColors provides colors) {
        MaterialTheme(colorScheme = material, typography = typography(), content = content)
    }
}

/** Previews: a dark or a light scheme without a server. */
@Composable
fun KwestoTheme(dark: Boolean, content: @Composable () -> Unit) = KwestoTheme(scheme = if (dark) "dark" else "light", content = content)

/** Shortcut inside composables: `Kwesto.colors.gold`. */
object Kwesto {
    val colors: KwestoColors
        @Composable get() = LocalKwestoColors.current
}

/** The big gold title with its hard shadow, like the page's h1. */
@Composable
fun titleStyle(): TextStyle = MaterialTheme.typography.displaySmall.copy(
    color = Kwesto.colors.gold,
    shadow = androidx.compose.ui.graphics.Shadow(Kwesto.colors.border, androidx.compose.ui.geometry.Offset(6f, 6f), 0f),
)
