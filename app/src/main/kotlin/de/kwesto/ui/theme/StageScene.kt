package de.kwesto.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import de.kwesto.data.BossCard
import de.kwesto.data.STAGE_DOT
import de.kwesto.data.STAGE_FOE
import de.kwesto.data.STAGE_HOME
import de.kwesto.data.STAGE_TURF
import de.kwesto.data.STAGE_VIEW
import de.kwesto.data.Season
import de.kwesto.data.StageLayout
import de.kwesto.data.StageParty
import de.kwesto.data.StageView
import de.kwesto.data.bossSprite
import de.kwesto.data.careLevel
import de.kwesto.data.stageBorder
import de.kwesto.data.stageBowlAt
import de.kwesto.data.stageFont
import de.kwesto.data.stageSunAt
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * The picture of the widget "Pet & boss": the page's stage (stage.js and style.css's .stage on the server,
 * v0.14), measure for measure. Without what a widget can't do or doesn't need: snow and rain, the bubble. The
 * pet is not in it, it moves (widget/StageWidget.kt puts it on top).
 *
 * It is painted small first, one pixel per page pixel ([stagePixels], plain numbers, so tests can look at it),
 * and then enlarged with hard edges to the screen's pixels; only the writing is drawn at full size.
 */

/** A picture as plain numbers (ARGB). 0 is see-through. What is painted outside is cut off. */
class PixelSheet(val width: Int, val height: Int) {
    val pixels = IntArray(width * height)

    operator fun get(x: Int, y: Int): Int = pixels[y * width + x]

    /** [right] and [bottom] are the first pixels no longer painted. */
    fun fill(color: Color, left: Int, top: Int, right: Int, bottom: Int) {
        val argb = color.toArgb()
        for (y in maxOf(0, top) until minOf(height, bottom)) {
            for (x in maxOf(0, left) until minOf(width, right)) pixels[y * width + x] = argb
        }
    }

    fun draw(rows: List<String>, colors: Map<Char, Color>, dot: Int, left: Int, top: Int) {
        rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, char ->
                colors[char]?.let { fill(it, left + x * dot, top + y * dot, left + (x + 1) * dot, top + (y + 1) * dot) }
            }
        }
    }

    /** Puts [other] at [left], [top], as far as [inside] says so. */
    fun put(other: PixelSheet, left: Int, top: Int, inside: (x: Int, y: Int) -> Boolean) {
        for (y in 0 until other.height) for (x in 0 until other.width) {
            if (inside(left + x, top + y)) pixels[(top + y) * width + left + x] = other[x, y]
        }
    }
}

// ---- Colors, as in stage.js

/** The sky by care (worst first), four bands from top to bottom. */
private val SKIES = listOf(
    listOf(0xFF0E1016, 0xFF151821, 0xFF1D212C, 0xFF252A36), listOf(0xFF2A2833, 0xFF35323D, 0xFF433D47, 0xFF4F474E),
    listOf(0xFF3D3352, 0xFF5B4568, 0xFF7D5C79, 0xFF9D7A8A), listOf(0xFF5A3F80, 0xFF9A5A98, 0xFFD98AA8, 0xFFF6C4B8),
    listOf(0xFF7A5AB0, 0xFFC67FBE, 0xFFF3ADC0, 0xFFFFE0CF),
).map { bands -> bands.map { Color(it) } }

/** How much of the season's color the land and the hills lose, by care. */
private val TIRED = listOf(0.62f, 0.45f, 0.2f, 0f, 0f)
private val HILLS_TIRED = listOf(0.8f, 0.65f, 0.4f, 0.05f, 0f)

