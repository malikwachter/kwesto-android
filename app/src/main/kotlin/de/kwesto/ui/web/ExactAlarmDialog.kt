package de.kwesto.ui.web

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.net.toUri
import de.kwesto.R
import de.kwesto.ui.theme.Kwesto
import de.kwesto.ui.theme.PixelButton
import de.kwesto.ui.theme.PixelCard
import de.kwesto.ui.theme.PixelLink

/**
 * Asked once, after notifications were allowed: Android 12+ lets an app set exact alarms only with
 * the player's "Alarms & reminders" permission, which has no dialog of its own, only a settings page.
 * Without it reminders still come, up to 10 minutes late (reminders/Reminding.kt).
 */
@Composable
fun ExactAlarmDialog(onDone: () -> Unit) {
    val context = LocalContext.current
    Dialog(onDismissRequest = onDone) {
        PixelCard(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
            Text(stringResource(R.string.exact_title), style = MaterialTheme.typography.titleMedium, color = Kwesto.colors.text)
            Text(stringResource(R.string.exact_text), Modifier.padding(vertical = 16.dp), style = MaterialTheme.typography.bodyMedium, color = Kwesto.colors.text)
            PixelButton(stringResource(R.string.exact_allow), {
                openExactAlarmSettings(context)
                onDone()
            }, Modifier.fillMaxWidth())
            PixelLink(stringResource(R.string.exact_later), onDone, Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

private const val EXACT_ALARM_SETTINGS = "android.settings.REQUEST_SCHEDULE_EXACT_ALARM"

/** Android's page for "Alarms & reminders", for Kwesto only (Android 12+; the dialog and ⚙ "App" offer it only there). */
internal fun openExactAlarmSettings(context: Context) {
    try {
        // Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, written out: the constant itself needs Android 12 to compile against minSdk 26.
        context.startActivity(Intent(EXACT_ALARM_SETTINGS, "package:${context.packageName}".toUri()))
    } catch (_: ActivityNotFoundException) {
        // a phone without that page: reminders come with the 10-minute window
    }
}
