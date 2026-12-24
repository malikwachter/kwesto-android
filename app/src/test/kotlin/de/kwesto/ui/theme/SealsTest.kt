package de.kwesto.ui.theme

import androidx.compose.ui.graphics.Color
import de.kwesto.share.BadgeShare
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SealsTest {
    @Test
    fun theSymbolIsPressedIntoTheMiddle() {
        val rows = sealRows("bullseye", 0)
        assertEquals(12, rows.size)   // bronze: no crown, no ribbons
        assertEquals("2222", rows[4].substring(4, 8))   // the symbol's top row "xxxxx" at x = 4, y = 4
        assertEquals('2', rows[4][8])
    }

    @Test
    fun anUnknownBadgeIsAPlainSeal() {
        val plain = sealRows("from_a_newer_server", 1)
        assertEquals(12, plain.size)
        assertTrue(plain.all { it.length == 13 })
        assertEquals('1', plain[5][6])   // wax where a symbol would be
    }

    @Test
    fun everySealHasANameAndEveryNameASeal() {
        assertEquals(BADGE_SYMBOLS.keys, BadgeShare.NAMES.keys)   // a new badge is copied in two places
    }

    @Test
    fun rubyAndUpGetRibbonsAndShineAmethystACrown() {
        assertEquals(16, sealRows("bosses", 3).size)   // + 4 ribbon rows
        assertEquals('w', sealRows("bosses", 3)[2][3])
        assertEquals(19, sealRows("bosses", 5).size)   // + crown + ribbons
        assertEquals(12, sealRows("bosses", 6).size)   // emerald: plain again, like sprites.js
    }

    @Test
    fun anUnknownTierIsBronze() {
        assertEquals(sealRows("level", 0), sealRows("level", 42))
        assertEquals(Color(0xFFF08A3C), sealColors(-1).getValue('1'))
    }

    @Test
    fun everyPixelHasAColor() {
        for (tier in 0..6) {
            val colors = sealColors(tier)
            for (key in BADGE_SYMBOLS.keys) {
                sealRows(key, tier).forEach { row -> row.forEach { assertTrue(it == '.' || it in colors) } }
            }
        }
    }
}