private val NIGHT_SKY = listOf(Color(0xFF14081A), Color(0xFF1B0C22), Color(0xFF22102A))
private val NIGHT_HILLS = Color(0xFF1C0D20)
private val NIGHT_TURF = Color(0xFF5A2A50)
private val NIGHT_SOIL = Color(0xFF35152F)
private val STAR = Color(0xFFCFC8E8)
private val SIGN_LINE = Color(0xFF3D2447)
private val SIGN_NAME = Color(0xFFE8C9C4)
private val SIGN_DAYS = Color(0xFFFFC53D)
private val SHADOW = Color(0xFF0A0305)
private val ASLEEP = Color(0xFFF6E7E2)

private fun colors(vararg letters: Pair<Char, Long>) = letters.associate { (letter, color) -> letter to Color(color) }
private val CLOUD_STORM = colors('a' to 0xFF4A5060, 'w' to 0xFF5D6478, 'A' to 0xFF343947)
private val CLOUD_GREY = colors('a' to 0xFF777886, 'w' to 0xFF8F909C, 'A' to 0xFF5A5A68)
private val CLOUD_ROSE = colors('a' to 0xFFC9A89C, 'w' to 0xFFE0C4B4, 'A' to 0xFFA08078)
private val SUN_PALE = colors('y' to 0xFF9A8A78, 'o' to 0xFF7A6C60, 'w' to 0xFFAA9A88)
private val ROSE = colors('r' to 0xFFFF6F91)
private val BUTTER = colors('r' to 0xFFFFE08A)
private val LILAC = colors('r' to 0xFFB9A3E3)
private val PALE = colors('r' to 0xFFE8E8F0)
private val STRAW = colors('g' to 0xFFC99A45, 'G' to 0xFF94692A)
private val SNOWY = colors('a' to 0xFFE6EEF8, 'A' to 0xFFB9C7DC)
private val DARK_ROCK = colors('a' to 0xFF5A4058, 'A' to 0xFF3D2A3C)

/** One thing on the ground: its picture, how big its pixels are, its own colors. */
private class Plant(val name: String, val dot: Int, val colors: Map<Char, Color> = emptyMap())

/** A season: ground, hills, and what grows one after another. */
private class Ground(turf: Long, soil: Long, hills: Long, val grow: List<Plant>) {
    val turf = Color(turf)
    val soil = Color(soil)
    val hills = Color(hills)
}

private val GROUNDS = mapOf(
    Season.SPRING to Ground(
        0xFF6FBF5A, 0xFF2F6B3A, 0xFF3F7A48,
        listOf(Plant("tulip", 4, ROSE), Plant("grass", 3), Plant("tulip", 4, BUTTER), Plant("bloom", 4, LILAC), Plant("grass", 3), Plant("tulip", 4, PALE)),
    ),
    Season.SUMMER to Ground(
        0xFF2F8A45, 0xFF1F5732, 0xFF2D5A34,
        listOf(Plant("sunflower", 4), Plant("grass", 3), Plant("bloom", 4), Plant("sunflower", 4), Plant("bush", 3), Plant("bloom", 4, PALE)),
    ),
    Season.AUTUMN to Ground(
        0xFFB0702E, 0xFF6B4020, 0xFF7A4A26,
        listOf(
            Plant("bush", 4, colors('g' to 0xFFD9822E, 'G' to 0xFFA8501E)), Plant("shroom", 4), Plant("grass", 3, STRAW),
            Plant("bush", 3, colors('g' to 0xFFC24A2A, 'G' to 0xFF8A2F1A)), Plant("shroom", 3, colors('r' to 0xFFB07A4A)), Plant("grass", 3, STRAW),
        ),
    ),
    Season.WINTER to Ground(
        0xFFE6EEF8, 0xFF8296B3, 0xFF8FA3C2,
        listOf(Plant("fir", 4), Plant("rock", 3, SNOWY), Plant("snowman", 4), Plant("rock", 3, SNOWY), Plant("fir", 3), Plant("fir", 4)),
    ),
)

/** [this] mixed with [part] of [other], as mixColor() on the page. */
private fun Color.mixed(other: Color, part: Float) = Color(
    red * (1 - part) + other.red * part, green * (1 - part) + other.green * part, blue * (1 - part) + other.blue * part,
)

