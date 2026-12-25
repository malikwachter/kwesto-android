package de.kwesto.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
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
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.kwesto.AppCapabilities
import de.kwesto.R
import de.kwesto.data.FEED_CARE
import de.kwesto.data.FEED_FED
import de.kwesto.data.FEED_FROM_CARE
import de.kwesto.data.FEED_LONELY
import de.kwesto.data.FEED_NOW
import de.kwesto.data.HeroPet
import de.kwesto.data.PetMood
import de.kwesto.data.STAGE_DOT
import de.kwesto.data.STAGE_PET
import de.kwesto.data.STAGE_THOUGHT_DOT
import de.kwesto.data.STAGE_TURF
import de.kwesto.data.Settings
import de.kwesto.data.StageLayout
import de.kwesto.data.StageView
import de.kwesto.data.petMotion
import de.kwesto.data.petSleepChangesAt
import de.kwesto.data.petSprite
import de.kwesto.data.petThinks
import de.kwesto.data.schemeOrDefault
import de.kwesto.data.stageBorder
import de.kwesto.data.stageBowlAt
import de.kwesto.data.stageInBed
import de.kwesto.data.stageLayout
import de.kwesto.data.stageMood
import de.kwesto.data.stageNow
import de.kwesto.data.stagePetAt
import de.kwesto.data.stageThoughtAt
import de.kwesto.reminders.Reminding
import de.kwesto.ui.theme.ALL_SPRITES
import de.kwesto.ui.theme.KwestoColors
import de.kwesto.ui.theme.PET_HIGH
import de.kwesto.ui.theme.PET_HIGH_FLAT
import de.kwesto.ui.theme.PET_SPRITES
import de.kwesto.ui.theme.PET_WIDE
import de.kwesto.ui.theme.SchemeColors
import de.kwesto.ui.theme.StageWords
import de.kwesto.ui.theme.THOUGHT_LOW
import de.kwesto.ui.theme.THOUGHT_OVER
import de.kwesto.ui.theme.bowlBitmap
import de.kwesto.ui.theme.petMargin
import de.kwesto.ui.theme.stageBitmap
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * The home screen widget "Pet & boss" (rules: data/StageWidget.kt, picture: ui/theme/StageScene.kt): the quest
 * page's stage. A tap on the pet makes it hop, on the boss's night opens the battle, on your land the quest page.
 */
class StageWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val settings = Settings(context)
        val firstKept = settings.loadReminders()
        val firstScheme = settings.loadScheme()
        val loggedOut = loggedOut(context)
        provideContent {
            val kept by remember { settings.remindersFlow() }.collectAsState(firstKept)
            val scheme by remember { settings.schemeFlow() }.collectAsState(firstScheme)
            val moment by pet.moments.collectAsState()
            val colors = SchemeColors.getValue(schemeOrDefault(scheme))
            val stage = stageNow(kept, moment.now)
            when {
                loggedOut -> Frame(colors) { LoggedOut(colors) }
                stage == null -> Frame(colors) {   // not asked yet, or a server without the stage's values
                    Box(GlanceModifier.fillMaxWidth().defaultWeight()) {}
                    GameButton(LocalContext.current.getString(R.string.now_open_game), "today", colors)
                }
                else -> Stage(stage, moment.tapped, colors)
            }
        }
    }

    companion object {
        private const val WORK = "stage-night"

        private val pet = PetMoments { StageWidget().updateAll(it) }

        /** A new answer: draw again, and plan the next change by the clock: the pet falls asleep or wakes up. At a new day the app asks again anyway. */
        suspend fun redraw(context: Context) {
            pet.draw(context)
            if (!placed(context)) return
            val now = System.currentTimeMillis()
            // As in the widget "pet": a few minutes late is fine, so no alarm.
            val request = OneTimeWorkRequestBuilder<StageNightWorker>()
                .setInitialDelay(petSleepChangesAt(now, ZoneId.systemDefault()) - now + 1_000, TimeUnit.MILLISECONDS).build()
            WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request)
        }

        internal suspend fun hop(context: Context) = pet.hop(context)

        /** Is a widget "Pet & boss" placed? Then the app asks the server for hero and boss (?hero=1&boss=1). */
        suspend fun placed(context: Context): Boolean =
            runCatching { GlanceAppWidgetManager(context).getGlanceIds(StageWidget::class.java).isNotEmpty() }
                .getOrDefault(false)
    }
}

