package de.kwesto

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.lifecycleScope
import de.kwesto.ui.lock.AppLockGate
import de.kwesto.ui.lock.LockScreen
import de.kwesto.ui.lock.Unlocker
import kotlinx.coroutines.launch
import de.kwesto.ui.crash.CrashDialog
import de.kwesto.ui.login.LoginActions
import de.kwesto.ui.login.LoginScreen
import de.kwesto.ui.start.StartHero
import de.kwesto.ui.start.useStartScheme
import de.kwesto.ui.theme.Kwesto
import de.kwesto.ui.theme.KwestoTheme
import de.kwesto.ui.web.GameScreen

class GameActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        CrashCatcher.install(this)   // first, so even a crash while starting is caught
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppLockGate.unlocker = Unlocker(this)
        lifecycleScope.launch {
            AppLockGate.load(applicationContext)
            // With the lock on, the recent apps show a blank card instead of the game. Android 13+ has a
            // switch for just that, screenshots inside the app keep working. Below, only FLAG_SECURE
            // blanks the card, which also blocks screenshots while the lock is on: the lock's promise
            // counts more.
            AppLockGate.on.collect { on ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    setRecentsScreenshotEnabled(!on)
                } else if (on) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }
        }
        // Started by a shortcut or a share. Not again after turning the phone (savedInstanceState):
        // the same intent would jump a second time.
        if (savedInstanceState == null) model.onJump(AppShortcuts.jumpOf(this, intent))
        waitForScheme()
        setContent {
            // The page's scheme (saved for the screens before the sign-in); null = not known yet.
            val scheme by model.scheme.collectAsStateWithLifecycle()
            LaunchedEffect(scheme) { scheme?.let { useStartScheme(this@GameActivity, it) } }
            KwestoTheme(scheme = scheme) {
                App(model)
            }
        }
    }

    /**
     * Android's start screen stays until the saved scheme has been read, a few milliseconds: the app's first
     * picture would else have the phone's light or dark colors for a moment.
     */
    private fun waitForScheme() {
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (model.schemeRead) content.viewTreeObserver.removeOnPreDrawListener(this)
                return model.schemeRead
            }
        })
    }

    override fun onStart() {
        super.onStart()
        AppLockGate.started(applicationContext)
    }

    override fun onStop() {
        super.onStop()
        // Not when only turning (a new activity follows at once): that is no leaving.
        if (!isChangingConfigurations) AppLockGate.stopped()
        if (!isChangingConfigurations) AppIcon.leaving(applicationContext, model.scheme.value)
    }

    override fun onDestroy() {
        super.onDestroy()
        if (!isChangingConfigurations) AppLockGate.unlocker = null
    }

    /** Kwesto was running already (singleTask in the manifest): the shortcut or share comes here. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        model.onJump(AppShortcuts.jumpOf(this, intent))
    }
}

@Composable
private fun App(model: AppViewModel) {
    val screen by model.screen.collectAsStateWithLifecycle()
    val crash by model.crash.collectAsStateWithLifecycle()
    val locked by AppLockGate.locked.collectAsStateWithLifecycle()
    // The app lock (ui/lock/) lies over the game, which rests below (GameScreen, `covered`). Null: not
    // known yet, blank. The login has nothing to guard.
    val covered = locked != false && screen != Screen.Login
    // The hero hops until the game's page shows for the first time (or something else does: an error, the
    // login). Above the blank cover too, so the start is one picture from Android's own on.
    var gameShown by remember(screen) { mutableStateOf(false) }
    val starting = screen == Screen.Starting || (screen is Screen.Game && !gameShown)
    // Above whichever screen shows: after a crash the app asks once, then plays on as usual. A dialog is
    // a window of its own and would lie above the lock screen, so it waits until the game is unlocked.
    if (!covered) crash?.let { CrashDialog(it, onDone = model::onCrashSeen) }
    Box(Modifier.fillMaxSize()) {
        Box(if (covered) Modifier.fillMaxSize().clearAndSetSemantics {} else Modifier.fillMaxSize()) {
            Screens(model, screen, covered, locked == true, onGameShown = { gameShown = true })
        }
        when {
            !covered -> {}
            locked == true -> LockScreen()
            else -> Box(Modifier.fillMaxSize().background(Kwesto.colors.night))
        }
        if (starting && locked != true) StartHero()
    }
}

@Composable
private fun Screens(model: AppViewModel, screen: Screen, covered: Boolean, locked: Boolean, onGameShown: () -> Unit) {
    val login by model.login.collectAsStateWithLifecycle()
    val news by model.news.collectAsStateWithLifecycle()
    val jump by model.jump.collectAsStateWithLifecycle()
    when (val current = screen) {
        Screen.Starting -> Box(Modifier.fillMaxSize().background(Kwesto.colors.night))
        Screen.Login -> LoginScreen(
            login,
            LoginActions(
                onAddressChange = model::onAddressChange,
                onConnect = model::connect,
                onChangeServer = model::changeServer,
                onNameChange = model::onNameChange,
                onPasswordChange = model::onPasswordChange,
                onLogIn = model::logIn,
                onLocalNetworkAnswer = model::onLocalNetworkAnswer,
                onModeChange = model::onModeChange,
                onPasswordRepeatChange = model::onPasswordRepeatChange,
                onSignUp = model::signUp,
                onCodeChange = model::onCodeChange,
                onRecoveryCode = model::onRecoveryCode,
                onLeaveCode = model::leaveCode,
            ),
        )
        is Screen.Game -> GameScreen(
            origin = current.origin,
            news = news,
            onLoggedOut = { model.onLoggedOut(current.origin) },
            onNewsSeen = model::onNewsSeen,
            onScheme = model::onScheme,
            jump = jump,
            onJumpDone = model::onJumpDone,
            onShown = onGameShown,
            covered = covered,
            locked = locked,
            freshLogin = model.freshLogin,
        )
    }
}
