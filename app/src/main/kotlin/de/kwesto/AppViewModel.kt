package de.kwesto

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import de.kwesto.backup.FolderBackups
import de.kwesto.data.ACCOUNTS_MAX
import de.kwesto.data.Account
import de.kwesto.data.AccountSettings
import de.kwesto.data.AddressProblem
import de.kwesto.data.AddressResult
import de.kwesto.data.AppChangelog
import de.kwesto.data.AppRelease
import de.kwesto.data.CheckResult
import de.kwesto.data.Jump
import de.kwesto.data.KwestoServer
import de.kwesto.data.LoginResult
import de.kwesto.data.PASSWORD_MAX
import de.kwesto.data.PASSWORD_MIN
import de.kwesto.data.ServerInfo
import de.kwesto.data.Settings
import de.kwesto.data.SignupProblem
import de.kwesto.data.SignupResult
import de.kwesto.data.Unreachability
import de.kwesto.data.checkSignup
import de.kwesto.data.parseServerAddress
import de.kwesto.data.schemeOrDefault
import de.kwesto.data.shortAddress
import de.kwesto.data.unseen
import de.kwesto.reminders.Reminding
import de.kwesto.ui.web.SessionCookie
import de.kwesto.ui.web.WebProfiles
import de.kwesto.ui.web.appUserAgent
import de.kwesto.widget.HabitWidgets
import de.kwesto.widget.ProjectWidget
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
    data class Game(val account: Account) : Screen
}

/** One row of the account switcher: is it playing, must it log in again, how many ticks wait for it. */
data class SwitcherRow(val account: Account, val playing: Boolean, val loggedOut: Boolean, val waiting: Int)

/** The open account switcher. [loggedOut]: it opened by itself after a log out. */
data class Switcher(val rows: List<SwitcherRow>, val canAdd: Boolean, val loggedOut: Boolean = false)

