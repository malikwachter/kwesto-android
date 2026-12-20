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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.kwesto.R
import de.kwesto.data.offlineSince
import de.kwesto.ui.theme.Kwesto

/**
 * The slim bar above the page while the server can't be reached (draft O3,
 * planung/features/offline-banner-entwuerfe.html): a red square, "OFFLINE", on the right the time
 * of the last answer, below a red edge in segments like the game's bars. In the scheme's colors.
 */
@Composable
fun OfflineBar(since: Long?, now: Long) {
    val c = Kwesto.colors
    val style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().background(c.panel).padding(horizontal = 12.dp, vertical = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(6.dp).background(c.red))
            Text(stringResource(R.string.offline), style = style, color = c.muted, modifier = Modifier.weight(1f))
            if (since != null) Text(stringResource(R.string.offline_since, offlineSince(since, now)), style = style, color = c.muted)
        }
        // The segment edge: 16 dp red, 3 dp gap in the page's background.
        Canvas(Modifier.fillMaxWidth().height(4.dp).background(c.night)) {
            val segment = 16.dp.toPx()
            val step = segment + 3.dp.toPx()
            var x = 0f
            while (x < size.width) {
                drawRect(c.red, Offset(x, 0f), Size(segment.coerceAtMost(size.width - x), size.height))
                x += step
            }
        }
    }
}
