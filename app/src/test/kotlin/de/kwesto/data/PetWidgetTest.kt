package de.kwesto.data

import de.kwesto.ui.theme.ALL_SPRITES
import de.kwesto.ui.theme.PET_SPRITES
import de.kwesto.ui.theme.meadowScale
import de.kwesto.ui.theme.petRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class PetWidgetTest {
    private val zone = ZoneId.of("Europe/Berlin")
    private val pet = HeroPet("fox", "Pip", 4, sad = false)
    private val everyAge = PET_SPRITES.flatMap { species -> PetAge.entries.map { petSprite(HeroPet(species, null, 1, false, age = it), PET_SPRITES) } }
    private fun at(time: String) = LocalDateTime.parse("2026-12-22T$time").atZone(zone).toInstant().toEpochMilli()
    private fun mood(time: String, pet: HeroPet? = this.pet, pleasedUntil: Long = 0) = petMood(pet, pleasedUntil, at(time), zone)

    @Test
    fun theMoodFollowsTheClock() {
        assertEquals(PetMood.HAPPY, mood("07:00"))
        assertEquals(PetMood.HAPPY, mood("21:59"))
        assertEquals(PetMood.ASLEEP, mood("22:00"))
        assertEquals(PetMood.ASLEEP, mood("06:59"))
    }

    @Test
    fun sadWinsAndNewXpWakesIt() {
        assertEquals(PetMood.PLEASED, mood("12:00", pleasedUntil = at("12:30")))
        assertEquals(PetMood.PLEASED, mood("23:00", pleasedUntil = at("23:10")))
        assertEquals(PetMood.HAPPY, mood("12:30", pleasedUntil = at("12:30")))
        assertEquals(PetMood.SAD, mood("23:00", pet.copy(sad = true), at("23:10")))
        assertEquals(PetMood.HAPPY, mood("23:00", pet = null))                    // the egg
        assertEquals(PetMood.HAPPY, mood("12:00", pleasedUntil = at("18:00")))   // the clock was set back
    }

    @Test
    fun lonelyWinsOverEverythingAndJoySleepsAtNight() {
        val lonely = pet.copy(sad = true, mood = PET_LONELY)   // the server sends sad with it, for older apps
        listOf("12:00", "23:00").forEach { assertEquals(PetMood.LONELY, mood(it, lonely, pleasedUntil = at("23:10"))) }
        val joy = pet.copy(mood = PET_OVERJOYED, until = "2026-12-27")
        assertEquals(PetMood.OVERJOYED, mood("12:00", joy))
        assertEquals(PetMood.ASLEEP, mood("23:00", joy))
        assertEquals(PetMood.OVERJOYED, mood("23:00", joy, pleasedUntil = at("23:10")))   // new XP wakes it
    }

    @Test
    fun theNextChange() {
        assertEquals(at("22:00"), petChangesAt(0, at("12:00"), zone))
        assertEquals(at("12:30"), petChangesAt(at("12:30"), at("12:00"), zone))
        assertEquals(at("07:00"), petChangesAt(0, at("03:00"), zone))
        assertEquals(at("07:00") + DAY_MS, petChangesAt(0, at("22:00"), zone))
    }

    @Test
    fun onlyMoreXpPleases() {
        val hero = HeroCard(3, 50, 100, 40, 50, 0, pet)
        assertTrue(xpRose(hero, hero.copy(xp = 60)))
        assertTrue(xpRose(hero, hero.copy(level = 4, xp = 5)))
        assertFalse(xpRose(hero, hero))
        assertFalse(xpRose(hero, hero.copy(xp = 40)))              // a tick taken back
        assertFalse(xpRose(hero, hero.copy(level = 2, xp = 90)))   // a death
        assertFalse(xpRose(null, hero))                            // the first answer
    }

    @Test
    fun itBlinksOnlyAwake() {
        val blink = petMotion(PetMood.HAPPY, egg = false, tapped = false)
        assertEquals(2, blink.frames.count { it.eyesClosed })
        assertEquals(4_000, blink.frames.size * blink.every)
        assertEquals(listOf(PetFrame(eyesClosed = true)), petMotion(PetMood.ASLEEP, egg = false, tapped = false).frames)
        assertEquals(listOf(PetFrame()), petMotion(PetMood.SAD, egg = false, tapped = false).frames)
        assertEquals(listOf(PetFrame()), petMotion(PetMood.HAPPY, egg = true, tapped = false).frames)
    }

    @Test
    fun heartsOnlyComeWithATapAndGoAgain() {
        (PetMood.entries - PetMood.OVERJOYED).forEach { mood ->
            assertTrue(petMotion(mood, egg = false, tapped = false).frames.all { it.hearts == null })
            assertEquals(null, petMotion(mood, egg = false, tapped = true).frames.last().hearts)
        }
    }

    @Test
    fun onlyAnOverjoyedPetKeepsItsHearts() {
        val still = petMotion(PetMood.OVERJOYED, egg = false, tapped = false).frames.single()
        assertTrue(still.hearts != null)
        assertEquals(still, petMotion(PetMood.OVERJOYED, egg = false, tapped = true).frames.last())   // after the hop
    }

    @Test
    fun aTapHopsOnceASadOneOnlyStirs() {
        val hop = petMotion(PetMood.HAPPY, egg = false, tapped = true)
        assertEquals(2, hop.frames.count { it.up > 0 })
        assertTrue(hop.frames.any { it.hearts != null })
        assertTrue(hop.frames.size * hop.every > 2 * PET_TAP_MS)   // no second hop before the widget redraws
        listOf(petMotion(PetMood.SAD, egg = false, tapped = true), petMotion(PetMood.LONELY, egg = false, tapped = true), petMotion(PetMood.HAPPY, egg = true, tapped = true)).forEach {
            assertTrue(it.frames.all { f -> f.up == 0 && f.hearts == null })
            assertTrue(it.frames.any { f -> f.side != 0 })
        }
    }

    /** Android's animations are off: one single picture, whatever it does. */
    @Test
    fun calmNothingMoves() {
        for (mood in PetMood.entries) for (egg in listOf(false, true)) for (tapped in listOf(false, true)) {
            val motion = petMotion(mood, egg, tapped, calm = true)
            assertEquals(1, motion.frames.size)
            assertEquals(0, motion.every)
            assertTrue(motion.frames[0].up == 0 && motion.frames[0].side == 0)
        }
        assertEquals(PetFrame(hearts = 1), petMotion(PetMood.HAPPY, egg = false, tapped = true, calm = true).frames[0])
        assertEquals(PetFrame(eyesClosed = true), petMotion(PetMood.ASLEEP, egg = false, tapped = false, calm = true).frames[0])
    }

    @Test
    fun everyPetCanCloseItsEyes() {
        everyAge.forEach { name ->
            val open = ALL_SPRITES.getValue(name)
            val closed = petRows(name, eyesClosed = true)
            assertNotEquals(name, open, closed)
            assertEquals(name, open.map { it.length }, closed.map { it.length })
            assertEquals(open, petRows(name, eyesClosed = false))
        }
        assertEquals(ALL_SPRITES.getValue("egg"), petRows("egg", eyesClosed = true))
    }

    /** The widget puts a mood's picture together from the pet's name and [PetMood.look]: one missing would crash it. */
    @Test
    fun everyPetHasAPictureForEveryMood() {
        everyAge.forEach { name ->
            val pictures = PetMood.entries.map { it.look }.distinct().map { ALL_SPRITES.getValue(name + it) }
            assertEquals(name, 3, pictures.distinct().size)
        }
    }

    @Test
    fun theMeadowIsPaintedInTheScreensOwnPixels() {
        assertEquals(2.625f, meadowScale(110f, 80f, 2.625f), 0f)    // two cells
        assertEquals(2.625f, meadowScale(370f, 180f, 2.625f), 0f)   // four cells wide
        val big = meadowScale(800f, 600f, 3f)                       // a tablet's: smaller, but never too much to send
        assertTrue(big < 3f)
        assertEquals(980_000f, 800 * big * 600 * big, 1_000f)
    }

    /** N1: beside the pet, never outside the meadow and hardly in front of the pet, whatever the widget's size. */
    @Test
    fun theSmallBowlStandsBesideThePet() {
        assertEquals(PetBowl(7, 7), petBowl(388, 9))        // two by two cells, 2.625 pixels per dp
        assertEquals(PetBowl(268, 7), petBowl(945, 9))      // wide: right beside it
        for (width in listOf(120, 158, 236, 330, 444, 600, 970)) for (dot in 1..minOf(12, width / 34)) {
            val bowl = petBowl(width, dot)
            val pet = (width - 22 * dot) / 2
            assertTrue("$width $dot", bowl.left >= 1 && bowl.dot >= 1 && bowl.left + 14 * bowl.dot <= pet + 4 * dot)
        }
    }
}
