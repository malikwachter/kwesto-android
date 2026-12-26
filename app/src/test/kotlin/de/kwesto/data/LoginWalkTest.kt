package de.kwesto.data

import de.kwesto.ui.theme.SPRITES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LoginWalkTest {
    private val hero = SPRITES.getValue("hero")

    @Test
    fun onlyTheLiftedLegGetsShorter() {
        assertEquals(hero, legUp(hero, Leg.NONE))
        for (leg in listOf(Leg.LEFT, Leg.RIGHT)) {
            val up = legUp(hero, leg)
            assertEquals(hero.map { it.length }, up.map { it.length })
            assertEquals(hero.dropLast(4), up.dropLast(4))
            val lifted = up.map { if (leg == Leg.LEFT) it.take(10) else it.drop(10) }
            val standing = up.map { if (leg == Leg.LEFT) it.drop(10) else it.take(10) }
            assertEquals(hero.map { if (leg == Leg.LEFT) it.drop(10) else it.take(10) }, standing)
            assertTrue(lifted.takeLast(2).all { row -> row.all { it == '.' } })
        }
        assertNotEquals(legUp(hero, Leg.LEFT), legUp(hero, Leg.RIGHT))
    }

    @Test
    fun theGroundMovesOnePixelAStepAndComesRoundAgain() {
        assertEquals(listOf(0, 4, 8), groundAt(0).take(3))
        assertEquals(listOf(35, 3, 7), groundAt(1).take(3))
        assertEquals(groundAt(0), groundAt(36))
        for (step in 0..40) assertEquals(GROUND_DASHES, groundAt(step).toSet().size)
    }

    @Test
    fun theShakingEndsInTheMiddle() {
        assertEquals(0, SHAKE.last())
        assertEquals(0, SHAKE.sum())
    }
}
