package de.kwesto.ui.web

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Base64
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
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
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.ActivityCompat
import androidx.core.graphics.toColorInt
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import de.kwesto.AppCapabilities
import de.kwesto.AppNews
import de.kwesto.AppShortcuts
import de.kwesto.BuildConfig
import de.kwesto.CrashCatcher
import de.kwesto.R
import de.kwesto.data.CheckResult
import de.kwesto.data.Jump
import de.kwesto.data.KwestoServer
import de.kwesto.data.NewBadge
import de.kwesto.data.NotifyChange
import de.kwesto.data.QueuedCheck
import de.kwesto.data.Reach
import de.kwesto.data.RepeatGuard
import de.kwesto.data.Settings
import de.kwesto.data.keepAwakeLeft
import de.kwesto.data.keepAwakeUntil
import de.kwesto.data.notifyChange
import de.kwesto.data.offlineRetryDelay
import de.kwesto.data.pageInfo
import de.kwesto.data.pauseEnds
import de.kwesto.data.pausedNow
import de.kwesto.data.queueDoneScript
import de.kwesto.data.reach
import de.kwesto.reminders.CheckQueueing
import de.kwesto.reminders.Notifications
import de.kwesto.reminders.Reminding
import de.kwesto.share.BadgeShare
import de.kwesto.ui.about.AboutDialog
import de.kwesto.ui.theme.Kwesto
import de.kwesto.ui.theme.PixelButton
import de.kwesto.ui.theme.PixelCard
import de.kwesto.ui.theme.PixelLink
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** A call into the page, set once the WebView exists (see `capabilities` in [GameScreen]). */
private class PageCall {
    var call: () -> Unit = {}
}

/** Whether pulling down may reload the page where the finger is ("pull" from PAGE_SCRIPT). Plain, read by the view. */
private class PullGate {
    var ok = true
}

/** A file from the page's export, waiting for the player to pick where it goes. */
private class PendingDownload(val name: String, val bytes: ByteArray)

/**
 * The game: the server's own page in a WebView, logged in with the cookie the native login stored.
 * The app adds what a browser tab would do itself: links to other sites open in the browser,
 * files can be picked (import) and saved (export), the back button goes back in the page.
 */
