package de.kwesto.data

import android.util.Log
import de.kwesto.BuildConfig
import java.io.IOException
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.URI
import java.net.URL
import java.net.UnknownHostException
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateException
import javax.net.ssl.SSLPeerUnverifiedException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** What the server says about itself before anyone logs in. */
data class ServerInfo(
    /** "0.6.1", or "dev" for a server built without release notes. */
    val version: String,
    /** Which of "imprint" and "privacy" the admin filled in. */
    val legal: List<String>,
    /** The admin lets anybody create an account here ("signup" in /api/logged-in; older servers: false). */
    val signup: Boolean = false,
)

sealed interface CheckResult {
    data class Ok(val info: ServerInfo) : CheckResult
    data class Unreachable(val reason: Unreachability) : CheckResult
    data object Certificate : CheckResult
    data object NotKwesto : CheckResult
}

/** What can come back from creating an account (see docs/development.md, "Sign-up"). */
sealed interface SignupResult {
    /** [cookie]: the new account is logged in right away, like after a login. */
    data class Ok(val cookie: String) : SignupResult
    data object NameTaken : SignupResult
    data object BadName : SignupResult
    data class PasswordTooShort(val min: Int) : SignupResult
    data class PasswordTooLong(val max: Int) : SignupResult
    /** The admin switched sign-up off meanwhile (or the server doesn't have it). */
    data object Closed : SignupResult
    data class Limited(val minutes: Int) : SignupResult
    data class Unreachable(val reason: Unreachability) : SignupResult
    data object Certificate : SignupResult
    data class ServerError(val detail: String) : SignupResult
}

sealed interface LoginResult {
    /**
     * [cookie] is the whole Set-Cookie header, ready for the WebView's cookie store.
     * [recoveryLeft]: a recovery code was used instead of the 6 digits, this many are left.
     */
    data class Ok(val cookie: String, val recoveryLeft: Int? = null) : LoginResult
    data object WrongPassword : LoginResult
    /** The password was right, but the account has two-factor login: the code is needed too. */
    data object CodeRequired : LoginResult
    data object WrongCode : LoginResult
    data class Locked(val minutes: Int) : LoginResult
    data class Unreachable(val reason: Unreachability) : LoginResult
    data object Certificate : LoginResult
    data class ServerError(val detail: String) : LoginResult
}

/** Asking for the reminders: the answer's text, or why there is none. */
sealed interface ReminderFetch {
    /** [bossAsked]: with ?boss=1. Without it the answer's "boss" is null too, although one is there. */
    data class Ok(val text: String, val bossAsked: Boolean = false) : ReminderFetch
    /** The login ran out or was ended: no reminders until the next login. */
    data object LoggedOut : ReminderFetch
    /** The server has no reminders yet (older than v0.8). */
    data object Unsupported : ReminderFetch
    /** Offline, timeout or another error: try again later, keep what there is. */
    data object Failed : ReminderFetch
}

/**
 * What became of the notification's "done" button.
 * DONE, DAY_OVER (the notification's day is over), FAILED (the server said no, or logged out).
 * OFFLINE: no answer from Kwesto, the tick may wait (data/CheckQueue.kt). QUEUED: it waits now.
 */
enum class CheckOff { DONE, DAY_OVER, FAILED, OFFLINE, QUEUED }

/** A check-off and the XP it brought (data/RightNow.kt earnedXp), for the window's badge. */
data class CheckOffAnswer(val result: CheckOff, val xp: Int = 0)

/** What came of a habit widget's tap. PAUSED / CLOSED: the server says no taps today (pause day, day closed). */
enum class TapResult { DONE, PAUSED, CLOSED, FAILED, OFFLINE }

/** [item]: the habit after the tap (null: an older server, or no answer). */
data class TapAnswer(val result: TapResult, val badge: TapBadge = TapBadge.Counted, val item: HabitItem? = null)

/** The answer of [KwestoServer.export], for the folder backup (data/FolderBackup.kt). */
sealed interface ExportFetch {
    data class Ok(val file: ExportFile) : ExportFetch
    data object LoggedOut : ExportFetch
    /** No answer from Kwesto (offline, server down): nothing to show, the next day tries again. */
    data object NoAnswer : ExportFetch
    /** An answer, but no usable file (an error, too big, not Kwesto). */
    data object Failed : ExportFetch
}

