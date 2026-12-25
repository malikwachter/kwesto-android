package de.kwesto.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** One version of the app and what's new in it, per language ("en", "de"). */
data class AppRelease(val code: Int, val texts: Map<String, String>) {
    val version: String get() = versionOfCode(code)
}

/** 10203 -> "1.2.3": the version code is built that way (see app/build.gradle.kts). */
fun versionOfCode(code: Int): String = "${code / 10000}.${code / 100 % 100}.${code % 100}"

/** The app's versions this phone hasn't seen: newer than [seen], up to the running one. */
fun unseen(releases: List<AppRelease>, seen: Int, current: Int): List<AppRelease> =
    releases.filter { it.code in (seen + 1)..current }

/**
 * The release notes inside the APK (copied from the F-Droid changelogs at build time),
 * newest first.
 */
object AppChangelog {
    fun load(context: Context, current: Int): List<AppRelease> {
        val assets = context.assets
        val byCode = mutableMapOf<Int, MutableMap<String, String>>()
        for (language in assets.list("changelogs").orEmpty()) {
            for (file in assets.list("changelogs/$language").orEmpty()) {
                val code = file.removeSuffix(".txt").toIntOrNull() ?: continue
                val text = assets.open("changelogs/$language/$file").bufferedReader().use { it.readText().trim() }
                byCode.getOrPut(code) { mutableMapOf() }[language] = text
            }
        }
        return byCode.filterKeys { it <= current }.map { (code, texts) -> AppRelease(code, texts) }
            .sortedByDescending { it.code }
    }
}

/**
 * What the page gets as globalThis.kwestoApp (the server's app.js reads it). vibrate: the app has
 * the VIBRATE permission, so the page's navigator.vibrate() works in the WebView.
 */
fun pageInfo(version: String, news: List<AppRelease>, all: List<AppRelease>, promote: Boolean = false): String {
    fun entries(list: List<AppRelease>) = JSONArray(
        list.map { JSONObject().put("version", it.version).put("text", JSONObject(it.texts.toMap())) },
    )
    return JSONObject().put("version", version).put("news", entries(news)).put("changes", entries(all))
        .put("vibrate", true)
        // The page shows "Advanced" (Android's notification channels) in ⚙ only for an app that sends reminders.
        .put("reminders", true)
        // The switch "highlight in the status bar" only where Android can (16+: live updates).
        .put("promote", promote)
        // "Share" under a badge (server 0.9+): the app draws the picture (share/BadgeShare.kt).
        .put("share_badge", true)
        // "Share" next to a project's text (server 0.15+, share/TextShare.kt).
        .put("share_text", true)
        // Ticks without network wait in the app (server 0.10+, data/CheckQueue.kt): the page hands them over.
        .put("offline_queue", true).toString()
}