/** Android's side of the widget (manifest, res/xml/stage_widget.xml). */
class StageWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = StageWidget()

    /** The first widget was placed: ask the server soon, so its values come. */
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

/** The pet falls asleep or wakes up: draws again and plans the next time. No server needed. */
class StageNightWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        StageWidget.redraw(applicationContext)
        return Result.success()
    }
}

/** A tap on the pet on its stage. */
class StagePetTapAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) = StageWidget.hop(context)
}

/** The picture fills the whole widget, frame and all. On top of it, unseen: the boss's side, and the pet that moves. */
@Composable
private fun Stage(stage: StageView, tapped: Boolean, c: KwestoColors) {
    val context = LocalContext.current
    val metrics = context.resources.displayMetrics
    val fontScale = context.resources.configuration.fontScale
    val rings = frameRings(c)
    val size = LocalSize.current
    val layout = stageLayout(size.width.value, size.height.value, rings.sumOf { it.second }, fontScale)
    val border = stageBorder(layout.width, stage.boss)
    val unit = layout.unit
    val days = when {
        stage.asleep -> context.getString(R.string.stage_pause)
        stage.daysLeft == 1 -> context.getString(R.string.stage_last_day)
        else -> context.resources.getQuantityString(R.plurals.stage_days, stage.daysLeft, stage.daysLeft)
    }
    val boss = stage.boss?.let { bossName(context, it.key) }.orEmpty()
    val won = context.getString(if (stage.firstDay) R.string.stage_first_day else R.string.stage_won)
    // Android allows a widget pictures of 1.5 screens in all, and Glance sends one for upright and one for sideways.
    val maxPixels = metrics.widthPixels * metrics.heightPixels / 3
    val picture = stageBitmap(stage, layout, StageWords(boss, days, won), c, rings, metrics.density, fontScale, maxPixels)
    val care = stage.pet?.care?.let { context.getString(R.string.stage_care, it) }
    val land = listOfNotNull(won.takeIf { stage.boss == null }, care).joinToString(", ").ifEmpty { context.getString(R.string.now_open_game) }
    Box(GlanceModifier.fillMaxSize()) {
        Image(
            ImageProvider(picture), land, GlanceModifier.fillMaxSize().clickable(openGame(context, "today")),
            contentScale = ContentScale.FillBounds,
        )
        stage.boss?.let {
            Box(GlanceModifier.fillMaxSize().padding(start = ((layout.line + border) * unit).dp)) {
                val words = listOf(boss, barWords(context, R.string.hero_hp, it.hp, it.hpMax), days).joinToString(", ")
                Box(GlanceModifier.fillMaxSize().clickable(openGame(context, "battle")).say(words)) {}
            }
        }
        if (stage.pet != null || stage.egg) Pet(stage, tapped, stagePetAt(layout.width, stage) + layout.line, layout.bars + STAGE_TURF + layout.line, layout, c)
        stageBowlAt(layout.width, stage)?.let { Bowl(stage.pet!!, it + layout.line, layout.bars + STAGE_TURF + layout.line, unit, c) }
    }
}

/** The words below the bowl: the pet can eat, or why not now. */
private fun feedLabel(context: Context, pet: HeroPet): String = when (pet.feed) {
    FEED_NOW -> context.getString(R.string.feed_now)
    FEED_FED -> context.getString(R.string.feed_fed)
    FEED_LONELY -> context.getString(R.string.feed_lonely)
    FEED_CARE -> "$FEED_FROM_CARE %"
    else -> "…"   // a newer server's reason
}

/** What TalkBack says about the bowl, also in the widget "pet". */
internal fun bowlWords(context: Context, pet: HeroPet): String {
    val words = context.getString(R.string.feed_pet, pet.name ?: context.getString(R.string.pet_yours), pet.food)
    return if (pet.feed == FEED_NOW) words else "$words, ${feedLabel(context, pet)}"
}

