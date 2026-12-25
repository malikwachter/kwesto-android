package de.kwesto.widget

import android.animation.ValueAnimator
import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.graphics.get
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.kwesto.AppCapabilities
import de.kwesto.R
import de.kwesto.data.FEED_NOW
import de.kwesto.data.HeroPet
import de.kwesto.data.PET_TAP_MS
import de.kwesto.data.PET_TO_COME
import de.kwesto.data.PetBowl
import de.kwesto.data.PetMood
import de.kwesto.data.PetMotion
import de.kwesto.data.Settings
import de.kwesto.data.heroNow
import de.kwesto.data.pausedNow
import de.kwesto.data.petBowl
import de.kwesto.data.petChangesAt
import de.kwesto.data.petMood
import de.kwesto.data.petMotion
import de.kwesto.data.petNight
import de.kwesto.data.petSprite
import de.kwesto.data.petThinks
import de.kwesto.data.petThought
import de.kwesto.data.schemeOrDefault
import de.kwesto.reminders.Reminding
import de.kwesto.ui.theme.ALL_SPRITES
import de.kwesto.ui.theme.GRASS_BLOCKS
import de.kwesto.ui.theme.KwestoColors
import de.kwesto.ui.theme.PET_HIGH
import de.kwesto.ui.theme.PET_HIGH_FLAT
import de.kwesto.ui.theme.PET_SPRITES
import de.kwesto.ui.theme.PET_WIDE
import de.kwesto.ui.theme.SchemeColors
import de.kwesto.ui.theme.THOUGHT
import de.kwesto.ui.theme.bowlPixels
import de.kwesto.ui.theme.meadowBitmap
import de.kwesto.ui.theme.meadowColors
import de.kwesto.ui.theme.meadowScale
import de.kwesto.ui.theme.petBitmap
import de.kwesto.ui.theme.pixelBitmap
import de.kwesto.ui.theme.thoughtColors
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/**
 * The home screen widget "pet" (rules: data/PetWidget.kt, pictures: ui/theme/PetScene.kt): the pet on a
 * meadow, blinking by itself. A tap on it makes it hop, a tap on its name opens the game.
 */
class PetWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val settings = Settings(context)
        val firstKept = settings.loadReminders()
        val firstScheme = settings.loadScheme()
        val firstPleased = settings.petPleased()
        val loggedOut = loggedOut(context)
        provideContent {
            val kept by remember { settings.remindersFlow() }.collectAsState(firstKept)
            val scheme by remember { settings.schemeFlow() }.collectAsState(firstScheme)
            val pleased by remember { settings.petPleasedFlow() }.collectAsState(firstPleased)
            val moment by pet.moments.collectAsState()
            val colors = SchemeColors.getValue(schemeOrDefault(scheme))
            val hero = heroNow(kept, moment.now)
            Frame(colors) {
                when {
                    loggedOut -> LoggedOut(colors)
                    hero == null -> {   // not asked yet, or a server without `hero`
                        Box(GlanceModifier.fillMaxWidth().defaultWeight()) {}
                        GameButton(LocalContext.current.getString(R.string.now_open_game), "today", colors)
                    }
                    else -> Meadow(hero.pet, hero.egg, pausedNow(kept, moment.now), pleased, moment, colors)
                }
            }
        }
    }

    companion object {
        private const val WORK = "pet-mood"

        private val pet = PetMoments { PetWidget().updateAll(it) }

        /** Draws again with the time now, and plans the next change by the clock (evening, morning, no longer pleased). */
        suspend fun redraw(context: Context) {
            pet.draw(context)
            if (!placed(context)) return
            val now = System.currentTimeMillis()
            val wait = petChangesAt(Settings(context).petPleased(), now, ZoneId.systemDefault()) - now
            // WorkManager, not the one exact alarm: a few minutes late is fine, and the phone needn't wake up for it.
            val request = OneTimeWorkRequestBuilder<PetMoodWorker>().setInitialDelay(wait + 1_000, TimeUnit.MILLISECONDS).build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request)
        }

        internal suspend fun hop(context: Context) = pet.hop(context)

        /** Is a widget "pet" placed? Then the app asks the server for the hero's values (?hero=1). */
        suspend fun placed(context: Context): Boolean =
            runCatching { GlanceAppWidgetManager(context).getGlanceIds(PetWidget::class.java).isNotEmpty() }
                .getOrDefault(false)
    }
}

/**
 * What changes in a widget with the pet without a new answer: a tap just now, and the time it is drawn for.
 * Only while the app's process lives: a forgotten hop is no loss. [redraw]: draws the widget again.
 */
internal class PetMoments(private val redraw: suspend (Context) -> Unit) {
    data class Moment(val tapped: Boolean = false, val now: Long = System.currentTimeMillis())

    val moments = MutableStateFlow(Moment())

    suspend fun draw(context: Context) {
        moments.update { it.copy(now = System.currentTimeMillis()) }
        redraw(context)
    }