// ---- The picture

/** A painted surface in a scheme with only four tones takes one of them too, like the pictures. */
private fun Color.toned(tones: List<Color>): Color = if (tones.size == 4) toTones(mapOf('x' to this), tones).getValue('x') else this

private fun rowsOf(name: String): List<String> = STAGE_SPRITES[name] ?: ALL_SPRITES.getValue(name)

private fun palette(name: String, tones: List<Color>, own: Map<Char, Color> = emptyMap()): Map<Char, Color> =
    (spritePalette(name) + own).let { if (tones.size == 4) toTones(it, tones) else it }

/**
 * Paints the parts of a stage on [sheet], in page pixels. Its ground begins at [view]. Your land goes from the left up
 * to the border `g`, from there on it is the boss's night. In [season], under the sky of this [care].
 */
internal class Scenery(val sheet: PixelSheet, val view: Int, val tones: List<Color>, val season: Season, val care: Int?) {
    private val level = careLevel(care)
    private val ground = GROUNDS.getValue(season)
    val turf = ground.turf.mixed(Color(0xFF5A4630), TIRED[level]).toned(tones)
    val soil = ground.soil.mixed(Color(0xFF3D3020), TIRED[level]).toned(tones)
    private val hills = ground.hills.mixed(Color(0xFF231D20), HILLS_TIRED[level]).toned(tones)
    private val width = sheet.width

    /** A picture standing on the ground, or [bottom] above it. */
    fun put(name: String, dot: Int, left: Int, bottom: Int = 0, own: Map<Char, Color> = emptyMap()) {
        val rows = rowsOf(name)
        sheet.draw(rows, palette(name, tones, own), dot, left, view - bottom - rows.size * dot)
    }

    fun hang(name: String, dot: Int, left: Int, top: Int, own: Map<Char, Color> = emptyMap()) =
        sheet.draw(rowsOf(name), palette(name, tones, own), dot, left, top)

    /** A picture that repeats from [from] on and is cut off at [to]. */
    private fun repeated(name: String, dot: Int, colors: Map<Char, Color>, from: Int, to: Int, top: Int) {
        val rows = STAGE_SPRITES.getValue(name)
        val strip = PixelSheet(to - from, rows.size * dot)
        for (left in 0 until strip.width step rows[0].length * dot) strip.draw(rows, colors, dot, left, 0)
        sheet.put(strip, from, top) { x, y -> y >= 0 && strip[x - from, y - top] != 0 }
    }

    /** A string of lights or pennants across your land. */
    fun string(name: String, g: Int) = repeated(name, 3, palette(name, tones), 0, g, 6)

    private fun bands(colors: List<Color>, ends: List<Int>, left: Int, right: Int) {
        var top = 0
        colors.zip(ends).forEach { (color, end) ->
            val bottom = (view * end / 100f).roundToInt()
            sheet.fill(color.toned(tones), left, top, right, bottom)
            top = bottom
        }
    }

    /** Yours by care, on the other side always night. */
    fun sky(g: Int) {
        bands(SKIES[level], listOf(24, 46, 64, 100), 0, g)
        bands(NIGHT_SKY, listOf(34, 62, 100), g, width)
        val night = width - g
        if (night > 0) repeat((night + 25) / 26) { i ->
            val left = g + 8 + (i * 53) % maxOf(10, night - 14)
            val top = 6 + (i * 19) % 46
            sheet.fill(STAR.toned(tones), left, top, left + 3, top + 3)
        }
    }

    fun sunAndClouds(g: Int) {
        // On a flat stage a high sun would stand above the picture.
        put("sun", 4, minOf(34, (g * 0.2).roundToInt()), minOf(stageSunAt(care), view - 36), if (level <= 1) SUN_PALE else emptyMap())
        when (level) {
            0 -> listOf(6 to 4, 58 to 12, 112 to 4).map { Triple(it, 4, CLOUD_STORM) }
            1 -> listOf(10 to 8, 78 to 18).map { Triple(it, 4, CLOUD_GREY) }
            2 -> listOf(Triple(14 to 12, 3, CLOUD_ROSE))
            else -> emptyList()
        }.forEach { (at, dot, own) -> if (at.first < g - 36) hang("cloud", dot, at.first, at.second, own) }
    }

