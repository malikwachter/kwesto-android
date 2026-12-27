package de.kwesto.reminders

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.lifecycleScope
import de.kwesto.R
import de.kwesto.data.Reminder
import de.kwesto.data.laterChoices
import de.kwesto.data.AccountSettings
import de.kwesto.data.FIRST_ACCOUNT
import de.kwesto.data.Settings
import de.kwesto.data.reminderFromJson
import de.kwesto.data.schemeOrDefault
import de.kwesto.ui.theme.Kwesto
import de.kwesto.ui.theme.KwestoTheme
import de.kwesto.ui.theme.PixelButton
import de.kwesto.ui.theme.PixelCard
import de.kwesto.ui.theme.PixelLink
import kotlinx.coroutines.launch

/**
 * A notification's "later" button: a small window over whatever is on screen (the activity itself is
 * see-through, see the manifest), with the choices that still make sense ([laterChoices]). Its own
 * activity, so the game doesn't have to load for it. Picking one puts the reminder off
 * (Reminding.putOff) and removes the notification; backing out leaves everything as it was.
 */
class LaterActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val reminder = intent.getStringExtra(Notifications.EXTRA_REMINDER)?.let(::reminderFromJson)
        val choices = reminder?.let { laterChoices(it, System.currentTimeMillis()) }.orEmpty()
        if (reminder == null || choices.isEmpty()) return finish()   // the time is up meanwhile
        // The account's scheme, as the page last said it (like the sign-in); read first, so the
        // window doesn't flash in another look.
        lifecycleScope.launch {
            val settings = Settings(applicationContext).active()
            // The notification of an account that no longer plays (tapped right while switching).
            if (settings.account?.id != intent.getIntExtra(Notifications.EXTRA_ACCOUNT, FIRST_ACCOUNT)) return@launch finish()
            val scheme = Settings(applicationContext).loadScheme()?.let(::schemeOrDefault)
            setContent {
                KwestoTheme(scheme = scheme) {
                    LaterDialog(choices, onPick = { minutes -> pick(settings, reminder, minutes) }, onCancel = ::finish)
                }
            }
        }
    }

    private suspend fun pick(settings: AccountSettings, reminder: Reminder, minutes: Int) {
        Reminding.putOff(applicationContext, settings, reminder, minutes)
        Notifications.cancel(applicationContext, reminder)
        finish()
    }
}

@Composable
private fun LaterDialog(choices: List<Int>, onPick: suspend (Int) -> Unit, onCancel: () -> Unit) {
    val scope = rememberCoroutineScope()
    Dialog(onDismissRequest = onCancel) {
        PixelCard(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
            Text(stringResource(R.string.later_title), Modifier.padding(bottom = 16.dp), style = MaterialTheme.typography.titleMedium, color = Kwesto.colors.text)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                choices.forEach { minutes ->
                    val label = if (minutes < 60) {
                        pluralStringResource(R.plurals.later_minutes, minutes, minutes)
                    } else {
                        pluralStringResource(R.plurals.later_hours, minutes / 60, minutes / 60)
                    }
                    PixelButton(label, { scope.launch { onPick(minutes) } }, Modifier.fillMaxWidth())
                }
            }
            PixelLink(stringResource(R.string.later_cancel), onCancel, Modifier.align(Alignment.CenterHorizontally))
        }
    }
}
