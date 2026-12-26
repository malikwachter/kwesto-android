package de.kwesto.ui.web

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.withClip
import androidx.core.view.isVisible
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import de.kwesto.data.HeroCard
import de.kwesto.data.PULL_STEP_MS
import de.kwesto.data.PullFrame
import de.kwesto.data.hanging
import de.kwesto.data.leavingFrame
import de.kwesto.data.loadingFrame
import de.kwesto.data.pullFace
import de.kwesto.data.pullFrame
import de.kwesto.data.pullLook
import de.kwesto.ui.theme.PET_SPRITES
import de.kwesto.ui.theme.drawPixels
import de.kwesto.ui.theme.petRows
import de.kwesto.ui.theme.spriteColors
import kotlin.math.roundToInt

/** One pixel of the pet, in dp. */
private const val DOT = 2

/**
 * Android's pull to refresh with the player's pet instead of the round circle (data/PullPet.kt). The circle can't be
 * exchanged, but it is an ordinary view: it stays and does all the work (how far, when to let go, going back), only
 * nobody sees it, and the pet is drawn as far out as the circle has come.
 */
@SuppressLint("ViewConstructor")   // only made in code, never from a layout file
internal class PetRefreshLayout(context: Context, private val hero: () -> HeroCard?) : SwipeRefreshLayout(context) {
    /** The scheme's four tones (Handheld), empty in all others. */
    var tones: List<Color> = emptyList()
        set(value) {
            field = value
            invalidate()
        }

    // The layout puts it in first of all, so it is there before the WebView.
    private val circle: View = getChildAt(0).apply { alpha = 0f }
    private val dot = maxOf(1, (DOT * resources.displayMetrics.density).roundToInt())

    private var loadingSince = 0L
    private var leavingSince = 0L   // 0: it isn't leaving
    private var drawn: PullFrame? = null

    // The circle moves without its parent drawing again, so this looks before every picture whether the pet has to.
    private val look = ViewTreeObserver.OnPreDrawListener {
        if (frame() != drawn) invalidate()
        true
    }
    private val next = Runnable { invalidate() }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        viewTreeObserver.addOnPreDrawListener(look)
    }

    override fun onDetachedFromWindow() {
        viewTreeObserver.removeOnPreDrawListener(look)
        removeCallbacks(next)
        leavingSince = 0L
        super.onDetachedFromWindow()
    }

    /** Only the app ends the loading, so this is where the pet leaves. */
    override fun setRefreshing(refreshing: Boolean) {
        if (isRefreshing && !refreshing) {
            leavingSince = SystemClock.uptimeMillis()
            invalidate()
        }
        super.setRefreshing(refreshing)
    }

    private fun frame(): PullFrame? {
        val now = SystemClock.uptimeMillis()
        val calm = !ValueAnimator.areAnimatorsEnabled()
        if (isRefreshing) {
            if (loadingSince == 0L) loadingSince = now
            leavingSince = 0L
            return loadingFrame(now - loadingSince, calm)
        }
        loadingSince = 0L
        if (leavingSince != 0L) {
            leavingFrame(now - leavingSince, calm)?.let { return it }
            // The circle shrinks a little longer than the pet needs: nothing of it comes back meanwhile.
            if (circle.isVisible && circle.animation != null) return null
            leavingSince = 0L
        }
        // It starts just above the edge and has come its whole way when letting go loads again.
        return if (circle.isVisible) pullFrame((circle.top + progressCircleDiameter) / progressViewEndOffset.toFloat()) else null
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val frame = frame()
        drawn = frame
        removeCallbacks(next)
        if (frame == null) return
        val look = pullLook(hero(), PET_SPRITES)
        val rows = hanging(petRows(look.sprite + pullFace(look, frame), frame.blinks && look.animal && !look.low), frame.lean, look.upright)
        // The paw's own colors are pale (it stands in the background elsewhere), here it lies over the page.
        val colors = spriteColors(tones, dim = look.grey, name = if (look.animal || look.upright) look.sprite else "")
        val hidden = rows.size - (rows.size * frame.seen).roundToInt()
        canvas.withClip(0, 0, width, height) {
            drawPixels(this, rows, colors, dot, ((width - rows[0].length * dot) / 2).toFloat(), (-hidden * dot).toFloat())
        }
        if (isRefreshing || leavingSince != 0L) postDelayed(next, PULL_STEP_MS)
    }
}
