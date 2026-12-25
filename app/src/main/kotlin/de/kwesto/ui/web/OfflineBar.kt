package de.kwesto.ui.web

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.kwesto.R
import de.kwesto.data.ONLINE_STEPS
import de.kwesto.data.ONLINE_STEP_MS
import de.kwesto.data.offlineSince
import de.kwesto.data.onlineShare
import de.kwesto.ui.theme.Kwesto
import kotlin.math.ceil
import kotlinx.coroutines.delay

/**
 * The slim bar above the page while the server can't be reached (draft O3): a red square, "OFFLINE", on the right the time
 * of the last answer, below a red edge in segments like the game's bars. In the scheme's colors.
 */
@Composable
fun OfflineBar(since: Long?, now: Long) {
    SlimBar(
        Kwesto.colors.red, stringResource(R.string.offline),
        since?.let { stringResource(R.string.offline_since, offlineSince(it, now)) },
    )
}

/**
 * The server answers again (draft B1, decided 2026-12-26): "BACK ONLINE", and the red edge turns green from the left,
 * segment by segment. After [ONLINE_STEPS] steps it is over ([onDone]) and the bar closes.
 */
@Composable
fun BackOnlineBar(onDone: () -> Unit) {
    var step by remember { mutableIntStateOf(0) }
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(Unit) {
        repeat(ONLINE_STEPS) {
            delay(ONLINE_STEP_MS)
            step++
        }
        done()
    }
    val c = Kwesto.colors
    SlimBar(c.green, stringResource(R.string.back_online), null, rest = c.red, filled = onlineShare(step))
}

/**
 * The same bar in gold on a pause day (draft P1, decided 2026-12-20): "PAUSED TODAY", on the right "no battle". Below the offline bar when both show.
 */
@Composable
fun PauseBar() {
    SlimBar(Kwesto.colors.gold, stringResource(R.string.pause_bar), stringResource(R.string.pause_bar_no_battle))
}

/**
 * A square and a word in [accent], an optional note on the right, below an edge in [accent] segments. Only the
 * [filled] share of them from the left, the others in [rest].
 */
@Composable
private fun SlimBar(accent: Color, label: String, note: String?, rest: Color = accent, filled: Float = 1f) {
    val c = Kwesto.colors
    val style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().background(c.panel).padding(horizontal = 12.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(6.dp).background(accent))
            Text(label, style = style, color = c.muted, modifier = Modifier.weight(1f))
            if (note != null) Text(note, style = style, color = c.muted)
        }
        // The segment edge: 16 dp in the accent, 3 dp gap in the page's background.
        Canvas(Modifier.fillMaxWidth().height(4.dp).background(c.night)) {
            val segment = 16.dp.toPx()
            val step = segment + 3.dp.toPx()
            val full = ceil(size.width / step) * filled
            var x = 0f
            while (x < size.width) {
                drawRect(if (x / step < full) accent else rest, Offset(x, 0f), Size(segment.coerceAtMost(size.width - x), size.height))
                x += step
            }
        }
    }
}
