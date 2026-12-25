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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import de.kwesto.R
import de.kwesto.data.UNLOCK_HOPS
import de.kwesto.data.UNLOCK_STEP_MS
import de.kwesto.ui.theme.Hero
import de.kwesto.ui.theme.Kwesto
import de.kwesto.ui.theme.PixelButton
import de.kwesto.ui.theme.PixelCard
import de.kwesto.ui.theme.SPRITES
import de.kwesto.ui.theme.titleStyle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The app's own lock screen (draft A, "like the login"): the hero, the title, a card "Locked" with
 * UNLOCK. It lies over the game, which rests below (no reload after unlocking). Android's
 * dialog comes up by itself when the screen shows; after cancelling it, UNLOCK asks again. Back leaves
 * the app instead of reaching the game.
 */
@Composable
fun LockScreen() {
    val scope = rememberCoroutineScope()
    val activity = LocalActivity.current
    BackHandler { activity?.moveTaskToBack(true) }
    LaunchedEffect(Unit) { AppLockGate.unlock() }
    Cover(hero = { Hero(Modifier.size(HERO)) }) {
        PixelButton(stringResource(R.string.lock_unlock), { scope.launch { AppLockGate.unlock() } }, Modifier.fillMaxWidth())
    }
}

/**
 * Unlocked (draft U1, decided 2026-12-26): the hero hops twice at the same place, then the game below shows
 * ([onDone]). The game has been fetching its news since the unlocking, so this takes no time from it.
 */
@Composable
fun UnlockedHero(onDone: () -> Unit) {
    var up by remember { mutableIntStateOf(0) }
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(Unit) {
        for (step in UNLOCK_HOPS) {
            up = step
            delay(UNLOCK_STEP_MS)
        }
        done()
    }
    val dot = HERO / SPRITES.getValue("hero").size
    Cover(hero = { Hero(Modifier.offset { IntOffset(0, -(dot * up).roundToPx()) }.size(HERO), animate = false) })
}

private val HERO = 96.dp

/** The picture over the game: the hero, the title and the card with [button]. Without one the card's place stays empty. */
@Composable
private fun Cover(hero: @Composable () -> Unit, button: (@Composable () -> Unit)? = null) {
    val c = Kwesto.colors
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
            hero()
            Spacer(Modifier.height(20.dp))
            Text(stringResource(R.string.app_name).uppercase(), style = titleStyle())
            Spacer(Modifier.height(28.dp))
            // Kept in the layout, so the hero stays where it was.
            PixelCard(if (button != null) Modifier.fillMaxWidth() else Modifier.fillMaxWidth().alpha(0f).clearAndSetSemantics {}) {
                Text(
                    stringResource(R.string.lock_locked), Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodyLarge, color = c.muted, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(16.dp))
                if (button != null) button() else PixelButton(stringResource(R.string.lock_unlock), {}, Modifier.fillMaxWidth(), enabled = false)
            }
        }
    }
}
