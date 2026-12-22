package de.kwesto

import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

/**
 * A tiny Kwesto server inside the test: it runs on the device itself, only for the device
 * (127.0.0.1), on any free port. It knows one account, answers the few calls the app makes itself
 * and shows a small page instead of the game. So the tests need no real server and touch no game.
 */
class PracticeServer : AutoCloseable {
    /** What `/api/widget` answers: reminders, battle, hero … A test sets what it needs. */
    @Volatile var widget: String = NOTHING

    /** Every request so far, e.g. "GET /api/widget?hero=1", and what was sent with it. */
    val requests = CopyOnWriteArrayList<Request>()

    data class Request(val line: String, val body: String)

    private val socket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
    val origin = "http://127.0.0.1:${socket.localPort}"

    init {
        thread(name = "practice-server", isDaemon = true) {
            while (true) {
                val client = try { socket.accept() } catch (_: SocketException) { break }   // closed: the test is over
                // One thread per call: the page and the app ask at the same time.
                thread(isDaemon = true) { try { client.use(::answer) } catch (_: IOException) {} }   // hung up: no matter
            }
        }
    }

    /** Has the app asked for this yet? [line]: the start of "POST /api/quests/7/check". */
    fun asked(line: String): Request? = requests.lastOrNull { it.line.startsWith(line) }

    override fun close() = socket.close()

    private fun answer(client: Socket) {
        client.soTimeout = 5_000
        val input = BufferedInputStream(client.getInputStream())
        val first = readLine(input).split(" ")
        if (first.size < 2) return
        val headers = generateSequence { readLine(input).ifEmpty { null } }
            .associate { it.substringBefore(":").trim().lowercase() to it.substringAfter(":").trim() }
        val body = readBody(input, headers["content-length"]?.toIntOrNull() ?: 0)
        val (method, path) = first
        requests += Request("$method $path", body)

        val loggedIn = COOKIE in headers["cookie"].orEmpty()
        val route = "$method ${path.substringBefore("?")}"
        when {
            route == "GET /" -> send(client, 200, PAGE, type = "text/html; charset=utf-8")
            route == "GET /api/logged-in" ->
                send(client, 200, """{"logged_in": $loggedIn, "version": "0.13.0", "legal": [], "signup": false}""")
            route == "POST /api/login" -> {
                val sent = JSONObject(body)
                if (sent.optString("name") == NAME && sent.optString("password") == PASSWORD) {
                    send(client, 200, """{"ok": true}""", cookie = "$COOKIE; Path=/; Max-Age=86400; HttpOnly")
                } else {
                    send(client, 401, """{"error": "error.wrong_password"}""")
                }
            }
            !path.startsWith("/api/") -> send(client, 404, """{"error": "error.not_found"}""")   // favicon and the like
            !loggedIn -> send(client, 401, """{"error": "error.login_required"}""")
            route == "GET /api/widget" -> send(client, 200, widget)
            CHECK.matches(route) -> send(client, 200, """{"ok": true}""")
            else -> send(client, 404, """{"error": "error.not_found"}""")
        }
    }

    private fun send(client: Socket, status: Int, text: String, type: String = "application/json", cookie: String? = null) {
        val bytes = text.toByteArray()
        val head = buildString {
            append("HTTP/1.1 $status Practice\r\n")
            append("Content-Type: $type\r\nContent-Length: ${bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n")
            if (cookie != null) append("Set-Cookie: $cookie\r\n")
            append("\r\n")
        }
        client.getOutputStream().run {
            write(head.toByteArray())
            write(bytes)
            flush()
        }
    }

    private fun readLine(input: InputStream): String {
        val line = StringBuilder()
        while (true) {
            val c = input.read()
            if (c < 0 || c == '\n'.code) return line.toString().trimEnd('\r')
            line.append(c.toChar())
        }
    }

    private fun readBody(input: InputStream, length: Int): String {
        val bytes = ByteArray(length)
        var at = 0
        while (at < length) {
            val read = input.read(bytes, at, length - at)
            if (read < 0) break
            at += read
        }
        return String(bytes, 0, at)
    }

    companion object {
        /** The practice account. It exists only here. */
        const val NAME = "tester"
        const val PASSWORD = "practice-only"

        const val COOKIE = "kw_session=practice"
        const val NOTHING = """{"reminders": [], "last_auto_battle": null}"""
        private val CHECK = Regex("POST /api/quests/\\d+/check")

        const val GAME = "Practice game"
        const val POPUP = "Practice popup"
        const val OPEN_POPUP = "Open popup"
        const val TOPIC = "Practice topic"
        const val OPEN_TOPIC = "Open settings"

        /** The page: like the real one it closes its popup or leaves its topic on back (kwestoBack) and does jumps (#go=…). */
        private val PAGE = """
            <!doctype html>
            <html data-theme="glut" lang="en">
            <head>
              <meta name="viewport" content="width=device-width, initial-scale=1">
              <meta name="theme-color" content="#14100f">
              <title>Practice</title>
            </head>
            <body style="background:#14100f;color:#fff;font:20px monospace">
              <form id="login" hidden></form>
              <h1>$GAME</h1>
              <p id="where">jump: none</p>
              <button onclick="document.getElementById('box').showModal()">$OPEN_POPUP</button>
              <button onclick="topic(true)">$OPEN_TOPIC</button>
              <p id="topic" hidden>$TOPIC</p>
              <dialog id="box"><p>$POPUP</p></dialog>
              <script>
                globalThis.kwestoJumps = ["new", "today", "battle"];
                const step = document.getElementById("topic");
                const topic = (open) => {
                  step.hidden = !open;
                  document.dispatchEvent(new Event("kwestoback"));
                };
                globalThis.kwestoCanGoBack = () => !step.hidden;
                globalThis.kwestoBack = () => {
                  const box = document.getElementById("box");
                  if (box.open) { box.close(); return true; }
                  if (step.hidden) return false;
                  topic(false);
                  return true;
                };
                const jump = () => {
                  const go = new URLSearchParams(location.hash.slice(1)).get("go");
                  if (go) document.getElementById("where").textContent = "jump: " + go;
                };
                addEventListener("hashchange", jump);
                jump();
              </script>
            </body>
            </html>
        """.trimIndent()
    }
}
