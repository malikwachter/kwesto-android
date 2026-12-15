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

/**
 * The server's colors (style.css, :root and html[data-theme="light"]), so the native screens
 * look like the page that follows them. Night for a dark phone, parchment for a light one.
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
    val ink: Color,        // text on gold and green
    val isDark: Boolean,
)

val NightColors = KwestoColors(
    night = Color(0xFF1B1F3A), panel = Color(0xFF262B52), panelLight = Color(0xFF31376A),
    border = Color(0xFF0E1024), text = Color(0xFFE8E8F0), muted = Color(0xFF9AA0C8),
    green = Color(0xFF2FBF71), gold = Color(0xFFF5C542), red = Color(0xFFE2492F),
    ink = Color(0xFF0E1024), isDark = true,
)

val ParchmentColors = KwestoColors(
    night = Color(0xFFEFE2BF), panel = Color(0xFFFBF3DC), panelLight = Color(0xFFE4D2A6),
    border = Color(0xFF1B1F3A), text = Color(0xFF1B1F3A), muted = Color(0xFF6A5636),
    green = Color(0xFF1A7A46), gold = Color(0xFF8F6100), red = Color(0xFFC0331B),
    ink = Color(0xFFFBF3DC), isDark = false,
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

@Composable
fun KwestoTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (dark) NightColors else ParchmentColors
    // Material components (text fields, ripples, snackbars) get the same colors.
    val scheme = (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = colors.gold, onPrimary = colors.ink,
        secondary = colors.green, onSecondary = colors.ink,
        background = colors.night, onBackground = colors.text,
        surface = colors.panel, onSurface = colors.text,
        surfaceVariant = colors.panelLight, onSurfaceVariant = colors.muted,
        outline = colors.border, error = colors.red,
        inverseSurface = colors.text, inverseOnSurface = colors.night,
    )
    CompositionLocalProvider(LocalKwestoColors provides colors) {
        MaterialTheme(colorScheme = scheme, typography = typography(), content = content)
    }
}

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
