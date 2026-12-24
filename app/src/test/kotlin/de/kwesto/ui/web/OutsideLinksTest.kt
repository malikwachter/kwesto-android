package de.kwesto.ui.web

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutsideLinksTest {
    @Test
    fun onlyKnownKindsOfLinksLeaveTheApp() {
        listOf("https", "http", "mailto", "otpauth", "webcal", "webcals", "HTTPS").forEach { assertTrue(it, mayLeave(it)) }
        // Nothing that starts a chosen screen, runs code or reaches into the phone's files.
        listOf("intent", "android-app", "file", "content", "javascript", "data", "market", "tel", "", null)
            .forEach { assertFalse("$it", mayLeave(it)) }
    }
}
