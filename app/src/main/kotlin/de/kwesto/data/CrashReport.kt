package de.kwesto.data

import java.io.File

/** The longest report kept: a stack trace is rarely longer, and a share intent stays well below its limit. */
const val REPORT_MAX = 20_000

/** Frames kept per exception: the top ones say where it broke, the rest is Android's machinery. */
private const val FRAMES_MAX = 40

/** Causes followed ("Caused by: …"); a cycle or a very deep chain ends here. */
private const val CAUSES_MAX = 10

/** What the report says about the phone and the app. Nothing about the player or the server. */
data class Device(
    val manufacturer: String,
    val model: String,
    val android: String,
    val sdk: Int,
    val appVersion: String,
    val appCode: Int,
    val webView: String?,
)

/**
 * The report for a crash of the app: the phone, then the exceptions with their code lines.
 * The exceptions' messages are left out on purpose: they can hold the player's own text (a quest
 * title in a JSON error, the server's address, a data class with the typed password). Only the
 * exception's class and where it happened go in, which is code, not data.
 */
fun crashReport(error: Throwable, device: Device): String = buildString {
    appendDevice(device)
    var current: Throwable? = error
    val seen = mutableSetOf<Throwable>()
    var depth = 0
    while (current != null && seen.add(current) && depth < CAUSES_MAX) {
        append(if (depth == 0) "" else "Caused by: ").append(current.javaClass.name).append('\n')
        val frames = current.stackTrace
        frames.take(FRAMES_MAX).forEach { append("\tat ").append(it).append('\n') }
        if (frames.size > FRAMES_MAX) append("\t… ").append(frames.size - FRAMES_MAX).append(" more\n")
        current = current.cause
        depth++
    }
}.take(REPORT_MAX)

/** The page's process crashed: there is no stack trace of it, only that it happened and on which WebView. */
fun webViewCrashReport(device: Device): String = buildString {
    appendDevice(device)
    append("WebView render process crashed\n")
}

private fun StringBuilder.appendDevice(device: Device) {
    append("Kwesto Android ").append(device.appVersion).append(" (").append(device.appCode).append(")\n")
    append("Device: ").append(device.manufacturer).append(' ').append(device.model).append('\n')
    append("Android: ").append(device.android).append(" (SDK ").append(device.sdk).append(")\n")
    append("WebView: ").append(device.webView ?: "unknown").append("\n\n")
}

/**
 * The last report, as a plain file in the app's own folder. A file and no DataStore, because a
 * crashing app has no time to wait: the write must be done before Android ends the process.
 * Only one report is kept; a newer crash replaces the older one.
 */
class CrashStore(dir: File) {
    private val file = File(dir, "crash-report.txt")

    fun save(report: String) = file.writeText(report.take(REPORT_MAX))

    /** The waiting report, or null. A damaged file must never crash the start, so errors mean "none". */
    fun load(): String? = runCatching { if (file.exists()) file.readText().take(REPORT_MAX) else null }
        .getOrNull()?.takeIf { it.isNotBlank() }

    fun clear() {
        file.delete()
    }
}

/**
 * Counts how often the page's process died in a short time. One death: load the page again.
 * Several in a row: something keeps killing it, so stop reloading and let the player decide.
 */
class RepeatGuard(private val limit: Int = 3, private val windowMillis: Long = 60_000) {
    private val times = ArrayDeque<Long>()

    /** Notes a death at [now] (milliseconds); true if it is the [limit]th within the window. */
    fun tooMany(now: Long): Boolean {
        times.addLast(now)
        while (now - times.first() >= windowMillis) times.removeFirst()
        return times.size >= limit
    }
}
