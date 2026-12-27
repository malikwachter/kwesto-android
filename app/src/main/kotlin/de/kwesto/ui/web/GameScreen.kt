package de.kwesto.ui.web

import android.Manifest
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import de.kwesto.AppCapabilities
import de.kwesto.AppNews
import de.kwesto.BuildConfig
import de.kwesto.CrashCatcher
import de.kwesto.R
import de.kwesto.backup.FolderBackups
import de.kwesto.data.Account
import de.kwesto.data.Jump
import de.kwesto.data.RepeatGuard
import de.kwesto.data.START_MAX_AFTER_LOAD_MS
import de.kwesto.data.Settings
import de.kwesto.data.keepAwakeLeft
import de.kwesto.data.pageInfo
import de.kwesto.data.pauseEnds
import de.kwesto.data.pausedNow
import de.kwesto.data.queueWaitingScript
import de.kwesto.data.reach
import de.kwesto.reminders.Notifications
import de.kwesto.reminders.Reminding
import de.kwesto.ui.about.AboutDialog
import de.kwesto.ui.lock.AppLockGate
import de.kwesto.ui.theme.Kwesto
import de.kwesto.ui.theme.PixelButton
import de.kwesto.ui.theme.PixelCard
import de.kwesto.ui.theme.PixelLink
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.json.JSONObject

/** A call into the page, set once the WebView exists (see `capabilities` in [GameScreen]). */
private class PageCall {
    var call: () -> Unit = {}
}

/** A file from the page's export, waiting for the player to pick where it goes. */
internal class PendingDownload(val name: String, val bytes: ByteArray)

/**
 * The game: the server's own page in a WebView, logged in with the cookie the native login stored.
 * The app adds what a browser tab would do itself: links to other sites open in the browser,
 * files can be picked (import) and saved (export), the back button goes back in the page.
 * [covered]: the app lock's screen lies over the game (GameActivity). The page then rests as in the
 * background, takes no keys and is hidden from TalkBack, and the app's own dialogs wait. [locked]:
 * covered by the lock for sure, not only blank while the lock setting is still being read at the start.
 */
