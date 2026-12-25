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

/** The pet's picture, awake or with closed [eyesClosed]; the egg has no eyes. */
fun petRows(sprite: String, eyesClosed: Boolean): List<String> =
    (if (eyesClosed) closedEyes(sprite) else null) ?: ALL_SPRITES.getValue(sprite)

private val HEART = listOf(".rr.rr.", "rwrrrrr", "rrrrrrr", ".rrrrr.", "..rrr..", "...r...")
private val SLEEP = listOf("www", "..w", ".w.", "www")
private val DROP = listOf(".b.", "bwb", "bbb")

/** Above a lonely pet (st_raincloud in sprites.js). */
private val RAIN_CLOUD = listOf("...aaa....", "..aAAAaa..", ".aAAAAAAa.", "aAAAAAAAAa", ".aaaaaaaa.", "..b..b..b.", ".b..b..b..")

/** The pet's picture in its own pixels: room around the biggest pet (24 × 21) for hopping, hearts and "z z". */
const val PET_WIDE = 34
const val PET_HIGH = 29
/** The same for a flat widget: less room above, so the pet itself is not tiny. */
const val PET_HIGH_FLAT = 24
/** One step of a [PetFrame] in those pixels, as on the page (--p in style.css). */
private const val STEP = 2

/** How far a pet [columns] wide stands from the picture's left edge: in its middle. */
fun petMargin(columns: Int): Int = (PET_WIDE - columns) / 2

/** The pet's blanket at night (blanket() in sprites.js), for a pet [columns] wide: one pixel wider on both sides. */
fun blanketRows(columns: Int): List<String> =
    listOf(".." to '7', ".7" to '5', "7" to '5', "7" to '8', "7" to '6', "7" to '7').map { (edge, fill) ->
        edge + fill.toString().repeat(columns + 2 - 2 * edge.length) + edge.reversed()
    }

/** How much higher the sleeping pet [rows] lies under it: the blanket ends below its face ("k" = eyes and mouth), as in petBed() in stage.js. */
fun bedLift(rows: List<String>): Int = maxOf(2, rows.indexOfLast { 'k' in it } + 8 - rows.size)

/** The pet thinks of its wish: a paw in a bubble ("k" its line, "w" its paper), and two blocks towards the pet's ear. */
val THOUGHT: List<String> = run {
    val line = "k".repeat(PAW[0].length + 4)
    val space = "k" + "w".repeat(PAW[0].length + 2) + "k"
    val bubble = listOf(line, space) + PAW.map { "kw" + it.replace('.', 'w') + "wk" } + listOf(space, line)
    bubble.map { "......$it" } + listOf("kkkk", "kwwk", "kwwk", "kkkk").map { "...$it" + ".".repeat(15) } +
        listOf("kkk", "kwk", "kkk").map { it + ".".repeat(19) }
}

/** The same above the pet's head, for the stage: only one block, below the bubble. */
val THOUGHT_OVER: List<String> = THOUGHT.take(14).map { it.drop(6) } +
    listOf("....", "kkkk", "kwwk", "kwwk", "kkkk").map { "....$it" + ".".repeat(8) }

/** Without a block, where there is no room for it. */
val THOUGHT_LOW: List<String> = THOUGHT_OVER.take(14)

/** Colors of the bubble as on the page (.stage-talk in style.css), the paw darker than on a quest, to be seen on the light paper. */
fun thoughtColors(c: KwestoColors): Map<Char, Color> =
    if (c.pixelTones.size == 4) mapOf('k' to c.pixelTones[0], 'w' to c.pixelTones[3], 'o' to c.pixelTones[1])
    else mapOf('k' to c.border, 'w' to Color(0xFFF6E7E2), 'o' to Color(0xFFA05A14))

/**
 * One [frame] of the pet, [dot] screen pixels per pixel, [high] of them high ([PET_HIGH] or [PET_HIGH_FLAT]). The feet are on the picture's
 * lower edge. [thinks]: its bubble takes the place of the right heart. [inBed]: it lies under its blanket.
 * [bright]: it stands before the meadow's day sky, which in a scheme with four tones is as light as the "z z".
 */
fun petBitmap(
    sprite: String, mood: PetMood, frame: PetFrame, tones: List<Color>, dot: Int, high: Int = PET_HIGH, thinks: Boolean = false, inBed: Boolean = false,
    bright: Boolean = false,
): Bitmap {
    val bitmap = createBitmap(PET_WIDE * dot, high * dot)
    val canvas = Canvas(bitmap)
    val rows = petRows(sprite + mood.look, frame.eyesClosed)
    val step = STEP * dot
    val left = petMargin(rows[0].length) * dot
    val right = left + rows[0].length * dot
    val top = (high - rows.size - (if (inBed) bedLift(rows) else 0)) * dot
    drawPixels(
        canvas, rows, spriteColors(tones, dim = mood == PetMood.SAD, name = sprite), dot,
        (left + frame.side * step).toFloat(), (top - frame.up * step).toFloat(),
    )
    if (inBed) {
        val blanket = blanketRows(rows[0].length)
        drawPixels(canvas, blanket, spriteColors(tones, name = "blanket"), dot, (left - dot).toFloat(), ((high - blanket.size) * dot).toFloat())
    }
    // What floats around it, in the page's sizes: 2 to the pet's 3, only the cloud's pixels are as big as the pet's.
    val colors = spriteColors(tones)
    val small = maxOf(1, dot * 2 / 3)
    fun around(picture: List<String>, x: Int, y: Int, size: Int = small, own: Map<Char, Color> = colors) =
        drawPixels(canvas, picture, own, size, x.coerceIn(0, bitmap.width - picture[0].length * size).toFloat(), maxOf(0, y).toFloat())
    frame.hearts?.let { rise ->
        around(HEART, left - small, top - (rise + 1) * step)
        if (!thinks) around(HEART, right - 5 * small, top - (rise + 2) * step)
    }
    // Asleep, but tapped awake for the hop (its frames have open eyes): no "z z" meanwhile.
    if (mood == PetMood.ASLEEP && frame.eyesClosed) {
        val ink = if (bright && tones.size == 4) mapOf('w' to tones[0]) else colors
        around(SLEEP, right - 2 * small, top + small, own = ink)
        around(SLEEP, right + 3 * small, top - 4 * small, own = ink)
    }
    if (mood == PetMood.SAD) around(DROP, right - 2 * small, top + 10 * small)
    if (mood == PetMood.LONELY) {   // in the middle, touching its ears
        around(RAIN_CLOUD, (left + right - RAIN_CLOUD[0].length * dot) / 2, top + (4 - RAIN_CLOUD.size) * dot, dot)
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

/** How high the grass is, in the meadow's blocks. The pet stands on the lowest but one. */
const val GRASS_BLOCKS = 3
