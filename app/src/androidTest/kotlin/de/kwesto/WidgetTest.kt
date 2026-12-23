package de.kwesto

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before

/**
 * For tests of home screen widgets. The test plays the launcher itself (Android's AppWidgetHost): it
 * places a widget, reads what Android delivers and taps on it. So it works with any launcher and leaves
 * the emulator's home screen alone.
 */
abstract class WidgetTest : DeviceTest() {
    private lateinit var host: AppWidgetHost
    protected val main = InstrumentationRegistry.getInstrumentation()::runOnMainSync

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
    protected fun place(receiver: Class<*>, width: Int = 280, height: Int = 220): AppWidgetHostView {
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

    protected fun all(view: View): List<View> =
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()

    /** Waits until the widget says all of [words], and gives back the part with the first of them. */
    protected fun AppWidgetHostView.says(vararg words: String): View {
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

    /** Waits for the button that TalkBack reads as [words]. */
    protected fun AppWidgetHostView.button(words: String): View = waitFor("the button \"$words\"") {
        var found: View? = null
        main { found = all(this).firstOrNull { it.contentDescription?.toString() == words } }
        found
    }

    /** Taps on a part of the widget: the part itself or the nearest thing around it that takes taps. */
    protected fun tap(part: View) = main {
        val target = generateSequence(part) { it.parent as? View }.firstOrNull { it.hasOnClickListeners() }
            ?: throw AssertionError("Nothing here takes a tap")
        target.performClick()
    }

    private companion object {
        const val HOST = 4711   // any number: it tells this host apart from the launcher
    }
}
