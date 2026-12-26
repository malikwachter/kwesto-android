package de.kwesto.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import de.kwesto.data.Brick
import de.kwesto.data.Wall

/** The wall's picture in dp: the arrow above it, then the blocks with room for the next one's frame. */
const val WALL_HIGH = 40
private const val WALL_TOP = 12f

private val ARROW = listOf("...x...", "...x...", "...x...", ".xxxxx.", "..xxx..", "...x...")   // "down" in sprites.js

/** The next check's frame, in pixels: so much room the wall leaves at both ends. */
fun wallFrame(dp: Float): Int = maxOf(1, (2 * dp).toInt())

/**
 * A project's wall as on the quest page (siege.js, .siege in style.css): a block per check, gold = still to do, a green
 * floor = done, red stripes = should be done by now,
 * a red post = a missed check whose tasks are due later now. [late]: today's arrow is red. [width]: of the whole picture, the [wall] is
 * two frames narrower. [dp]: pixels per dp.
 */
fun wallBitmap(wall: Wall, width: Int, dp: Float, late: Boolean, c: KwestoColors): Bitmap {
    val bitmap = createBitmap(width, (WALL_HIGH * dp).toInt())
    val canvas = Canvas(bitmap)
    val paint = Paint()
    fun box(left: Int, top: Int, right: Int, bottom: Int, color: Color) {
        paint.color = color.toArgb()
        canvas.drawRect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat(), paint)
    }
    val frame = wallFrame(dp)
    canvas.translate(frame.toFloat(), 0f)
    val top = (WALL_TOP * dp).toInt()
    val bottom = bitmap.height - frame
    val pad = (3 * dp).toInt()
    for (block in wall.blocks) {
        if (block.next) {
            // In "contrast" every border is white, a white frame would not show there (themes.css).
            box(block.from - frame, top - frame, block.to + frame, bottom + frame, if (c === ContrastColors) c.blue else c.text)
        }
        box(block.from, top, block.to, bottom, if (block.post) c.red else c.border)
        for (part in block.parts) {
            when (part.brick) {
                Brick.STANDING -> box(part.from, top + pad, part.to, bottom - pad, c.gold)
                Brick.CLEARED -> {
                    box(part.from, top + pad, part.to, bottom - pad, c.night)
                    box(part.from, bottom - pad - (3 * dp).toInt(), part.to, bottom - pad, c.green)
                }
                Brick.MISSING -> {
                    // Stripes in steps of whole blocks, no slanted line.
                    val step = maxOf(1, (2 * dp).toInt())
                    for (y in top + pad until bottom - pad step step) for (x in part.from until part.to step step) {
                        val red = ((x - part.from) + (y - top)) / step / 2 % 2 == 0
                        box(x, y, minOf(x + step, part.to), minOf(y + step, bottom - pad), if (red) c.red else c.gold)
                    }
                }
            }
        }
    }
    val dot = maxOf(1, (1.4f * dp).toInt())
    val wide = ARROW[0].length * dot
    val left = (wall.arrow - wide / 2).coerceIn(-frame, maxOf(-frame, width - frame - wide))   // whole, also at both ends
    drawPixels(canvas, ARROW, mapOf('x' to if (late) c.red else c.text), dot, left.toFloat(), 0f)
    return bitmap
}