    /** Each side has its own hills, up to the border. */
    fun hills(g: Int) {
        repeated("hills", 5, mapOf('x' to hills), 0, g, view - 50)
        repeated("hills", 4, mapOf('x' to NIGHT_HILLS.toned(tones)), g, width, view - 40)
    }

    /**
     * What grows, from left to right. New land gets the next one, the old ones stay where they are. Nothing grows in the
     * first [bare] places and where something stands ([taken]).
     */
    fun plants(g: Int, bare: Int = 0, taken: List<IntRange> = emptyList()) {
        val buds = listOf(Plant("grass", 3, mapOf('g' to turf, 'G' to soil)), Plant("bud", 3), null)
        for (i in bare until (g - 6) / 32) {
            val plant = when {
                level >= 3 -> ground.grow[i % 6]
                level == 2 -> buds[i % 3]
                level == 1 -> listOf(Plant("tuft", 3), null, Plant("rock", 3))[i % 3]
                else -> listOf(Plant("branch", 4), null, null)[i % 3]
            } ?: continue
            val left = 4 + i * 32
            val right = left + STAGE_SPRITES.getValue(plant.name)[0].length * plant.dot
            if (taken.none { left <= it.last + 3 && right >= it.first - 3 }) put(plant.name, plant.dot, left, own = plant.colors)
        }
    }

    /** What the boss leaves lying around, [i]: every second one is a rock. Its right edge is at [right]. */
    fun mess(boss: String, i: Int, right: Int) {
        val name = if (i % 2 == 1) "rock" else BOSS_MESS[boss] ?: "rock"
        put(name, 3, right - rowsOf(name)[0].length * 3, own = if (i % 2 == 1) DARK_ROCK else emptyMap())
    }

    /** The strip of ground, [high] pixels: a light edge on the soil, brighter from [wonFrom] on. */
    fun ground(g: Int, high: Int = STAGE_TURF, wonFrom: Int = g) {
        sheet.fill(soil, 0, view, g, view + high)
        sheet.fill(NIGHT_SOIL.toned(tones), g, view, width, view + high)
        sheet.fill(turf, 0, view, g, view + high / 2)
        sheet.fill(NIGHT_TURF.toned(tones), g, view, width, view + high / 2)
        sheet.fill(turf.mixed(Color.White, 0.35f), wonFrom, view, g, view + high / 2)
    }
}

