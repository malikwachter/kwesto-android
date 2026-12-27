package de.kwesto.ui.web

import android.os.SystemClock
import android.webkit.WebView
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import de.kwesto.R
import de.kwesto.data.CheckResult
import de.kwesto.data.KwestoServer
import de.kwesto.data.AccountSettings
import de.kwesto.data.HeroCard
import de.kwesto.data.OfflineRetries
import de.kwesto.data.Reach
import de.kwesto.data.heroNow
import de.kwesto.data.queueDoneScript
import de.kwesto.reminders.CheckQueueing
import de.kwesto.ui.theme.Kwesto
import de.kwesto.ui.theme.PixelButton
import de.kwesto.ui.theme.PixelCard
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/*
 * Pull to refresh over the game, and finding the server again while offline: the moving parts
 * around GameScreen's WebView (the rules are in data/Offline.kt, the ticks in data/CheckQueue.kt).
 */

/** Whether pulling down may reload the page where the finger is ("pull" from PAGE_SCRIPT). Plain, read by the view. */
internal class PullGate {
    var ok = true

    /** Whose pet hangs there while pulling ("pet" from PAGE_SCRIPT, else a widget's last answer). Null: not known. */
    var hero: HeroCard? = null
}

/** The game's link to the server, as the app sees it. Compose state: the bars and the card follow it. */
internal class Connection {
    /** Can the server be reached ("reach" from the page)? Not: the offline bar shows. */
    var reach by mutableStateOf(Reach(ok = true))

    /** The page itself didn't load (onReceivedError for the main frame), or a proxy's error page came instead. */
    var loadFailed by mutableStateOf(false)

    /** "Try again" found a certificate the phone doesn't trust, it may have run out: [CertificateDialog] says so. */
    var badCertificate by mutableStateOf(false)

    /** Also on a cold start without network, before the page could say so itself. */
    fun pageFailed() {
        loadFailed = true
        if (reach.ok) reach = Reach(ok = false)
    }

    /**
     * No game to show: the page didn't load, or it did (the service worker's copy) but never got an
     * answer from the server, so it is an empty frame. Then the app's card shows instead.
     */
    val noGame: Boolean get() = loadFailed || (!reach.ok && reach.since == null)
}

/** The pull-to-refresh layout holding the WebView ([view], put on the screen) and "Try again" for the error card. */
internal class PullRefresh(val view: SwipeRefreshLayout, val tryAgain: () -> Unit)

/**
 * Wraps [webView] in pull to refresh and keeps looking for the server while it can't be reached.
 * [rendererStopped]: the WebView's process died for good, then nothing is sent into it.
 */
@Composable
internal fun rememberPullRefresh(
    origin: String,
    settings: AccountSettings,
    webView: WebView,
    connection: Connection,
    pullGate: PullGate,
    rendererStopped: () -> Boolean,
): PullRefresh {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val stopped by rememberUpdatedState(rendererStopped)

    // Pull to refresh: the page loads again. Not where pulling down means something else in the page
    // (a popup, the battle, a box that scrolls itself: PullGate) or while the page isn't at its top.
    val swipe = remember(webView) {
        PetRefreshLayout(context) { pullGate.hero }.apply {
            addView(webView)
            setOnChildScrollUpCallback { _, _ -> webView.canScrollVertically(-1) || !pullGate.ok }
        }
    }
    val colors = Kwesto.colors
    LaunchedEffect(swipe, colors) { swipe.tones = colors.pixelTones }
    // A page of a server before 0.16 doesn't tell its pet: then a widget with the hero or the pet knows it.
    LaunchedEffect(swipe) {
        val kept = heroNow(settings.loadReminders(), System.currentTimeMillis())
        if (pullGate.hero == null) pullGate.hero = kept
    }

    // Offline: is the server back? Only then the page loads again: a reload without it would replace
    // the shown page with an error. With a popup open only the page's own check runs (nothing typed is
    // lost). False: still unreachable. Only a real Kwesto answer counts as back: a hotel's login page or
    // a wrong certificate would else reload the page every few seconds instead of backing off.
    val server = remember { KwestoServer(appUserAgent(context)) }
    suspend fun backOnline(answer: CheckResult): Boolean {
        if (answer !is CheckResult.Ok || stopped()) return false
        // Waiting ticks first. Their answers reach the page (kwestoQueueDone), which then loads the game
        // itself: a reload now would lose the messages it shows for them.
        if (!connection.noGame && CheckQueueing.send(context, settings) > 0) {
            webView.evaluateJavascript(PROBE_SCRIPT, null)
            swipe.isRefreshing = false
            connection.reach = Reach(ok = true)
            return true
        }
        if (connection.noGame) {
            connection.loadFailed = false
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
        connection.reach = Reach(ok = true)
        return true
    }
    // Pulling or "Try again" while offline asks the server first; still nothing: the page stays as it is. A bad
    // certificate doesn't get better by waiting, so that is said (a toast would cut the text off after two lines).
    fun tryAgain() {
        scope.launch {
            val answer = server.check(origin)
            if (backOnline(answer)) return@launch
            swipe.isRefreshing = false
            if (answer == CheckResult.Certificate) connection.badCertificate = true else toast(context, R.string.still_offline)
        }
    }
    swipe.setOnRefreshListener { if (connection.reach.ok && !connection.noGame) webView.reload() else tryAgain() }
    // By itself now and then, while the game is in front.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val retries = remember(webView) { OfflineRetries() }
    LaunchedEffect(webView, connection.reach.ok, connection.loadFailed) {
        if (connection.reach.ok && !connection.loadFailed) {
            connection.badCertificate = false
            return@LaunchedEffect retries.back(SystemClock.elapsedRealtime())
        }
        retries.lost(SystemClock.elapsedRealtime())
        while (true) {
            delay(retries.nextDelay())
            lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
            if (backOnline(server.check(origin))) return@LaunchedEffect
        }
    }
    // What came of the waiting ticks, into the shown page (its "waiting for sync" marks go).
    LaunchedEffect(webView) {
        CheckQueueing.results.collect { (account, check, result) ->
            if (!stopped() && account == settings.account?.id) webView.evaluateJavascript(queueDoneScript(check, result), null)
        }
    }
    // The WebView's own error page ("Webpage not available") stays hidden behind the app's card.
    // Not removed: pulling down on it still works.
    val noGame = connection.noGame
    LaunchedEffect(webView, noGame) { webView.alpha = if (noGame) 0f else 1f }
    return PullRefresh(swipe, ::tryAgain)
}

/** The login screen's text about the certificate, over the game or its error card. */
@Composable
internal fun CertificateDialog(onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose) {
        PixelCard(Modifier.widthIn(max = 480.dp).fillMaxWidth()) {
            Text(stringResource(R.string.error_certificate), style = MaterialTheme.typography.bodyMedium, color = Kwesto.colors.text)
            PixelButton(stringResource(R.string.about_close), onClose, Modifier.padding(top = 16.dp).fillMaxWidth())
        }
    }
}
