package de.kwesto.data

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.net.InetSocketAddress
import java.security.cert.CertPathValidatorException
import java.security.cert.CertificateException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

/**
 * The app's server calls against a small stand-in for the Kwesto server, which answers the way
 * the real one does (server.py): JSON, {"error": key, "params": {...}}, the login cookie in Set-Cookie.
 */
class KwestoServerTest {
    private lateinit var http: HttpServer
    private lateinit var origin: String
    private val server = KwestoServer("Test KwestoAndroid/dev", log = {})

    /** What the stand-in answers per path: status, body, and a Set-Cookie header or null. */
    private val answers = mutableMapOf<String, Triple<Int, String, String?>>()
    private val received = mutableMapOf<String, JSONObject>()
    private val cookies = mutableMapOf<String, String?>()

    @Before
    fun start() {
        http = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        http.createContext("/") { exchange: HttpExchange ->
            val path = exchange.requestURI.path
            val body = exchange.requestBody.readBytes().decodeToString()
            if (body.isNotEmpty()) received[path] = JSONObject(body)
            cookies[path] = exchange.requestHeaders.getFirst("Cookie")
            assertEquals("Test KwestoAndroid/dev", exchange.requestHeaders.getFirst("User-Agent"))
            if (exchange.requestMethod == "POST") {
                assertEquals("application/json", exchange.requestHeaders.getFirst("Content-Type"))
                assertEquals(null, exchange.requestHeaders.getFirst("Origin"))   // the server lets it pass without
            }
            val (status, text, cookie) = answers[path] ?: Triple(404, """{"error": "error.not_found", "params": {}}""", null)
            cookie?.let { exchange.responseHeaders.add("Set-Cookie", it) }
            val bytes = text.toByteArray()
            exchange.sendResponseHeaders(status, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        http.start()
        origin = "http://127.0.0.1:${http.address.port}"
    }

    @After
    fun stop() = http.stop(0)

    private fun error(key: String, params: String = "{}") = """{"error": "$key", "params": $params}"""
    private val cookie = "kw_session=1.abc.9999999999.sig; Path=/; HttpOnly; SameSite=Lax; Max-Age=7776000"

    @Test
    fun checkReadsVersionLegalAndSignup() = runBlocking {
        answers["/api/logged-in"] = Triple(200, """{"logged_in": false, "version": "0.7.0", "legal": ["privacy"], "signup": true}""", null)
        val info = (server.check(origin) as CheckResult.Ok).info
        assertEquals(ServerInfo("0.7.0", listOf("privacy"), signup = true), info)
    }

    @Test
    fun olderServerHasNoSignup() = runBlocking {
        answers["/api/logged-in"] = Triple(200, """{"logged_in": false, "version": "0.6.1", "legal": []}""", null)
        assertFalse((server.check(origin) as CheckResult.Ok).info.signup)
    }

    @Test
    fun twoFactorLogin() = runBlocking {
        // The password alone: the server wants the code, and no code goes along.
        answers["/api/login"] = Triple(401, error("error.code_required"), null)
        assertEquals(LoginResult.CodeRequired, server.login(origin, "hero", "secret123"))
        assertFalse(received["/api/login"]!!.has("code"))
        answers["/api/login"] = Triple(401, error("error.wrong_code"), null)
        assertEquals(LoginResult.WrongCode, server.login(origin, "hero", "secret123", "123456"))
        assertEquals("123456", received["/api/login"]!!.getString("code"))
        // A recovery code: logged in, and the server says how many are left.
        answers["/api/login"] = Triple(200, """{"ok": true, "recovery_left": 7}""", cookie)
        assertEquals(LoginResult.Ok(cookie, recoveryLeft = 7), server.login(origin, "hero", "secret123", "abcde-fghjk"))
    }

    @Test
    fun somethingElseIsNotKwesto() = runBlocking {
        answers["/api/logged-in"] = Triple(200, "<html>hello</html>", null)
        assertEquals(CheckResult.NotKwesto, server.check(origin))
    }

    @Test
    fun loginGivesTheCookie() = runBlocking {
        answers["/api/login"] = Triple(200, """{"ok": true}""", cookie)
        assertEquals(LoginResult.Ok(cookie), server.login(origin, "hero", "secret123"))
        assertEquals("hero", received["/api/login"]!!.getString("name"))
    }

    @Test
    fun loginErrors() = runBlocking {
        answers["/api/login"] = Triple(401, error("error.wrong_password"), null)
        assertEquals(LoginResult.WrongPassword, server.login(origin, "hero", "nope"))
        answers["/api/login"] = Triple(429, error("error.too_many_logins", """{"minutes": 5}"""), null)
        assertEquals(LoginResult.Locked(5), server.login(origin, "hero", "nope"))
    }

    @Test
    fun logoutEndsTheLoginBestEffort() = runBlocking {
        val login = "kw_session=1.abc.9999999999.sig"
        answers["/api/logout"] = Triple(200, """{"ok": true}""", null)
        assertTrue(server.logout(origin, login))
        assertEquals(login, cookies["/api/logout"])
        answers["/api/logout"] = Triple(401, error("error.login_required"), null)
        assertFalse(server.logout(origin, login))
        http.stop(0)
        assertFalse(server.logout(origin, login))   // no server: no error either
    }

    @Test
    fun signupGivesTheCookie() = runBlocking {
        answers["/api/signup"] = Triple(200, """{"ok": true}""", cookie)
        assertEquals(SignupResult.Ok(cookie), server.signup(origin, "newhero", "secret123"))
        assertEquals("secret123", received["/api/signup"]!!.getString("password"))
    }

    @Test
    fun signupErrors() = runBlocking {
        val cases = mapOf(
            error("error.account_exists") to SignupResult.NameTaken,
            error("error.bad_account_name") to SignupResult.BadName,
            error("error.password_too_short", """{"min": 10}""") to SignupResult.PasswordTooShort(10),
            error("error.password_too_long", """{"max": 256}""") to SignupResult.PasswordTooLong(256),
            error("error.signup_closed") to SignupResult.Closed,
            error("error.too_many_signups", """{"minutes": 60}""") to SignupResult.Limited(60),
            error("error.internal") to SignupResult.ServerError("error.internal"),
        )
        for ((answer, expected) in cases) {
            answers["/api/signup"] = Triple(400, answer, null)
            assertEquals(answer, expected, server.signup(origin, "newhero", "secret123"))
        }
    }

    @Test
    fun serverWithoutSignupIsClosed() = runBlocking {
        assertEquals(SignupResult.Closed, server.signup(origin, "newhero", "secret123"))   // 404 error.not_found
    }

    @Test
    fun onlyTheServersOwnNoEndsTheReminders() = runBlocking {
        assertEquals(ReminderFetch.Unsupported, server.reminders(origin, "kw_session=x"))   // 404 error.not_found
        answers["/api/widget"] = Triple(401, error("error.login_required"), null)
        assertEquals(ReminderFetch.LoggedOut, server.reminders(origin, "kw_session=x"))
        // a proxy answering for a restarting server: try again later, keep the plan
        answers["/api/widget"] = Triple(404, "<html>Not Found</html>", null)
        assertEquals(ReminderFetch.Failed, server.reminders(origin, "kw_session=x"))
        answers["/api/widget"] = Triple(401, "<html>Unauthorized</html>", null)
        assertEquals(ReminderFetch.Failed, server.reminders(origin, "kw_session=x"))
    }

    /** While Kwesto restarts, the proxy in front of it answers: nothing may get lost or count as done. */
    @Test
    fun aProxysAnswerIsNoAnswer() = runBlocking {
        val login = "kw_session=x"
        val tick = QueuedCheck(7, "2026-12-26")
        val tap = QueuedTap(7, "2026-12-26", "id-1")
        val page = "<html>Bad Gateway</html>"
        for (status in listOf(502, 503, 504, 404, 200)) {
            val paths = listOf("quests/7/check", "quests/7/tap", "logout", "badges/seen", "login", "signup")
            for (path in paths) answers["/api/$path"] = Triple(status, page, null)
            assertEquals("$status", CheckOff.OFFLINE, server.checkOff(origin, login, 7, "2026-12-26").result)
            assertEquals("$status", TapResult.OFFLINE, server.tap(origin, login, 7).result)
            assertEquals("$status", QueueSend.NoServer, server.queuedCheck(origin, login, tick))
            assertEquals("$status", QueueSend.NoServer, server.queuedTap(origin, login, tap))
            assertFalse("$status", server.logout(origin, login))
            assertFalse("$status", server.badgesSeen(origin, login, 1))
            val gone = Unreachability.Other("HTTP $status")
            assertEquals(LoginResult.Unreachable(gone), server.login(origin, "hero", "secret123"))
            assertEquals(SignupResult.Unreachable(gone), server.signup(origin, "newhero", "secret123"))
        }
        answers["/api/export"] = Triple(502, page, null)
        assertEquals(ExportFetch.NoAnswer, server.export(origin, login))
    }

    /** The answer to a tap can get lost although it counted: then it goes again with the same id. */
    @Test
    fun aTapCarriesItsIdFromTheFirstTryOn() = runBlocking {
        val path = "/api/quests/7/tap"
        answers[path] = Triple(200, """{"messages": []}""", null)
        server.tap(origin, "kw_session=x", 7, id = "id-1")
        assertEquals("id-1", received[path]!!.getString("tap"))
        assertFalse(received[path]!!.has("queued"))   // it counts for today, whatever day the phone thinks it is
        server.queuedTap(origin, "kw_session=x", QueuedTap(7, "2026-12-26", "id-1"))
        assertEquals("id-1", received[path]!!.getString("tap"))
        server.tap(origin, "kw_session=x", 7, undo = true, id = "id-1")
        assertFalse(received[path]!!.has("tap"))      // taking back is no tap of its own
    }

    @Test
    fun kwestosOwnNoIsStillANo() = runBlocking {
        val login = "kw_session=x"
        assertEquals(CheckOff.FAILED, server.checkOff(origin, login, 7, "2026-12-26").result)   // 404 error.not_found
        assertEquals(TapResult.FAILED, server.tap(origin, login, 7).result)
        answers["/api/quests/7/check"] = Triple(500, error("error.internal"), null)
        assertEquals(CheckOff.FAILED, server.checkOff(origin, login, 7, "2026-12-26").result)
        answers["/api/export"] = Triple(500, error("error.internal"), null)
        assertEquals(ExportFetch.Failed, server.export(origin, login))
    }

    /** The server's disk is full: it answers, but saves nothing. A tick or tap waits, a new one and one that waits already. */
    @Test
    fun aServerThatCantSaveLosesNothing() = runBlocking {
        val login = "kw_session=x"
        for (key in listOf("error.disk_full", "error.cant_save")) {
            for (path in listOf("check", "tap")) answers["/api/quests/7/$path"] = Triple(500, error(key), null)
            assertEquals(key, CheckOff.OFFLINE, server.checkOff(origin, login, 7, "2026-12-27").result)
            assertEquals(key, TapResult.OFFLINE, server.tap(origin, login, 7, id = "id-1").result)
            assertEquals(key, QueueSend.NoServer, server.queuedCheck(origin, login, QueuedCheck(7, "2026-12-27")))
            assertEquals(key, QueueSend.NoServer, server.queuedTap(origin, login, QueuedTap(7, "2026-12-27", "id-1")))
        }
    }

    /** Too old, but the admin could still mark that day as an outage day: the tick or tap keeps waiting. */
    @Test
    fun aTickForADayThatMayStillCountKeepsWaiting() = runBlocking {
        val login = "kw_session=x"
        val tick = QueuedCheck(7, "2026-12-21")
        val tap = QueuedTap(7, "2026-12-21", "id-1")
        fun answer(params: String) = listOf("check", "tap").forEach { answers["/api/quests/7/$it"] = Triple(400, error("error.late_too_old", params), null) }
        answer("""{"days": 3, "again": true}""")
        assertEquals(QueueSend.NotYet, server.queuedCheck(origin, login, tick))
        assertEquals(QueueSend.NotYet, server.queuedTap(origin, login, tap))
        answer("""{"days": 3}""")   // the day can't be marked any more, or an older server
        assertEquals(QueueSend.Refused("error.late_too_old", """{"days":3}"""), server.queuedCheck(origin, login, tick))
        assertEquals(QueueSend.Refused("error.late_too_old", """{"days":3}"""), server.queuedTap(origin, login, tap))
    }

    @Test
    fun aRestartingServerIsNotAWrongAddress() = runBlocking {
        answers["/api/logged-in"] = Triple(502, "<html>Bad Gateway</html>", null)
        assertEquals(CheckResult.Unreachable(Unreachability.Other("HTTP 502")), server.check(origin))
        answers["/api/logged-in"] = Triple(404, "<html>Not Found</html>", null)
        assertEquals(CheckResult.NotKwesto, server.check(origin))
    }

    /** Only a real problem with the certificate says so. A secure connection that breaks off is a bad network or a wrong port. */
    @Test
    fun onlyABadCertificateIsCalledOne() = runBlocking {
        val runOut = SSLHandshakeException("Chain validation failed").apply { initCause(CertificateException(CertPathValidatorException("timestamp check failed"))) }
        assertTrue(badCertificate(runOut))
        assertTrue(badCertificate(SSLPeerUnverifiedException("Hostname example.org not verified")))
        assertFalse(badCertificate(SSLHandshakeException("Connection closed by peer")))
        assertFalse(badCertificate(IOException("timeout")))
        // This test server speaks plain HTTP: no secure connection comes about.
        assertTrue(server.check(origin.replace("http://", "https://")) is CheckResult.Unreachable)
    }

    @Test
    fun nobodyThereIsUnreachable() = runBlocking {
        http.stop(0)
        assertTrue(server.check(origin) is CheckResult.Unreachable)
    }

    @Test
    fun agentMarkCarriesAPlainModelOnly() {
        assertEquals("KwestoAndroid/0.3.0 (Pixel 8)", appAgentMark("0.3.0", " Pixel 8 "))
        assertEquals("KwestoAndroid/0.3.0 (SM-S911B)", appAgentMark("0.3.0", "SM-S911B"))
        assertEquals("KwestoAndroid/0.3.0", appAgentMark("0.3.0", ""))
        assertEquals("KwestoAndroid/0.3.0", appAgentMark("0.3.0", "Pixel (8)"))
        assertEquals("KwestoAndroid/0.3.0", appAgentMark("0.3.0", "x".repeat(31)))
    }
}