    /** The pet was tapped (T2): it hops once. A tap during the hop does nothing. */
    suspend fun hop(context: Context) {
        if (moments.value.tapped) return
        moments.update { it.copy(tapped = true) }
        try {
            draw(context)
            delay(PET_TAP_MS)
        } finally {
            // Also when Android stops the action: else the hop would go round and round.
            withContext(NonCancellable) {
                moments.update { it.copy(tapped = false) }
                draw(context)
            }
        }
    }
}

/** Android's side of the widget (manifest, res/xml/pet_widget.xml). */
class PetWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = PetWidget()

    /** The first widget was placed: ask the server soon, so its values come (?hero=1). */
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        Reminding.soon(context)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        AppCapabilities.widgetsChanged()
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        AppCapabilities.widgetsChanged()
    }
}

/** A tap on the pet. */
class PetTapAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) = PetWidget.hop(context)
}

/** The mood changes by the clock: draws again and plans the next change. No server needed. */
class PetMoodWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        PetWidget.redraw(applicationContext)
        return Result.success()
    }
}

/** The meadow with the pet, below it the name and level. */
@Composable
private fun ColumnScope.Meadow(pet: HeroPet?, eggWaits: Boolean?, paused: Boolean, pleasedUntil: Long, moment: PetMoments.Moment, c: KwestoColors) {
    val context = LocalContext.current
    val metrics = context.resources.displayMetrics
    val zone = ZoneId.systemDefault()
    val sprite = petSprite(pet, PET_SPRITES, eggWaits)
    val none = sprite == PET_TO_COME   // only a pale paw: it doesn't move, a tap opens the game
    // Not hatched yet, or a newer server's pet that this app has no picture for: both are an egg in all they do.
    val egg = sprite == "egg" || none
    val mood = petMood(pet.takeUnless { egg }, pleasedUntil, paused, moment.now, zone)
    val night = petNight(moment.now, zone)
    val tones = c.pixelTones
    // The room inside the window: its frame, the meadow's own line and the name below.
    val size = LocalSize.current
    val width = (size.width.value - 2 * framePadding(c).value - 4).coerceAtLeast(20f)
    val height = (size.height.value - 2 * framePadding(c).value - 4 - 20 * context.resources.configuration.fontScale).coerceAtLeast(20f)
    // Big widgets get a bigger pet, up to a point: a widget's pictures must fit into what Android lets an app send
    // to the launcher. The meadow's blocks are coarser than the pet, as on the page's stage.
    val high = if (height < 54) PET_HIGH_FLAT else PET_HIGH
    val dot = wholePixels(minOf(width / PET_WIDE, height / (high + 2), 4f), metrics.density)
    val block = dot * 5 / 3
    val colors = meadowColors(night, mood == PetMood.SAD || mood == PetMood.LONELY, tones)
    val scale = meadowScale(width, height, metrics.density)
    val meadow = meadowBitmap((width * scale).roundToInt(), (height * scale).roundToInt(), maxOf(2, (block * scale).toInt()), night, colors)
    val words = context.getString(
        when {
            none -> R.string.pet_none
            egg -> R.string.pet_egg
            mood == PetMood.SAD -> R.string.pet_sad
            mood == PetMood.LONELY -> R.string.pet_lonely
            mood == PetMood.OVERJOYED -> R.string.pet_overjoyed
            mood == PetMood.ASLEEP -> R.string.pet_asleep
            mood == PetMood.PLEASED -> R.string.pet_pleased
            else -> R.string.pet_happy
        },
    )
    val thinks = petThinks(pet.takeUnless { egg }, mood, paused)
    // As in "Pet & boss": asleep with hanging ears, at night under its blanket, on a pause day without. A tap wakes it for its hop.
    val sleeps = mood == PetMood.ASLEEP && !moment.tapped
    val inBed = sleeps && !paused
    val ground = block * (GRASS_BLOCKS - 2)
    Box(
        GlanceModifier.fillMaxWidth().defaultWeight().background(c.border).padding(2.dp)
            .clickable(if (none) openGame(context, "today") else actionRunCallback<PetTapAction>()).say(listOfNotNull(pet?.name, words).joinToString(", ")),
    ) {
        // The room's height is only an estimate (the name below it). So the picture keeps its own height, else
        // the launcher would stretch it; what is left above is sky, in the very color the picture has there.
        Box(GlanceModifier.fillMaxSize().background(Color(meadow[0, 0])), contentAlignment = Alignment.BottomCenter) {
            Image(ImageProvider(meadow), null, GlanceModifier.fillMaxWidth().height(height.dp), contentScale = ContentScale.FillBounds)
            Box(GlanceModifier.padding(bottom = ground.dp)) {
                AndroidRemoteViews(
                    petFlipper(
                        context, if (sleeps) sprite + PetMood.LONELY.look else sprite, mood, petMotion(mood, egg, moment.tapped, calm()), c, dot, high, thinks, inBed,
                        bright = !night,
                    ),
                    GlanceModifier.size((PET_WIDE * dot).dp, (high * dot).dp),
                )
            }
            // While there is food, but not on a pause day, as on the stage
            if (pet != null && !egg && !paused && pet.food > 0) {
                Bowl(pet, petBowl((width * metrics.density).toInt(), (dot * metrics.density).roundToInt()), ground, c)
            }
            if (thinks) {
                val rows = ALL_SPRITES.getValue(sprite)
                val at = petThought(
                    (width * metrics.density).toInt(), (height * metrics.density).toInt(), (ground * metrics.density).roundToInt(),
                    rows[0].length, rows.size, (dot * metrics.density).roundToInt(),
                )
                Thought(pet!!, THOUGHT, at.left / metrics.density, at.bottom / metrics.density, at.dot / metrics.density, c)
            }
        }
    }
    val level = pet?.let { context.getString(R.string.hero_level, it.level) }
    Text(
        listOfNotNull(pet?.name, level).joinToString(" · ").ifEmpty { words },
        GlanceModifier.fillMaxWidth().padding(top = 3.dp).clickable(openGame(context, "today")),
        style = text(c.gold, 11, bold = true, align = TextAlign.Center), maxLines = 1,
    )
}

