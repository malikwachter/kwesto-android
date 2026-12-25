package de.kwesto

import androidx.compose.ui.graphics.toArgb
import de.kwesto.data.SCHEMES
import de.kwesto.ui.theme.SchemeColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AppIconTest {
    private val manifest = File("src/main/AndroidManifest.xml").readText()

    @Test
    fun onlyTheSwitchBringsTheSchemesIcon() {
        assertEquals("de.kwesto.IconOcean", iconEntry(on = true, scheme = "ocean"))
        assertEquals(USUAL_ICON, iconEntry(on = false, scheme = "ocean"))
        assertEquals(USUAL_ICON, iconEntry(on = true, scheme = null))       // never seen a page yet
        assertEquals(USUAL_ICON, iconEntry(on = true, scheme = "later"))    // a scheme this app doesn't know
    }

    /** An entry missing in the manifest would crash the app when it is switched on. */
    @Test
    fun everySchemeHasItsEntryInTheManifest() {
        assertEquals(SCHEMES.toSet(), SCHEME_ICONS.keys)
        val entries = Regex("""<activity-alias\s(.*?)</activity-alias>""", RegexOption.DOT_MATCHES_ALL).findAll(manifest)
            .map { it.value }.filter { "category.LAUNCHER" in it }.toList()
        assertEquals(SCHEMES.size + 1, entries.size)
        for (scheme in SCHEMES) {
            val name = iconEntry(on = true, scheme = scheme).removePrefix("de.kwesto")
            val entry = entries.single { "android:name=\"$name\"" in it }
            assertTrue(scheme, "@mipmap/ic_launcher_$scheme\"" in entry)
            assertTrue(scheme, "android:enabled=\"false\"" in entry)
        }
        val usual = entries.single { "android:name=\".MainActivity\"" in it }
        assertTrue("android:enabled" !in usual)   // on, from the first start
    }

    /** values/icons.xml is made by tools/icon.py from Theme.kt: this fails when it wasn't run after a change there. */
    @Test
    fun theIconsHaveTheSchemesColor() {
        val file = File("src/main/res/values/icons.xml").readText()
        for ((scheme, colors) in SchemeColors) {
            val color = if (scheme == "handheld") colors.night else colors.panelLight
            assertTrue(scheme, """<color name="icon_$scheme">#${"%06X".format(color.toArgb() and 0xFFFFFF)}</color>""" in file)
        }
    }
}
