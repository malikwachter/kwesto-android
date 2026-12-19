package de.kwesto.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class CrashReportTest {
    private val device = Device("Fairphone", "FP5", "15", 35, "0.2.0", 200, "131.0")

    @Test
    fun reportHasDeviceAndCodeLinesButNoMessages() {
        val error = IllegalStateException("password=hunter2", RuntimeException("quest: Steuern machen"))
        val report = crashReport(error, device)
        assertTrue(report.startsWith("Kwesto Android 0.2.0 (200)\nDevice: Fairphone FP5\nAndroid: 15 (SDK 35)\nWebView: 131.0\n"))
        assertTrue(report.contains("java.lang.IllegalStateException\n\tat "))
        assertTrue(report.contains("Caused by: java.lang.RuntimeException\n"))
        assertTrue(report.contains("CrashReportTest"))   // the code line where it happened
        assertFalse(report.contains("hunter2"))
        assertFalse(report.contains("Steuern"))
    }

    @Test
    fun cyclicCausesEnd() {
        val a = RuntimeException()
        val b = IllegalArgumentException(a)
        a.initCause(b)
        val report = crashReport(a, device)
        assertEquals(1, Regex("Caused by").findAll(report).count())
    }

    @Test
    fun longTracesAreCut() {
        val error = RuntimeException()
        error.stackTrace = Array(500) { StackTraceElement("de.kwesto.Very", "long$it", "Very.kt", it) }
        val report = crashReport(error, device)
        assertTrue(report.contains("… 460 more"))
        assertTrue(report.length <= REPORT_MAX)
    }

    @Test
    fun webViewReportWithoutKnownVersion() {
        val report = webViewCrashReport(device.copy(webView = null))
        assertTrue(report.contains("WebView: unknown\n"))
        assertTrue(report.endsWith("WebView render process crashed\n"))
    }

    @Test
    fun storeKeepsOnlyTheLastReport() {
        val store = CrashStore(Files.createTempDirectory("crash").toFile())
        assertNull(store.load())
        store.save("first")
        store.save("second")
        assertEquals("second", store.load())
        store.clear()
        assertNull(store.load())
        store.save("x".repeat(REPORT_MAX + 100))
        assertEquals(REPORT_MAX, store.load()?.length)
    }

    @Test
    fun guardStopsAtTheThirdDeathWithinAMinute() {
        val guard = RepeatGuard()
        assertFalse(guard.tooMany(0))
        assertFalse(guard.tooMany(70_000))   // the first one is over a minute ago
        assertFalse(guard.tooMany(80_000))
        assertTrue(guard.tooMany(90_000))
    }
}