/** The small bowl beside the pet, grey while it can't eat. A tap opens the quest page: there it is fed. [bottom] in dp. */
@Composable
private fun Bowl(pet: HeroPet, bowl: PetBowl, bottom: Float, c: KwestoColors) {
    val context = LocalContext.current
    val density = context.resources.displayMetrics.density
    val sheet = bowlPixels(pet.feed == FEED_NOW, c.pixelTones, bowl.dot)
    Box(GlanceModifier.fillMaxSize(), contentAlignment = Alignment.BottomStart) {
        // The tap area reaches to the meadow's corner and a bit above the bowl.
        Box(
            GlanceModifier.clickable(openGame(context, "today")).say(bowlWords(context, pet))
                .padding(start = (bowl.left / density).dp, top = 8.dp, bottom = bottom.dp),
        ) {
            Image(
                ImageProvider(Bitmap.createBitmap(sheet.pixels, sheet.width, sheet.height, Bitmap.Config.ARGB_8888)), null,
                GlanceModifier.size((sheet.width / density).dp, (sheet.height / density).dp), contentScale = ContentScale.FillBounds,
            )
        }
    }
}

/**
 * What the pet thinks of: a paw, for the quest it wishes for (draft W1), without its title, which others could read too.
 * A tap opens the quest page, where the paw is on the quest. [left], [bottom] and the paw's pixels [dot] in dp.
 */
@Composable
internal fun Thought(pet: HeroPet, picture: List<String>, left: Float, bottom: Float, dot: Float, c: KwestoColors) {
    val context = LocalContext.current
    val pixels = (dot * context.resources.displayMetrics.density).roundToInt().coerceAtLeast(1)
    val words = context.getString(R.string.pet_wish, pet.name ?: context.getString(R.string.pet_yours), pet.wish?.title.orEmpty())
    Box(
        GlanceModifier.fillMaxSize().padding(start = left.coerceAtLeast(0f).dp, bottom = bottom.coerceAtLeast(0f).dp),
        contentAlignment = Alignment.BottomStart,
    ) {
        Image(
            ImageProvider(pixelBitmap(picture, thoughtColors(c), pixels)), words,
            GlanceModifier.size((picture[0].length * dot).dp, (picture.size * dot).dp).clickable(openGame(context, "today")),
            contentScale = ContentScale.FillBounds,
        )
    }
}

/** Are Android's animations off ("remove animations")? The launcher turns the pictures over all the same, so the app sends only one. */
internal fun calm(): Boolean = !ValueAnimator.areAnimatorsEnabled()

/**
 * The moving picture. Glance itself has none, but a widget may hold a ViewFlipper: the launcher turns
 * its pictures over by itself, without the app. The same picture is painted and sent only once.
 * [dot]: dp per pixel of the pet. [thinks]: there is a bubble beside it. [inBed]: it lies under its blanket. [bright]: before the meadow's day sky.
 */
internal fun petFlipper(
    context: Context, sprite: String, mood: PetMood, motion: PetMotion, c: KwestoColors, dot: Float, high: Int, thinks: Boolean = false, inBed: Boolean = false,
    bright: Boolean = false,
): RemoteViews {
    val pixels = maxOf(1, (dot * context.resources.displayMetrics.density).roundToInt())
    val pictures = motion.frames.distinct().associateWith { petBitmap(sprite, mood, it, c.pixelTones, pixels, high, thinks, inBed, bright) }
    return flipper(context, motion.frames.map(pictures::getValue), motion.every)
}

/** [pictures] one after the other, each for [every] milliseconds, then from the start. */
internal fun flipper(context: Context, pictures: List<Bitmap>, every: Int): RemoteViews =
    RemoteViews(context.packageName, R.layout.pet_flipper).apply {
        removeAllViews(R.id.pet_flipper)   // a redraw may meet the old pictures
        pictures.forEach { picture ->
            addView(
                R.id.pet_flipper,
                RemoteViews(context.packageName, R.layout.pet_frame).apply { setImageViewBitmap(R.id.pet_frame, picture) },
            )
        }
        if (every > 0) setInt(R.id.pet_flipper, "setFlipInterval", every)
    }