/** The stage in page pixels, without frame, pet and writing. [bossBar]: the scheme's color for the boss's numbers, [border]: its lines. */
fun stagePixels(stage: StageView, layout: StageLayout, tones: List<Color>, bossBar: Color, border: Color): PixelSheet {
    val width = layout.width
    val view = layout.view
    val sheet = PixelSheet(width, view + STAGE_TURF + layout.bars)
    val g = stageBorder(width, stage.boss)
    val night = width - g   // 0: there is no boss
    with(Scenery(sheet, view, tones, stage.season, stage.pet?.care)) {
        sky(g)
        sunAndClouds(g)
        if (stage.fireworks && night > 0) {
            hang("burst", 4, g + 14, 8)
            if (night >= 120) hang("burst", 3, g + 62, 30, colors('y' to 0xFFFF6F91))
        }
        hills(g)
        // The decorations stand there, or the pet's bowl
        plants(g, bare = if (stage.party != null) 2 else if (stageBowlAt(width, stage) != null) 1 else 0)
        when (stage.party) {
            StageParty.BIRTHDAY -> { put("balloons", 4, 4, 22); put("cake", 3, 18) }
            StageParty.SPRING_FESTIVAL -> { string("pennants", g); put("tulip", 5, 6, own = ROSE); put("tulip", 5, 36, own = BUTTER) }
            StageParty.MIDSUMMER -> { put("logs", 4, 8); put("fire", 5, 10, 8) }
            StageParty.HARVEST_FESTIVAL -> { put("sheaf", 5, 2); put("pumpkin", 4, 38) }
            StageParty.NIGHT_OF_LIGHTS -> { string("lanterns", g); put("fir", 5, 4) }
            null -> {}
        }
        // The boss's side: what it leaves lying around, and the boss itself. The flag marks the border.
        stage.boss?.let { bossSprite(it.key) }?.let { boss ->
            repeat(maxOf(0, (night - STAGE_FOE - 8) / 40)) { i -> mess(boss, i, width - STAGE_FOE - 8 - i * 40) }
            put("flag", 4, g - 4)
            put(boss, STAGE_DOT, width - 6 - rowsOf(boss)[0].length * STAGE_DOT)
        }
        ground(g, wonFrom = if (night > 0) STAGE_HOME else g)
        if (!layout.flat) {
            val top = view + STAGE_TURF
            sheet.fill(soil, 0, top, g, sheet.height)
            sheet.fill(bossBar, g, top, width, sheet.height)
            for (x in g + 3 + 12 until width step 14) sheet.fill(bossBar.mixed(Color.Black, 0.28f), x, top, x + 2, sheet.height)
            sheet.fill(border, 0, top, width, top + 3)
            sheet.fill(border, g, top, g + 3, sheet.height)
        }
    }
    return sheet
}

/** Is a pixel inside the stepped corners of a [width] × [height] window, [inset] smaller on every side? As SteppedArea in widget/WidgetLook.kt. */
fun insideSteps(x: Int, y: Int, width: Int, height: Int, inset: Int): Boolean {
    val side = minOf(x, width - 1 - x) - inset
    val top = minOf(y, height - 1 - y) - inset
    return (side >= 12 && top >= 0) || (side >= 4 && top >= 4) || (side >= 0 && top >= 12)
}

/** The stage in its frame ([rings]: color and thickness, from outside to inside), see-through outside the stepped corners. */
fun framedStage(stage: PixelSheet, rings: List<Pair<Color, Int>>): PixelSheet {
    val line = rings.sumOf { it.second }
    val sheet = PixelSheet(stage.width + 2 * line, stage.height + 2 * line)
    var inset = 0
    rings.forEach { (color, thick) ->
        val argb = color.toArgb()
        for (y in 0 until sheet.height) for (x in 0 until sheet.width) {
            if (insideSteps(x, y, sheet.width, sheet.height, inset)) sheet.pixels[y * sheet.width + x] = argb
        }
        inset += thick
    }
    sheet.put(stage, line, line) { x, y -> insideSteps(x, y, sheet.width, sheet.height, line) }
    return sheet
}

/** The words on the stage. [boss] shows only where the night is wide enough, [won] stands in the bar while there is none. */
class StageWords(val boss: String, val days: String, val won: String)

/**
 * The whole picture on this screen: [density] pixels per dp, and as many as fit into [maxPixels] (Android limits
 * what a widget may send to the launcher). [fontScale]: Android's text size.
 */
fun stageBitmap(stage: StageView, layout: StageLayout, words: StageWords, c: KwestoColors, rings: List<Pair<Color, Int>>, density: Float, fontScale: Float, maxPixels: Int): Bitmap {
    val sheet = framedStage(stagePixels(stage, layout, c.pixelTones, c.bossBar, c.border), rings)
    val scale = minOf(layout.unit * density, sqrt(maxPixels.toFloat() / (sheet.width * sheet.height)))
    val small = Bitmap.createBitmap(sheet.pixels, sheet.width, sheet.height, Bitmap.Config.ARGB_8888)
    val bitmap = createBitmap((sheet.width * scale).roundToInt(), (sheet.height * scale).roundToInt())
    val canvas = Canvas(bitmap)
    canvas.drawBitmap(small, null, Rect(0, 0, bitmap.width, bitmap.height), Paint().apply { isFilterBitmap = false })
    // From here on in page pixels, from the picture's corner inside the frame
    canvas.scale(scale, scale)
    canvas.translate(layout.line.toFloat(), layout.line.toFloat())
    StageWriting(canvas, stage, layout, words, c.pixelTones, stageFont(fontScale)).draw()
    return bitmap
}

