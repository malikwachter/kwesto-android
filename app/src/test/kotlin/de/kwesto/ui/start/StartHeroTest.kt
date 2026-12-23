package de.kwesto.ui.start

import androidx.compose.ui.graphics.toArgb
import de.kwesto.data.SCHEMES
import de.kwesto.data.START_HOP
import de.kwesto.data.startShadow
import de.kwesto.ui.theme.SchemeColors
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class StartHeroTest {
    @Test
    fun everySchemeHasItsOwnStartTheme() {
        assertEquals(SCHEMES.toSet(), START_THEMES.keys)
        assertEquals(SCHEMES.size, START_THEMES.values.toSet().size)
    }

    /** values/start.xml is made by tools/icon.py from Theme.kt: this fails when it wasn't run after a change there. */
    @Test
    fun theStartHasTheSchemesBackground() {
        val file = File("src/main/res/values/start.xml").readText()
        for ((scheme, colors) in SchemeColors) {
            val written = Regex("""<color name="start_$scheme">#(\w{6})</color>""").find(file)?.groupValues?.get(1)
            assertEquals(scheme, "%06X".format(colors.night.toArgb() and 0xFFFFFF), written)
            val theme = file.substringAfter("Theme.Kwesto.Start.${scheme.replaceFirstChar(Char::uppercase)}\"").substringBefore("</style>")
            assertTrue(scheme, "@color/start_$scheme<" in theme)
            assertTrue(scheme, "windowLightStatusBar\">${!colors.isDark}<" in theme)
        }
    }

    @Test
    fun theShadowShrinksAsTheHeroRises() {
        assertEquals(10, startShadow(0))
        val widths = START_HOP.take(3).map(::startShadow)
        assertEquals(widths.sortedDescending(), widths)
        assertTrue(START_HOP.first() == 1 && START_HOP.last() == 1)   // no jump of two pixels off or onto the ground
    }
}