/** The picture while another account's game loads: [from] falls apart, [to] builds itself up (names). */
data class Switching(val from: String?, val to: String)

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
    /** The account this login is for (it was logged out): another name takes its place. Null: adds one. */
    val account: Int? = null,
    /** Accounts on this phone besides [account]: the login offers the way to them. */
    val others: Int = 0,
    /** An account is being added while another one is logged in: back leads to its game. */
    val canLeave: Boolean = false,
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

    /** [account]'s page said which scheme it shows: use it now and keep it for the next start. */
    fun onScheme(account: Account, id: String) {
        if (_screen.value != Screen.Game(account) || (_switching.value != null && _switching.value?.to != account.name)) return
        val known = schemeOrDefault(id)
        _scheme.value = known
        viewModelScope.launch { settings.saveScheme(known, settings.of(account)) }
    }

    /** The account switcher (ui/accounts/), null = closed. */
    private val _switcher = MutableStateFlow<Switcher?>(null)
    val switcher: StateFlow<Switcher?> = _switcher.asStateFlow()

    /** Another account's game is on its way: its picture shows until then. */
    private val _switching = MutableStateFlow<Switching?>(null)
    val switching: StateFlow<Switching?> = _switching.asStateFlow()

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
            val accounts = settings.accounts()
            WebProfiles.deleteUnused(accounts)
            val account = accounts.current
            val origin = saved.origin
            when {
                account != null -> open(account)
                // The active one was removed: the others are offered.
                accounts.list.isNotEmpty() -> {
                    _login.value = LoginState(others = accounts.list.size)
                    _screen.value = Screen.Login
                    openSwitcher()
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

    /**
     * Logged in before: straight into the game. If the login ran out meanwhile, the page shows its own login,
     * the WebView notices and comes back here. Logged out: the login, with server and name filled in.
     */
    private suspend fun open(account: Account) {
        val login = credentialsOf(account)
        if (!SessionCookie.exists(account)) {
            _switching.value = null
            _login.value = login
            _screen.value = Screen.Login
            refreshInfo(account.origin)
        } else if (needsPermission(account.origin)) {
            // A home server and the permission was taken back: ask first, then play.
            _switching.value = null
            _login.value = login
            _screen.value = Screen.Login
            askPermission { _screen.value = Screen.Game(account) }
        } else {
            _screen.value = Screen.Game(account)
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
                is SignupResult.Ok -> enterGame(origin, name, result.cookie, state.account)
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
                    enterGame(origin, name, result.cookie, state.account)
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
    fun onLoggedOut(account: Account) {
        if (_screen.value != Screen.Game(account)) return
        viewModelScope.launch {
            // Backups stay: they wait for the next login. The account stays in the list, it only needs its password.
            forget(settings.of(account))
            _switching.value = null
            _login.value = credentialsOf(account).copy(
                info = _login.value.info?.takeIf { _login.value.origin == account.origin }, notice = Message(R.string.logged_out),
            )
            _screen.value = Screen.Login
            refreshInfo(account.origin)
            if (_login.value.others > 0) openSwitcher(loggedOut = true)
        }
    }

    /** Logged out: no reminders, nothing kept that only counts with this login. */
    private suspend fun forget(own: AccountSettings) {
        val account = own.account ?: return
        // The server hears of it too, on the side: without a network nothing here waits for it.
        SessionCookie.header(account)?.let { cookie -> viewModelScope.launch { server.logout(account.origin, cookie) } }
        SessionCookie.clear(account)
        Reminding.stop(getApplication(), own)
        own.editQueue { emptyList() }   // its offline ticks neither
        own.editTaps { emptyList() }   // nor its offline habit taps
        own.saveTapRefused(null)
        own.forgetNewestDay()   // nor its newest game day: it would refuse the next login's ticks
        WebProfiles.clearPage(account)
    }

    /**
     * Accounts entered by a login in this run of the app, not by a start with a session that was still good.
     * The game screen then throws the page's stored answers away once: they may be older than the log out.
     */
    private val freshLogins = mutableSetOf<Int>()

    fun freshLogin(account: Account) = account.id in freshLogins

    /**
     * Logged in (or signed up): the account becomes the active one, new in the list or not, the cookie goes
     * into its store in the WebView, nothing secret is kept, the game starts.
     */
    private suspend fun enterGame(origin: String, name: String, cookie: String, loginFor: Int?) {
        val app = getApplication<Application>()
        // A WebView that can't keep accounts apart has only the one: another one takes its place, as before v0.9.
        val before = settings.accounts()
        val replaces = loginFor ?: before.list.firstOrNull()?.id.takeIf { !WebProfiles.supported }
        val planned = before.loggedIn(origin, name, replaces) ?: return fail(tooMany())
        val account = planned.current ?: return
        // Asked before anything is removed. The new login itself is stored after that: it may get the very
        // storage that is emptied for it.
        if (WebProfiles.cookies(account) == null) return fail(Message(R.string.accounts_unsupported))
        val gone = before.list.filter { old -> planned.byId(old.id) == null }
        gone.forEach { removeThings(it) }
        if (!SessionCookie.store(account, cookie)) return fail(Message(R.string.accounts_unsupported))
        freshLogins += account.id
        if (before.active != account.id) {
            Reminding.switchTo(app) { settings.editAccounts { it.loggedIn(origin, name, replaces) } }
            showScheme(settings.of(account))
            keepBackup(account)
        }
        settings.saveName(name)
        _login.update { it.withoutSecrets().copy(busy = false, mode = LoginState.Mode.LOGIN) }
        _switcher.value = null
        _screen.value = Screen.Game(account)
    }

    private fun tooMany() = Message(R.string.accounts_full, listOf(ACCOUNTS_MAX))

    // ------------------------------------------------------------------ several accounts

    /** The switcher over whatever shows: the page asked for it, the login's link, or a log out. */
    fun openSwitcher(loggedOut: Boolean = false) {
        if (_screen.value == Screen.Login && _login.value.busy) return   // a login on its way ends first
        viewModelScope.launch { _switcher.value = switcherNow(loggedOut) }
    }

    private suspend fun switcherNow(loggedOut: Boolean): Switcher {
        val accounts = settings.accounts()
        val rows = accounts.list.map {
            val out = !SessionCookie.exists(it)
            SwitcherRow(it, playing = it.id == accounts.active && !out, loggedOut = out, waiting = settings.of(it).waitingCount())
        }
        // The one that plays first, then in the order they came.
        return Switcher(rows.sortedByDescending { it.playing }, WebProfiles.supported && rows.size < ACCOUNTS_MAX, loggedOut)
    }

    fun closeSwitcher() {
        _switcher.value = null
    }

    /** A row was tapped. The one that plays already: only closes. Logged out: its login opens. */
    fun switchTo(account: Account) {
        _switcher.value = null
        if (_switching.value != null) return   // one at a time
        viewModelScope.launch {
            val before = settings.accounts()
            if (before.byId(account.id) == null) return@launch
            if (before.active != account.id) {
                _switching.value = Switching(before.current?.name, account.name)
                Reminding.switchTo(getApplication()) { settings.editAccounts { list -> list.copy(active = account.id).takeIf { list.byId(account.id) != null } } }
                showScheme(settings.of(account))
                keepBackup(account)
            } else if (_screen.value is Screen.Game) {
                return@launch
            }
            open(account)
        }
    }

    /** The other account's game shows: its picture has done its work. */
    fun onGameShown() {
        _switching.value = null
    }

    /** The account's own colors at once, before its page says them (never seen: they stay as they are). */
    private suspend fun showScheme(own: AccountSettings) {
        val scheme = own.loadScheme()?.let(::schemeOrDefault) ?: return
        _scheme.value = scheme
        settings.saveScheme(scheme)
    }

    private fun keepBackup(account: Account) {
        viewModelScope.launch { FolderBackups.onSwitch(getApplication(), settings.of(account)) }
    }

    /** "Add account": an empty login. The active account stays the active one until somebody has logged in. */
    fun addAccount() {
        _switcher.value = null
        viewModelScope.launch {
            val accounts = settings.accounts()
            if (accounts.list.size >= ACCOUNTS_MAX) return@launch
            val playing = accounts.current?.let { SessionCookie.exists(it) } == true
            _login.value = LoginState(others = accounts.list.size, canLeave = playing)
            _screen.value = Screen.Login
        }
    }

    /** Back from adding an account: the game of the one that is logged in. */
    fun leaveLogin() {
        if (_login.value.busy) return
        viewModelScope.launch { settings.accounts().current?.let { open(it) } }
    }

    /** "Remove from this phone": its login, its things and its place in the list go. The game on the server stays. */
    fun removeAccount(account: Account) {
        viewModelScope.launch {
            val wasActive = settings.accounts().active == account.id
            // Its game closes first: an open page would still write into what is being emptied.
            if (wasActive) {
                _login.value = LoginState()
                _screen.value = Screen.Login
            }
            removeThings(account)
            if (wasActive) {
                Reminding.switchTo(getApplication()) { settings.editAccounts { it.without(account.id) } }
            } else {
                settings.editAccounts { it.without(account.id) }
            }
            AppCapabilities.accountsChanged()
            val left = settings.accounts().list.size
            _login.update { if (it.account == account.id) LoginState(others = left) else it.copy(others = maxOf(0, left - (if (it.account != null) 1 else 0))) }
            _switcher.value = if (left > 0) switcherNow(loggedOut = false) else null
        }
    }

    private suspend fun removeThings(account: Account) {
        val own = settings.of(account)
        FolderBackups.stop(getApplication(), own)
        forget(own)
        WebProfiles.clearAll(account)
        HabitWidgets.forgetChoices(getApplication(), account.id)
        ProjectWidget.forgetChoices(getApplication(), account.id)
        own.forgetAll()
    }

    private suspend fun credentialsOf(account: Account) = credentials(account.origin, account.name)
        .copy(account = account.id, others = settings.accounts().list.count { it.id != account.id })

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
