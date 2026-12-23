package de.kwesto

import android.app.Application
import android.webkit.WebStorage
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.kwesto.backup.FolderBackups
import de.kwesto.data.AddressProblem
import de.kwesto.reminders.Reminding
import de.kwesto.data.AddressResult
import de.kwesto.data.AppChangelog
import de.kwesto.data.accountId
import de.kwesto.data.Jump
import de.kwesto.data.AppRelease
import de.kwesto.data.CheckResult
import de.kwesto.data.KwestoServer
import de.kwesto.data.LoginResult
import de.kwesto.data.ServerInfo
import de.kwesto.data.PASSWORD_MAX
import de.kwesto.data.PASSWORD_MIN
import de.kwesto.data.Settings
import de.kwesto.data.SignupProblem
import de.kwesto.data.SignupResult
import de.kwesto.data.checkSignup
import de.kwesto.data.Unreachability
import de.kwesto.data.parseServerAddress
import de.kwesto.data.schemeOrDefault
import de.kwesto.data.shortAddress
import de.kwesto.data.unseen
import de.kwesto.ui.web.SessionCookie
import de.kwesto.ui.web.appUserAgent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A text for the screen: a string resource and its values (so it follows the phone's language).
 * With [count] it is a plurals resource ("1 minute", "5 minutes").
 */
data class Message(val id: Int, val args: List<Any> = emptyList(), val count: Int? = null)

/** Which screen shows. */
sealed interface Screen {
    data object Starting : Screen
    data object Login : Screen
    data class Game(val origin: String) : Screen
}

/** The app's release notes: [news] not seen on this phone yet, [all] for the history. Newest first. */
data class AppNews(val news: List<AppRelease> = emptyList(), val all: List<AppRelease> = emptyList())

/**
 * The native login, in two steps: first the server, then name and password. If the server's admin
 * allows sign-up, step 2 can also create a new account instead ([Mode.SIGNUP]).
 */
data class LoginState(
    val step: Step = Step.SERVER,
    val address: String = "",
    val origin: String? = null,
    val info: ServerInfo? = null,
    val name: String = "",
    val password: String = "",
    val passwordRepeat: String = "",
    val mode: Mode = Mode.LOGIN,
    /** Two-factor login: the password was right, now the code from the authenticator app. */
    val needsCode: Boolean = false,
    val code: String = "",
    /** A recovery code instead of the 6 digits (the phone is gone): letters, not the number keyboard. */
    val recoveryCode: Boolean = false,
    val busy: Boolean = false,
    val error: Message? = null,
    val notice: Message? = null,
    /** The screen should ask Android for the local network permission now (see [LocalNetwork]). */
    val askLocalNetwork: Boolean = false,
) {
    enum class Step { SERVER, CREDENTIALS }
    enum class Mode { LOGIN, SIGNUP }

    /** Sign-up only shows while the server offers it. */
    val signingUp: Boolean get() = mode == Mode.SIGNUP && info?.signup == true

    /** Without anything secret that was typed (password, repeat, code), and out of the code step. */
    fun withoutSecrets() = copy(password = "", passwordRepeat = "", needsCode = false, code = "", recoveryCode = false)
}

class AppViewModel(application: Application) : AndroidViewModel(application) {
    private val settings = Settings(application)
    private val server by lazy { KwestoServer(appUserAgent(application)) }

    private val _screen = MutableStateFlow<Screen>(Screen.Starting)
    val screen: StateFlow<Screen> = _screen.asStateFlow()

    private val _login = MutableStateFlow(LoginState())
    val login: StateFlow<LoginState> = _login.asStateFlow()

    /** The page's color scheme (null until known): the native screens use it, also before the sign-in. */
    private val _scheme = MutableStateFlow<String?>(null)
    val scheme: StateFlow<String?> = _scheme.asStateFlow()

    /** The saved scheme has been read (there may be none yet): from then on the first picture has the right colors. */
    var schemeRead = false
        private set

    /** The page said which scheme it shows: use it now and keep it for the next start. */
    fun onScheme(id: String) {
        val known = schemeOrDefault(id)
        if (_scheme.value == known) return
        _scheme.value = known
        viewModelScope.launch { settings.saveScheme(known) }
    }

    private val _news = MutableStateFlow(AppNews())
    val news: StateFlow<AppNews> = _news.asStateFlow()

    /** The report of the last crash, waiting to be looked at once (see [CrashCatcher]). */
    private val _crash = MutableStateFlow<String?>(null)
    val crash: StateFlow<String?> = _crash.asStateFlow()

    /**
     * A shortcut or a share that the page hasn't done yet (data/Jump.kt). Waits here through the
     * login: the game screen hands it to the page as soon as it shows.
     */
    private val _jump = MutableStateFlow<Jump?>(null)
    val jump: StateFlow<Jump?> = _jump.asStateFlow()

    fun onJump(jump: Jump?) {
        if (jump != null) _jump.value = jump
    }

    fun onJumpDone() {
        _jump.value = null
    }

    /** What to do again once the local network permission was answered. */
    private var afterPermission: (() -> Unit)? = null

    init {
        viewModelScope.launch {
            _crash.value = withContext(Dispatchers.IO) { CrashCatcher.store(application).load() }
            val saved = settings.load()
            // A scheme the page sent before this start finished wins over the saved one.
            if (_scheme.value == null) _scheme.value = settings.loadScheme()?.let(::schemeOrDefault)
            schemeRead = true
            loadNews(saved.newsSeen)
            val origin = saved.origin
            when {
                // Logged in before: straight into the game. If the login ran out meanwhile,
                // the page shows its own login, the WebView notices and comes back here.
                origin != null && SessionCookie.exists(origin) -> {
                    if (needsPermission(origin)) {
                        // A home server and the permission was taken back: ask first, then play.
                        _login.value = credentials(origin, saved.name.orEmpty())
                        _screen.value = Screen.Login
                        askPermission { _screen.value = Screen.Game(origin) }
                    } else {
                        _screen.value = Screen.Game(origin)
                    }
                }
                origin != null -> {
                    _login.value = credentials(origin, saved.name.orEmpty())
                    _screen.value = Screen.Login
                    refreshInfo(origin)
                }
                else -> _screen.value = Screen.Login
            }
        }
    }

    fun onAddressChange(value: String) = _login.update { it.copy(address = value, error = null) }
    fun onNameChange(value: String) = _login.update { it.copy(name = value, error = null) }
    fun onPasswordChange(value: String) = _login.update { it.copy(password = value, error = null) }
    fun onCodeChange(value: String) = _login.update { it.copy(code = value, error = null) }
    fun onRecoveryCode(on: Boolean) = _login.update { it.copy(recoveryCode = on, code = "", error = null) }

    /** From the code back to name and password (another account, or a typo). */
    fun leaveCode() = _login.update { it.withoutSecrets().copy(error = null) }
    fun onPasswordRepeatChange(value: String) = _login.update { it.copy(passwordRepeat = value, error = null) }

    /** Log in or create an account (only offered if the server allows it). */
    fun onModeChange(mode: LoginState.Mode) = _login.update {
        if (it.busy) it else it.withoutSecrets().copy(mode = mode, error = null, notice = null)
    }

    /** Step 2, new account: checked here first (the server's rules), then created and logged in. */
    fun signUp() {
        val state = _login.value
        val origin = state.origin ?: return
        if (state.busy || !state.signingUp) return
        checkSignup(state.name, state.password, state.passwordRepeat)?.let { problem ->
            _login.update { it.copy(error = problem.message()) }
            return
        }
        val name = state.name.trim()
        _login.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            if (needsPermission(origin)) return@launch askPermission(::signUp)
            when (val result = server.signup(origin, name, state.password)) {
                is SignupResult.Ok -> enterGame(origin, name, result.cookie)
                SignupResult.NameTaken -> fail(Message(R.string.error_name_taken))
                SignupResult.BadName -> fail(Message(R.string.error_name_invalid))
                is SignupResult.PasswordTooShort -> fail(Message(R.plurals.error_password_short, listOf(result.min), count = result.min))
                is SignupResult.PasswordTooLong -> fail(Message(R.plurals.error_password_long, listOf(result.max), count = result.max))
                SignupResult.Closed -> {
                    // Switched off meanwhile: back to the login, the server's answer says what it offers now.
                    _login.update {
                        it.withoutSecrets().copy(busy = false, mode = LoginState.Mode.LOGIN,
                            info = it.info?.copy(signup = false), error = Message(R.string.error_signup_closed))
                    }
                    refreshInfo(origin)
                }
                is SignupResult.Limited ->
                    fail(Message(R.plurals.error_too_many_signups, listOf(result.minutes), count = result.minutes))
                is SignupResult.Unreachable -> unreachable(result.reason, ::signUp)
                SignupResult.Certificate -> fail(Message(R.string.error_certificate))
                is SignupResult.ServerError -> fail(Message(R.string.error_server, listOf(result.detail)))
            }
        }
    }

    /** Step 1: is there a Kwesto server at the typed address? */
    fun connect() {
        val state = _login.value
        if (state.busy) return
        val parsed = parseServerAddress(state.address, allowHttp = BuildConfig.DEBUG)
        if (parsed is AddressResult.Error) {
            _login.update { it.copy(error = parsed.problem.message()) }
            return
        }
        val origin = (parsed as AddressResult.Ok).origin
        _login.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            if (needsPermission(origin)) return@launch askPermission(::connect)
            when (val result = server.check(origin)) {
                is CheckResult.Ok -> {
                    settings.saveServer(origin)
                    _login.update {
                        it.copy(step = LoginState.Step.CREDENTIALS, origin = origin, info = result.info,
                            address = shortAddress(origin), busy = false)
                    }
                }
                is CheckResult.Unreachable -> unreachable(result.reason, ::connect)
                CheckResult.Certificate -> fail(Message(R.string.error_certificate))
                CheckResult.NotKwesto -> fail(Message(R.string.error_not_kwesto))
            }
        }
    }

    /** Back to step 1, for another server. */
    fun changeServer() = _login.update {
        it.withoutSecrets().copy(step = LoginState.Step.SERVER, error = null, notice = null, mode = LoginState.Mode.LOGIN)
    }

    /** Step 2: log in. The cookie goes into the WebView's store, then the game starts. */
    fun logIn() {
        val state = _login.value
        val origin = state.origin ?: return
        if (state.busy) return
        val name = state.name.trim()
        if (name.isEmpty() || state.password.isEmpty()) {
            _login.update { it.copy(error = Message(R.string.error_name_password_empty)) }
            return
        }
        if (state.needsCode && state.code.isBlank()) {
            _login.update { it.copy(error = Message(R.string.error_code_empty)) }
            return
        }
        _login.update { it.copy(busy = true, error = null, notice = null) }
        viewModelScope.launch {
            if (needsPermission(origin)) return@launch askPermission(::logIn)
            val code = state.code.takeIf { state.needsCode }
            when (val result = server.login(origin, name, state.password, code)) {
                is LoginResult.Ok -> {
                    result.recoveryLeft?.let { left ->
                        val app = getApplication<Application>()
                        val text = app.resources.getQuantityString(R.plurals.recovery_used, left, left)
                        Toast.makeText(app, text, Toast.LENGTH_LONG).show()
                    }
                    enterGame(origin, name, result.cookie)
                }
                LoginResult.WrongPassword -> fail(Message(R.string.error_wrong_password))
                LoginResult.CodeRequired -> _login.update { it.copy(busy = false, needsCode = true, code = "") }
                LoginResult.WrongCode -> {
                    _login.update { it.copy(code = "") }
                    fail(Message(R.string.error_wrong_code))
                }
                is LoginResult.Locked ->
                    fail(Message(R.plurals.error_too_many_logins, listOf(result.minutes), count = result.minutes))
                is LoginResult.Unreachable -> unreachable(result.reason, ::logIn)
                LoginResult.Certificate -> fail(Message(R.string.error_certificate))
                is LoginResult.ServerError -> fail(Message(R.string.error_server, listOf(result.detail)))
            }
        }
    }

    /** The screen asked Android; this is the answer. Allowed: the waiting step runs again. */
    fun onLocalNetworkAnswer(granted: Boolean) {
        val next = afterPermission
        afterPermission = null
        _login.update { it.copy(askLocalNetwork = false, busy = false) }
        if (granted) {
            next?.invoke()
        } else {
            _login.update { it.copy(error = Message(R.string.error_local_network_denied)) }
        }
    }

    /** The release notes were shown (in the page's popup, or the app's own notice). */
    fun onNewsSeen() {
        if (_news.value.news.isEmpty()) return
        _news.update { it.copy(news = emptyList()) }
        viewModelScope.launch { settings.saveNewsSeen(BuildConfig.VERSION_CODE) }
    }

    /** The crash dialog was closed (after looking or sharing, or not): the report is gone, it asks once. */
    fun onCrashSeen() {
        _crash.value = null
        viewModelScope.launch(Dispatchers.IO) { CrashCatcher.store(getApplication()).clear() }
    }

    /** A fresh install has nothing new to tell: everything up to now counts as seen. */
    private suspend fun loadNews(seen: Int?) {
        val current = BuildConfig.VERSION_CODE
        val all = AppChangelog.load(getApplication(), current)
        if (seen == null) settings.saveNewsSeen(current)
        _news.value = AppNews(news = unseen(all, seen ?: current, current), all = all)
    }

    /** The page showed its own login: logged out there, or the login ran out. */
    fun onLoggedOut(origin: String) {
        if (_screen.value != Screen.Game(origin)) return
        viewModelScope.launch {
            SessionCookie.clear(origin)
            // Backups stay: they wait for a login, the same account carries on, another stops them (enterGame).
            forgetAccount(origin)
            _login.update {
                credentials(origin, it.name).copy(info = it.info, notice = Message(R.string.logged_out))
            }
            _screen.value = Screen.Login
            refreshInfo(origin)
        }
    }

    /** Logged out: no reminders, nothing of the account kept. */
    private suspend fun forgetAccount(origin: String) {
        Reminding.stop(getApplication())
        settings.editQueue { emptyList() }   // its offline ticks neither: never sent with another login
        settings.editTaps { emptyList() }   // nor its offline habit taps
        settings.saveTapRefused(null)
        settings.forgetNewestDay()   // nor its newest game day: it would refuse the next login's ticks
        // The page's stored data too. Its game state lies in the service worker's cache, and deleteOrigin
        // leaves that one alone (seen on a phone): the page empties it on its own log out, and for the app's
        // log out without the page (error card, no server) the next login does (freshLogin).
        runCatching { WebStorage.getInstance().deleteOrigin(origin) }
    }

    /**
     * The game was entered by a login in this run of the app, not by a start with a session that was still
     * good. The game screen then throws the page's stored answers away once: they may be another account's.
     */
    var freshLogin = false
        private set

    /** Logged in (or signed up): the cookie into the WebView's store, nothing secret kept, the game. */
    private suspend fun enterGame(origin: String, name: String, cookie: String) {
        freshLogin = true
        // The cookie may have run out at the start (no log out seen): another account than the last one
        // must not get the last one's waiting ticks or newest day. The same account keeps them.
        val account = accountId(origin, name)
        val before = settings.account()
        if (before != account) {
            forgetAccount(origin)
            settings.saveAccount(account)
        }
        FolderBackups.onLogin(getApplication(), origin, name)   // before the cookie: no backup of the wrong game
        SessionCookie.store(origin, cookie)
        settings.saveName(name)
        _login.update { it.withoutSecrets().copy(busy = false, mode = LoginState.Mode.LOGIN) }
        _screen.value = Screen.Game(origin)
    }

    private fun credentials(origin: String, name: String) = LoginState(
        step = LoginState.Step.CREDENTIALS, address = shortAddress(origin), origin = origin, name = name,
    )

    /** Android 17+, a server in the local network, and the permission not given yet. */
    private suspend fun needsPermission(origin: String) =
        LocalNetwork.missing(getApplication()) && server.isLocal(origin)

    private fun askPermission(then: () -> Unit) {
        afterPermission = then
        _login.update { it.copy(askLocalNetwork = true, busy = false) }
    }

    /** A failed connection: if Android blocked it for want of the permission, ask and try again. */
    private fun unreachable(reason: Unreachability, retry: () -> Unit) {
        if (reason == Unreachability.Blocked && LocalNetwork.missing(getApplication())) {
            askPermission(retry)
            return
        }
        fail(
            when (reason) {
                Unreachability.UnknownName -> Message(R.string.error_unknown_name)
                Unreachability.Blocked -> Message(R.string.error_local_network_denied)
                is Unreachability.Other -> Message(R.string.error_unreachable, listOf(reason.detail))
            },
        )
    }

    /** Version and imprint links for the login screen; quietly, an error shows at the login itself. */
    private fun refreshInfo(origin: String) {
        viewModelScope.launch {
            if (LocalNetwork.missing(getApplication()) && server.isLocal(origin)) return@launch
            val result = server.check(origin)
            if (result is CheckResult.Ok) _login.update { if (it.origin == origin) it.copy(info = result.info) else it }
        }
    }

    private fun fail(message: Message) = _login.update { it.copy(busy = false, error = message) }

    private fun SignupProblem.message() = when (this) {
        SignupProblem.NAME_EMPTY -> Message(R.string.error_name_empty)
        SignupProblem.NAME_INVALID -> Message(R.string.error_name_invalid)
        SignupProblem.PASSWORD_SHORT -> Message(R.plurals.error_password_short, listOf(PASSWORD_MIN), count = PASSWORD_MIN)
        SignupProblem.PASSWORD_LONG -> Message(R.plurals.error_password_long, listOf(PASSWORD_MAX), count = PASSWORD_MAX)
        SignupProblem.PASSWORDS_DIFFER -> Message(R.string.error_passwords_differ)
    }

    private fun AddressProblem.message() = Message(
        when (this) {
            AddressProblem.EMPTY -> R.string.error_address_empty
            AddressProblem.INVALID -> R.string.error_address_invalid
            AddressProblem.HTTPS_ONLY -> R.string.error_https_only
        },
    )
}
