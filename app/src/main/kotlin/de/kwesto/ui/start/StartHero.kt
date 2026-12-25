package de.kwesto.ui.start

import android.animation.ValueAnimator
import android.app.Activity
import android.os.Build
import androidx.annotation.StyleRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import de.kwesto.R
import de.kwesto.data.START_HOP
import de.kwesto.data.START_REST_MS
import de.kwesto.data.START_STEP_MS
import de.kwesto.data.START_STILL_MS
import de.kwesto.data.schemeOrDefault
import de.kwesto.data.startShadow
import de.kwesto.ui.theme.Hero
import de.kwesto.ui.theme.Kwesto
import kotlinx.coroutines.delay

/** One pixel of the hero here. The same in tools/icon.py (START_DOT), which draws Android's part of the start. */
private val START_DOT = 6.dp

/**
 * The start screen's second half (draft S1, decided 2026-12-23): Android shows the hero standing still
 * before the app runs (res/values/start.xml), this draws it at the same place and lets it hop until the
 * game's page is there. It never makes the start longer, and a fast page comes before the first hop.
 * With Android's animations switched off the hero stands still.
 */
@Composable
fun StartHero() {
    val c = Kwesto.colors
    var up by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        if (!ValueAnimator.areAnimatorsEnabled()) return@LaunchedEffect
        delay(START_STILL_MS)
        while (true) {
            for (step in START_HOP) {
                up = step
                delay(START_STEP_MS)
            }
            up = 0
            delay(START_REST_MS)
        }
    }
    Box(Modifier.fillMaxSize().background(c.night), contentAlignment = Alignment.Center) {
        // The shadow stays on the ground, just below the feet, and shrinks while the hero is in the air.
        // Handheld has only its four tones, so no see-through black there.
        Box(
            Modifier.offset(y = START_DOT * 13).size(START_DOT * startShadow(up), START_DOT)
                .background(if (c.pixelTones.isEmpty()) Color.Black.copy(alpha = 0.6f) else c.border),
        )
        Hero(Modifier.offset { IntOffset(0, -(START_DOT * up).roundToPx()) }.size(START_DOT * 20, START_DOT * 23), animate = false)
    }
}

/** The start screen's theme per scheme (res/values/start.xml, made by tools/icon.py). */
internal val START_THEMES: Map<String, Int> = mapOf(
    "glut" to R.style.Theme_Kwesto_Start_Glut, "dark" to R.style.Theme_Kwesto_Start_Dark,
    "light" to R.style.Theme_Kwesto_Start_Light, "contrast" to R.style.Theme_Kwesto_Start_Contrast,
    "forest" to R.style.Theme_Kwesto_Start_Forest, "ocean" to R.style.Theme_Kwesto_Start_Ocean,
    "rubin" to R.style.Theme_Kwesto_Start_Rubin, "verlies" to R.style.Theme_Kwesto_Start_Verlies,
    "arcade" to R.style.Theme_Kwesto_Start_Arcade, "handheld" to R.style.Theme_Kwesto_Start_Handheld,
    "siegel" to R.style.Theme_Kwesto_Start_Siegel, "kohle" to R.style.Theme_Kwesto_Start_Kohle,
)

@StyleRes
private fun startTheme(scheme: String): Int = START_THEMES.getValue(schemeOrDefault(scheme))

/**
 * The next start shows the hero on this scheme's background: Android 12+ remembers the theme. Older
 * ones offer nothing like it, their very first moment stays Glut (Theme.Kwesto).
 */
fun useStartScheme(activity: Activity, scheme: String) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) activity.splashScreen.setSplashScreenTheme(startTheme(scheme))
}
