package de.kwesto.ui.web

import android.Manifest
import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Base64
import androidx.compose.ui.graphics.Color
import androidx.core.app.ActivityCompat
import androidx.core.graphics.toColorInt
import de.kwesto.AppCapabilities
import de.kwesto.AppShortcuts
import de.kwesto.backup.FolderBackups
import de.kwesto.data.AccountSettings
import de.kwesto.data.NewBadge
import de.kwesto.data.NotifyChange
import de.kwesto.data.QueuedCheck
import de.kwesto.data.Settings
import de.kwesto.data.keepAwakeUntil
import de.kwesto.data.notifyChange
import de.kwesto.data.parseHero
import de.kwesto.data.reach
import de.kwesto.reminders.CheckQueueing
import de.kwesto.reminders.Notifications
import de.kwesto.reminders.Reminding
import de.kwesto.share.BadgeShare
import de.kwesto.share.TextShare
import de.kwesto.ui.lock.AppLockGate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * What a bridge message may change in the game screen. [GameScreen] fills it in with its state and
 * launchers; [handleBridgeMessage] only calls these, so it needs no Compose itself.
 */
internal class BridgeHost(
    val context: Context,
    val activity: Activity?,
    val scope: CoroutineScope,
    val settings: AccountSettings,   // the account whose page this is
    val connection: Connection,
    val pullGate: PullGate,
    val onLoggedOut: () -> Unit,
    val onNewsSeen: () -> Unit,
    val onAbout: () -> Unit,
    val onAccounts: () -> Unit,
    val onScheme: (String) -> Unit,
    val tellCapabilities: () -> Unit,
    val askNotify: () -> Unit,
    val pickBackupFolder: () -> Unit,
    val onKeepAwake: (Long) -> Unit,
    val onBattle: (Boolean) -> Unit,
    val onPageOpen: (Boolean) -> Unit,
    val onPageShown: () -> Unit,
    val onPageColor: (Color) -> Unit,
    val onDownload: (PendingDownload) -> Unit,
)

/**
 * The page's messages to the app (see docs/development.md, the bridge table): one `when` over the
 * message's `type`. What a message changes in the game screen goes through [host].
 */