/** Why a server couldn't be reached, as far as the app can tell. */
sealed interface Unreachability {
    /** The name isn't known to this phone's DNS (a home server's name only resolves at home). */
    data object UnknownName : Unreachability
    /** Android blocked the connection: local network access isn't allowed (Android 17+). */
    data object Blocked : Unreachability
    /** Anything else: offline, timeout, refused. [detail] names the error for the screen. */
    data class Other(val detail: String) : Unreachability
}

/** Sorts a failed connection into an [Unreachability]. */
fun unreachability(error: IOException): Unreachability {
    val text = generateSequence<Throwable>(error) { it.cause }.joinToString(" ") { it.message.orEmpty() }
    return when {
        error is UnknownHostException -> Unreachability.UnknownName
        "EPERM" in text || "Operation not permitted" in text -> Unreachability.Blocked
        else -> Unreachability.Other(error.javaClass.simpleName)
    }
}

/**
 * Is the server's certificate the problem (run out, from an unknown CA, for another name)? A secure connection also
 * breaks for other reasons, a bad network for example: then the certificate may be fine, and the server just isn't reached.
 */
fun badCertificate(error: IOException): Boolean = generateSequence<Throwable>(error) { it.cause }.any {
    it is CertificateException || it is CertPathValidatorException || it is SSLPeerUnverifiedException
}

/**
 * The app's mark at the end of the User-Agent: "KwestoAndroid/0.3.0 (Pixel 8)". The server names the
 * login after the model in ⚙ ("Kwesto App · Pixel 8"; older servers: "Kwesto App · Android").
 * The model is left out when it holds anything but plain letters, digits and " ._+-" or is too
 * long: the server would not take it anyway (sessions.APP_MODEL), and nothing odd ends up in a header.
 */
fun appAgentMark(version: String, model: String): String {
    val clean = model.trim()
    val plain = clean.length in 1..30 && clean.all { it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it in " ._+-" }
    return if (plain) "KwestoAndroid/$version ($clean)" else "KwestoAndroid/$version"
}

/**
 * The few server calls the app makes itself, before the WebView takes over.
 * Everything else (the game) runs in the server's own page.
 *
 * [userAgent] is the WebView's plus "KwestoAndroid/…": the server names the login after it in ⚙
 * ("Kwesto App · Pixel 8", see [appAgentMark]), and the WebView sends the same one later, so it is one device there.
 * [log]: where the debug app's notes go (unit tests have no logcat).
 */
