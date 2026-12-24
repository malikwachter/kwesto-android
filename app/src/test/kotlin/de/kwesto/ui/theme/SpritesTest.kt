package de.kwesto.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpritesTest {
    @Test
    fun everyPictureIsARectangleWithAColorForEachLetter() {
        for ((name, rows) in ALL_SPRITES) {
            assertTrue(name, rows.all { it.length == rows[0].length })
            val palette = spritePalette(name)
            val missing = rows.joinToString("").toSet() - '.' - palette.keys
            assertTrue("$name: no color for $missing", missing.isEmpty())
        }
    }

    @Test
    fun theHeroHasItsOwnColorsOnlyForItself() {
        val hero = SPRITES.getValue("hero")
        assertEquals(20, hero[0].length)
        assertEquals(23, hero.size)
        assertEquals(HERO_COLORS.getValue('c'), spriteColors(emptyList(), name = "hero")['c'])   // clothes
        assertEquals(SPRITE_COLORS.getValue('k'), spriteColors(emptyList(), name = "hero")['k'])   // eyes stay the usual
        assertEquals(null, spriteColors(emptyList(), name = "fox")['c'])   // a pet doesn't see them
        assertEquals(SPRITE_COLORS['g'], spriteColors(emptyList(), name = "enc_friend")['c'])   // the same body in green
        assertEquals(HERO_COLORS['s'], spriteColors(emptyList(), name = "enc_friend")['s'])
    }
}
