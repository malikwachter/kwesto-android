package de.kwesto.ui.crash

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.kwesto.R
import de.kwesto.ui.lock.AppLockGate
import de.kwesto.ui.theme.Kwesto
import de.kwesto.ui.theme.KwestoTheme
import de.kwesto.ui.theme.PixelButton
import de.kwesto.ui.theme.PixelCard
import de.kwesto.ui.theme.PixelLink

/**
 * "Kwesto crashed": shown once at the start after a crash. The player can read the report and
 * share it through Android's share menu (mail, messenger, …), or just close it. Either way the
 * report is gone afterwards ([onDone]). A tap beside the dialog doesn't close it, so the report
 * isn't lost by accident.
 */
@Composable
fun CrashDialog(report: String, onDone: () -> Unit) {
    val context = LocalContext.current
    var showing by rememberSaveable { mutableStateOf(false) }
    Dialog(onDismissRequest = onDone, properties = DialogProperties(dismissOnClickOutside = false)) {
        PixelCard(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
            CrashContent(
                report = report,
                showing = showing,
                onShow = { showing = true },
                onShare = {
                    share(context, report)
                    onDone()
                },
                onClose = onDone,
            )
        }
    }
}

@Composable
private fun CrashContent(report: String, showing: Boolean, onShow: () -> Unit, onShare: () -> Unit, onClose: () -> Unit) {
    val c = Kwesto.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.crash_title).uppercase(), style = MaterialTheme.typography.titleMedium, color = c.gold)
        if (showing) {
            Text(
                report,
                modifier = Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = c.text,
            )
        } else {
            Text(stringResource(R.string.crash_question), style = MaterialTheme.typography.bodyMedium, color = c.text)
            PixelButton(stringResource(R.string.crash_show), onShow, Modifier.fillMaxWidth())
        }
        PixelButton(stringResource(R.string.crash_share), onShare, Modifier.fillMaxWidth())
        PixelLink(stringResource(R.string.crash_close), onClose, Modifier.align(Alignment.CenterHorizontally))
    }
}

/** Android's share menu with the report as plain text. Where it goes is the player's choice alone. */
private fun share(context: Context, report: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.crash_subject))
        .putExtra(Intent.EXTRA_TEXT, report)
    AppLockGate.openingOwnScreen()
    runCatching { context.startActivity(Intent.createChooser(send, context.getString(R.string.crash_share))) }
}

@Preview
@Composable
private fun CrashPreview() = KwestoTheme(dark = true) {
    PixelCard {
        CrashContent("Kwesto Android 0.2.0 (200)\njava.lang.IllegalStateException\n\tat de.kwesto.Foo.bar(Foo.kt:1)",
            showing = true, onShow = {}, onShare = {}, onClose = {})
    }
}