@Composable
fun GameScreen(
    account: Account,
    news: AppNews,
    onLoggedOut: () -> Unit,
    onNewsSeen: () -> Unit,
    onScheme: (String) -> Unit,
    jump: Jump?,
    onJumpDone: () -> Unit,
    onShown: () -> Unit,
    onAccounts: () -> Unit,
    covered: Boolean = false,
    locked: Boolean = false,
    freshLogin: Boolean = false,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val origin = account.origin
    // This account's things on the phone, for as long as its page is open (GameActivity makes a new screen for another one).
    val own = remember { Settings(context).of(account) }
    val currentOnAccounts by rememberUpdatedState(onAccounts)
    val currentOnLoggedOut by rememberUpdatedState(onLoggedOut)
    val currentOnNewsSeen by rememberUpdatedState(onNewsSeen)
    val currentOnScheme by rememberUpdatedState(onScheme)
    val currentOnJumpDone by rememberUpdatedState(onJumpDone)
    val currentOnShown by rememberUpdatedState(onShown)

    // The page's background (its theme-color), behind the status and navigation bar.
    val night = Kwesto.colors.night
    var pageColor by remember { mutableStateOf(night) }
    var canGoBack by remember { mutableStateOf(false) }
    var pageOpen by remember { mutableStateOf(false) }   // a popup, menu, the battle or a step in ⚙: the page does the back
    var about by remember { mutableStateOf(false) }   // "About" asked for by the page (⚙, next to the app version)
    // During a battle the screen stays on until this time (elapsedRealtime), see data/KeepAwake.kt.
    var awakeUntil by remember { mutableLongStateOf(0L) }
    // A fight runs in the page, up to its closed result card ("battle"): both of the phone's bars go (draft F1).
    var fighting by remember { mutableStateOf(false) }
    // A new number makes a new WebView: after its render process died (see onRenderProcessGone).
    var generation by remember { mutableIntStateOf(0) }
    val deaths = remember { RepeatGuard() }
    // Too many deaths in a row: the dead WebView is taken off the screen, the error card shows.
    var rendererStopped by remember { mutableStateOf(false) }
    // Can the server be reached, did the page load? Not: the offline bar or the error card shows (Reconnect.kt).
    val connection = remember { Connection() }
    // For the start screen above (ui/start/StartHero.kt): the page has loaded, and it has drawn the game ("shown").
    var pageLoaded by remember { mutableStateOf(false) }
    var pageShown by remember { mutableStateOf(false) }
    // A pause day: the gold bar shows (data/PauseDay.kt), from the kept /api/widget answer. It goes at
    // the day change by itself (pauseTick), even before the next answer comes.
    val kept by remember { own.remindersFlow() }.collectAsState(initial = null)
    var pauseTick by remember { mutableLongStateOf(0L) }
    val paused = kept?.let { pausedNow(it, maxOf(pauseTick, System.currentTimeMillis())) } ?: false
    LaunchedEffect(kept) {
        val end = kept?.let(::pauseEnds) ?: return@LaunchedEffect
        delay(maxOf(0L, end - System.currentTimeMillis()))
        pauseTick = System.currentTimeMillis()
    }
    val pullGate = remember { PullGate() }
    // Set below with the pull-to-refresh layout: stops its circle once the page has loaded again.
    val refreshDone = remember { PageCall() }

    // Import: the page's <input type="file"> asks, the system's file picker answers.
    var fileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        fileCallback?.onReceiveValue(uri?.let { arrayOf(it) })   // null = cancelled, the page must hear that too
        fileCallback = null
    }

    // Export: the page hands over the file, the player picks the place.
    var pending by remember { mutableStateOf<PendingDownload?>(null) }
    val saveFile = rememberLauncherForActivityResult(
        // Kwesto's only download is the game export, a JSON file.
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val download = pending
        pending = null
        if (uri != null && download != null) {
            val ok = runCatching {
                context.contentResolver.openOutputStream(uri)?.use { it.write(download.bytes) } != null
            }.getOrDefault(false)
            toast(context, if (ok) R.string.file_saved else R.string.file_not_saved)
        }
    }

    // Reminders: logged in now, so the app starts asking the server (reminders/Reminding.kt). If the
    // server has them (v0.8+), Android 13+ asks once for the permission; after a "no" only ⚙ "Advanced".
    // Then, with notifications allowed, once more for exact alarms ("Alarms & reminders", Android 12+).
    val scope = rememberCoroutineScope()
    var askExact by remember { mutableStateOf(false) }
    suspend fun maybeAskExact() {
        val settings = Settings(context)
        if (Notifications.allowed(context) && !Reminding.exactAllowed(context) && !settings.exactAsked()) {
            settings.saveExactAsked()
            askExact = true
        }
    }
    // The page's ⚙ group "App": what the app can do right now, as a call into the page (data/Capabilities.kt).
    // Set below, once the WebView exists; the permission dialog's answer uses it too. A plain holder,
    // not Compose state: it is set while drawing, and state written there would draw again and again.
    val capabilities = remember { PageCall() }
    fun tellCapabilities() = capabilities.call()
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        tellCapabilities()
        if (granted) scope.launch { maybeAskExact() }
    }
    // ⚙ → App "Backup to folder" (server 0.11+): Android's folder picker, then the first backup at once.
    val pickBackupFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) scope.launch {
            if (!FolderBackups.choose(context, own, uri)) toast(context, R.string.backup_folder_taken)
            tellCapabilities()
        }
    }
    LaunchedEffect(origin) {
        Reminding.start(context)
        val settings = Settings(context)
        if (!Reminding.refresh(context)) return@LaunchedEffect
        // allowed() is always true below Android 13: there is nothing to ask there.
        if (!Notifications.allowed(context) && !settings.notifyAsked()) {
            settings.saveNotifyAsked()
            askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            maybeAskExact()
        }
    }

    // What the page's messages may change here (Bridge.kt). Built once: everything it holds is remembered
    // itself or reads the newest value when called.
    val host = remember { BridgeHost(
        context = context,
        activity = activity,
        scope = scope,
        settings = own,
        connection = connection,
        pullGate = pullGate,
        onLoggedOut = { currentOnLoggedOut() },
        onNewsSeen = { currentOnNewsSeen() },
        onAbout = { about = true },
        onAccounts = { currentOnAccounts() },
        onScheme = { currentOnScheme(it) },
        tellCapabilities = ::tellCapabilities,
        // Only called inside Bridge.kt's SDK check; lint wants the check right around the permission.
        askNotify = { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) askNotify.launch(Manifest.permission.POST_NOTIFICATIONS) },
        pickBackupFolder = {
            AppLockGate.openingOwnScreen()
            runCatching { pickBackupFolder.launch(null) }   // a phone without a folder picker: nothing
        },
        onKeepAwake = { awakeUntil = it },
        onBattle = { fighting = it },
        onPageOpen = { pageOpen = it },
        onPageShown = { pageShown = true },
        onPageColor = { pageColor = it },
        onDownload = {
            pending = it
            AppLockGate.openingOwnScreen()
            saveFile.launch(it.name)
        },
    ) }

    val webView = remember(origin, generation) {
        createWebView(
            context = context,
            account = account,
            onMessage = { message ->
                handleBridgeMessage(message, host)
            },
            onHistoryChange = { canGoBack = it },
            onPageStarting = {   // a new page: nothing of the old one is open, and it never says that no fight runs
                pageOpen = false
                fighting = false
            },
            onPageDone = {
                refreshDone.call()
                pageLoaded = true
            },
            // The ticks still waiting in the app get their "waiting for sync" mark back (a reopened app,
            // a reload): the page keeps those marks only in memory.
            onGamePage = { view ->
                scope.launch {
                    val kept = own.loadReminders()
                    val today = own.countDayNow(kept, System.currentTimeMillis())   // also kept as the newest day seen
                    queueWaitingScript(own.loadQueue(), today)?.let { view.evaluateJavascript(it, null) }
                }
            },
            onLoadFailed = { connection.pageFailed() },
            onRendererGone = { crashed ->
                if (crashed) CrashCatcher.webViewCrashed(context)
                // Dying again and again: stop here instead of reloading forever, the player decides.
                if (deaths.tooMany(SystemClock.elapsedRealtime())) rendererStopped = true else generation++
            },
            onFileChooser = { callback, types ->
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
                AppLockGate.openingOwnScreen()
                pickFile.launch(types)
            },
        )
    }
    // The app's release notes: globalThis.kwestoApp for the page, set before its scripts run; the
    // server shows them in its own "New in …" popup (servers without app support simply don't). Renewed when the news were
    // seen, so a reload doesn't show them again; the page is loaded once, after the first one.
    val pageInfo = remember(news) { pageInfo(BuildConfig.VERSION_NAME, news.news, news.all, Notifications.canPromote) }
    DisposableEffect(webView, pageInfo) {
        val handler = if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            // Debug builds only: which caches a new page finds, before its own scripts run and again a moment
            // later (deleting stored data takes a while), and whether a service worker serves the page. For
            // checking on a phone what a log out leaves (AppViewModel.forgetAccount); read with the debug log.
            val cacheCount = if (BuildConfig.DEBUG) {
                " (() => { const say = (when) => globalThis.caches?.keys().then((k) => console.log('kwesto debug: caches " +
                    "' + when + ': [' + k.join(', ') + '], ' + (navigator.serviceWorker?.controller ? 'worker' : 'no worker')));" +
                    " say('at start'); setTimeout(() => say('after 3 s'), 3000); })();"
            } else {
                ""
            }
            // After a login in the app the page's stored answers go, once per WebView (a reload without a
            // network still needs the new ones): the page does that at its own login, which the app's login
            // replaces. "kw-api" is the server's name for them (its core.js, forgetStored).
            val forget = if (freshLogin) {
                " try { if (!sessionStorage.getItem('kwestoFresh')) { sessionStorage.setItem('kwestoFresh', '1');" +
                    " globalThis.caches?.delete('kw-api'); } } catch (e) {}"
            } else {
                ""
            }
            WebViewCompat.addDocumentStartJavaScript(webView, "globalThis.kwestoApp = $pageInfo;$forget$cacheCount", setOf(origin))
        } else {
            null
        }
        onDispose { handler?.remove() }
    }

    // The page is loaded once, after the effect above. A shortcut or share (jump) goes behind the #:
    // with the first load, or later into the shown page, which does it without loading again.
    LaunchedEffect(webView, jump) {
        val hash = jump?.let { "#" + it.fragment() }.orEmpty()
        if (webView.url == null) {
            webView.loadUrl("$origin/$hash")
        } else if (jump != null) {
            webView.evaluateJavascript("location.hash = ${JSONObject.quote(hash)};", null)
        }
        if (jump != null) currentOnJumpDone()
    }

    DisposableEffect(webView) {
        onDispose { webView.destroy() }
    }

    // Under the app lock the page rests as in the background: it sees itself hidden (its battle sound
    // stops, its animations wait) and fetches the game anew once unlocked. The cover only hides it
    // from the eye, so here it also loses the keyboard (a focused button would still take Enter) and
    // TalkBack (a WebView brings its own accessibility tree).
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(webView, covered) {
        webView.importantForAccessibility =
            if (covered) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        webView.isFocusable = !covered
        webView.isFocusableInTouchMode = !covered
        // Uncovered, the keyboard and TalkBack find the page again without a first touch.
        if (covered) webView.clearFocus() else webView.requestFocus()
        onDispose {}
    }
    // Only when really locked: at every start the game is covered for a moment while the lock setting
    // is read, and a pause and resume then would make the page fetch the game twice.
    DisposableEffect(webView, locked) {
        if (!rendererStopped) {
            if (locked) webView.onPause()
            else if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) webView.onResume()
        }
        onDispose {}
    }

    // The start screen goes when the game shows, or when there is something else to see: the offline bar, the
    // error card. A page that never says so gets a few seconds, an old WebView without the bridge none.
    LaunchedEffect(pageLoaded) {
        if (!pageLoaded) return@LaunchedEffect
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) delay(START_MAX_AFTER_LOAD_MS)
        pageShown = true
    }
    val nothingToSee = !pageShown && connection.reach.ok && !connection.noGame && !rendererStopped
    LaunchedEffect(nothingToSee) { if (!nothingToSee) currentOnShown() }

    // The answer goes into the shown page; an older server has no kwestoAppCapabilities, nothing happens.
    capabilities.call = {
        scope.launch {
            val script = AppCapabilities.current(context).script()
            if (!rendererStopped) webView.evaluateJavascript(script, null)
        }
    }
    // A widget placed ("Add", or from the launcher's list) or removed: the page shows it at once.
    val widgetsChanged by AppCapabilities.widgetsChanged.collectAsState()
    LaunchedEffect(widgetsChanged) {
        if (widgetsChanged != 0L) tellCapabilities()
    }

    // In the background the page's timers and animations rest (battery). Back in front, the page
    // sees itself visible again and fetches the game anew (app.js, "visibilitychange").
    // A WebView whose page process died must not be used any more, so the stopped one is left alone.
    // Reminders: leaving the app, the player may just have changed something (a daily's time), and
    // coming back, something may have changed on another device: ask the server again soon.
    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        Reminding.gameInFront = false   // new badges now come as a notification again
        Reminding.soon(context)
        if (!rendererStopped) {
            webView.onPause()
            webView.pauseTimers()
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        Reminding.gameInFront = true   // the page toasts new badges itself
        Reminding.soon(context)
        if (!rendererStopped) {
            webView.resumeTimers()
            if (!locked) webView.onResume()   // under the lock the page stays at rest, see below
        }
        // Back from Android's settings, the permission may have changed: ⚙ "App" shows it, unasked.
        tellCapabilities()
    }

    // Keeps the screen on while a battle runs. keepScreenOn belongs to the WebView: Android only
    // honors it while the view is on screen, so in the background the screen goes dark as usual.
    // Every new "keep-awake" restarts this effect (a new awakeUntil), which starts the time anew.
    LaunchedEffect(webView, awakeUntil) {
        val left = keepAwakeLeft(awakeUntil, SystemClock.elapsedRealtime())
        webView.keepScreenOn = left > 0
        if (left > 0) {
            delay(left)
            webView.keepScreenOn = false
        }
    }

    // Status bar icons dark on a light page (parchment), light on a dark one.
    LaunchedEffect(pageColor) {
        activity?.window?.let { window ->
            WindowCompat.getInsetsController(window, window.decorView).apply {
                val light = pageColor.luminance() > 0.5f
                isAppearanceLightStatusBars = light
                isAppearanceLightNavigationBars = light
            }
        }
    }

    // Full screen only while the fight can be seen: not under the lock or the error card. A swipe from the edge shows
    // the bars for a moment; the page keeps away from a camera hole by itself (safeDrawing below).
    val fullScreen = fighting && !covered && !connection.noGame && !rendererStopped
    DisposableEffect(activity, fullScreen) {
        val bars = activity?.window?.takeIf { fullScreen }?.let { WindowCompat.getInsetsController(it, it.decorView) }
        bars?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { bars?.show(WindowInsetsCompat.Type.systemBars()) }
    }

    // Back closes what is open in the page first (server 0.10+), then goes back in the page. Only taken
    // when one of them applies: otherwise Android's own back (with its preview) leaves the app.
    BackHandler(enabled = pageOpen || canGoBack) {
        if (pageOpen) {
            webView.evaluateJavascript("globalThis.kwestoBack?.() === true") { closed ->
                if (closed != "true" && webView.canGoBack()) webView.goBack()
            }
        } else {
            webView.goBack()
        }
    }

    // Pull to refresh, and finding the server again while offline (Reconnect.kt).
    val pull = rememberPullRefresh(origin, own, webView, connection, pullGate) { rendererStopped }
    refreshDone.call = { pull.view.isRefreshing = false }

    // The bar says "Back online" once before it closes (draft B1), not with Android's animations switched off.
    val offline = !connection.reach.ok
    var wasOffline by remember { mutableStateOf(false) }
    LaunchedEffect(offline) { if (offline) wasOffline = ValueAnimator.areAnimatorsEnabled() }

    Box(Modifier.fillMaxSize().background(pageColor)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            if (offline) OfflineBar(connection.reach.since, System.currentTimeMillis())
            else if (wasOffline) BackOnlineBar(onDone = { wasOffline = false })
            if (paused) PauseBar()
            if (!rendererStopped) {
                // A new WebView (after its process died) needs a new view here too.
                key(pull.view) {
                    AndroidView(factory = { pull.view }, modifier = Modifier.fillMaxWidth().weight(1f))
                }
            }
        }
        // Dialogs are windows of their own and would lie above the lock screen: they wait below it.
        if (about && !covered) AboutDialog(onDismiss = { about = false })
        if (askExact && !covered) ExactAlarmDialog(onDone = { askExact = false })
        if (connection.badCertificate && !covered) CertificateDialog(onClose = { connection.badCertificate = false })
        if (connection.noGame || rendererStopped) {
            LoadError(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                // The page's own "Log out" isn't there: without a server the app forgets the login itself.
                onLogOut = { currentOnLoggedOut() },
                onRetry = {
                    if (rendererStopped) {
                        // A fresh WebView; the old one is destroyed by its DisposableEffect.
                        rendererStopped = false
                        generation++
                        connection.loadFailed = false
                    } else {
                        pull.tryAgain()
                    }
                },
            )
        }
    }
}

