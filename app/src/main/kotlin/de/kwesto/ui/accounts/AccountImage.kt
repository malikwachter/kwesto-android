package de.kwesto.ui.accounts

import android.animation.ValueAnimator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import de.kwesto.Switching
import de.kwesto.data.PICTURE_SIZE
import de.kwesto.data.PictureColor
import de.kwesto.data.accountPicture
import de.kwesto.ui.theme.Kwesto
import kotlinx.coroutines.delay

/** An account's picture as in the game (data/AccountPicture.kt). [shown]: which of its blocks are there (all). */
@Composable
fun AccountImage(name: String, modifier: Modifier = Modifier, shown: (Int) -> Boolean = { true }) {
    val c = Kwesto.colors
    val picture = remember(name) { accountPicture(name) }
    val color = when (picture.color) {
        PictureColor.GOLD -> c.gold
        PictureColor.GREEN -> c.green
        PictureColor.RED -> c.red
        PictureColor.BLUE -> c.blue
    }
    Canvas(modifier) {
        val dot = size.width / PICTURE_SIZE
        fun block(x: Int, y: Int) = drawRect(color, Offset(x * dot, y * dot), Size(dot + 0.5f, dot + 0.5f))
        picture.blocks.forEachIndexed { index, (x, y) ->
            if (!shown(index)) return@forEachIndexed
            block(x, y)
            if (x < PICTURE_SIZE - 1 - x) block(PICTURE_SIZE - 1 - x, y)
        }
    }
}

private const val STEPS = 8
private const val STEP_MS = 50L

/**
 * While another account's game loads (draft N1, decided 2026-12-25): the old account's picture loses its
 * blocks, the new one's builds itself up, in visible steps, 0.8 s in all. Then it rests until the game is
 * there; a faster game doesn't wait for it. With Android's animations switched off only the new one stands there.
 */
@Composable
fun SwitchPicture(change: Switching) {
    val moving = remember { ValueAnimator.areAnimatorsEnabled() }
    var name by remember(change) { mutableStateOf(if (moving) change.from ?: change.to else change.to) }
    var step by remember(change) { mutableIntStateOf(if (moving && change.from == null) 0 else STEPS) }
    LaunchedEffect(change) {
        if (!moving) return@LaunchedEffect
        if (change.from != null) {
            while (step > 0) {
                delay(STEP_MS)
                step--
            }
        }
        name = change.to
        while (step < STEPS) {
            delay(STEP_MS)
            step++
        }
    }
    // Each block has its own moment, in random order like in the game's account popup.
    val moments = remember(change, name) { accountPicture(name).blocks.map { (1..STEPS).random() } }
    // It also keeps taps from the old game below, which is still there for a moment.
    Box(
        Modifier.fillMaxSize().background(Kwesto.colors.night).clickable(remember { MutableInteractionSource() }, indication = null) {},
        contentAlignment = Alignment.Center,
    ) {
        AccountImage(name, Modifier.size(112.dp), shown = { moments[it] <= step })
    }
}
