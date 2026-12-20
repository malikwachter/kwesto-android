package de.kwesto.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HeroWidgetTest {
    private fun answer(hero: String?) =
        parseReminders("""{"reminders": [], "hero": ${hero ?: "null"}}""", receivedAt = 0)!!

    @Test
    fun readsTheServersValues() {
        val hero = answer(
            """{"level": 12, "xp": 340, "xp_needed": 600, "hp": 37, "hp_max": 50, "gold": -8,
               "pet": {"species": "fox", "name": "Fuchsi", "level": 5, "sad": true}}""",
        ).hero!!
        assertEquals(HeroCard(12, 340, 600, 37, 50, -8, HeroPet("fox", "Fuchsi", 5, true)), hero)
    }

    @Test
    fun noPetAndOlderServers() {
        assertNull(answer("""{"level": 1, "xp": 0, "xp_needed": 100, "hp": 50, "hp_max": 50, "gold": 0, "pet": null}""").hero!!.pet)
        assertNull(answer(null).hero)   // a server before v0.9, or the app did not ask with ?hero=1
        assertNull(parseReminders("""{"reminders": []}""", 0)!!.hero)
    }

    @Test
    fun theLookFollowsTheSize() {
        assertEquals(HeroLayout.FULL, heroLayout(250f, 200f))    // H2: hero and pet
        assertEquals(HeroLayout.WIDE, heroLayout(300f, 80f))     // lower: one line (H1)
        assertEquals(HeroLayout.TILE, heroLayout(140f, 80f))     // lower and narrower: a tile (H3)
        assertEquals(HeroLayout.TILE, heroLayout(140f, 200f))    // too narrow for the stage
    }

    @Test
    fun theWidgetsSetting() {
        assertEquals(HeroCompact.PET, heroCompactOf(null))       // nothing chosen yet
        assertEquals(HeroCompact.HERO, heroCompactOf("HERO"))
        assertEquals(HeroCompact.PET, heroCompactOf("SOMETHING_NEW"))
    }

    @Test
    fun barsNeverOverflow() {
        assertEquals(0.5f, barFill(25, 50))
        assertEquals(0f, barFill(-3, 50))
        assertEquals(1f, barFill(80, 50))
        assertEquals(0f, barFill(5, 0))   // an odd answer: no division by 0
    }

    @Test
    fun petPicture() {
        val known = setOf("fox", "owl")
        assertEquals("egg", petSprite(null, known))   // before the first boss
        assertEquals("fox", petSprite(HeroPet("fox", null, 1, false), known))
        assertEquals("egg", petSprite(HeroPet("unicorn", null, 1, false), known))   // a newer server's pet
    }

    @Test
    fun askOnlyForWhatIsPlaced() {
        assertEquals("", widgetQuery(home = false, hero = false))
        assertEquals("?home=1", widgetQuery(home = true, hero = false))
        assertEquals("?hero=1", widgetQuery(home = false, hero = true))
        assertEquals("?home=1&hero=1", widgetQuery(home = true, hero = true))
        assertEquals("?hero=1&boss=1", widgetQuery(home = false, hero = true, boss = true))
        assertEquals("?habits=1", widgetQuery(home = false, hero = false, habits = true))
    }
}