/** The pet's bowl on your land, in front of the pet. A tap opens the quest page, where it eats: food is rare, no tap by mistake uses it up. */
@Composable
private fun Bowl(pet: HeroPet, left: Int, bottom: Int, unit: Float, c: KwestoColors) {
    val context = LocalContext.current
    val scale = unit * context.resources.displayMetrics.density
    val picture = bowlBitmap(feedLabel(context, pet), pet.feed == FEED_NOW, c, scale, context.resources.configuration.fontScale)
    Box(
        // The tap area is larger than the picture, as on the page.
        GlanceModifier.fillMaxSize().padding(start = ((left - 6) * unit).dp, bottom = (bottom * unit).dp),
        contentAlignment = Alignment.BottomStart,
    ) {
        Box(
            GlanceModifier.clickable(openGame(context, "today")).say(bowlWords(context, pet))
                .padding(start = (6 * unit).dp, top = (6 * unit).dp, end = (6 * unit).dp),
        ) {
            Image(
                ImageProvider(picture), null, GlanceModifier.size((picture.width / scale * unit).dp, (picture.height / scale * unit).dp),
                contentScale = ContentScale.FillBounds,
            )
        }
    }
}

/** The pet at the flag, or its egg: [left] (of a place [STAGE_PET] wide) and [bottom] in page pixels, from the widget's edges. */
@Composable
private fun Pet(stage: StageView, tapped: Boolean, left: Int, bottom: Int, layout: StageLayout, c: KwestoColors) {
    val context = LocalContext.current
    val unit = layout.unit
    val sprite = petSprite(stage.pet, PET_SPRITES)
    val egg = sprite == "egg"   // also a newer server's pet that this app has no picture for
    val mood = if (egg) PetMood.HAPPY else stageMood(stage)
    // Asleep as on the page: with hanging ears, at night under its blanket. A tap wakes it for its hop.
    val look = if (mood == PetMood.ASLEEP && !tapped) sprite + PetMood.LONELY.look else sprite
    val high = if (layout.flat) PET_HIGH_FLAT else PET_HIGH
    // A narrow pet stands on the right of its place, at the flag, the egg on the left. The picture is wider than the
    // pet itself (room for the hearts), so it begins further left.
    val rows = ALL_SPRITES.getValue(sprite)
    val columns = rows[0].length
    val edge = left + if (egg) 0 else STAGE_PET - columns * STAGE_DOT
    val start = edge - petMargin(columns) * STAGE_DOT
    val thinks = petThinks(stage.pet.takeUnless { egg }, mood, stage.asleep)
    val words = context.getString(
        when {
            egg -> R.string.pet_egg
            mood == PetMood.ASLEEP -> R.string.pet_asleep
            mood == PetMood.LONELY -> R.string.pet_lonely
            mood == PetMood.SAD -> R.string.pet_sad
            mood == PetMood.OVERJOYED -> R.string.pet_overjoyed
            else -> R.string.pet_happy
        },
    )
    val dot = STAGE_DOT * unit
    val tap = if (stage.pet == null) openGame(context, "today") else actionRunCallback<StagePetTapAction>()   // the egg is opened in the game
    Box(
        GlanceModifier.fillMaxSize().padding(start = (maxOf(0, start) * unit).dp, bottom = (bottom * unit).dp),
        contentAlignment = Alignment.BottomStart,
    ) {
        Box(
            GlanceModifier.size((PET_WIDE * dot).dp, (high * dot).dp).clickable(tap)
                .say(listOfNotNull(stage.pet?.name, words).joinToString(", ")),
        ) {
            AndroidRemoteViews(
                petFlipper(context, look, mood, petMotion(mood, egg, tapped, calm()), c, dot, high, thinks, inBed = !egg && !tapped && stageInBed(stage)),
                GlanceModifier.size((PET_WIDE * dot).dp, (high * dot).dp),
            )
        }
    }
    if (thinks) {
        val at = stageThoughtAt(layout.view, edge, rows.size, THOUGHT_OVER.size, THOUGHT_LOW.size)
        Thought(stage.pet!!, if (at.tail) THOUGHT_OVER else THOUGHT_LOW, at.left * unit, (bottom + at.bottom) * unit, STAGE_THOUGHT_DOT * unit, c)
    }
}
