package de.kwesto

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import de.kwesto.reminders.Reminding
import de.kwesto.widget.BossWidgetReceiver
import de.kwesto.widget.HeroWidgetReceiver
import de.kwesto.widget.PetWidgetReceiver
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The home screen widgets. The test plays the launcher itself (Android's AppWidgetHost): it places a
 * widget, reads what Android delivers and taps on it. So it works with any launcher and leaves the
 * emulator's home screen alone.
 */
@RunWith(AndroidJUnit4::class)
class WidgetsTest : DeviceTest() {
    private lateinit var host: AppWidgetHost
    private val main = InstrumentationRegistry.getInstrumentation()::runOnMainSync

    @Before
    fun startHost() {
        // Only launchers may place widgets; the emulator's shell can allow it to others. User 0 is the
        // emulator's only one ("current" makes this command crash on new Android versions).
        device.executeShellCommand("appwidget grantbind --package ${context.packageName} --user 0")
        main { host = AppWidgetHost(context, HOST).apply { startListening() } }
    }

    @After
    fun stopHost() {
        if (!::host.isInitialized) return
        main {
            host.stopListening()
            host.deleteHost()   // its widgets go with it
        }
        device.executeShellCommand("appwidget revokebind --package ${context.packageName} --user 0")
    }

    /** Places the widget of [receiver], [width] × [height] dp. */
    private fun place(receiver: Class<*>, width: Int = 280, height: Int = 220): AppWidgetHostView {
        val manager = AppWidgetManager.getInstance(context)
        val size = Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, width)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, width)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, height)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, height)
        }
        lateinit var view: AppWidgetHostView
        main {
            val id = host.allocateAppWidgetId()
            assertTrue("Android does not let the test place widgets", manager.bindAppWidgetIdIfAllowed(id, ComponentName(context, receiver), size))
            view = host.createView(context, id, manager.getAppWidgetInfo(id))
        }
        return view
    }

    private fun all(view: View): List<View> =
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()

    /** Waits until the widget says all of [words], and gives back the part with the first of them. */
    private fun AppWidgetHostView.says(vararg words: String): View {
        var last = emptyList<String>()
        return try {
            waitFor("the widget") {
                var found: View? = null
                main {
                    val texts = all(this).filterIsInstance<TextView>().filter { it.text.isNotEmpty() }
                    last = texts.map { it.text.toString() }
                    if (words.all { word -> last.any { it.contains(word, ignoreCase = true) } }) {
                        found = texts.first { it.text.contains(words[0], ignoreCase = true) }
                    }
                }
                found
            }
        } catch (_: AssertionError) {
            throw AssertionError("The widget should say ${words.toList()}, it says $last")
        }
    }

    /** Taps on a part of the widget: the part itself or the nearest thing around it that takes taps. */
    private fun tap(part: View) = main {
        val target = generateSequence(part) { it.parent as? View }.firstOrNull { it.hasOnClickListeners() }
            ?: throw AssertionError("Nothing here takes a tap")
        target.performClick()
    }

    private fun answer(json: String) {
        logInQuietly()
        server.widget = json
        runBlocking { Reminding.refresh(context) }
    }

    @Test
    fun loggedOutTheWidgetAsksForALogin() {
        place(HeroWidgetReceiver::class.java).says(text(R.string.widget_logged_out), text(R.string.widget_log_in))
    }

    @Test
    fun theHeroShowsItsValuesAndOpensTheGame() {
        val hero = place(HeroWidgetReceiver::class.java)
        answer(HERO)
        val gold = hero.says(text(R.string.hero_gold_value, 321), "12")
        assertTrue("The app did not ask for the hero", server.requests.any { "/api/widget" in it.line && "hero=1" in it.line })
        tap(gold)
        see(PracticeServer.GAME)
        see("jump: today")
    }

    @Test
    fun thePetShowsItsNameAndLevel() {
        val pet = place(PetWidgetReceiver::class.java)
        answer(HERO)
        tap(pet.says("Mio · " + text(R.string.hero_level, 4)))
        see(PracticeServer.GAME)
    }

    @Test
    fun theBossShowsTonightsHitsAndOpensTheBattle() {
        val boss = place(BossWidgetReceiver::class.java)
        answer("""{"reminders": [], "last_auto_battle": null, "boss": {"key": "dust_dragon", "hp": 80, "hp_max": 120,
            "threatened_hits": 3, "battle_until": 7200, "paused": false}}""")
        val name = boss.says(text(R.string.boss_dust_dragon), context.resources.getQuantityString(R.plurals.boss_hits, 3, 3))
        tap(name)
        see("jump: battle")
    }

    private companion object {
        const val HOST = 4711   // any number: it tells this host apart from the launcher
        const val HERO = """{"reminders": [], "last_auto_battle": null, "hero": {"level": 12, "xp": 40, "xp_needed": 100,
            "hp": 41, "hp_max": 60, "gold": 321, "pet": {"species": "cat", "name": "Mio", "level": 4, "sad": false}}}"""
    }
}
