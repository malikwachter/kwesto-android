package de.kwesto.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import de.kwesto.R
import de.kwesto.data.AccountSettings
import de.kwesto.data.FIRST_ACCOUNT
import de.kwesto.data.HabitItem
import de.kwesto.data.KwestoServer
import de.kwesto.data.Settings
import de.kwesto.data.TapAnswer
import de.kwesto.data.TapBadge
import de.kwesto.data.TapResult
import de.kwesto.reminders.CheckQueueing
import de.kwesto.reminders.Reminding
import de.kwesto.ui.web.SessionCookie
import de.kwesto.ui.web.appUserAgent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * The habit widgets' taps (drawing: HabitWidget.kt, rules: data/HabitWidget.kt): what both widgets
 * share and remember for a moment, one tap and its ↶, and the two actions behind the buttons.
 */

/** A tap that can still be taken back: [day] = the day it waits for offline, null = the server has it. */
data class TapUndo(val day: String?, val at: Long)

/**
 * What the habit widgets remember for a moment, only while the app's process lives: the rows being
 * sent ([busy]), each row's badge and ↶ ([badges], [undo]), the habit as the last tap's answer said
 * ([fresh], until the server's next list) and a line that something didn't work ([error]).
 * A waiting tap refused later is kept on the phone instead (Settings.tapRefusedFlow): the list that
 * follows its answer would wipe a mark here at once.
 */
data class HabitMarks(
    val busy: Set<Long> = emptySet(),
    val badges: Map<Long, TapBadge> = emptyMap(),
    val undo: Map<Long, TapUndo> = emptyMap(),
    val fresh: Map<Long, HabitItem> = emptyMap(),
    val error: Int? = null,
    val errorQuest: Long? = null,   // whose tap [error] is about: the one-button widget only speaks for its own habit
)

/** Both habit widgets together: they share the server's list, the marks and the taps. */
object HabitWidgets {
    private val MARKS = MutableStateFlow(HabitMarks())
    internal val marks get() = MARKS

    /** Takes a tap's badge and ↶ away again after the tap itself is done. */
    private val later = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * A placed widget's own choice of habits (data/HabitWidget.kt chosenText), one for each account: after a
     * switch the widget shows the other account's choice, and coming back the first one is still there.
     */
    fun chosenKey(account: Int) = stringPreferencesKey("habits-$account")

    /** The choice made before v0.9, the first account's: read until that one chooses again. */
    private val OLD_CHOSEN = stringPreferencesKey("habits")

    fun chosen(state: Preferences, account: Int): String? =
        state[chosenKey(account)] ?: if (account == FIRST_ACCOUNT) state[OLD_CHOSEN] else null

    /** Is any habit widget placed? Only then the app asks the server for the habits (?habits=1). */
    suspend fun placed(context: Context): Boolean = placedList(context) || placedButton(context)

    suspend fun placedList(context: Context): Boolean = runCatching {
        GlanceAppWidgetManager(context).getGlanceIds(HabitListWidget::class.java).isNotEmpty()
    }.getOrDefault(false)

    suspend fun placedButton(context: Context): Boolean = runCatching {
        GlanceAppWidgetManager(context).getGlanceIds(HabitButtonWidget::class.java).isNotEmpty()
    }.getOrDefault(false)

    /** A new answer is kept: draw again. [freshList]: the server's list is the truth now, the taps' answers go. */
    suspend fun redraw(context: Context, freshList: Boolean = false) {
        if (freshList) MARKS.update { it.copy(fresh = emptyMap(), error = null, errorQuest = null) }
        HabitListWidget().updateAll(context)
        HabitButtonWidget().updateAll(context)
    }

    /** The [account]'s game was replaced (data/HabitWidget.kt gameReplaced): every widget asks to choose again. */
    suspend fun forgetChoices(context: Context, account: Int) {
        runCatching {
            val manager = GlanceAppWidgetManager(context)
            val ids = manager.getGlanceIds(HabitListWidget::class.java) + manager.getGlanceIds(HabitButtonWidget::class.java)
            ids.forEach { id -> updateAppWidgetState(context, id) {
                it.remove(chosenKey(account))
                if (account == FIRST_ACCOUNT) it.remove(OLD_CHOSEN)
            } }
        }
        forgetMarks()
    }

    /** Another game or account: badges and ↶ belong to habits that aren't shown any more. */
    fun forgetMarks() {
        MARKS.value = HabitMarks()
    }

    /** The active account's things, if it is still the one the tapped row belongs to ([account]); else null. */
    private suspend fun owner(context: Context, account: Int): AccountSettings? =
        Settings(context).active().takeIf { it.account?.id == account }