internal fun handleBridgeMessage(message: JSONObject, host: BridgeHost) {
    val context = host.context
    val activity = host.activity
    val scope = host.scope
    when (message.optString("type")) {
        "logged-out" -> host.onLoggedOut()
        "app-news-seen" -> host.onNewsSeen()
        "app-about" -> host.onAbout()
        // ⚙ → App "Accounts" (server 0.15+): the app's own switcher.
        "app-accounts" -> host.onAccounts()
        // "Advanced" in ⚙'s notifications: Android's own settings (permission, sound per channel).
        "app-notifications" -> Notifications.openSettings(context)
        // ⚙ "App" (server 0.9+): the page asks what the app can do, "Change" and "Add" there.
        "capabilities" -> host.tellCapabilities()
        "app-permission" -> when (message.optString("which")) {
            "notify" -> scope.launch {
                // The SDK check right around the permission: lint only accepts it there.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && notifyChange(
                        needsPermission = true,
                        allowed = Notifications.allowed(context),
                        asked = Settings(context).notifyAsked(),
                        rationale = activity != null &&
                            ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.POST_NOTIFICATIONS),
                    ) == NotifyChange.DIALOG
                ) {
                    Settings(context).saveNotifyAsked()
                    host.askNotify()
                } else {
                    Notifications.openSettings(context)   // below Android 13 too: no permission there
                }
            }
            // Android 12+ only (the page shows no line below): its page "Alarms & reminders".
            "exact" -> openExactAlarmSettings(context)
        }
        "app-widget" -> AppCapabilities.pinWidget(context, message.optString("key"))
        "app-backup" -> when (message.optString("do")) {
            "folder" -> host.pickBackupFolder()   // a phone without a folder picker: nothing
            "off" -> scope.launch {
                FolderBackups.stop(context, host.settings)
                host.tellCapabilities()
            }
        }
        // ⚙ → App "App lock" (server 0.12+): on/off, or after how long it locks again.
        "app-lock" -> scope.launch {
            AppLockGate.change(
                context,
                on = if (message.has("on")) message.optBoolean("on") else null,
                after = if (message.has("after")) message.optInt("after") else null,
            )
            host.tellCapabilities()
        }
        // ⚙ → App "Icon in your colors" (server 0.14+). The page waits for the answer to flip its
        // switch, so it always gets one; the icon itself changes when the app is left.
        "app-icon" -> scope.launch {
            Settings(context).saveIconFollowsScheme(message.optBoolean("on"))
            host.tellCapabilities()
        }
        // Something was saved in the page: a reminder may have a new time.
        "changed" -> Reminding.soon(context)
        // The page's color scheme, e.g. {"type": "scheme", "scheme": "glut"}; an unknown one becomes Glut.
        "scheme" -> host.onScheme(message.optString("scheme"))
        "jumps" -> AppShortcuts.update(context, message.optJSONArray("list").strings())
        "keep-awake" -> host.onKeepAwake(keepAwakeUntil(message.optBoolean("on"), SystemClock.elapsedRealtime()))
        // A fight begins, or is over with its result card closed (server 0.15+): full screen meanwhile.
        "battle" -> host.onBattle(message.optBoolean("on"))
        "reach" -> {
            host.connection.reach = reach(message)
            // The page reaches the server again: waiting ticks go at once (see Reminding.fetch).
            if (host.connection.reach.ok) scope.launch { if (host.settings.waitingCount() > 0) CheckQueueing.send(context, host.settings) }
            // Only the game's page itself sends this, so it is up. A cold start without network can
            // fail once (WebView's error page) and then still come up from the service worker:
            // the stored game then shows with the offline bar, not the error card.
            host.connection.loadFailed = false
        }
        // A proxy's error page instead of the game: as if the page hadn't loaded.
        "no-game" -> host.connection.pageFailed()
        // A tick in the page found no server (server 0.10+): it waits in the app, or the page hears why not.
        "queue-check" -> {
            val check = QueuedCheck(message.optLong("id"), message.optString("day"))
            scope.launch { CheckQueueing.add(context, host.settings, check.quest, check.day) }
        }
        "open" -> host.onPageOpen(message.optBoolean("open"))
        "shown" -> host.onPageShown()
        "pull" -> host.pullGate.ok = message.optBoolean("ok", true)
        "pet" -> message.optJSONObject("hero")?.let { host.pullGate.hero = parseHero(it) }
        "theme-color" -> parseColor(message.optString("color"))?.let(host.onPageColor)
        // "Share" under a badge in the hero's page: the app draws the card and opens Android's share sheet.
        "share-badge" -> scope.launch {
            val badge = NewBadge(
                message.optString("key"), message.optInt("step"), message.optString("day"), message.optInt("tier"),
            )
            val share = withContext(Dispatchers.Default) { runCatching { BadgeShare.intent(context, badge) }.getOrNull() }
            share?.let {
                AppLockGate.openingOwnScreen()
                runCatching { context.startActivity(it) }
            }
        }
        // "Share" next to a project's text (server 0.15+): Android's share sheet with it.
        "share-text" -> TextShare.intent(message.optString("title"), message.optString("text"))?.let {
            AppLockGate.openingOwnScreen()
            runCatching { context.startActivity(it) }
        }
        "download" -> runCatching {
            PendingDownload(
                name = message.optString("name").ifBlank { "kwesto.json" },
                bytes = Base64.decode(message.optString("data"), Base64.DEFAULT),
            )
        }.getOrNull()?.let(host.onDownload)
    }
}

private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else List(length()) { optString(it) }

private fun parseColor(value: String): Color? = runCatching { Color(value.trim().toColorInt()) }.getOrNull()
