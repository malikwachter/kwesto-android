package de.kwesto.data

import org.json.JSONArray
import org.json.JSONObject

/** One home screen widget as the page's ⚙ "App" group shows it. */
data class WidgetState(val key: String, val placed: Boolean, val add: Boolean)

/**
 * What the app can do on this phone right now, for the page's ⚙ group "App" (server 0.9+).
 * [exact] is null below Android 12: there is no such permission, so the page shows no line for it.
 * [backup]: the daily backup into a folder (data/FolderBackup.kt); a page before server 0.11 ignores it.
 * [lock]: the app lock (data/AppLock.kt); a page before server 0.12 ignores it.
 * [icon]: is the app icon in the scheme's color (AppIcon.kt)? A page before server 0.14 ignores it.
 */
data class Capabilities(
    val notify: Boolean,
    val exact: Boolean?,
    val widgets: List<WidgetState>,
    val backup: BackupState = BackupState.OFF,
    val lock: LockState? = null,
    val icon: Boolean? = null,
    val accounts: Int? = null,
) {
    fun json(): String = JSONObject()
        .put("notify", notify)
        .put("exact", exact ?: JSONObject.NULL)
        .put("widgets", JSONArray(widgets.map { JSONObject().put("key", it.key).put("placed", it.placed).put("add", it.add) }))
        .put("backup", backup.json())
        .apply { lock?.let { put("lock", it.json()) } }
        .apply { icon?.let { put("icon", JSONObject().put("on", it)) } }
        // Only how many: the page of one server never hears of the others' names or addresses.
        .apply { accounts?.let { put("accounts", JSONObject().put("count", it).put("max", ACCOUNTS_MAX)) } }
        .toString()

    /**
     * The answer as a script for the page. `?.` because an older server has no such function:
     * there the call simply does nothing (the app may answer unasked, when it comes to the front).
     */
    fun script(): String = "globalThis.kwestoAppCapabilities?.(${json()});"
}

/** What "Change" next to notifications does. */
enum class NotifyChange { DIALOG, SETTINGS }

/**
 * Android's permission dialog only as long as it may still show: never asked, or refused once
 * ([rationale] = shouldShowRequestPermissionRationale). After the second "no" Android refuses at once
 * without a dialog, and to turn notifications off there is no dialog at all: then Android's settings.
 * Below Android 13 ([needsPermission] false) there is no permission, only the settings.
 */
fun notifyChange(needsPermission: Boolean, allowed: Boolean, asked: Boolean, rationale: Boolean): NotifyChange =
    if (needsPermission && !allowed && (!asked || rationale)) NotifyChange.DIALOG else NotifyChange.SETTINGS
