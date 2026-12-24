package de.kwesto.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import de.kwesto.data.PetFrame
import de.kwesto.data.PetMood
import kotlin.math.sqrt

/**
 * The pictures of the widget "pet" (widget/PetWidget.kt), draft P3: the meadow behind the pet, and the
 * pet itself with what floats around it (hearts, "z z", a drop, a rain cloud).
 */

/** The rows that change when a pet closes its eyes: sprites.js has only open ones. */
private val CLOSED_EYES = mapOf(
    "fox" to mapOf(5 to "kokkooookkok"),
    "owl" to mapOf(3 to "knnnnnnnnnnk", 4 to "knnnnnnnnnnk", 5 to "kkkknyynkkkk"),
    "baby_dragon" to mapOf(4 to ".kgkkggkkgk."),
    "blob" to mapOf(4 to ".kbkkbbkkbk."),
)

/** The pet's picture, awake or with closed [eyesClosed]; the egg has no eyes. */
fun petRows(sprite: String, eyesClosed: Boolean): List<String> {
    val closed = if (eyesClosed) CLOSED_EYES[sprite].orEmpty() else emptyMap()
    return SPRITES.getValue(sprite).mapIndexed { i, row -> closed[i] ?: row }
}

private val HEART = listOf(".rr.rr.", "rwrrrrr", "rrrrrrr", ".rrrrr.", "..rrr..", "...r...")
private val SLEEP = listOf("www", "..w", ".w.", "www")
private val DROP = listOf(".b.", "bwb", "bbb")

/** Above a lonely pet (st_raincloud in sprites.js). */
private val RAIN_CLOUD = listOf("...aaa....", "..aAAAaa..", ".aAAAAAAa.", "aAAAAAAAAa", ".aaaaaaaa.", "..b..b..b.", ".b..b..b..")

/** The pet's picture in its own pixels: room around the 12 × 12 pet for hopping, hearts and "z z". */
const val PET_WIDE = 18
const val PET_HIGH = 17
/** The same for a flat widget: less room above, so the pet itself is not tiny. */
const val PET_HIGH_FLAT = 14
private const val PET_SIZE = 12

/** One [frame] of the pet, [dot] screen pixels per pixel, [high] of them high ([PET_HIGH] or [PET_HIGH_FLAT]). The feet are on the picture's lower edge. */
fun petBitmap(sprite: String, mood: PetMood, frame: PetFrame, tones: List<Color>, dot: Int, high: Int = PET_HIGH): Bitmap {
    val bitmap = createBitmap(PET_WIDE * dot, high * dot)
    val canvas = Canvas(bitmap)
    val rows = petRows(sprite + mood.look, frame.eyesClosed)
    val left = (PET_WIDE - rows[0].length) / 2 + frame.side
    val top = high - rows.size - frame.up
    drawPixels(canvas, rows, spriteColors(tones, dim = mood == PetMood.SAD, name = sprite), dot, (left * dot).toFloat(), (top * dot).toFloat())
    val colors = spriteColors(tones)
    val small = maxOf(1, dot * 2 / 5)
    val petTop = (high - PET_SIZE) * dot
    val right = (PET_WIDE + PET_SIZE) / 2 * dot   // the pet's right edge
    fun around(picture: List<String>, x: Int, y: Int) =
        drawPixels(canvas, picture, colors, small, x.coerceIn(0, bitmap.width - picture[0].length * small).toFloat(), maxOf(0, y).toFloat())
    frame.hearts?.let { rise ->
        around(HEART, 3 * dot - dot / 2, petTop - dot - rise * dot)
        around(HEART, right - 2 * dot, petTop - 2 * dot - rise * dot)
    }
    // Asleep, but tapped awake for the hop (its frames have open eyes): no "z z" meanwhile.
    if (mood == PetMood.ASLEEP && frame.eyesClosed) {
        around(SLEEP, right - dot, petTop + dot / 2)
        around(SLEEP, right + dot, petTop - dot * 3 / 2)
    }
    if (mood == PetMood.SAD) around(DROP, right - dot, petTop + 4 * dot)
    if (mood == PetMood.LONELY) {   // in the middle, touching its ears, in the sizes of the page's stage (3 to the pet's 5)
        val size = maxOf(1, dot * 3 / 5)
        val x = (bitmap.width - RAIN_CLOUD[0].length * size) / 2
        val y = (high - rows.size) * dot + dot * 12 / 5 - RAIN_CLOUD.size * size
        drawPixels(canvas, RAIN_CLOUD, colors, size, x.toFloat(), maxOf(0, y).toFloat())
    }
    return bitmap
}

