package de.kwesto.data

import de.kwesto.ui.theme.SchemeColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SchemeTest {
    @Test
    fun aKnownSchemeStaysAsItIs() {
        assertEquals("handheld", schemeOrDefault("handheld"))
        assertEquals("dark", schemeOrDefault("dark"))
    }

    @Test
    fun anUnknownOrMissingSchemeBecomesGlut() {
        // An older server never says a scheme (null); a newer one may send a name this app doesn't know.
        assertEquals(DEFAULT_SCHEME, schemeOrDefault(null))
        assertEquals(DEFAULT_SCHEME, schemeOrDefault(""))
        assertEquals(DEFAULT_SCHEME, schemeOrDefault("lava"))   // the old scheme, gone since it became Glut
        assertEquals("glut", DEFAULT_SCHEME)
    }

    @Test
    fun everySchemeHasColors() {
        // The list the page can send and the colors in ui/theme must name the same schemes.
        assertEquals(SCHEMES.toSet(), SchemeColors.keys)
        assertTrue(SCHEMES.contains(DEFAULT_SCHEME))
    }
}
