package de.kwesto

import android.appwidget.AppWidgetHostView
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.kwesto.data.KeptReminders
import de.kwesto.reminders.CheckQueueing
import de.kwesto.reminders.Reminding
import de.kwesto.widget.HabitButtonWidgetReceiver
import de.kwesto.widget.HabitListWidgetReceiver
import de.kwesto.widget.HabitWidgets
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The habit widgets: tapping, tapping without a server, and what becomes of the waiting taps. */
@RunWith(AndroidJUnit4::class)
class HabitWidgetsTest : WidgetHostTest() {
    private val count = text(R.string.habits_count, PracticeServer.HABIT_TITLE)
    private val undo = text(R.string.habits_undo, PracticeServer.HABIT_TITLE)

    private fun playing(game: String, closed: Boolean = false) {
        server.game = game
        server.widget = PracticeServer.habits(game, closed)
    }

    private fun refresh() = runBlocking { Reminding.refresh(context) }

    private fun glanceId(widget: AppWidgetHostView): GlanceId = GlanceAppWidgetManager(context).getGlanceIdBy(widget.appWidgetId)

    private fun choice(widget: AppWidgetHostView): String? = runBlocking {
        getAppWidgetState<Preferences>(context, PreferencesGlanceStateDefinition, glanceId(widget)).let { HabitWidgets.chosen(it, own().account!!.id) }
    }

    /** The one-button widget, or the [list], already showing the habit. */
    private fun placeChosen(list: Boolean = false): AppWidgetHostView {
        val widget = if (list) place(HabitListWidgetReceiver::class.java) else place(HabitButtonWidgetReceiver::class.java, 110, 120)
        runBlocking { updateAppWidgetState(context, glanceId(widget)) { it[HabitWidgets.chosenKey(own().account!!.id)] = "${PracticeServer.HABIT}" } }
        return widget
    }

    private fun start(game: String = "one") {
        logInQuietly()
        playing(game)
        refresh()   // before a widget has its choice: another game than the last test's would take it away
    }

    /** One tap while the server is off: it waits on the phone. */
    private fun tapOffline(widget: AppWidgetHostView) {
        server.down = true
        tap(widget.button(count))
        widget.says(text(R.string.habits_waiting))
        assertEquals(1, runBlocking { own().loadTaps() }.size)
    }

    private fun nothingWaits() = waitFor("the waiting ticks and taps to go") {
        runBlocking { own().loadTaps().isEmpty() && own().loadQueue().isEmpty() }.takeIf { it }
    }

    @Test
    fun aHabitIsChosenInTheWidgetsWindow() {
        start()
        val widget = place(HabitButtonWidgetReceiver::class.java, 110, 120)
        refresh()
        tap(widget.says(text(R.string.habits_none_chosen_short)))
        see(PracticeServer.HABIT_TITLE).click()
        seeButton(text(R.string.hero_settings_done)).click()
        widget.says(PracticeServer.HABIT_TITLE, "×0")
    }

    @Test
    fun aTapCountsAndCanBeTakenBack() {
        start()
        val widget = placeChosen()
        refresh()
        tap(widget.button(count))
        widget.says("×1")
        tap(widget.button(undo))
        waitFor("the tap to be taken back at the server") {
            server.requests.firstOrNull { it.line.endsWith("/tap") && JSONObject(it.body).optBoolean("undo") }
        }
        widget.says("×0")
    }

    @Test
    fun aWaitingTapCanBeTakenBack() {
        start()
        val widget = placeChosen()
        refresh()
        tapOffline(widget)
        tap(widget.button(undo))
        nothingWaits()
        widget.says("×0")
        server.down = false
        refresh()
        assertTrue("The tap was sent although it was taken back", server.requests.none { it.line.endsWith("/tap") })
    }

    @Test
    fun aTapWaitsWhileOnlyTheProxyAnswers() {
        start()
        val widget = placeChosen()
        refresh()
        server.proxy = 502
        tap(widget.button(count))
        widget.says(text(R.string.habits_waiting))
        assertEquals(1, runBlocking { own().loadTaps() }.size)

        server.proxy = null
        refresh()
        nothingWaits()
        assertEquals(1, server.counted.size)
    }

    /** The server counts the tap, but its answer comes too late: the tap waits and goes again with the same id. */
    @Test
    fun aTapWhoseAnswerIsLostCountsOnce() {
        start()
        val widget = placeChosen()
        refresh()
        server.nextTapIsSlow = true
        tap(widget.button(count))
        widget.says(text(R.string.habits_waiting))
        refresh()
        nothingWaits()
        val sent = server.requests.filter { it.line.endsWith("/tap") }.map { JSONObject(it.body) }
        assertTrue("Not sent again, so the lost answer was not tested: $sent", sent.any { it.optBoolean("queued") })
        assertEquals("$sent", 1, sent.map { it.getString("tap") }.toSet().size)
        assertEquals(1, server.counted.size)
    }

    @Test
    fun onAClosedDayTheWidgetSaysSo() {
        start()
        val widget = placeChosen()
        playing("one", closed = true)
        refresh()
        widget.says(text(R.string.habits_short_closed))
    }

    @Test
    fun aRefusedWaitingTapIsShown() {
        start()
        val button = placeChosen()
        val list = placeChosen(list = true)
        refresh()
        tapOffline(button)

        server.refuse = "error.day_closed"
        server.down = false
        refresh()
        nothingWaits()
        button.says(text(R.string.habits_short_refused))
        list.says(text(R.string.habits_refused_closed))
        assertTrue(server.counted.isEmpty())
    }

    @Test
    fun aSlowServerCountsEveryWaitingTapOnce() {
        start()
        placeChosen()
        server.down = true
        runBlocking { repeat(3) { CheckQueueing.addTap(context, own(), PracticeServer.HABIT) } }
        val ids = runBlocking { own().loadTaps() }.map { it.id }.toSet()
        assertEquals(3, ids.size)

        // The first one counts, but the app never hears of it and has to send it again.
        server.nextTapIsSlow = true
        server.down = false
        refresh()
        refresh()
        nothingWaits()
        assertEquals(ids, server.counted.toSet())
        val sent = server.requests.filter { it.line.endsWith("/tap") }.map { JSONObject(it.body).getString("tap") }
        assertTrue("No tap was sent twice, so the slow answer was not tested: $sent", sent.size > ids.size)
    }

    @Test
    fun aReplacedGameClearsTheWidgetsAndWhatWaits() {
        start("one")
        val button = placeChosen()
        val list = placeChosen(list = true)
        refresh()
        tapOffline(button)
        runBlocking { assertEquals(null, CheckQueueing.add(context, own(), 7, PracticeServer.DAY)) }

        playing("two")
        server.down = false
        refresh()
        nothingWaits()
        button.says(text(R.string.habits_none_chosen_short))
        list.says(text(R.string.habits_none_chosen))
        assertTrue("A tap for the old game counted in the new one", server.counted.isEmpty())
        assertEquals(null, choice(button))
    }

    @Test
    fun doneWithoutAListKeepsTheChoice() {
        start()
        val widget = placeChosen()
        server.down = true
        runBlocking { own().saveReminders(KeptReminders(null, 0, emptySet(), null)) }   // no list kept from before either
        context.startActivity(HabitWidgets.chooseIntent(context, widget.appWidgetId))
        see(text(R.string.habits_choose_unknown))
        seeButton(text(R.string.hero_settings_done)).click()
        gone(text(R.string.habits_choose_unknown))
        assertEquals("${PracticeServer.HABIT}", choice(widget))
    }
}
