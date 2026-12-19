package de.kwesto

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import de.kwesto.ui.crash.CrashDialog
import de.kwesto.ui.login.LoginActions
import de.kwesto.ui.login.LoginScreen
import de.kwesto.ui.theme.Kwesto
import de.kwesto.ui.theme.KwestoTheme
import de.kwesto.ui.web.GameScreen

class MainActivity : ComponentActivity() {
    private val model: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        CrashCatcher.install(this)   // first, so even a crash while starting is caught
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Started by a shortcut or a share. Not again after turning the phone (savedInstanceState):
        // the same intent would jump a second time.
        if (savedInstanceState == null) model.onJump(AppShortcuts.jumpOf(this, intent))
        setContent {
            // The page's scheme (saved for the screens before the sign-in); null = not known yet.
            val scheme by model.scheme.collectAsStateWithLifecycle()
            KwestoTheme(scheme = scheme) {
                App(model)
            }
        }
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
    val login by model.login.collectAsStateWithLifecycle()
    val news by model.news.collectAsStateWithLifecycle()
    val crash by model.crash.collectAsStateWithLifecycle()
    val jump by model.jump.collectAsStateWithLifecycle()
    // Above whichever screen shows: after a crash the app asks once, then plays on as usual.
    crash?.let { CrashDialog(it, onDone = model::onCrashSeen) }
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
        )
    }
}