/** The meadow's colors by letter: s sky, c clouds or stars, g grass, G darker grass. */
fun meadowColors(night: Boolean, sad: Boolean, tones: List<Color>): Map<Char, Color> {
    // Four tones (Handheld): the pet has all of them, so the sky takes the lightest, at night the darkest.
    if (tones.size == 4) {
        return if (night) mapOf('s' to tones[0], 'c' to tones[3], 'g' to tones[1], 'G' to tones[0])
        else mapOf('s' to tones[if (sad) 2 else 3], 'c' to tones[if (sad) 3 else 2], 'g' to tones[1], 'G' to tones[0])
    }
    val colors = when {
        night -> listOf(0xFF141833, 0xFFE8E8F0, 0xFF1B4A35, 0xFF12382A)
        sad -> listOf(0xFF59626F, 0xFF79828F, 0xFF4C6656, 0xFF3D5447)
        else -> listOf(0xFF7FB7D6, 0xFFE8F1F5, 0xFF2FBF71, 0xFF1E8A50)
    }
    return "scgG".toList().zip(colors.map { Color(it) }).toMap()
}

private val CLOUDS = listOf("..xxx..........", ".xxxxx.........", "............xx.", "...........xxxx")
private val STARS = listOf("..x...........", ".......x......", "...........x..", "....x.........", ".............x")

/**
 * How many pixels the meadow may have. An Android widget's pictures travel to the launcher, so they must
 * not get too big: this many take 2 MB in the 16-bit colors of [meadowBitmap].
 */
private const val MEADOW_PIXELS = 980_000f

/**
 * Screen pixels per dp for a meadow of [width] × [height] dp: the screen's own [density], so the launcher
 * needn't stretch (blur) the picture. The whole area counts, not the longer side: a wide widget is
 * mostly flat. Only a very big one is painted smaller.
 */
fun meadowScale(width: Float, height: Float, density: Float): Float = minOf(density, sqrt(MEADOW_PIXELS / (width * height)))

/**
 * The meadow, [width] × [height] screen pixels in blocks of [block]: sky, clouds or stars, and
 * grass along the lower edge. Nothing in it is see-through, so 16-bit colors do (half the memory).
 */
fun meadowBitmap(width: Int, height: Int, block: Int, night: Boolean, colors: Map<Char, Color>): Bitmap {
    val bitmap = createBitmap(maxOf(1, width), maxOf(1, height), Bitmap.Config.RGB_565)
    val canvas = Canvas(bitmap)
    val paint = Paint()
    fun fill(letter: Char, left: Int, top: Int, right: Int, bottom: Int) {
        paint.color = colors.getValue(letter).toArgb()
        canvas.drawRect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat(), paint)
    }
    canvas.drawColor(colors.getValue('s').toArgb())
    // Stars are single small blocks, clouds bigger ones; spread over the width.
    val sky = if (night) STARS else CLOUDS
    val part = if (night) maxOf(1, block / 2) else block
    val across = width.toFloat() / sky[0].length
    sky.forEachIndexed { y, row ->
        row.forEachIndexed { x, char ->
            if (char == 'x') {
                val left = (x * across).toInt()
                val top = (y + 1) * block + (if (night) y * block else 0)
                fill('c', left, top, if (night) left + part else ((x + 1) * across).toInt(), top + part)
            }
        }
    }
    val grass = height - GRASS_BLOCKS * block
    fill('g', 0, grass, width, height)
    // Tufts: every second block of the edge sticks out darker.
    var x = 0
    while (x < width) {
        fill('G', x, grass + (if (x / block % 4 == 0) 0 else block / 2), minOf(width, x + block), grass + block)
        x += 2 * block
    }
    return bitmap
}

/** How high the grass is, in the meadow's blocks. */
const val GRASS_BLOCKS = 3
