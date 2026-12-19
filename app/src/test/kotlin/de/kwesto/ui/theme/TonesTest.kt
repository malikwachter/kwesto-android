package de.kwesto.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TonesTest {
    private val tones = HandheldColors.pixelTones

    @Test
    fun onlyHandheldLimitsTheTones() {
        assertEquals(4, tones.size)
        assertTrue(SchemeColors.filterKeys { it != "handheld" }.values.all { it.pixelTones.isEmpty() })
    }

    @Test
    fun colorsTakeAToneByBrightness() {
        // The hero's colors, with the tones sprites.js gives them on the page.
        val hero = mapOf(
            'k' to Color(0xFF0E1024), // outline: darkest
            'N' to Color(0xFF5A3A24), // dark boots
            'n' to Color(0xFF8A5A3B), // hair
            'b' to Color(0xFF4A7FB5), // shirt
            's' to Color(0xFFF2C29B), // skin: lightest
            'r' to Color(0xFFFFFFFF), // red stays the third tone whatever its brightness
        )
        val out = toTones(hero, tones)
        assertEquals(tones[0], out['k'])
        assertEquals(tones[1], out['N'])
        assertEquals(tones[2], out['n'])
        assertEquals(tones[2], out['b'])
        assertEquals(tones[3], out['s'])
        assertEquals(tones[2], out['r'])
    }

    @Test
    fun luminanceMatchesTheFormula() {
        assertEquals(0.0, luminance(Color.Black), 1e-6)
        assertEquals(1.0, luminance(Color.White), 1e-6)
    }
}
