package de.kwesto.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap

/**
 * A pixel picture (rows of letters, as in sprites.js) painted into a bitmap, for places where Compose
 * can't draw: the widget "hero" (Glance), a notification's picture, the shared badge picture.
 * Every letter becomes a square of [dot] screen pixels in its color; "." and unknown letters stay
 * see-through. Whole squares only, so nothing gets blurred.
 */
fun pixelBitmap(rows: List<String>, colors: Map<Char, Color>, dot: Int): Bitmap {
    val bitmap = createBitmap(rows.maxOf { it.length } * dot, rows.size * dot)
    drawPixels(Canvas(bitmap), rows, colors, dot, 0f, 0f)
    return bitmap
}

/**
 * A picture in the middle of a square window, [size] screen pixels wide, in the colors [c]: for a
 * notification, whose own background can be light or dark. As big as whole pixels allow.
 */
fun framedPixelBitmap(rows: List<String>, colors: Map<Char, Color>, c: KwestoColors, size: Int): Bitmap {
    val bitmap = createBitmap(size, size)
    val canvas = Canvas(bitmap)
    val line = maxOf(1, size / 24)
    canvas.drawColor(c.border.toArgb())
    canvas.drawRect(
        line.toFloat(), line.toFloat(), (size - line).toFloat(), (size - line).toFloat(),
        Paint().apply { color = c.panel.toArgb() },
    )
    val width = rows.maxOf { it.length }
    val dot = maxOf(1, (size - 4 * line) / maxOf(width, rows.size))
    drawPixels(canvas, rows, colors, dot, ((size - width * dot) / 2).toFloat(), ((size - rows.size * dot) / 2).toFloat())
    return bitmap
}

/** The same onto an existing [canvas], its top left corner at [left], [top]. */
fun drawPixels(canvas: Canvas, rows: List<String>, colors: Map<Char, Color>, dot: Int, left: Float, top: Float) {
    val paint = Paint()
    rows.forEachIndexed { y, row ->
        row.forEachIndexed { x, char ->
            colors[char]?.let {
                paint.color = it.toArgb()
                canvas.drawRect(left + x * dot, top + y * dot, left + (x + 1) * dot, top + (y + 1) * dot, paint)
            }
        }
    }
}
