package de.kwesto.widget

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
import de.kwesto.data.AccountSettings
import de.kwesto.data.KwestoServer
import de.kwesto.data.ProjectItem
import de.kwesto.data.ReminderFetch
import de.kwesto.data.Settings
import de.kwesto.data.parseReminders
import de.kwesto.data.projectOf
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
 * Which project a widget "Project" shows. Works like the habit widgets' choice (HabitWidgetSettings.kt): opened when
 * placing the widget, by holding it (Android 12+) or by the widget itself while nothing is chosen.
 */
class ProjectWidgetSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widget = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widget == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()
        // "OK" from the start: backing out still places the widget, which then asks to choose.
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget))
        lifecycleScope.launch {
            // Only one of our own project widgets: other apps can open this window, but change nothing else.
            val glanceId = ownWidget(widget) ?: return@launch finish()
            val state = getAppWidgetState<Preferences>(applicationContext, PreferencesGlanceStateDefinition, glanceId)
            val settings = Settings(applicationContext).active()
            val account = settings.account?.id ?: 0
            val scheme = Settings(applicationContext).loadScheme()?.let(::schemeOrDefault)
            val projects = projects(settings)
            setContent {
                KwestoTheme(scheme = scheme) {
                    // The mark stands at the project it shows now, also after it moved on in its series.
                    val shown = projectOf(projects.orEmpty(), ProjectWidget.chosen(state, account))?.id
                    ChooseProject(projects, shown, onDone = { id ->
                        lifecycleScope.launch { save(glanceId, account, id) }
                    }, onCancel = ::finish)
                }
            }
        }
    }

    private suspend fun ownWidget(widget: Int): GlanceId? = runCatching {
        val manager = GlanceAppWidgetManager(applicationContext)
        manager.getGlanceIds(ProjectWidget::class.java).firstOrNull { manager.getAppWidgetId(it) == widget }
    }.getOrNull()

    /** Asked from the server now (a widget just placed has none kept yet), else the kept ones. Null: none known. */
    private suspend fun projects(settings: AccountSettings): List<ProjectItem>? {
        val fresh = runCatching {
            val account = settings.account ?: return@runCatching null
            val cookie = SessionCookie.header(account) ?: return@runCatching null
            val fetch = KwestoServer(appUserAgent(applicationContext)).reminders(account.origin, cookie, projects = true)
            (fetch as? ReminderFetch.Ok)?.let { parseReminders(it.text, System.currentTimeMillis())?.projects }
        }.getOrNull()
        return fresh ?: settings.loadReminders().answer?.projects
    }

    private suspend fun save(glanceId: GlanceId, account: Int, id: Long) {
        updateAppWidgetState(applicationContext, glanceId) { it[ProjectWidget.chosenKey(account)] = "$id" }
        ProjectWidget.redraw(applicationContext)
        Reminding.soon(applicationContext)   // the first project widget: the kept answer gets its projects
        finish()
    }
}

@Composable
private fun ChooseProject(projects: List<ProjectItem>?, start: Long?, onDone: (Long) -> Unit, onCancel: () -> Unit) {
    var chosen by remember { mutableStateOf(start) }
    val c = Kwesto.colors
    Dialog(onDismissRequest = onCancel) {
        PixelCard(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
            Text(stringResource(R.string.project_choose), Modifier.padding(bottom = 16.dp), style = MaterialTheme.typography.titleMedium, color = c.text)
            if (projects.isNullOrEmpty()) {
                val words = if (projects == null) R.string.project_choose_unknown else R.string.project_choose_empty
                Text(stringResource(words), style = MaterialTheme.typography.bodyMedium, color = c.muted)
            } else {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 360.dp).border(Pixel.frame, c.border)
                        .verticalScroll(rememberScrollState()).selectableGroup(),
                ) {
                    projects.forEach { project ->
                        val on = project.id == chosen
                        Row(
                            Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton) { chosen = project.id }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(Modifier.size(16.dp).border(Pixel.frame, c.border).background(if (on) c.green else c.night))
                            Text(project.title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = c.text)
                            Text("${project.done}/${project.total}", style = MaterialTheme.typography.bodyMedium, color = c.muted)
                        }
                    }
                }
            }
            // Nothing picked from this list: Done only closes, the widget keeps the choice it had.
            val pick = projects?.firstOrNull { it.id == chosen }?.id
            PixelButton(stringResource(R.string.hero_settings_done), { if (pick == null) onCancel() else onDone(pick) }, Modifier.padding(top = 16.dp).fillMaxWidth())
        }
    }
}
