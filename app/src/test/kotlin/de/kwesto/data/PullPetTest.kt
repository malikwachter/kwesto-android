package de.kwesto.data

import de.kwesto.ui.theme.ALL_SPRITES
import de.kwesto.ui.theme.PET_SPRITES
import de.kwesto.ui.theme.petRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PullPetTest {
    private val fox = HeroPet("fox", "Rusty", 12, sad = false)
    private fun hero(pet: HeroPet?, egg: Boolean? = null) = HeroCard(3, 0, 10, 50, 50, 0, pet, egg)

    @Test
    fun thePetComesAsFarAsYouPullAndIsHappyWhenItIsEnough() {
        assertNull(pullFrame(0f))
        assertEquals(PullFrame(0.5f, ready = false), pullFrame(0.5f))
        assertEquals(PullFrame(1f), pullFrame(1f))
        assertEquals(PullFrame(1f), pullFrame(1.4f))   // pulled further: it doesn't come off the edge
        val look = pullLook(hero(fox), PET_SPRITES)
        assertEquals("", pullFace(look, pullFrame(0.9f)!!))
        assertEquals("_joy", pullFace(look, pullFrame(1f)!!))
    }

    @Test
    fun loadingItSwingsAndBlinksAndThenItIsGone() {
        val steps = (0 until 140).map { loadingFrame(it * PULL_STEP_MS, calm = false) }
        assertEquals(PULL_SWING, steps.take(10).map { it.lean })
        assertEquals(10, steps.count { it.blinks })
        assertTrue(steps.zipWithNext().all { (a, b) -> kotlin.math.abs(a.lean - b.lean) <= 1 })   // no jumps
        assertTrue(leavingFrame(0, calm = false)!!.seen > leavingFrame(PULL_STEP_MS, calm = false)!!.seen)
        assertNull(leavingFrame(2 * PULL_STEP_MS, calm = false))
    }

    @Test
    fun withoutAnimationsItOnlyHangsThere() {
        assertEquals(setOf(PullFrame(1f)), (0 until 50).map { loadingFrame(it * PULL_STEP_MS, calm = true) }.toSet())
        assertNull(leavingFrame(0, calm = true))
    }

    @Test
    fun aLonelyOrSadPetComesWithoutItsHappyFace() {
        val pulled = PullFrame(1f)
        val lonely = pullLook(hero(fox.copy(mood = PET_LONELY)), PET_SPRITES)
        assertEquals("_low", pullFace(lonely, pulled))
        val sad = pullLook(hero(fox.copy(sad = true)), PET_SPRITES)
        assertTrue(sad.grey)
        assertEquals("", pullFace(sad, pulled))
        assertEquals("_joy", pullFace(pullLook(hero(fox.copy(mood = PET_OVERJOYED)), PET_SPRITES), PullFrame(0.2f, ready = false)))
    }

    @Test
    fun withoutAPetItIsTheEggOrThePaw() {
        assertEquals("egg", pullLook(hero(null, egg = true), PET_SPRITES).sprite)
        assertEquals("egg", pullLook(hero(null), PET_SPRITES).sprite)   // a server that doesn't say
        assertEquals(PET_TO_COME, pullLook(hero(null, egg = false), PET_SPRITES).sprite)
        assertEquals(PET_TO_COME, pullLook(null, PET_SPRITES).sprite)
        assertEquals("egg", pullLook(hero(fox.copy(species = "unicorn")), PET_SPRITES).sprite)
        assertEquals("", pullFace(pullLook(null, PET_SPRITES), PullFrame(1f)))
    }

    @Test
    fun everyPetHasAPictureForEveryFace() {
        val frames = listOf(PullFrame(0.5f, ready = false), PullFrame(1f), PullFrame(1f, blinks = true))
        val pets = PET_SPRITES.flatMap { s -> PetAge.entries.map { fox.copy(species = s, age = it) } }
        for (pet in pets.flatMap { listOf(it, it.copy(mood = PET_LONELY), it.copy(mood = PET_OVERJOYED), it.copy(sad = true)) }) {
            val look = pullLook(hero(pet), PET_SPRITES)
            for (frame in frames) assertTrue(petRows(look.sprite + pullFace(look, frame), frame.blinks && !look.low).isNotEmpty())
        }
        assertTrue(listOf("egg", PET_TO_COME).all { it in ALL_SPRITES })
    }

    @Test
    fun itHangsHeadDownAndLeansTowardsItsHead() {
        val rows = listOf("ab", "cd", "ef")
        assertEquals(listOf("..ef..", "..cd..", "..ab.."), hanging(rows, 0))
        assertEquals(listOf("..ef..", "...cd.", "....ab"), hanging(rows, 2))
        assertEquals(listOf("..ab..", "..cd..", "..ef.."), hanging(rows, 0, upright = true))
        for (lean in PULL_SWING) assertEquals(1, hanging(ALL_SPRITES.getValue("fox"), lean).map { it.length }.toSet().size)
    }

    @Test
    fun onlyTheEggHangsTheRightWayUp() {
        assertTrue(pullLook(hero(null), PET_SPRITES).upright)
        assertFalse(pullLook(hero(fox), PET_SPRITES).upright)
        assertFalse(pullLook(null, PET_SPRITES).upright)   // a paw reaches down
    }
}