/** The pet's bowl, one pixel [dot] big, greyed while the pet can't eat now ([can] false). In four tones it gets one tone darker. */
fun bowlPixels(can: Boolean, tones: List<Color>, dot: Int = STAGE_DOT): PixelSheet {
    val rows = SPRITES.getValue("bowl")
    val colors = if (can || tones.size == 4) spriteColors(tones, dim = !can, name = "bowl") else spritePalette("bowl").mapValues { (_, c) -> greyed(c, light = 1f) }
    return PixelSheet(rows[0].length * dot, rows.size * dot).apply { draw(rows, colors, dot, 0, 0) }
}

/**
 * The bowl with its [label] below it (.stage-bowl on the page), a picture of its own: it stands in front of the pet and
 * takes taps. [scale]: screen pixels per page pixel. The label may be wider than the bowl, which then stands in its middle.
 */
fun bowlBitmap(label: String, can: Boolean, c: KwestoColors, scale: Float, fontScale: Float): Bitmap {
    val font = stageFont(fontScale)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textSize = 10 * font
    }
    val sheet = bowlPixels(can, c.pixelTones)
    val sign = ceil(paint.measureText(label)) + 10
    val wide = maxOf(sheet.width.toFloat(), sign)
    val high = 13 * font + 4
    val top = sheet.height + 3f
    val bitmap = createBitmap((wide * scale).roundToInt(), ((top + high + 3) * scale).roundToInt())
    val canvas = Canvas(bitmap)
    canvas.scale(scale, scale)
    val left = (wide - sheet.width) / 2
    val small = Bitmap.createBitmap(sheet.pixels, sheet.width, sheet.height, Bitmap.Config.ARGB_8888)
    canvas.drawBitmap(small, null, RectF(left, 0f, left + sheet.width, sheet.height.toFloat()), Paint().apply { isFilterBitmap = false })
    val from = (wide - sign) / 2
    paint.color = c.border.toArgb()
    canvas.drawRect(from, top, from + sign, top + high, paint)
    paint.color = (if (can) c.green else c.panelLight).toArgb()
    canvas.drawRect(from + 2, top + 2, from + sign - 2, top + high - 2, paint)
    paint.color = (if (can) c.ink else c.text).toArgb()
    canvas.drawText(label, from + 5, top + high / 2 - (paint.fontMetrics.ascent + paint.fontMetrics.descent) / 2, paint)
    return bitmap
}

