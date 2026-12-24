package de.kwesto.share

import de.kwesto.data.DAY_MS
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.format.DateFormat
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import de.kwesto.R
import de.kwesto.data.NewBadge
import de.kwesto.ui.theme.GlutColors
import de.kwesto.ui.theme.drawPixels
import de.kwesto.ui.theme.pixelBitmap
import de.kwesto.ui.theme.sealColors
import de.kwesto.ui.theme.sealRows
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * A badge as a picture: its wax seal (ui/theme/Seals.kt) for the notification "new badge", and the
 * card to share (draft B3: gold edge, hard shadow, seal, name, date, "KWESTO"; always in
 * Glut, whatever scheme the account uses). Sharing gives nothing in the game: it's only a picture.
 */
object BadgeShare {
    /** The names, copied from the server's i18n.js ("badge.…"). A badge missing here: [R.string.badge_unknown]. */
    internal val NAMES = mapOf(
        "bosses" to R.string.badge_bosses, "streak" to R.string.badge_streak, "level" to R.string.badge_level,
        "on_time" to R.string.badge_on_time, "first_pet" to R.string.badge_first_pet,
        "first_project" to R.string.badge_first_project, "on_time_row" to R.string.badge_on_time_row,
        "keep_going" to R.string.badge_keep_going, "week_goals" to R.string.badge_week_goals,
        "unbreakable" to R.string.badge_unbreakable, "companion" to R.string.badge_companion,
        "collector" to R.string.badge_collector, "monsters" to R.string.badge_monsters,
        "big_project" to R.string.badge_big_project, "perfect_week" to R.string.badge_perfect_week,
        "anniversary" to R.string.badge_anniversary, "first_win" to R.string.badge_first_win,
        "rewarded" to R.string.badge_rewarded, "namer" to R.string.badge_namer,
        "fully_equipped" to R.string.badge_fully_equipped, "xray" to R.string.badge_xray,
        "close_call" to R.string.badge_close_call, "saver" to R.string.badge_saver, "stylish" to R.string.badge_stylish,
        "comeback" to R.string.badge_comeback, "bullseye" to R.string.badge_bullseye,
        "undecided" to R.string.badge_undecided, "identity_crisis" to R.string.badge_identity_crisis,
        "regular" to R.string.badge_regular, "back_from_holiday" to R.string.badge_back_from_holiday,
        "final_whistle" to R.string.badge_final_whistle, "got_up" to R.string.badge_got_up,
        "weekend_warrior" to R.string.badge_weekend_warrior, "pet_birthday" to R.string.badge_pet_birthday,
        "archivist" to R.string.badge_archivist, "travellers" to R.string.badge_travellers,
        "wheel_of_year" to R.string.badge_wheel_of_year, "good_intentions" to R.string.badge_good_intentions,
        "lucky_day" to R.string.badge_lucky_day,
    )

    /** "10 bosses defeated". Names without a number simply leave the step out. */
    fun name(context: Context, badge: NewBadge): String =
        NAMES[badge.key]?.let { context.getString(it, badge.step) } ?: context.getString(R.string.badge_unknown)

    /** The seal alone, [dot] screen pixels per pixel. */
    fun seal(badge: NewBadge, dot: Int): Bitmap = pixelBitmap(sealRows(badge.key, badge.tier), sealColors(badge.tier), dot)

    /**
     * The seal in the middle of a wide picture (2 : 1), for the notification opened up: Android
     * shows a big picture about that shape and would cut a tall seal otherwise.
     */
    fun wideSeal(badge: NewBadge, dot: Int): Bitmap {
        val rows = sealRows(badge.key, badge.tier)
        val height = (rows.size + 2) * dot
        val bitmap = createBitmap(height * 2, height)
        drawPixels(Canvas(bitmap), rows, sealColors(badge.tier), dot, (height * 2 - rows[0].length * dot) / 2f, dot.toFloat())
        return bitmap
    }

    /** The day as the phone writes it ("19.12.2026"); the server's text when it isn't a date. */
    private fun date(day: String): String = runCatching {
        val locale = Locale.getDefault()
        LocalDate.parse(day).format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, "ddMMyyyy"), locale))
    }.getOrDefault(day)

    /** The card to share, like the draft (300 × 300 there), here [SCALE] times as big for a sharp picture. */
    fun card(context: Context, badge: NewBadge): Bitmap {
        val s = SCALE
        val c = GlutColors
        val bitmap = createBitmap(300 * s, 300 * s)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        fun box(color: Int, left: Int, top: Int, right: Int, bottom: Int) {
            paint.color = color
            canvas.drawRect((left * s).toFloat(), (top * s).toFloat(), (right * s).toFloat(), (bottom * s).toFloat(), paint)
        }
        box(c.border.toArgb(), 12, 12, 300, 300)   // the hard shadow, offset
        box(c.gold.toArgb(), 0, 0, 288, 288)       // the gold edge
        box(c.night.toArgb(), 8, 8, 280, 280)
        val rows = sealRows(badge.key, badge.tier)
        val dot = 8 * s
        drawPixels(canvas, rows, sealColors(badge.tier), dot, (144 * s - rows[0].length * dot / 2f), 24f * s)
        paint.textAlign = Paint.Align.CENTER
        fun text(line: String, size: Int, bold: Boolean, color: Int, y: Int) {
            paint.typeface = Typeface.create(Typeface.MONOSPACE, if (bold) Typeface.BOLD else Typeface.NORMAL)
            paint.color = color
            paint.textSize = size * s.toFloat()
            // A long name gets smaller until it fits between the edges.
            while (paint.measureText(line) > 256 * s && paint.textSize > 8 * s) paint.textSize -= s
            canvas.drawText(line, 144f * s, y.toFloat() * s, paint)
        }
        text(name(context, badge).uppercase(Locale.getDefault()), 17, true, c.text.toArgb(), 218)
        text(date(badge.day), 13, false, c.muted.toArgb(), 240)
        text("KWESTO", 12, true, c.green.toArgb(), 266)
        return bitmap
    }

    private const val SCALE = 3

    /**
     * Android's share sheet with the card: the picture goes into the cache's "share" folder (the only
     * one the FileProvider hands out, res/xml/share_paths.xml), the other app gets the right to read
     * that one file. One file per badge, so a notification's button still shares its own; pictures
     * older than a week are cleared away. Runs on any thread: no screen involved until startActivity.
     */
    fun intent(context: Context, badge: NewBadge): Intent {
        val folder = File(context.cacheDir, "share").apply { mkdirs() }
        val week = System.currentTimeMillis() - 7 * DAY_MS
        folder.listFiles()?.filter { it.lastModified() < week }?.forEach { it.delete() }
        val file = File(folder, "badge-${badge.key.filter(Char::isLetterOrDigit)}-${badge.step}-${badge.tier}.png")
        file.outputStream().use { card(context, badge).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.share", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TEXT, context.getString(R.string.badge_share_text, name(context, badge)))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)   // so the share sheet itself can show the picture
        return Intent.createChooser(send, context.getString(R.string.badge_share_title))
    }
}
