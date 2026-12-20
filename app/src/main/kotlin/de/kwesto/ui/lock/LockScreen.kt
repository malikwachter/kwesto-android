package de.kwesto.ui.lock

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.kwesto.R
import de.kwesto.ui.theme.Hero
import de.kwesto.ui.theme.Kwesto
import de.kwesto.ui.theme.PixelButton
import de.kwesto.ui.theme.PixelCard
import de.kwesto.ui.theme.titleStyle
import kotlinx.coroutines.launch

/**
 * The app's own lock screen (draft A, "like the login"): the hero, the title, a card "Locked" with
 * UNLOCK. It lies over the game, which keeps running below (no reload after unlocking). Android's
 * dialog comes up by itself when the screen shows; after cancelling it, UNLOCK asks again. Back leaves
 * the app instead of reaching the game.
 */
@Composable
fun LockScreen() {
    val c = Kwesto.colors
    val scope = rememberCoroutineScope()
    val activity = LocalActivity.current
    BackHandler { activity?.moveTaskToBack(true) }
    LaunchedEffect(Unit) { AppLockGate.unlock() }
    Box(
        Modifier
            .fillMaxSize()
            .background(c.night)
            // Taps never reach the game below.
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = {})
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Hero(Modifier.size(96.dp))
            Spacer(Modifier.height(20.dp))
            Text(stringResource(R.string.app_name).uppercase(), style = titleStyle())
            Spacer(Modifier.height(28.dp))
            PixelCard(Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.lock_locked), Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodyLarge, color = c.muted, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                PixelButton(stringResource(R.string.lock_unlock), { scope.launch { AppLockGate.unlock() } }, Modifier.fillMaxWidth())
            }
        }
    }
}
