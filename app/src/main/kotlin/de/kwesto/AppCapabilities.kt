package de.kwesto

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import de.kwesto.data.Capabilities
import de.kwesto.data.Settings
import de.kwesto.data.WidgetState
import de.kwesto.reminders.Notifications
import de.kwesto.reminders.Reminding
import de.kwesto.ui.lock.AppLockGate
import de.kwesto.ui.web.WebProfiles
import de.kwesto.widget.BossWidget
import de.kwesto.widget.BossWidgetReceiver
import de.kwesto.widget.HabitButtonWidgetReceiver
import de.kwesto.widget.HabitListWidgetReceiver
import de.kwesto.widget.HabitWidgets
import de.kwesto.widget.HeroWidget
import de.kwesto.widget.HeroWidgetReceiver
import de.kwesto.widget.PetWidget
import de.kwesto.widget.PetWidgetReceiver
import de.kwesto.widget.ProjectWidget
import de.kwesto.widget.ProjectWidgetReceiver
import de.kwesto.widget.RightNowWidget
import de.kwesto.widget.RightNowWidgetReceiver
import de.kwesto.widget.StageWidget
import de.kwesto.widget.StageWidgetReceiver
import de.kwesto.widget.StreakWidget
import de.kwesto.widget.StreakWidgetReceiver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * What the page's ⚙ group "App" shows (server 0.9+): Android's permissions and the home screen
 * widgets, as they are right now. The page asks ("capabilities"), the app answers with
 * [Capabilities.script]; also unasked when the app comes to the front or a widget was placed or removed.
 */
object AppCapabilities {
    /** The widgets by the page's keys; the order is the page's order. */
    private val WIDGETS = listOf(
        "right_now" to RightNowWidgetReceiver::class.java,
        "hero" to HeroWidgetReceiver::class.java,
        "boss" to BossWidgetReceiver::class.java,
        "habits" to HabitListWidgetReceiver::class.java,
        "habit" to HabitButtonWidgetReceiver::class.java,
        "pet" to PetWidgetReceiver::class.java,
        "stage" to StageWidgetReceiver::class.java,
        "streak" to StreakWidgetReceiver::class.java,
        "project" to ProjectWidgetReceiver::class.java,
    )

    private val _widgetsChanged = MutableStateFlow(0L)

    /** A new value whenever a widget was placed or removed (the widgets' receivers set it), or an account. */
    val widgetsChanged: StateFlow<Long> = _widgetsChanged

    fun widgetsChanged() {
        _widgetsChanged.value = System.nanoTime()
    }

    /** An account was removed while the game stays open: the page tells their number in ⚙. */
    fun accountsChanged() = widgetsChanged()

    suspend fun current(context: Context): Capabilities {
        // Below Android 8 the launcher can't pin a widget for an app; minSdk is 26, so the launcher alone decides.
        val add = AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported
        return Capabilities(
            notify = Notifications.allowed(context),
            exact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Reminding.exactAllowed(context) else null,
            widgets = listOf(
                WidgetState("right_now", RightNowWidget.placed(context), add),
                WidgetState("hero", HeroWidget.placed(context), add),
                WidgetState("boss", BossWidget.placed(context), add),   // a page before 0.10 leaves it out
                WidgetState("habits", HabitWidgets.placedList(context), add),   // pages before 0.12 leave these out
                WidgetState("habit", HabitWidgets.placedButton(context), add),
                WidgetState("pet", PetWidget.placed(context), add),   // a page that doesn't know it leaves it out
                WidgetState("stage", StageWidget.placed(context), add),   // the same
                WidgetState("streak", StreakWidget.placed(context), add),   // the same, from 0.15 on
                WidgetState("project", ProjectWidget.placed(context), add),
            ),
            backup = Settings(context).active().backupState(),
            lock = AppLockGate.state(context),
            icon = Settings(context).iconFollowsScheme(),
            accounts = if (WebProfiles.supported) Settings(context).accounts().list.size else null,
        )
    }

    /**
     * "Add" under a widget: the launcher asks the player where to put it. Placing it calls the
     * widget's receiver, which sends the new state to the page ([widgetsChanged]). An unknown key
     * (a newer server) does nothing.
     */
    fun pinWidget(context: Context, key: String) {
        val receiver = WIDGETS.firstOrNull { it.first == key }?.second ?: return
        val manager = AppWidgetManager.getInstance(context)
        if (!manager.isRequestPinAppWidgetSupported) return
        runCatching { manager.requestPinAppWidget(ComponentName(context, receiver), null, null) }
    }
}