@Composable
private fun LoadError(modifier: Modifier, onLogOut: () -> Unit, onRetry: () -> Unit) {
    PixelCard(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                stringResource(R.string.page_error),
                style = MaterialTheme.typography.bodyLarge,
                color = Kwesto.colors.text,
                textAlign = TextAlign.Center,
            )
            PixelButton(stringResource(R.string.retry), onRetry)
            PixelLink(stringResource(R.string.log_out), onLogOut)
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createWebView(
    context: Context,
    account: Account,
    onMessage: (JSONObject) -> Unit,
    onHistoryChange: (Boolean) -> Unit,
    onPageStarting: () -> Unit,
    onPageDone: () -> Unit,
    onGamePage: (WebView) -> Unit,
    onLoadFailed: (WebView) -> Unit,
    onRendererGone: (crashed: Boolean) -> Unit,
    onFileChooser: (ValueCallback<Array<Uri>>, Array<String>) -> Unit,
): WebView = WebView(context).apply {
    WebProfiles.use(this, account)   // first of all, see there
    val origin = account.origin
    // Without this, Compose gives the WebView WRAP_CONTENT, and the page sees a viewport of almost
    // no height: 100vh, dvh and the "100%" of fixed popups shrink to nearly nothing, so every
    // <dialog> (sort menu, questions, quest form) is cut down to a thin strip.
    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    setBackgroundColor(android.graphics.Color.TRANSPARENT)   // no white flash before the page draws
    settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true       // the page keeps its look (kw-prefs) in localStorage
        allowFileAccess = false
        allowContentAccess = false
        setSupportMultipleWindows(false)
        userAgentString = appUserAgent(context)
    }
    // The page has its own color schemes: Android must not darken it on top.
    if (WebViewFeature.isFeatureSupported(WebViewFeature.ALGORITHMIC_DARKENING)) {
        WebSettingsCompat.setAlgorithmicDarkeningAllowed(settings, false)
    }
    // The bridge for PAGE_SCRIPT, only for the server's own page: nothing else can talk to the app.
    val bridge = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)
    // (Checked again right here, not via `bridge`: lint only accepts the check around the call.)
    if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
        WebViewCompat.addWebMessageListener(this, "KwestoApp", setOf(origin)) { _, message, source, isMainFrame, _ ->
            if (!isMainFrame || source.toString() != origin) return@addWebMessageListener
            runCatching { JSONObject(message.data.orEmpty()) }.getOrNull()?.let(onMessage)
        }
    }

    webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
            val url = request.url
            if (sameOrigin(url, origin)) return false
            // Everything else (a link in a quest note, a mail link, the two-factor setup's otpauth link)
            // opens outside, in its own app.
            openOutside(context, url)
            return true
        }

        override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
            onPageStarting()
            onHistoryChange(view.canGoBack())
        }

        override fun onPageFinished(view: WebView, url: String?) {
            onPageDone()
            if (bridge && url != null && sameOrigin(url.toUri(), origin)) {
                view.evaluateJavascript(PAGE_SCRIPT, null)
                onGamePage(view)
            }
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            onHistoryChange(view.canGoBack())
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            // Only when the page itself fails (offline the service worker usually still has it).
            if (request.isForMainFrame) onLoadFailed(view)
        }

        override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, response: WebResourceResponse) {
            // The start page never comes with an error from Kwesto itself: a proxy answers while Kwesto restarts.
            // Said here before that page shows; behind a service worker only PAGE_SCRIPT notices ("no-game").
            val proxy = response.statusCode == 404 || response.statusCode >= 500
            if (request.isForMainFrame && request.url.path == "/" && proxy) onLoadFailed(view)
        }

        override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
            // The page's process crashed or was ended to free memory. Without this the whole app
            // would close; a new WebView loads the page again. Only a real crash is reported.
            onRendererGone(detail.didCrash())
            return true
        }
    }

    webChromeClient = object : WebChromeClient() {
        override fun onShowFileChooser(
            view: WebView,
            callback: ValueCallback<Array<Uri>>,
            params: FileChooserParams,
        ): Boolean {
            // The page asks for ".json,application/json": the picker understands only the media types.
            val types = params.acceptTypes.flatMap { it.split(",") }.map { it.trim() }.filter { "/" in it }
            onFileChooser(callback, types.ifEmpty { listOf("*/*") }.toTypedArray())
            return true
        }
    }
}

private fun sameOrigin(url: Uri, origin: String): Boolean {
    val port = if (url.port == -1) "" else ":${url.port}"
    return "${url.scheme}://${url.host}$port".equals(origin, ignoreCase = true)
}

/**
 * Schemes another app may open: web and mail links, otpauth:// (the two-factor setup, for the
 * authenticator app) and webcal:// (the calendar feed, for a calendar app; webcals:// = over https).
 * Nothing else: no intent://, file:// or content:// from a page into the phone.
 */
private val OUTSIDE_SCHEMES = setOf("https", "http", "mailto", "otpauth", "webcal", "webcals")

internal fun mayLeave(scheme: String?): Boolean = scheme?.lowercase() in OUTSIDE_SCHEMES

internal fun openOutside(context: Context, url: Uri) {
    if (!mayLeave(url.scheme)) return toast(context, R.string.no_app_for_link)
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, url)
                .addCategory(Intent.CATEGORY_BROWSABLE)   // only apps that say they open links
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (_: ActivityNotFoundException) {
        toast(context, R.string.no_app_for_link)
    }
}

internal fun toast(context: Context, text: Int) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
