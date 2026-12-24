package de.kwesto.ui.theme

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import androidx.compose.ui.graphics.Color
import androidx.core.graphics.createBitmap
import de.kwesto.data.ArenaPlaces
import de.kwesto.data.Season
import de.kwesto.data.arenaTurf
import kotlin.math.roundToInt

/**
 * The box in the widget "Boss & Begegnung": behind the boss his night, after a win your land, both from the quest
 * page's stage (StageScene.kt). Small like there, one pixel per dp; [arenaBitmap] enlarges it.
 */

/** Below this width it shows only a part of the scenery: no sun, nothing lying around. */
const val ARENA_WIDE = 150

/** Where a small piece is cut out of the land: a hill in the middle, the sun left out. */
private const val CUT_AT = 62

/** Your land is well cared for here: the widget doesn't know the pet, and it has just been won. */
private const val ARENA_CARE = 82

/** Your land in its season, without the flag and who visits: they stand on top and move or can be tapped ([places]). */
fun landArena(width: Int, height: Int, season: Season, places: ArenaPlaces, tones: List<Color>): PixelSheet {
    val cut = if (width < ARENA_WIDE) CUT_AT else 0
    val sheet = PixelSheet(width + cut, height)
    val turf = arenaTurf(height)
    with(Scenery(sheet, height - turf, tones, season, ARENA_CARE)) {
        sky(sheet.width)
        if (cut == 0) sunAndClouds(sheet.width)
        hills(sheet.width)
        plants(sheet.width, taken = places.taken.map { it.first + cut..it.last + cut })
        ground(sheet.width, turf)
    }
    return PixelSheet(width, height).apply { sheet.pixels.indices.forEach { i ->
        val x = i % sheet.width - cut
        if (x >= 0) pixels[i / sheet.width * width + x] = sheet.pixels[i]
    } }
}

/** The night of the [boss], who will stand in its middle, [wide] dp wide. He is not in it, his pixels are finer: [arenaBitmap] draws him. */
fun nightArena(width: Int, height: Int, boss: String, wide: Int, tones: List<Color>): PixelSheet {
    val sheet = PixelSheet(width, height)
    val turf = arenaTurf(height)
    with(Scenery(sheet, height - turf, tones, Season.SPRING, null)) {   // the night knows neither season nor care
        sky(0)
        hills(0)
        if (width >= ARENA_WIDE) {   // on both sides of the boss
            mess(boss, 0, (width - wide) / 2 - 14)
            mess(boss, 1, (width - wide) / 2 - 54)
            mess(boss, 0, (width + wide) / 2 + 48)
            mess(boss, 1, (width + wide) / 2 + 76)
        }
        ground(0, turf)
    }
    return sheet
}

/**
 * [sheet] enlarged with hard edges, [scale] screen pixels per dp, and in its middle the [boss], [dot] screen pixels per
 * pixel of his picture. Nothing in it is see-through: 16-bit colors do.
 */
fun arenaBitmap(sheet: PixelSheet, scale: Float, boss: String? = null, dot: Int = 1, tones: List<Color> = emptyList()): Bitmap {
    val small = Bitmap.createBitmap(sheet.pixels, sheet.width, sheet.height, Bitmap.Config.ARGB_8888)
    val bitmap = createBitmap((sheet.width * scale).roundToInt(), (sheet.height * scale).roundToInt(), Bitmap.Config.RGB_565)
    val canvas = Canvas(bitmap)
    canvas.drawBitmap(small, null, Rect(0, 0, bitmap.width, bitmap.height), Paint().apply { isFilterBitmap = false; isDither = false })
    if (boss != null) {
        val rows = ALL_SPRITES.getValue(boss)
        val ground = ((sheet.height - arenaTurf(sheet.height)) * scale).roundToInt()
        drawPixels(canvas, rows, spriteColors(tones, name = boss), dot, ((bitmap.width - rows[0].length * dot) / 2).toFloat(), (ground - rows.size * dot).toFloat())
    }
    return bitmap
}

/** Your flag, and the same with its cloth in the wind: the outer half one pixel lower. */
val FLAG_PICTURES = listOf(
    STAGE_SPRITES.getValue("flag"),
    listOf("ayy...", "ayyyy.", "ayNyyy", "ayyyyy", "ay.yy.", "a.....", "a.....", "a.....", "a....."),
)
