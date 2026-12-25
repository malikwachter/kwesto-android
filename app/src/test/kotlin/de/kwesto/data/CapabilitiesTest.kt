package de.kwesto.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CapabilitiesTest {
    private val widgets = listOf(WidgetState("right_now", placed = true, add = true), WidgetState("hero", placed = false, add = false))

    @Test
    fun theAnswerHasWhatThePageReads() {
        val json = JSONObject(Capabilities(notify = true, exact = false, widgets = widgets).json())
        assertTrue(json.getBoolean("notify"))
        assertFalse(json.getBoolean("exact"))
        val list = json.getJSONArray("widgets")
        assertEquals("right_now", list.getJSONObject(0).getString("key"))
        assertTrue(list.getJSONObject(0).getBoolean("placed"))
        assertEquals("hero", list.getJSONObject(1).getString("key"))
        assertFalse(list.getJSONObject(1).getBoolean("add"))
    }

    @Test
    fun theBackupGoesAlong() {
        // A page from server 0.11 shows "Backup to folder" only if this is an object.
        val backup = BackupState("Kwesto", "2026-12-20", null)
        val json = JSONObject(Capabilities(notify = true, exact = null, widgets = emptyList(), backup = backup).json())
        assertEquals("Kwesto", json.getJSONObject("backup").getString("folder"))
        assertTrue(json.getJSONObject("backup").isNull("problem"))
    }

    @Test
    fun theIconSwitchGoesAlong() {
        // A page from server 0.14 shows its switch only if this is there.
        val json = JSONObject(Capabilities(notify = true, exact = null, widgets = emptyList(), icon = true).json())
        assertTrue(json.getJSONObject("icon").getBoolean("on"))
        assertFalse(JSONObject(Capabilities(notify = true, exact = null, widgets = emptyList()).json()).has("icon"))
    }

    @Test
    fun belowAndroid12ExactIsNull() {
        // The page shows a line only for a boolean: null hides "Alarms & reminders".
        val json = JSONObject(Capabilities(notify = true, exact = null, widgets = emptyList()).json())
        assertTrue(json.has("exact"))
        assertTrue(json.isNull("exact"))
    }

    @Test
    fun anOlderServerIgnoresTheCall() {
        val script = Capabilities(notify = false, exact = true, widgets = widgets).script()
        assertTrue(script.startsWith("globalThis.kwestoAppCapabilities?.({"))
        assertTrue(script.endsWith("});"))
    }

    @Test
    fun theDialogOnlyWhileAndroidStillShowsIt() {
        // Never asked, or refused once: the dialog.
        assertEquals(NotifyChange.DIALOG, notifyChange(needsPermission = true, allowed = false, asked = false, rationale = false))
        assertEquals(NotifyChange.DIALOG, notifyChange(needsPermission = true, allowed = false, asked = true, rationale = true))
        // Refused twice: Android would say no without a dialog.
        assertEquals(NotifyChange.SETTINGS, notifyChange(needsPermission = true, allowed = false, asked = true, rationale = false))
        // Allowed (to turn it off) or below Android 13: only the settings can.
        assertEquals(NotifyChange.SETTINGS, notifyChange(needsPermission = true, allowed = true, asked = true, rationale = false))
        assertEquals(NotifyChange.SETTINGS, notifyChange(needsPermission = false, allowed = true, asked = false, rationale = false))
    }
}
