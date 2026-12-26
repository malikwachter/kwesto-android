package de.kwesto

import android.animation.ValueAnimator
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import de.kwesto.ui.accounts.AccountSwitcher
import de.kwesto.ui.accounts.SwitchPicture
import de.kwesto.ui.crash.CrashDialog
import de.kwesto.ui.lock.AppLockGate
import de.kwesto.ui.lock.LockScreen
import de.kwesto.ui.lock.UnlockedHero
import de.kwesto.ui.lock.Unlocker
import de.kwesto.ui.login.LoginActions
import de.kwesto.ui.login.ArrivedHero
import de.kwesto.ui.login.HeroPlace
import de.kwesto.ui.login.LoginScreen
import de.kwesto.ui.start.StartHero
import de.kwesto.ui.start.useStartScheme
import de.kwesto.ui.theme.Kwesto
import de.kwesto.ui.theme.KwestoTheme
import de.kwesto.ui.web.GameScreen
import kotlinx.coroutines.launch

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
    // known yet, blank. The login alone has nothing to guard, but the way from it to other accounts has.
    val login by model.login.collectAsStateWithLifecycle()
    val covered = locked != false && (screen != Screen.Login || login.others > 0)
    // Unlocked: the hero is happy first (draft U1), not with Android's animations switched off.
    var greets by remember { mutableStateOf(false) }
    LaunchedEffect(locked) { if (locked == true) greets = ValueAnimator.areAnimatorsEnabled() }
    // The hero hops until the game's page shows for the first time (or something else does: an error, the
    // login). Above the blank cover too, so the start is one picture from Android's own on.
    var gameShown by remember(screen) { mutableStateOf(false) }
    val heroPlace = remember { HeroPlace() }
    val starting = screen == Screen.Starting || (screen is Screen.Game && !gameShown)
    // Above whichever screen shows: after a crash the app asks once, then plays on as usual. A dialog is
    // a window of its own and would lie above the lock screen, so it waits until the game is unlocked.
    if (!covered) crash?.let { CrashDialog(it, onDone = model::onCrashSeen) }
    val switcher by model.switcher.collectAsStateWithLifecycle()
    if (!covered) {
        switcher?.let { AccountSwitcher(it, model::switchTo, model::addAccount, model::removeAccount, model::closeSwitcher) }
    }
    val switching by model.switching.collectAsStateWithLifecycle()
    Box(Modifier.fillMaxSize()) {
        Box(if (covered) Modifier.fillMaxSize().clearAndSetSemantics {} else Modifier.fillMaxSize()) {
            Screens(model, screen, covered, locked == true, heroPlace, onGameShown = {
                gameShown = true
                heroPlace.top = null
                model.onGameShown()
            })
        }
        when {
            !covered -> if (greets) UnlockedHero(onDone = { greets = false })
            locked == true -> LockScreen()
            else -> Box(Modifier.fillMaxSize().background(Kwesto.colors.night))
        }
        // Another account's game is on its way: its picture instead of the hero (from the tap on, not only once
        // the old game is gone).
        val change = switching
        if (locked != true) {
            // Straight from the login the hero stays where it stood, if it was in sight (a keyboard can push it out).
            val arrived = heroPlace.top?.takeIf { it >= 0f && (screen as? Screen.Game)?.let { game -> model.freshLogin(game.account) } == true }
            if (change != null) SwitchPicture(change) else if (starting && arrived != null) ArrivedHero(arrived) else if (starting) StartHero()
        }
    }
}

@Composable
private fun Screens(
    model: AppViewModel, screen: Screen, covered: Boolean, locked: Boolean, heroPlace: HeroPlace, onGameShown: () -> Unit,
) {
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
                onOthers = { model.openSwitcher() },
                onLeave = {
                    heroPlace.top = null   // back to a game without a login: nothing to hop for
                    model.leaveLogin()
                },
            ),
            heroPlace,
        )
        // A new screen for another account: nothing of the last one's page is left in it.
        is Screen.Game -> key(current.account.id) { GameScreen(
            account = current.account,
            news = news,
            onLoggedOut = { model.onLoggedOut(current.account) },
            onNewsSeen = model::onNewsSeen,
            onScheme = { model.onScheme(current.account, it) },
            jump = jump,
            onJumpDone = model::onJumpDone,
            onShown = onGameShown,
            onAccounts = { model.openSwitcher() },
            covered = covered,
            locked = locked,
            freshLogin = model.freshLogin(current.account),
        ) }
    }
}