@Composable
fun GameScreen(
    origin: String,
    news: AppNews,
    onLoggedOut: () -> Unit,
    onNewsSeen: () -> Unit,
    onScheme: (String) -> Unit,
    jump: Jump?,
    onJumpDone: () -> Unit,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val currentOnLoggedOut by rememberUpdatedState(onLoggedOut)
    val currentOnNewsSeen by rememberUpdatedState(onNewsSeen)
    val currentOnScheme by rememberUpdatedState(onScheme)
    val currentOnJumpDone by rememberUpdatedState(onJumpDone)

    // The page's background (its theme-color), behind the status and navigation bar.
    val night = Kwesto.colors.night
    var pageColor by remember { mutableStateOf(night) }
    var canGoBack by remember { mutableStateOf(false) }
    var pageOpen by remember { mutableStateOf(false) }   // a popup, menu or the battle the page closes on back
    var loadFailed by remember { mutableStateOf(false) }
    var about by remember { mutableStateOf(false) }   // "About" asked for by the page (⚙, next to the app version)
    // During a battle the screen stays on until this time (elapsedRealtime), see data/KeepAwake.kt.
    var awakeUntil by remember { mutableLongStateOf(0L) }
    // A new number makes a new WebView: after its render process died (see onRenderProcessGone).
    var generation by remember { mutableIntStateOf(0) }
    val deaths = remember { RepeatGuard() }
    // Too many deaths in a row: the dead WebView is taken off the screen, the error card shows.
    var rendererStopped by remember { mutableStateOf(false) }
    // Can the server be reached ("reach" from the page)? Not: the offline bar shows (data/Offline.kt).
    var reachState by remember { mutableStateOf(Reach(ok = true)) }
    // A pause day: the gold bar shows (data/PauseDay.kt), from the kept /api/widget answer. It goes at
    // the day change by itself (pauseTick), even before the next answer comes.
    val kept by remember { Settings(context).remindersFlow() }.collectAsState(initial = null)
    var pauseTick by remember { mutableLongStateOf(0L) }
    val paused = kept?.let { pausedNow(it, maxOf(pauseTick, System.currentTimeMillis())) } ?: false
    LaunchedEffect(kept) {
        val end = kept?.let(::pauseEnds) ?: return@LaunchedEffect
        delay(maxOf(0L, end - System.currentTimeMillis()))
        pauseTick = System.currentTimeMillis()
    }
    val pullGate = remember { PullGate() }
    // No game to show: the page didn't load, or it did (the service worker's copy) but never got an
    // answer from the server, so it is an empty frame. Then the app's card shows instead.
    val noGame = loadFailed || (!reachState.ok && reachState.since == null)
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

    val webView = remember(origin, generation) {
        createWebView(
            context = context,
            origin = origin,
            onMessage = { message ->
                when (message.optString("type")) {
                    "logged-out" -> currentOnLoggedOut()
                    "app-news-seen" -> currentOnNewsSeen()
                    "app-about" -> about = true
                    // "Advanced" in ⚙'s notifications: Android's own settings (permission, sound per channel).
                    "app-notifications" -> Notifications.openSettings(context)
                    // ⚙ "App" (server 0.9+): the page asks what the app can do, "Change" and "Add" there.
                    "capabilities" -> tellCapabilities()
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
                                askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                Notifications.openSettings(context)   // below Android 13 too: no permission there
                            }
                        }
                        // Android 12+ only (the page shows no line below): its page "Alarms & reminders".
                        "exact" -> openExactAlarmSettings(context)
                    }
                    "app-widget" -> AppCapabilities.pinWidget(context, message.optString("key"))
                    // Something was saved in the page: a reminder may have a new time.
                    "changed" -> Reminding.soon(context)
                    // The page's color scheme, e.g. {"type": "scheme", "scheme": "glut"}; an unknown one becomes Glut.
                    "scheme" -> currentOnScheme(message.optString("scheme"))
                    "jumps" -> AppShortcuts.update(context, message.optJSONArray("list").strings())
                    "keep-awake" -> awakeUntil = keepAwakeUntil(message.optBoolean("on"), SystemClock.elapsedRealtime())
                    "reach" -> reachState = reach(message)
                    // A tick in the page found no server (server 0.10+): it waits in the app, or the page hears why not.
                    "queue-check" -> {
                        val check = QueuedCheck(message.optLong("id"), message.optString("day"))
                        scope.launch { CheckQueueing.add(context, check.quest, check.day) }
                    }
                    "open" -> pageOpen = message.optBoolean("open")
                    "pull" -> pullGate.ok = message.optBoolean("ok", true)
                    "theme-color" -> parseColor(message.optString("color"))?.let { pageColor = it }
                    // "Share" under a badge in the hero's page: the app draws the card and opens Android's share sheet.
                    "share-badge" -> scope.launch {
                        val badge = NewBadge(
                            message.optString("key"), message.optInt("step"), message.optString("day"), message.optInt("tier"),
                        )
                        val share = withContext(Dispatchers.Default) { runCatching { BadgeShare.intent(context, badge) }.getOrNull() }
                        share?.let { runCatching { context.startActivity(it) } }
                    }
                    "download" -> runCatching {
                        PendingDownload(
                            name = message.optString("name").ifBlank { "kwesto.json" },
                            bytes = Base64.decode(message.optString("data"), Base64.DEFAULT),
                        )
                    }.getOrNull()?.let {
                        pending = it
                        saveFile.launch(it.name)
                    }
                }
            },
            onHistoryChange = { canGoBack = it },
            onPageStarting = { pageOpen = false },   // a new page: nothing of the old one is open
            onPageDone = { refreshDone.call() },
            onLoadFailed = {
                loadFailed = true
                // Also on a cold start without network, before the page could say so itself.
                if (reachState.ok) reachState = Reach(ok = false)
            },
            onRendererGone = { crashed ->
                if (crashed) CrashCatcher.webViewCrashed(context)
                // Dying again and again: stop here instead of reloading forever, the player decides.
                if (deaths.tooMany(SystemClock.elapsedRealtime())) rendererStopped = true else generation++
            },
            onFileChooser = { callback, types ->
                fileCallback?.onReceiveValue(null)
                fileCallback = callback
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
            WebViewCompat.addDocumentStartJavaScript(webView, "globalThis.kwestoApp = $pageInfo;", setOf(origin))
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
            webView.onResume()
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

    // Pull to refresh: the page loads again. Not where pulling down means something else in the page
    // (a popup, the battle, a box that scrolls itself: PullGate) or while the page isn't at its top.
    val swipe = remember(webView) {
        SwipeRefreshLayout(context).apply {
            addView(webView)
            setOnChildScrollUpCallback { _, _ -> webView.canScrollVertically(-1) || !pullGate.ok }
        }
    }
    refreshDone.call = { swipe.isRefreshing = false }
    val colors = Kwesto.colors
    LaunchedEffect(swipe, colors) {
        swipe.setColorSchemeColors(colors.gold.toArgb())
        swipe.setProgressBackgroundColorSchemeColor(colors.panel.toArgb())
    }

    // Offline: is the server back? Only then the page loads again: a reload without it would replace
    // the shown page with an error. With a popup open only the page's own check runs (nothing typed is
    // lost). False: still unreachable.
    val server = remember { KwestoServer(appUserAgent(context)) }
    suspend fun backOnline(): Boolean {
        if (server.check(origin) is CheckResult.Unreachable || rendererStopped) return false
        // Waiting ticks first. Their answers reach the page (kwestoQueueDone), which then loads the game
        // itself: a reload now would lose the messages it shows for them.
        if (!noGame && CheckQueueing.send(context) > 0) {
            webView.evaluateJavascript(PROBE_SCRIPT, null)
            swipe.isRefreshing = false
            reachState = Reach(ok = true)
            return true
        }
        if (noGame) {
            loadFailed = false
            webView.reload()
        } else {
            webView.evaluateJavascript("globalThis.__kwestoCovered?.() === true") { covered ->
                if (covered == "true") {
                    webView.evaluateJavascript(PROBE_SCRIPT, null)
                    swipe.isRefreshing = false
                } else {
                    webView.reload()
                }
            }
        }
        reachState = Reach(ok = true)
        return true
    }
    // Pulling or "Try again" while offline asks the server first; still nothing: the page stays as it is.
    fun tryAgain() = scope.launch {
        if (!backOnline()) {
            swipe.isRefreshing = false
            toast(context, R.string.still_offline)
        }
    }
    swipe.setOnRefreshListener { if (reachState.ok && !noGame) webView.reload() else tryAgain() }
    // By itself now and then, while the game is in front.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(webView, reachState.ok, loadFailed) {
        if (reachState.ok && !loadFailed) return@LaunchedEffect
        var attempt = 0
        while (true) {
            delay(offlineRetryDelay(attempt++))
            lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
            if (backOnline()) return@LaunchedEffect
        }
    }
    // What came of the waiting ticks, into the shown page (its "waiting for sync" marks go).
    LaunchedEffect(webView) {
        CheckQueueing.results.collect { (check, result) ->
            if (!rendererStopped) webView.evaluateJavascript(queueDoneScript(check, result), null)
        }
    }
    // The WebView's own error page ("Webpage not available") stays hidden behind the app's card.
    // Not removed: pulling down on it still works.
    LaunchedEffect(webView, noGame) { webView.alpha = if (noGame) 0f else 1f }

    Box(Modifier.fillMaxSize().background(pageColor)) {
        Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            if (!reachState.ok) OfflineBar(reachState.since, System.currentTimeMillis())
            if (paused) PauseBar()
            if (!rendererStopped) {
                // A new WebView (after its process died) needs a new view here too.
                key(swipe) {
                    AndroidView(factory = { swipe }, modifier = Modifier.fillMaxWidth().weight(1f))
                }
            }
        }
        if (about) AboutDialog(onDismiss = { about = false })
        if (askExact) ExactAlarmDialog(onDone = { askExact = false })
        if (noGame || rendererStopped) {
            LoadError(
                modifier = Modifier.align(Alignment.Center).padding(24.dp),
                // The page's own "Log out" isn't there: without a server the app forgets the login itself.
                onLogOut = { currentOnLoggedOut() },
                onRetry = {
                    if (rendererStopped) {
                        // A fresh WebView; the old one is destroyed by its DisposableEffect.
                        rendererStopped = false
                        generation++
                        loadFailed = false
                    } else {
                        tryAgain()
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
    origin: String,
    onMessage: (JSONObject) -> Unit,
    onHistoryChange: (Boolean) -> Unit,
    onPageStarting: () -> Unit,
    onPageDone: () -> Unit,
    onLoadFailed: (WebView) -> Unit,
    onRendererGone: (crashed: Boolean) -> Unit,
    onFileChooser: (ValueCallback<Array<Uri>>, Array<String>) -> Unit,
): WebView = WebView(context).apply {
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
            if (bridge && url != null && sameOrigin(url.toUri(), origin)) view.evaluateJavascript(PAGE_SCRIPT, null)
        }

        override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
            onHistoryChange(view.canGoBack())
        }

        override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
            // Only when the page itself fails (offline the service worker usually still has it).
            if (request.isForMainFrame) onLoadFailed(view)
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
 * Schemes another app may open: web and mail links, and otpauth:// (the two-factor setup, for the
 * authenticator app). Nothing else: no intent://, file:// or content:// from a page into the phone.
 */
private val OUTSIDE_SCHEMES = setOf("https", "http", "mailto", "otpauth")

internal fun openOutside(context: Context, url: Uri) {
    if (url.scheme?.lowercase() !in OUTSIDE_SCHEMES) return toast(context, R.string.no_app_for_link)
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

private fun toast(context: Context, text: Int) = Toast.makeText(context, text, Toast.LENGTH_SHORT).show()

/** The texts in a list from the page; missing (an older server): an empty list. */
private fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else List(length()) { optString(it) }

private fun parseColor(value: String): Color? = runCatching { Color(value.trim().toColorInt()) }.getOrNull()