/** Everything written on the stage: the sign with the boss's days, "z Z" and the numbers below. */
private class StageWriting(
    val canvas: Canvas, val stage: StageView, val layout: StageLayout, val words: StageWords, val tones: List<Color>, val font: Float,
) {
    private val border = stageBorder(layout.width, stage.boss)
    private val night = layout.width - border
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply { typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) }

    fun draw() {
        if (stage.asleep && stage.boss != null) {
            paint.textSize = 14f
            write("z Z", layout.width - 8 - paint.measureText("z Z"), layout.view - 72f + 13, ASLEEP.toned(tones))
        }
        if (stage.boss != null) sign()
        if (layout.flat) return
        val middle = layout.view + STAGE_TURF + (layout.bars + 3) / 2f
        if (stage.boss == null) {
            return centered(words.won, middle)
        }
        numbers(stage.boss, middle)
    }

    private fun write(text: String, left: Float, baseline: Float, color: Color) {
        paint.color = color.toArgb()
        canvas.drawText(text, left, baseline, paint)
    }

    private fun box(color: Color, left: Float, top: Float, right: Float, bottom: Float) {
        paint.color = color.toArgb()
        canvas.drawRect(left, top, right, bottom, paint)
    }

    /**
     * In one line above the boss, with his name if there is room. On a lower picture he reaches up to it: then it hangs
     * beside him, or in front of him once the night is narrow.
     */
    private fun sign() {
        paint.textSize = 11 * font
        val above = layout.view >= STAGE_VIEW
        val days = paint.measureText(words.days)
        val name = paint.measureText(words.boss) + 7 * font
        val named = above && name + days + 20 < night
        val wide = days + 14 + (if (named) name else 0f)
        val right = layout.width - (if (!above && night >= wide + STAGE_FOE + 12) STAGE_FOE.toFloat() else 7f)
        val high = 13 * font + 6
        box(SIGN_LINE.toned(tones), right - wide, 5f, right, 5 + high)
        box(NIGHT_SKY[0].toned(tones), right - wide + 2, 7f, right - 2, 3 + high)
        if (named) write(words.boss, right - wide + 7, 8 + 10 * font, SIGN_NAME.toned(tones))
        write(words.days, right - 7 - days, 8 + 10 * font, SIGN_DAYS.toned(tones))
    }

    /** Your side: the care beside a small sun (the egg has none). The boss's: its HP, of how many only where it fits. */
    private fun numbers(boss: BossCard, middle: Float) {
        stage.pet?.care?.let { care ->
            val sun = STAGE_SPRITES.getValue("sun")
            paint.textSize = 16 * font
            val text = "$care %"
            val left = (border - 21 - paint.measureText(text)) / 2
            val top = middle.roundToInt() - sun.size
            val colors = palette("sun", tones)
            sun.forEachIndexed { y, row ->
                row.forEachIndexed { x, char ->
                    colors[char]?.let { box(it, left.roundToInt() + x * 2f, top + y * 2f, left.roundToInt() + x * 2f + 2, top + y * 2f + 2) }
                }
            }
            shadowed(text, left + 21, middle)
        }
        val hp = "${boss.hp}"
        val of = "/ ${boss.hpMax}"
        paint.textSize = 16 * font
        val first = paint.measureText(hp)
        paint.textSize = 12.8f * font
        val second = paint.measureText(of) + 5
        val room = first + second <= night - 9
        val left = border + 3 + (night - 3 - first - (if (room) second else 0f)) / 2
        if (room) shadowed(of, left + first + 5, middle)
        paint.textSize = 16 * font
        shadowed(hp, left, middle)
    }

    /** Across the whole bar, on two lines where one is too long (the first day's words). */
    private fun centered(text: String, middle: Float) {
        val room = layout.width - 12f
        paint.textSize = 12.8f * font
        val lines = if (paint.measureText(text) <= room) listOf(text) else {
            val cut = text.indices.filter { text[it] == ' ' }.minByOrNull { abs(it - text.length / 2) } ?: text.length
            listOf(text.take(cut), text.drop(cut).trim())
        }
        if (lines.size > 1) paint.textSize = 10.5f * font
        val widest = lines.maxOf { paint.measureText(it) }
        if (widest > room) paint.textSize *= room / widest
        lines.forEachIndexed { i, line ->
            shadowed(line, (layout.width - paint.measureText(line)) / 2, middle + (i - (lines.size - 1) / 2f) * 12 * font)
        }
    }

    /** White with the hard shadow of the page's bars, so it can be read on any ground. */
    private fun shadowed(text: String, left: Float, middle: Float) {
        val baseline = middle - (paint.fontMetrics.ascent + paint.fontMetrics.descent) / 2
        write(text, left + 2, baseline + 2, SHADOW)
        write(text, left + 1, baseline + 1, SHADOW)
        write(text, left, baseline, Color.White)
    }
}
