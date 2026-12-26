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
import java.net.InetSocketAddress

/**
 * The app's server calls against a small stand-in for the Kwesto server, which answers the way
 * the real one does (server.py): JSON, {"error": key, "params": {...}}, the login cookie in Set-Cookie.
 */
class KwestoServerTest {
    private lateinit var http: HttpServer
    private lateinit var origin: String
    private val server = KwestoServer("Test KwestoAndroid/dev")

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