    /** One tap on [quest]: sent at once, or kept for later without a server. */
    suspend fun tap(context: Context, account: Int, quest: Long) {
        val settings = owner(context, account) ?: return redraw(context)
        if (quest in MARKS.value.busy) return   // one request per row at a time
        MARKS.update { it.copy(busy = it.busy + quest, error = null, errorQuest = quest) }
        settings.saveTapRefused(null)   // a new tap: the note about an older one has been seen
        redraw(context)
        val id = UUID.randomUUID().toString()
        val answer = send(context, settings, quest, undo = false, id)
        MARKS.update { it.copy(busy = it.busy - quest) }
        val at = System.currentTimeMillis()
        when (answer.result) {
            TapResult.DONE -> MARKS.update {
                it.copy(
                    badges = it.badges + (quest to answer.badge), undo = it.undo + (quest to TapUndo(null, at)),
                    fresh = answer.item?.let { item -> it.fresh + (quest to item) } ?: it.fresh,
                )
            }
            TapResult.OFFLINE -> {
                val day = CheckQueueing.addTap(context, settings, quest, id)
                MARKS.update {
                    if (day == null) it.copy(error = R.string.habits_failed)
                    else it.copy(undo = it.undo + (quest to TapUndo(day, at)), error = R.string.habits_queued)
                }
            }
            TapResult.PAUSED -> MARKS.update { it.copy(error = R.string.remind_sticky_paused) }
            TapResult.CLOSED -> MARKS.update { it.copy(error = R.string.remind_sticky_closed) }
            TapResult.FAILED -> MARKS.update { it.copy(error = R.string.habits_failed) }
        }
        redraw(context)
        if (answer.result != TapResult.DONE && answer.result != TapResult.OFFLINE) return
        // Not waited for here: Android gives the app one broadcast at a time, so ↶ (and an alarm) would only
        // get through once this one is over, when there is nothing left to take back.
        val app = context.applicationContext
        later.launch {
            delay(UNDO_MS)
            // Only this tap's ↶: a newer tap of the same row keeps its own.
            MARKS.update { m -> if (m.undo[quest]?.at == at) m.copy(badges = m.badges - quest, undo = m.undo - quest) else m }
            redraw(app)
        }
        // XP and gold changed: the hero widget, the lists. By WorkManager, so it also comes (and draws the
        // widgets without ↶) when Android ends the app before the lines above ran.
        if (answer.result == TapResult.DONE) Reminding.soon(app, UNDO_MS)
    }

    /** ↶: the tap just made goes back. A waiting one is simply taken out, else the server takes it back. */
    suspend fun undo(context: Context, account: Int, quest: Long) {
        val settings = owner(context, account) ?: return redraw(context)
        val undo = MARKS.value.undo[quest] ?: return redraw(context)   // a ↶ left over from an ended app: + again
        if (quest in MARKS.value.busy) return
        MARKS.update { it.copy(busy = it.busy + quest, badges = it.badges - quest, undo = it.undo - quest, error = null, errorQuest = quest) }
        redraw(context)
        val unqueued = undo.day != null && CheckQueueing.undoTap(settings, quest, undo.day)
        if (!unqueued) {
            val answer = send(context, settings, quest, undo = true)
            MARKS.update {
                when (answer.result) {
                    TapResult.DONE -> answer.item?.let { item -> it.copy(fresh = it.fresh + (quest to item)) } ?: it
                    TapResult.CLOSED -> it.copy(error = R.string.remind_sticky_closed)
                    else -> it.copy(error = R.string.habits_failed)
                }
            }
            if (answer.result == TapResult.DONE) Reminding.soon(context)
        }
        MARKS.update { it.copy(busy = it.busy - quest) }
        redraw(context)
    }

    private suspend fun send(context: Context, settings: AccountSettings, quest: Long, undo: Boolean, id: String? = null): TapAnswer = try {
        val account = settings.account
        val cookie = account?.let { SessionCookie.header(it) }
        if (account == null || cookie == null) TapAnswer(TapResult.FAILED)
        else KwestoServer(appUserAgent(context)).tap(account.origin, cookie, quest, undo, id)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        TapAnswer(TapResult.FAILED)
    }

    /** Opens the widget's own choice of habits (also from the widget itself when nothing is chosen). */
    internal fun chooseIntent(context: Context, widget: Int): Intent =
        Intent(context, HabitWidgetSettingsActivity::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

/** How long a tap's badge and ↶ stay (draft fig. 4). */
private const val UNDO_MS = 5_000L

/** A habit's button: one tap. Runs in a short broadcast, like the "right now" widget's box. */
class HabitTapAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        HabitWidgets.tap(context, parameters[ACCOUNT] ?: return, parameters[HABIT] ?: return)
    }
}

/** ↶: the tap just made goes back. */
class HabitUndoAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        HabitWidgets.undo(context, parameters[ACCOUNT] ?: return, parameters[HABIT] ?: return)
    }
}

/** The habit a button is for, handed to the actions. */
internal val HABIT = ActionParameters.Key<Long>("habit")

/**
 * Whose row it is (an account's id): a widget can show the last account's list for a moment after a switch,
 * and the same number is another quest at the next account.
 */
internal val ACCOUNT = ActionParameters.Key<Int>("account")
