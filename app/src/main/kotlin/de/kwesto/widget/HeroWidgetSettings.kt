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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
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
import de.kwesto.data.HeroCompact
import de.kwesto.data.Settings
import de.kwesto.data.heroCompactOf
import de.kwesto.data.petSprite
import de.kwesto.data.schemeOrDefault
import de.kwesto.ui.theme.ALL_SPRITES
import de.kwesto.ui.theme.Kwesto
import de.kwesto.ui.theme.KwestoTheme
import de.kwesto.ui.theme.PET_SPRITES
import de.kwesto.ui.theme.Pixel
import de.kwesto.ui.theme.PixelArt
import de.kwesto.ui.theme.PixelButton
import de.kwesto.ui.theme.PixelCard
import de.kwesto.ui.theme.spritePalette
import kotlinx.coroutines.launch

/**
 * The widget "hero"'s own settings: Android opens this window when the widget is placed, and again
 * from the launcher when the widget is held ("reconfigure", Android 12+, res/xml/hero_widget.xml).
 * Only one choice: which picture the small looks show, the pet or the hero. It belongs to this one
 * widget (two widgets may differ), so it is kept with the widget on the phone, not at the account.
 * Backing out keeps what was there (when placing: the pet).
 */
class HeroWidgetSettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val widget = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widget == AppWidgetManager.INVALID_APPWIDGET_ID) return finish()
        // "OK" from the start: backing out still places the widget, with the pet.
        setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widget))
        lifecycleScope.launch {
            // Only one of our own widgets "hero": other apps can open this window, but change nothing else.
            val glanceId = ownWidget(widget) ?: return@launch finish()
            val state = getAppWidgetState<Preferences>(applicationContext, PreferencesGlanceStateDefinition, glanceId)
            val settings = Settings(applicationContext)
            val scheme = settings.loadScheme()?.let(::schemeOrDefault)
            val pet = settings.loadReminders().answer?.hero.let { petSprite(it?.pet, PET_SPRITES, it?.egg) }
            setContent {
                KwestoTheme(scheme = scheme) {
                    SettingsDialog(heroCompactOf(state[HeroWidget.COMPACT]), pet, onDone = { choice ->
                        lifecycleScope.launch { save(glanceId, choice) }
                    }, onCancel = ::finish)
                }
            }
        }
    }

    private suspend fun ownWidget(widget: Int): GlanceId? = runCatching {
        val manager = GlanceAppWidgetManager(applicationContext)
        manager.getGlanceIds(HeroWidget::class.java).firstOrNull { manager.getAppWidgetId(it) == widget }
    }.getOrNull()

    private suspend fun save(glanceId: GlanceId, choice: HeroCompact) {
        updateAppWidgetState(applicationContext, glanceId) { it[HeroWidget.COMPACT] = choice.name }
        HeroWidget().update(applicationContext, glanceId)
        finish()
    }
}

@Composable
private fun SettingsDialog(start: HeroCompact, pet: String, onDone: (HeroCompact) -> Unit, onCancel: () -> Unit) {
    var choice by remember { mutableStateOf(start) }
    val c = Kwesto.colors
    Dialog(onDismissRequest = onCancel) {
        PixelCard(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
            Text(stringResource(R.string.hero_settings_title), style = MaterialTheme.typography.titleMedium, color = c.text)
            Text(stringResource(R.string.hero_settings_compact), Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = c.muted)
            Row(
                Modifier.fillMaxWidth().border(Pixel.frame, c.border).selectableGroup(),
            ) {
                listOf(HeroCompact.PET to (pet to R.string.hero_settings_pet), HeroCompact.HERO to ("hero" to R.string.hero_settings_hero))
                    .forEach { (value, look) ->
                        val chosen = choice == value
                        Column(
                            Modifier
                                .weight(1f)
                                .background(if (chosen) c.gold else c.night)
                                .selectable(chosen, role = Role.RadioButton) { choice = value }
                                .padding(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(Modifier.height(64.dp), contentAlignment = Alignment.BottomCenter) {
                                // The hero is taller than a pet, a baby is smaller than a grown one.
                                val rows = ALL_SPRITES.getValue(look.first)
                                PixelArt(rows, spritePalette(look.first), Modifier.height(if (value == HeroCompact.HERO) 64.dp else (rows.size * 2.4f).dp))
                            }
                            Text(
                                stringResource(look.second).uppercase(), style = MaterialTheme.typography.labelLarge,
                                color = if (chosen) c.ink else c.muted,
                            )
                        }
                    }
            }
            PixelButton(stringResource(R.string.hero_settings_done), { onDone(choice) }, Modifier.padding(top = 16.dp).fillMaxWidth())
        }
    }
}
