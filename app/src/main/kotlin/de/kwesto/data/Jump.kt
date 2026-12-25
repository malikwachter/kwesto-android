package de.kwesto.data

import java.net.URLEncoder

/**
 * A jump into one part of the server's page: the shortcuts on the app icon and "share to Kwesto".
 * The page does the jump itself (`/#go=…`, `jump()` in the server's `app.js`); the app only builds
 * the address part after the `#`, which never travels to the server.
 *
 * `go` is one of [JUMPS]. `title` and `note` only fill in the new quest's (or idea's) form: the player still
 * taps "Create" there, nothing is made by itself.
 */
data class Jump(val go: String, val title: String = "", val note: String = "") {
    /** The part after `#`, e.g. `go=new&title=Buy+milk`. `+` and `%..` are what the page's URLSearchParams reads. */
    fun fragment(): String = buildList {
        add("go=${encode(go)}")
        if (title.isNotEmpty()) add("title=${encode(title)}")
        if (note.isNotEmpty()) add("note=${encode(note)}")
    }.joinToString("&")
}

/** The jumps the app knows, in the order of the shortcuts. A server lists its own (`globalThis.kwestoJumps`). */
val JUMPS = listOf("new", "idea", "today", "battle")

/** The same limits as the server (`TITLE_MAX`, `NOTE_MAX` in `game.py`); the page cuts again. */
const val TITLE_MAX = 100
const val NOTE_MAX = 2000

/**
 * Jumps only the app itself starts, never a shortcut: "close" = "Close the day?" from the celebration
 * window, "hero" = the hero's page with the badges, from the notification "new badge", "shop" = the
 * shop, from the notification "enough gold", "encounter" = the waiting random encounter's card, from its
 * notification (both servers from 0.10 on; an older page ignores them).
 */
val INNER_JUMPS = listOf("close", "hero", "shop", "encounter")

/**
 * A jump from a shortcut or the app's own windows, or null for anything the app doesn't know.
 * [inner]: the intent really came from the app itself (AppShortcuts checks that); only then an
 * [INNER_JUMPS] one counts. GameActivity is open to other apps, and they must not start those.
 */
fun shortcutJump(go: String?, inner: Boolean = false): Jump? =
    go?.takeIf { it in JUMPS || (inner && it in INNER_JUMPS) }?.let { Jump(it) }

/**
 * Text shared from another app becomes a new quest. A subject (a browser shares the page's title)
 * is the title and the text (the link) the note. Without a subject the first line is the title and
 * the rest the note; a first line too long for a title stays in the note, nothing is cut away there.
 * Nothing shared at all: null. [go]: "idea" when "Kwesto idea" was picked in the share sheet.
 */
fun sharedJump(subject: String?, text: String?, go: String = "new"): Jump? {
    val head = subject.orEmpty().trim()
    val body = text.orEmpty().trim()
    if (head.isEmpty() && body.isEmpty()) return null
    if (head.isNotEmpty()) return Jump(go, oneLine(head).take(TITLE_MAX), body.take(NOTE_MAX))
    val first = body.substringBefore('\n').trim()
    val rest = body.substringAfter('\n', "").trim()
    return if (first.length <= TITLE_MAX) {
        Jump(go, oneLine(first), rest.take(NOTE_MAX))
    } else {
        Jump(go, "", body.take(NOTE_MAX))
    }
}

/** The jumps of a server's page that the app can offer, from the page's list (missing: none). */
fun offeredJumps(listed: List<String>): List<String> = JUMPS.filter { it in listed }

private fun oneLine(text: String) = text.replace(Regex("\\s+"), " ")

private fun encode(text: String) = URLEncoder.encode(text, "UTF-8")   // the Charset version needs Android 13