class KwestoServer(
    private val userAgent: String,
    private val log: (String) -> Unit = { Log.i("KwestoReminders", it) },
) {

    /** Is there a Kwesto server at [origin]? Asks "/api/logged-in", which answers without a login. */
    suspend fun check(origin: String): CheckResult =
        call(CheckResult.Certificate, CheckResult::Unreachable) {
            val response = request("$origin/api/logged-in", body = null)
            val json = response.json
            // An error from the proxy: the address may well be right, Kwesto is only gone for now. Any other
            // foreign answer (a page, a 404) looks like a wrong address.
            if (response.status >= 500 && response.noServer) return@call CheckResult.Unreachable(response.gone)
            if (response.status != 200 || json == null || !json.has("logged_in")) return@call CheckResult.NotKwesto
            val legal = json.optJSONArray("legal")
            CheckResult.Ok(
                ServerInfo(
                    version = json.optString("version", "dev"),
                    legal = List(legal?.length() ?: 0) { legal!!.optString(it) },
                    signup = json.optBoolean("signup", false),
                ),
            )
        }

    /**
     * Logs in like the server's own login form does: POST /api/login with name and password. With
     * two-factor login the server answers the password alone with "error.code_required"; the next
     * try sends all three together ([code]: the 6 digits from the authenticator app, or a recovery code).
     */
    suspend fun login(origin: String, name: String, password: String, code: String? = null): LoginResult =
        call(LoginResult.Certificate, LoginResult::Unreachable) {
            val body = JSONObject().put("name", name).put("password", password)
                .apply { if (code != null) put("code", code) }
            val response = request("$origin/api/login", body.toString())
            if (response.noServer) return@call LoginResult.Unreachable(response.gone)
            when (response.error) {
                "" -> if (response.status == 200) {
                    val left = response.json?.takeIf { it.has("recovery_left") }?.optInt("recovery_left")
                    response.sessionCookie?.let { LoginResult.Ok(it, left) } ?: LoginResult.ServerError("no cookie")
                } else {
                    LoginResult.ServerError("HTTP ${response.status}")
                }
                "error.wrong_password" -> LoginResult.WrongPassword
                "error.code_required" -> LoginResult.CodeRequired
                "error.wrong_code" -> LoginResult.WrongCode
                "error.too_many_logins" -> LoginResult.Locked(response.param("minutes", 5))
                else -> LoginResult.ServerError(response.error)
            }
        }

    /**
     * Creates an account, if the server's admin allows it: POST /api/signup with name and password.
     * Like a login, the answer carries the new account's login cookie.
     */
    suspend fun signup(origin: String, name: String, password: String): SignupResult =
        call(SignupResult.Certificate, SignupResult::Unreachable) {
            val body = JSONObject().put("name", name).put("password", password).toString()
            val response = request("$origin/api/signup", body)
            if (response.noServer) return@call SignupResult.Unreachable(response.gone)
            when (response.error) {
                "" -> if (response.status == 200) {
                    response.sessionCookie?.let { SignupResult.Ok(it) } ?: SignupResult.ServerError("no cookie")
                } else {
                    SignupResult.ServerError("HTTP ${response.status}")
                }
                "error.account_exists" -> SignupResult.NameTaken
                "error.bad_account_name" -> SignupResult.BadName
                "error.password_too_short" -> SignupResult.PasswordTooShort(response.param("min", PASSWORD_MIN))
                "error.password_too_long" -> SignupResult.PasswordTooLong(response.param("max", PASSWORD_MAX))
                "error.signup_closed", "error.not_found" -> SignupResult.Closed
                "error.too_many_signups" -> SignupResult.Limited(response.param("minutes", 60))
                else -> SignupResult.ServerError(response.error)
            }
        }

    /**
     * The reminders of the next hours (`GET /api/widget`, data/Reminders.kt), with the login [cookie]
     * from the WebView's store ("name=value"). Short timeouts: an alarm only has a few seconds.
     */
    /**
     * [home]: a widget "right now" is placed, the server adds its list ("home"). [hero]: a widget "hero"
     * is placed, the server adds the hero's values ("hero"). Older servers ignore both.
     */
    suspend fun reminders(
        origin: String, cookie: String, home: Boolean = false, hero: Boolean = false, boss: Boolean = false,
        habits: Boolean = false, streak: Boolean = false, projects: Boolean = false,
    ): ReminderFetch = withContext(Dispatchers.IO) {
        try {
            val response = request("$origin/api/widget" + widgetQuery(home, hero, boss, habits, streak, projects), body = null, cookie = cookie, quick = true)
            when {
                response.status == 200 && response.json != null -> ReminderFetch.Ok(response.text, boss)
                // Only the server's own JSON answer counts: a proxy in front of it may answer 404 or 401
                // by itself while the server restarts (an update at night), and that must not end the
                // reminders. The server has sent these keys since its first version.
                response.status == 401 && response.error == "error.login_required" -> ReminderFetch.LoggedOut
                response.status == 404 && response.error == "error.not_found" -> ReminderFetch.Unsupported   // older than v0.8
                else -> ReminderFetch.Failed
            }
        } catch (_: IOException) {   // offline, timeout, certificate (SSLException is one too)
            ReminderFetch.Failed
        }
    }

    /**
     * The notification's "done" button: checks [quest] off, only ever on (never takes a check back)
     * and only on the notification's game [day] (the server refuses it after that). Also the window
     * "right now"; a server before `sticky.day` gives no day: then it is today's.
     */
    suspend fun checkOff(origin: String, cookie: String, quest: Long, day: String?): CheckOffAnswer = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("done", true).apply { if (day != null) put("day", day) }.toString()
            val response = request("$origin/api/quests/$quest/check", body = body, cookie = cookie, quick = true)
            when {
                response.noServer || response.cantSave -> CheckOffAnswer(CheckOff.OFFLINE)
                response.status == 200 -> CheckOffAnswer(CheckOff.DONE, earnedXp(response.json))
                response.error == "error.day_over" -> CheckOffAnswer(CheckOff.DAY_OVER)
                else -> CheckOffAnswer(CheckOff.FAILED)   // logged out, day closed, quest gone: the page shows why
            }
        } catch (_: IOException) {
            CheckOffAnswer(CheckOff.OFFLINE)
        }
    }

    /**
     * Sends a tick that waited offline (server 0.10+): it counts for its own [day]. The server's no
     * (day too old, a kind that can't wait, …) comes back as its key; no answer or no login: try later.
     */
    suspend fun queuedCheck(origin: String, cookie: String, check: QueuedCheck, game: String? = null): QueueSend = withContext(Dispatchers.IO) {
        try {
            // [game]: the game it was ticked in, so a server with another game by now refuses it (ERROR_OTHER_GAME).
            val body = JSONObject().put("done", true).put("day", check.day).put("queued", true)
                .apply { game?.let { put("game", it) } }.toString()
            queueAnswer(request("$origin/api/quests/${check.quest}/check", body = body, cookie = cookie, quick = true))
        } catch (e: IOException) {
            debugQueue("no answer: ${e.javaClass.simpleName}")
            QueueSend.NoServer
        }
    }

    /** What a waiting tick or tap came to. Only Kwesto's own no counts (400 with an error), anything else is no answer. */
    private fun queueAnswer(response: Response): QueueSend {
        if (response.ok) return QueueSend.Counted
        if (response.status != 400 || response.error.isEmpty()) {
            return QueueSend.NoServer.also { debugQueue("status ${response.status}") }
        }
        val params = response.json?.optJSONObject("params")
        return if (params?.optBoolean("again") == true) QueueSend.NotYet else QueueSend.Refused(response.error, params?.toString())
    }

    /**
     * A habit widget's tap (server 0.12+, older ones answer without `habit`): one tap for today, or with
     * [undo] one back. The answer brings the habit as it is now, so the widget needs no second request.
     * [id]: the tap's own id (server 0.16+, older ones ignore it). If the answer gets lost, the tap waits with the
     * same id ([queuedTap]), and a server that counted it already doesn't count it again.
     */
    suspend fun tap(origin: String, cookie: String, quest: Long, undo: Boolean = false, id: String? = null): TapAnswer = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().apply { if (undo) put("undo", true) else if (id != null) put("tap", id) }.toString()
            val response = request("$origin/api/quests/$quest/tap", body = body, cookie = cookie, quick = true)
            when {
                response.noServer || response.cantSave -> TapAnswer(TapResult.OFFLINE)
                response.status == 200 -> TapAnswer(
                    TapResult.DONE, tapBadge(response.json),
                    response.json?.optJSONObject("habit")?.let { runCatching { parseHabitItem(it) }.getOrNull() },
                )
                response.error == "error.day_paused" -> TapAnswer(TapResult.PAUSED)
                response.error == "error.day_closed" -> TapAnswer(TapResult.CLOSED)
                else -> TapAnswer(TapResult.FAILED)   // logged out, habit gone: the game shows why
            }
        } catch (_: IOException) {
            TapAnswer(TapResult.OFFLINE)
        }
    }

    /**
     * Ends the login behind [cookie] at the server: else it would stay good, and in ⚙'s list of devices, for the rest of
     * its 90 days. Best effort, false: not reached or already over.
     */
    suspend fun logout(origin: String, cookie: String): Boolean = withContext(Dispatchers.IO) {
        try {
            request("$origin/api/logout", body = "{}", cookie = cookie, quick = true).ok
        } catch (_: IOException) {
            false
        }
    }

    /** Sends a tap that waited offline (server 0.12+): it counts for its own day, its id only once. */
    suspend fun queuedTap(origin: String, cookie: String, tap: QueuedTap, game: String? = null): QueueSend = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("queued", true).put("day", tap.day).put("tap", tap.id)
                .apply { game?.let { put("game", it) } }.toString()
            queueAnswer(request("$origin/api/quests/${tap.quest}/tap", body = body, cookie = cookie, quick = true))
        } catch (e: IOException) {
            debugQueue("tap: no answer: ${e.javaClass.simpleName}")
            QueueSend.NoServer
        }
    }

    /**
     * The notification "new badge" was shown: the server moves its marker up to [steps] (data/BadgeNews.kt),
     * so neither the page nor the next answer brings them again. false: try again with the next answer.
     */
    suspend fun badgesSeen(origin: String, cookie: String, steps: Int): Boolean = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("steps", steps).toString()
            request("$origin/api/badges/seen", body = body, cookie = cookie, quick = true).ok
        } catch (_: IOException) {
            false
        }
    }

    /**
     * The game as a file with the settings (`POST /api/export`, the "all" kind of ⚙ → Backup), for
     * the daily backup into a folder. The usual timeouts: they count per read, not for the whole file
     * (a year of playing is a few hundred KB).
     */
    suspend fun export(origin: String, cookie: String): ExportFetch = withContext(Dispatchers.IO) {
        try {
            val body = JSONObject().put("settings", true).toString()
            val response = request("$origin/api/export", body = body, cookie = cookie, limit = EXPORT_MAX)
            when {
                response.status == 401 -> ExportFetch.LoggedOut
                // Not asked of a 200: the big file would be parsed twice (parseExport looks at it anyway).
                response.status != 200 && response.noServer -> ExportFetch.NoAnswer
                response.status != 200 || response.text.length >= EXPORT_MAX -> ExportFetch.Failed
                else -> parseExport(response.text)?.let { ExportFetch.Ok(it) } ?: ExportFetch.Failed
            }
        } catch (_: IOException) {
            ExportFetch.NoAnswer
        }
    }

    /**
     * Does the server's name lead into the local network (home network, VPN to it)? Then Android 17+
     * asks for the "local network" permission first. Unknown names count as not local.
     */
    suspend fun isLocal(origin: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val host = URI(origin).host ?: return@withContext false
            InetAddress.getAllByName(host).any(::isLocalAddress)
        } catch (_: Exception) {
            false
        }
    }

    /** One server call off the main thread; a bad certificate and a failed connection have their own results. */
    private suspend fun <T> call(certificate: T, unreachable: (Unreachability) -> T, block: () -> T): T =
        withContext(Dispatchers.IO) {
            try {
                block()
            } catch (e: IOException) {
                if (badCertificate(e)) certificate else unreachable(unreachability(e))
            }
        }

    /** The answer, read once: [json] is null if it isn't JSON, [error] "" if there is no error key. */
    private class Response(val status: Int, val text: String, private val setCookies: List<String>) {
        // Lazy: the export's big answer is only parsed where it is read (data/FolderBackup.kt parseExport).
        val json: JSONObject? by lazy { runCatching { JSONObject(text) }.getOrNull() }
        val error: String by lazy { json?.optString("error").orEmpty() }
        /** Something else answered in Kwesto's place (data/Offline.kt). */
        val noServer: Boolean get() = noServer(status, json)
        /** The same as a reason for the login screen: "HTTP 502". */
        val gone: Unreachability get() = Unreachability.Other("HTTP $status")
        /**
         * Kwesto is there but can't write, its disk is full for example (server 0.16+). Nothing of the call was saved, so a
         * tick or tap can wait for better times just like without a server.
         */
        val cantSave: Boolean get() = error == "error.disk_full" || error == "error.cant_save"
        /** Kwesto itself said yes. */
        val ok: Boolean get() = status == 200 && !noServer
        val sessionCookie: String? get() = findSessionCookie(setCookies)
        fun param(name: String, default: Int) = json?.optJSONObject("params")?.optInt(name, default) ?: default
    }

    /**
     * One request: GET without [body], POST with it (as JSON, the only type the server takes).
     * [cookie]: the login, for the few calls made as the player. [quick]: shorter timeouts.
     * [limit]: the most characters read (see [readLimited]).
     */
    private fun request(
        url: String, body: String?, cookie: String? = null, quick: Boolean = false, limit: Int = MAX_ANSWER,
    ): Response {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = if (quick) 4_000 else 10_000
            connection.readTimeout = if (quick) 4_000 else 20_000   // a wrong password waits 1.5 s on the server
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.setRequestProperty("User-Agent", userAgent)
            connection.setRequestProperty("Accept", "application/json")
            if (cookie != null) connection.setRequestProperty("Cookie", cookie)
            if (body != null) {
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val status = connection.responseCode
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            val text = stream?.bufferedReader()?.use { readLimited(it, limit) }.orEmpty()
            val cookies = connection.headerFields.entries
                .filter { it.key.equals("Set-Cookie", ignoreCase = true) }
                .flatMap { it.value }
            return Response(status, text, cookies)
        } finally {
            connection.disconnect()
        }
    }

    /** Debug app only, into logcat next to the reminders: why a queued tick keeps waiting. */
    private fun debugQueue(text: String) {
        if (BuildConfig.DEBUG) log("queue: $text")
    }

    private companion object {
        const val MAX_ANSWER = 100_000   // these answers are tiny (the export has its own EXPORT_MAX); anything bigger isn't Kwesto

        /**
         * At most [limit] characters: something else at that address can't fill the phone's memory.
         * The text grows as it comes: a small answer takes little memory, also with the export's big limit.
         */
        fun readLimited(reader: java.io.Reader, limit: Int): String {
            val out = StringBuilder()
            val chunk = CharArray(8_192)
            while (out.length < limit) {
                val read = reader.read(chunk, 0, minOf(chunk.size, limit - out.length))
                if (read < 0) break
                out.appendRange(chunk, 0, read)
            }
            return out.toString()
        }
    }
}
