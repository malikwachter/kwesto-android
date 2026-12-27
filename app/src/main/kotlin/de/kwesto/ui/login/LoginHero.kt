package de.kwesto.ui.login

import android.animation.ValueAnimator
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import de.kwesto.R
import de.kwesto.data.GROUND_DASHES
import de.kwesto.data.Leg
import de.kwesto.data.SHAKE
import de.kwesto.data.START_REST_MS
import de.kwesto.data.UNLOCK_HOPS
import de.kwesto.data.UNLOCK_STEP_MS
import de.kwesto.data.WALK
import de.kwesto.data.WALK_STEP_MS
import de.kwesto.data.groundAt
import de.kwesto.data.legUp
import de.kwesto.ui.theme.Hero
import de.kwesto.ui.theme.Kwesto
import de.kwesto.ui.theme.PixelArt
import de.kwesto.ui.theme.SPRITES
import de.kwesto.ui.theme.spritePalette
import de.kwesto.ui.theme.titleStyle
import kotlinx.coroutines.delay

/** One pixel of the hero here: 20 × 23 of them. */
private val DOT = 4.8.dp

/** The hero's feet are here, the ground lies right below. Its head sticks out a little at the top, as it always did. */
private val FEET = 103.2.dp
private val HIGH = 116.dp

/** Where the hero stood on the login screen, from the window's top in pixels. Plain: only read once the login is over. */
class HeroPlace {
    var top: Float? = null
}

/**
 * The hero above the login's card (draft W2, decided 2026-12-26). [busy]: it is on the way to the server and walks on
 * the spot. [failed]: it was turned away and shakes from side to side. Nothing in the card moves for it.
 * With Android's animations switched off it stands still, on the ground while [busy].
 */
@Composable
fun LoginHero(busy: Boolean, failed: Boolean, modifier: Modifier = Modifier) {
    var step by remember { mutableIntStateOf(0) }
    var side by remember { mutableIntStateOf(0) }
    var walked by remember { mutableStateOf(false) }
    LaunchedEffect(busy) {
        side = 0
        if (!busy) {
            // Only after waiting: an empty field is told at once, the hero never left for that.
            if (walked && failed && ValueAnimator.areAnimatorsEnabled()) {
                for (at in SHAKE) {
                    side = at
                    delay(WALK_STEP_MS)
                }
            }
            walked = false
            return@LaunchedEffect
        }
        walked = true
        step = 0
        while (ValueAnimator.areAnimatorsEnabled()) {
            delay(WALK_STEP_MS)
            step++
        }
    }
    // For TalkBack the walking is what the bar was: something is going on.
    Box(modifier.size(DOT * 20, HIGH).then(if (busy) Modifier.progressSemantics() else Modifier)) {
        if (busy) {
            Ground(step)
            HeroPicture(if (ValueAnimator.areAnimatorsEnabled()) WALK[step % WALK.size] else Leg.NONE)
        } else if (walked) {
            HeroPicture(Leg.NONE, side = side)
        } else {
            Hero(Modifier.offset(y = FEET - DOT * 23).size(DOT * 20, DOT * 23))
        }
    }
}

@Composable
private fun HeroPicture(leg: Leg, side: Int = 0, up: Int = 0) {
    val rows = remember(leg) { legUp(SPRITES.getValue("hero"), leg) }
    PixelArt(
        rows, spritePalette("hero"),
        Modifier
            .offset { IntOffset((DOT * side).roundToPx(), (FEET - DOT * (23 + up)).roundToPx()) }
            .size(DOT * 20, DOT * 23),
    )
}

/** Short lines below the feet, wider than the hero on both sides. */
@Composable
private fun Ground(step: Int) {
    val color = Kwesto.colors.muted
    Canvas(Modifier.size(DOT * 20, HIGH)) {
        val dot = DOT.toPx()
        val left = (size.width - GROUND_DASHES * 4 * dot) / 2
        for (x in groundAt(step)) drawRect(color, Offset(left + x * dot, FEET.toPx()), Size(2 * dot, dot))
    }
}

/**
 * Logged in: the hero hops twice where it stood ([top]), as after unlocking, and again after a rest, until the game's
 * page is there. It takes the start screen's place (ui/start/StartHero.kt) and makes nothing longer either.
 */
@Composable
fun ArrivedHero(top: Float) {
    var up by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (ValueAnimator.areAnimatorsEnabled()) {
            for (step in UNLOCK_HOPS) {
                up = step
                delay(UNLOCK_STEP_MS)
            }
            delay(START_REST_MS)
        }
    }
    Box(Modifier.fillMaxSize().background(Kwesto.colors.night)) {
        Column(
            Modifier.fillMaxWidth().offset { IntOffset(0, top.toInt()) },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(DOT * 20, HIGH)) { HeroPicture(Leg.NONE, up = up) }
            Text(stringResource(R.string.app_name).uppercase(), style = titleStyle())
        }
    }
}
