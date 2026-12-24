package de.kwesto.ui.theme

import androidx.compose.ui.graphics.Color
import de.kwesto.data.STAGE_DOT
import de.kwesto.data.STAGE_FOE
import de.kwesto.data.STAGE_PET
import de.kwesto.data.STAGE_TALL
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
        assertEquals(null, spriteColors(emptyList(), name = "cat_low")['c'])
        assertEquals(SPRITE_COLORS['g'], spriteColors(emptyList(), name = "enc_friend")['c'])   // the same body in green
        assertEquals(HERO_COLORS['s'], spriteColors(emptyList(), name = "enc_friend")['s'])
    }

    /** The same numbers as edgeTone() and withEdges() in the server's sprites.js. */
    @Test
    fun anEdgeIsADarkerToneOfItsPart() {
        val colors = letterColors("o: #f08a3c, 1: o, 2: k")
        assertEquals(Color(0xFFF08A3C), colors['o'])
        assertEquals(Color(0xFF844C21), colors['1'])
        assertEquals(Color(0xFF080914), colors['2'])   // a part in one of the usual colors
        for (look in listOf("fox", "fox_low", "fox_joy")) assertEquals(Color(0xFF844C21), spritePalette(look)['4'])
        assertEquals(Color(0xFF808084), spritePalette("enc_star")['z'])
        assertEquals(Color(0xFFE0483E), spritePalette("baby_dragon_old_joy")['x'])   // the old master's headband
        assertEquals(spritePalette("baby_dragon"), spritePalette("baby_dragon_baby_low"))
    }

    /** Pets 24 × 21, bosses 28 × 28 at most: that is what the widgets have room for. */
    @Test
    fun petsAndBossesFitIntoTheirPlaces() {
        assertEquals(12, PET_SPRITES.size)
        for (name in PET_SPRITES) for (face in listOf("", "_low", "_joy")) {
            val grown = ALL_SPRITES.getValue(name + face)
            val baby = ALL_SPRITES.getValue(name + "_baby" + face)
            val old = ALL_SPRITES.getValue(name + "_old" + face)
            for (rows in listOf(grown, baby, old)) assertTrue(name, rows[0].length * STAGE_DOT <= STAGE_PET && rows.size <= 21)
            assertTrue(name, baby.size < grown.size && baby[0].length < grown[0].length)
            assertEquals(name, grown.size, old.size)   // the same pet, only with its headband
        }
        BOSS_MESS.forEach { (boss, mess) ->
            val rows = ALL_SPRITES.getValue(boss)
            assertTrue(boss, rows.size * STAGE_DOT <= STAGE_TALL && 6 + rows[0].length * STAGE_DOT <= if (boss == "ghost") 102 else STAGE_FOE)
            assertTrue(mess, mess in ALL_SPRITES || mess in STAGE_SPRITES)
        }
    }
}
