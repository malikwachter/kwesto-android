package de.kwesto

import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.util.concurrent.ConcurrentHashMap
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

    /** The server is off: every call breaks without an answer, the address stays the same. */
    @Volatile var down = false

    /** Only the proxy in front of it answers, as while Kwesto restarts: this status with an error page, for every call. */
    @Volatile var proxy: Int? = null

    /** The game it runs (`game` in `/api/widget`). Ticks and taps that waited for another one are refused. */
    @Volatile var game: String? = null

    /** The answer to a tick or tap that waited offline: null = counts, else this error. */
    @Volatile var refuse: String? = null

    /** With [refuse]: the day may still come to count, so the app keeps the tick (`"again": true`, server 0.16+). */
    @Volatile var again = false

    /** The next tap is counted, but its answer comes too late for the app (it gives up after 4 s). */
    @Volatile var nextTapIsSlow = false

    /** The ids of the taps that counted. Like the real server (0.16+), each id only once, sent directly or after waiting. */
    val counted: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /** Every request so far, e.g. "GET /api/widget?hero=1", and what was sent with it. */
    val requests = CopyOnWriteArrayList<Request>()

    /** Who asked for what, e.g. "tester /api/widget". */
    val players = CopyOnWriteArrayList<String>()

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
        if (down) return
        client.soTimeout = 5_000
        val input = BufferedInputStream(client.getInputStream())
        val first = readLine(input).split(" ")
        if (first.size < 2) return
        val headers = generateSequence { readLine(input).ifEmpty { null } }
            .associate { it.substringBefore(":").trim().lowercase() to it.substringAfter(":").trim() }
        val body = readBody(input, headers["content-length"]?.toIntOrNull() ?: 0)
        val (method, path) = first
        requests += Request("$method $path", body)

        val cookies = headers["cookie"].orEmpty()
        val who = when {
            COOKIE in cookies -> NAME
            SECOND_COOKIE in cookies -> SECOND
            else -> null
        }
        val loggedIn = who != null
        if (who != null) players += "$who ${path.substringBefore("?")}"
        val route = "$method ${path.substringBefore("?")}"
        val gone = proxy
        when {
            gone != null -> send(client, gone, "<!doctype html><h1>$gone $PROXY_PAGE</h1>", type = "text/html")
            route == "GET /" -> send(client, 200, PAGE.replace(WHO, "playing: ${who ?: "nobody"}"), type = "text/html; charset=utf-8")
            route == "GET /api/logged-in" ->
                send(client, 200, """{"logged_in": $loggedIn, "version": "0.13.0", "legal": [], "signup": false}""")
            route == "POST /api/login" -> {
                val sent = JSONObject(body)
                val cookie = mapOf(NAME to COOKIE, SECOND to SECOND_COOKIE)[sent.optString("name")]
                if (cookie != null && sent.optString("password") == PASSWORD) {
                    send(client, 200, """{"ok": true}""", cookie = "$cookie; Path=/; Max-Age=86400; HttpOnly")
                } else {
                    send(client, 401, """{"error": "error.wrong_password"}""")
                }
            }
            !path.startsWith("/api/") -> send(client, 404, """{"error": "error.not_found"}""")   // favicon and the like
            !loggedIn -> send(client, 401, """{"error": "error.login_required"}""")
            route == "GET /api/widget" -> send(client, 200, widget)
            CHECK.matches(route) || TAP.matches(route) -> play(client, JSONObject(body), tap = TAP.matches(route))
            route == "POST /api/practice-key" -> send(client, 200, """{"ok": true}""")
            else -> send(client, 404, """{"error": "error.not_found"}""")
        }
    }

    /** A tick or a tap. What waited offline ("queued") can be refused, and a tap's id counts once. */
    private fun play(client: Socket, sent: JSONObject, tap: Boolean) {
        if (sent.optBoolean("queued")) {
            val error = if (sent.has("game") && sent.getString("game") != game) "error.other_game" else refuse
            if (error != null) return send(client, 400, """{"error": "$error", "params": {"again": $again}}""")
        }
        if (tap && sent.has("tap")) counted += sent.getString("tap")
        if (tap && nextTapIsSlow) {
            nextTapIsSlow = false
            Thread.sleep(6_000)
        }
        val taps = if (sent.optBoolean("undo")) 0 else 1
        send(client, 200, if (tap) """{"ok": true, "habit": ${habit(taps)}}""" else """{"ok": true}""")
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

        /** A second practice account on the same server, with the same password. */
        const val SECOND = "second"
        const val SECOND_COOKIE = "kw_session=other"
        private const val WHO = "@WHO@"
        const val NOTHING = """{"reminders": [], "last_auto_battle": null}"""
        private val CHECK = Regex("POST /api/quests/\\d+/check")
        private val TAP = Regex("POST /api/quests/\\d+/tap")

        /** The one habit, for the habit widgets. */
        const val HABIT = 5L
        const val HABIT_TITLE = "Drink water"
        private fun habit(taps: Int) = """{"id": $HABIT, "title": "$HABIT_TITLE", "bad": false, "taps": $taps, "week": 0, "goal": null}"""

        /** `/api/widget` with that habit, for the game day [DAY]. */
        fun habits(game: String, closed: Boolean = false) = """{"reminders": [], "last_auto_battle": null, "game": "$game",
            "today": {"day": "$DAY", "until": 36000}, "habits": {"closed": $closed, "items": [${habit(0)}]}}"""
        const val DAY = "2026-12-23"

        const val GAME = "Practice game"
        const val POPUP = "Practice popup"
        const val OPEN_POPUP = "Open popup"
        const val TOPIC = "Practice topic"
        const val OPEN_TOPIC = "Open settings"

        // Buttons that ask the app for something, like the real page does.
        const val PICK_FOLDER = "Pick folder"
        const val SHOW_ABOUT = "Show about"
        const val SHOW_ACCOUNTS = "Show accounts"
        const val BATTLE_ON = "Battle starts"
        const val BATTLE_OFF = "Battle ends"
        const val FIGHT_ON = "Fight begins"
        const val FIGHT_OFF = "Fight over"
        const val STORE = "Store answers"
        const val SAVE = "Save something"
        const val PROXY_PAGE = "Practice proxy"
        const val LOG_OUT = "Leave account"
        const val OPEN_FORM = "New entry"
        const val STORED = "stored answers: yes"
        const val NOT_STORED = "stored answers: no"

        /** The page: like the real one it closes its popup or leaves its topic on back (kwestoBack) and does jumps (#go=…). */
        private val PAGE = """
            <!doctype html>
            <html data-theme="glut" lang="en">
            <head>
              <meta name="viewport" content="width=device-width, initial-scale=1, viewport-fit=cover, interactive-widget=resizes-content">
              <meta name="theme-color" content="#14100f">
              <title>Practice</title>
            </head>
            <body style="background:#14100f;color:#fff;font:20px monospace">
              <form id="login" hidden></form>
              <h1>$GAME</h1>
              <p id="where">jump: none</p>
              <p>$WHO</p>
              <button onclick="document.getElementById('box').showModal()">$OPEN_POPUP</button>
              <button onclick="topic(true)">$OPEN_TOPIC</button>
              <button onclick="tell({type: 'app-backup', do: 'folder'})">$PICK_FOLDER</button>
              <button onclick="tell({type: 'app-about'})">$SHOW_ABOUT</button>
              <button onclick="tell({type: 'app-accounts'})">$SHOW_ACCOUNTS</button>
              <button onclick="tell({type: 'keep-awake', on: true})">$BATTLE_ON</button>
              <button onclick="tell({type: 'keep-awake', on: false})">$BATTLE_OFF</button>
              <button onclick="tell({type: 'battle', on: true})">$FIGHT_ON</button>
              <button onclick="tell({type: 'battle', on: false})">$FIGHT_OFF</button>
              <button onclick="openForm()">$OPEN_FORM</button>
              <button onclick="store()">$STORE</button>
              <button onclick="fetch('/api/practice-key', { method: 'POST', body: '{}' })">$SAVE</button>
              <button onclick="document.getElementById('login').hidden = false">$LOG_OUT</button>
              <p id="stored">stored answers: ?</p>
              <p id="topic" hidden>$TOPIC</p>
              <dialog id="box"><p>$POPUP</p></dialog>
              <!-- Like the real quest form: longer than the screen, its buttons stick to the bottom edge. -->
              <dialog id="entry" style="padding:0">
                <div id="form" style="max-height:92dvh;overflow-y:auto;scroll-padding-bottom:5rem">
                  <div style="height:150vh"></div>
                  <textarea id="note" style="display:block;height:5rem"></textarea>
                  <div id="ok" style="position:sticky;bottom:0;height:3rem;background:#888">OK</div>
                </div>
              </dialog>
              <script>
                globalThis.kwestoJumps = ["new", "today", "battle", "idea"];
                globalThis.kwestoPet = () => ({ pet: { species: "fox", age: "grown", mood: null, sad: false }, egg: false });
                const tell = (message) => KwestoApp.postMessage(JSON.stringify(message));
                // The real page's stored answers lie in the cache "kw-api" (its service worker).
                const showStored = async () => {
                  const there = await caches.has("kw-api");
                  document.getElementById("stored").textContent = there ? "$STORED" : "$NOT_STORED";
                };
                const store = async () => {
                  await (await caches.open("kw-api")).put("/api/state", new Response("old"));
                  showStored();
                };
                showStored();
                // Which keys reach the page? None may while the app is locked.
                addEventListener("keydown", () => fetch("/api/practice-key", { method: "POST", body: "{}" }));
                const openForm = () => {
                  document.getElementById("entry").showModal();
                  document.activeElement?.blur();
                  document.getElementById("form").scrollTop = 1e6;
                };
                // Once the phone's keyboard has settled, the focused field scrolls back into view (the server's core.js).
                const TEXT_FIELD = 'input:not([type="checkbox"], [type="radio"], [type="range"], [type="color"], [type="file"]), textarea, [contenteditable]';
                let lastHeight = innerHeight, keyboardTimer = 0;
                addEventListener("resize", () => {
                  clearTimeout(keyboardTimer);
                  keyboardTimer = setTimeout(() => {
                    const shorter = innerHeight < lastHeight, field = document.activeElement;
                    lastHeight = innerHeight;
                    if (shorter && field?.matches(TEXT_FIELD)) field.scrollIntoView({ block: "nearest" });
                  }, 100);
                });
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
