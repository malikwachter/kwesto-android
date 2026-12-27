package de.kwesto.widget

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.lifecycle.lifecycleScope
import de.kwesto.R
import de.kwesto.data.HabitItem
import de.kwesto.data.KwestoServer
import de.kwesto.data.ReminderFetch
import de.kwesto.data.AccountSettings
import de.kwesto.data.Settings
import de.kwesto.data.chosenOf
import de.kwesto.data.chosenText
import de.kwesto.data.parseReminders
import de.kwesto.data.schemeOrDefault
import de.kwesto.reminders.Reminding
import de.kwesto.ui.theme.Kwesto
import de.kwesto.ui.theme.KwestoTheme
import de.kwesto.ui.theme.Pixel
import de.kwesto.ui.theme.PixelButton
import de.kwesto.ui.theme.PixelCard
import de.kwesto.ui.web.SessionCookie
import de.kwesto.ui.web.appUserAgent
import kotlinx.coroutines.launch

/**
 * A habit widget's own choice (draft fig. 8): which habits it shows. Android opens this window when
 * the widget is placed, the launcher again when it is held ("reconfigure", Android 12+), and the widget
 * itself while nothing is chosen. The list widget takes any number, the one-button widget exactly one.
 * The choice belongs to this one widget, so it is kept with it on the phone, not at the
 * server: one for each account on this phone (HabitWidgets.chosenKey).
 */
class HabitWidgetSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widget = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widget == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()
        // "OK" from the start: backing out still places the widget, which then asks to choose.
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget))
        lifecycleScope.launch {
            // Only one of our own habit widgets: other apps can open this window, but change nothing else.
            val (glanceId, single) = ownWidget(widget) ?: return@launch finish()
            val state = getAppWidgetState<Preferences>(applicationContext, PreferencesGlanceStateDefinition, glanceId)
            val settings = Settings(applicationContext).active()
            val account = settings.account?.id ?: 0
            val scheme = Settings(applicationContext).loadScheme()?.let(::schemeOrDefault)
            val habits = habits(settings)
            setContent {
                KwestoTheme(scheme = scheme) {
                    ChooseDialog(habits, chosenOf(HabitWidgets.chosen(state, account)), single, onDone = { ids ->
                        lifecycleScope.launch { save(glanceId, account, ids) }
                    }, onCancel = ::finish)
                }
            }
        }
    }

    /** The widget behind [widget] and whether it is the one-button kind. */
    private suspend fun ownWidget(widget: Int): Pair<GlanceId, Boolean>? = runCatching {
        val manager = GlanceAppWidgetManager(applicationContext)
        manager.getGlanceIds(HabitListWidget::class.java).firstOrNull { manager.getAppWidgetId(it) == widget }?.let { it to false }
            ?: manager.getGlanceIds(HabitButtonWidget::class.java).firstOrNull { manager.getAppWidgetId(it) == widget }?.let { it to true }
    }.getOrNull()

    /**
     * The habits to choose from: asked from the server now (a widget just placed has none kept yet),
     * else the kept ones. Null: none known (offline, logged out, an older server).
     */
    private suspend fun habits(settings: AccountSettings): List<HabitItem>? {
        val fresh = runCatching {
            val account = settings.account ?: return@runCatching null
            val cookie = SessionCookie.header(account) ?: return@runCatching null
            val fetch = KwestoServer(appUserAgent(applicationContext)).reminders(account.origin, cookie, habits = true)
            (fetch as? ReminderFetch.Ok)?.let { parseReminders(it.text, System.currentTimeMillis())?.habits }
        }.getOrNull()
        return (fresh ?: settings.loadReminders().answer?.habits)?.items
    }

    private suspend fun save(glanceId: GlanceId, account: Int, ids: List<Long>) {
        updateAppWidgetState(applicationContext, glanceId) { it[HabitWidgets.chosenKey(account)] = chosenText(ids) }
        HabitWidgets.redraw(applicationContext)
        Reminding.soon(applicationContext)   // the first habit widget: the kept answer gets its habits
        finish()
    }
}

@Composable
private fun ChooseDialog(habits: List<HabitItem>?, start: List<Long>, single: Boolean, onDone: (List<Long>) -> Unit, onCancel: () -> Unit) {
    var chosen by remember { mutableStateOf(start.filter { id -> habits?.any { it.id == id } != false }) }
    val c = Kwesto.colors
    Dialog(onDismissRequest = onCancel) {
        PixelCard(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
            Text(
                stringResource(if (single) R.string.habits_choose_one else R.string.habits_choose), Modifier.padding(bottom = 16.dp),
                style = MaterialTheme.typography.titleMedium, color = c.text,
            )
            when {
                habits == null -> Text(stringResource(R.string.habits_choose_unknown), style = MaterialTheme.typography.bodyMedium, color = c.muted)
                habits.isEmpty() -> Text(stringResource(R.string.habits_choose_empty), style = MaterialTheme.typography.bodyMedium, color = c.muted)
                else -> Column(
                    Modifier.fillMaxWidth().heightIn(max = 360.dp).border(Pixel.frame, c.border).verticalScroll(rememberScrollState())
                        .then(if (single) Modifier.selectableGroup() else Modifier),
                ) {
                    habits.forEach { habit ->
                        val on = habit.id in chosen
                        val pick = if (single) {
                            Modifier.selectable(on, role = Role.RadioButton) { chosen = listOf(habit.id) }
                        } else {
                            Modifier.toggleable(on, role = Role.Checkbox) { chosen = if (it) chosen + habit.id else chosen - habit.id }
                        }
                        Row(
                            Modifier.fillMaxWidth().then(pick).padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(Modifier.size(16.dp).border(Pixel.frame, c.border).background(if (on) c.green else c.night))
                            Text(habit.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = c.text)
                            val kind = stringResource(if (habit.bad) R.string.habits_kind_bad else R.string.habits_kind_good)
                            Text(if (habit.bad) "−" else "+", Modifier.semantics { contentDescription = kind }, style = MaterialTheme.typography.titleMedium, color = if (habit.bad) c.red else c.green)
                        }
                    }
                }
            }
            // In the game's order, whatever order they were ticked in. Without a list (offline, logged
            // out) nothing was chosen here: Done only closes, the widget keeps the choice it had.
            PixelButton(
                stringResource(R.string.hero_settings_done),
                { if (habits == null) onCancel() else onDone(habits.map { it.id }.filter { it in chosen }) },
                Modifier.padding(top = 16.dp).fillMaxWidth(),
            )
        }
    }
}
