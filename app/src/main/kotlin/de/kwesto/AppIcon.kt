package de.kwesto

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import de.kwesto.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The launcher's usual entry. It keeps the name the entry always had, so an update doesn't touch the
 * icon on anyone's home screen.
 */
internal const val USUAL_ICON = "de.kwesto.MainActivity"

/** The icon of each scheme (drafts I2, made by tools/icon.py); its entry in the manifest is [iconEntry]. */
internal val SCHEME_ICONS: Map<String, Int> = mapOf(
    "glut" to R.mipmap.ic_launcher_glut, "dark" to R.mipmap.ic_launcher_dark, "light" to R.mipmap.ic_launcher_light,
    "contrast" to R.mipmap.ic_launcher_contrast, "forest" to R.mipmap.ic_launcher_forest, "ocean" to R.mipmap.ic_launcher_ocean,
    "rubin" to R.mipmap.ic_launcher_rubin, "verlies" to R.mipmap.ic_launcher_verlies, "arcade" to R.mipmap.ic_launcher_arcade,
    "handheld" to R.mipmap.ic_launcher_handheld, "siegel" to R.mipmap.ic_launcher_siegel, "kohle" to R.mipmap.ic_launcher_kohle,
)

/** Which launcher entry shows: the usual one, or with the switch [on] the scheme's own. */
internal fun iconEntry(on: Boolean, scheme: String?): String =
    if (on && scheme in SCHEME_ICONS) schemeEntry(scheme!!) else USUAL_ICON

private fun schemeEntry(scheme: String) = "de.kwesto.Icon" + scheme.replaceFirstChar(Char::uppercase)

/**
 * The app icon in the scheme's color, switched on in the page's ⚙ → App (draft W3, decided 2026-12-23).
 * Android can't repaint an icon: the manifest has one launcher entry (activity-alias) per icon, and
 * exactly one of them is on. Some launchers take the change as "app gone, new app there" and drop the
 * icon from the home screen, so it is off at first, and only happens when the player leaves the app.
 */
object AppIcon {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** The app is being left: now the launcher may see the new icon. */
    fun leaving(context: Context, scheme: String?) {
        scope.launch { show(context, iconEntry(Settings(context).iconFollowsScheme(), scheme)) }
    }

    /** Switches to [wanted], one of the manifest's entries. Nothing happens when it is on already. */
    internal fun show(context: Context, wanted: String) {
        val packages = context.packageManager
        val changes = entries().filter { isOn(context, it) != (it == wanted) }
        if (changes.isEmpty()) return
        // The new entry first, so there is never a moment without one.
        val ordered = changes.sortedByDescending { it == wanted }.map { ComponentName(context, it) to state(it == wanted) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packages.setComponentEnabledSettings(ordered.map { (entry, state) ->
                PackageManager.ComponentEnabledSetting(entry, state, PackageManager.DONT_KILL_APP)
            })
        } else {
            for ((entry, state) in ordered) packages.setComponentEnabledSetting(entry, state, PackageManager.DONT_KILL_APP)
        }
        AppShortcuts.again(context)   // they hang on the launcher entry
    }

    /** The entries that are on: always exactly one. */
    internal fun shown(context: Context): List<String> = entries().filter { isOn(context, it) }

    /** The picture of the icon that shows, for the shortcuts under it. */
    fun picture(context: Context): Int =
        SCHEME_ICONS.entries.firstOrNull { isOn(context, schemeEntry(it.key)) }?.value ?: R.mipmap.ic_launcher

    private fun entries(): List<String> = listOf(USUAL_ICON) + SCHEME_ICONS.keys.map(::schemeEntry)

    /** "Default" is what the manifest says: only the usual entry is on there. */
    private fun isOn(context: Context, entry: String): Boolean =
        when (context.packageManager.getComponentEnabledSetting(ComponentName(context, entry))) {
            PackageManager.COMPONENT_ENABLED_STATE_DEFAULT -> entry == USUAL_ICON
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED -> true
            else -> false
        }

    private fun state(on: Boolean): Int =
        if (on) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
}
