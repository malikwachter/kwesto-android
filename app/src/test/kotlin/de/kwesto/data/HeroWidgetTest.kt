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
        assertEquals("egg", petSprite(null, known))   // a server before 0.14 doesn't say if there is one
        assertEquals("egg", petSprite(null, known, egg = true))
        assertEquals("paw", petSprite(null, known, egg = false))   // the first boss hasn't dropped it yet
        assertEquals("paw", petLook(null, known, egg = false))
        assertEquals("egg", petSprite(HeroPet("unicorn", null, 1, false), known, egg = false))
        assertEquals("fox", petSprite(HeroPet("fox", null, 1, false), known))
        assertEquals("egg", petSprite(HeroPet("unicorn", null, 1, false), known))   // a newer server's pet
    }

    private fun pet(more: String) = answer("""{"pet": {"species": "fox", "name": null, "level": 2, $more}}""").hero!!.pet!!

    @Test
    fun readsThePetsMood() {
        val lonely = pet(""""sad": true, "mood": "lonely", "until": null""")
        assertEquals(PET_LONELY to null, lonely.mood to lonely.until)
        val joy = pet(""""sad": false, "mood": "overjoyed", "until": "2026-12-27"""")
        assertEquals(PET_OVERJOYED to "2026-12-27", joy.mood to joy.until)
        assertNull(pet(""""sad": false, "mood": null, "until": null""").mood)
        assertNull(pet(""""sad": true""").mood)                              // a server before 0.14
        assertNull(pet(""""sad": false, "mood": "curious"""").mood)          // a later one
    }

    /** Always what the server says, never the level: the pet grows on the quest page, and before that nobody has seen it. */
    @Test
    fun theLookFollowsTheAge() {
        val known = setOf("fox")
        fun look(more: String) = petLook(pet(more), known)
        assertEquals("fox_baby", look(""""sad": false, "age": "baby""""))
        assertEquals("fox", look(""""sad": false, "age": "grown""""))
        assertEquals("fox_old", look(""""sad": false, "age": "old""""))
        assertEquals("fox", look(""""sad": false"""))                      // a server before 0.14
        assertEquals("fox", look(""""sad": false, "age": "ancient""""))    // a later one
        assertEquals("fox_baby_low", look(""""sad": true, "mood": "lonely", "age": "baby""""))
        assertEquals("fox_old_joy", look(""""sad": false, "mood": "overjoyed", "age": "old""""))
        assertEquals("egg", petLook(HeroPet("unicorn", null, 1, false, age = PetAge.BABY), known))
    }

    @Test
    fun theLookFollowsTheMood() {
        val known = setOf("fox")
        val pet = HeroPet("fox", null, 1, sad = true)
        assertEquals("fox" to true, petLook(pet, known) to petGrey(pet))   // after a death: its usual picture without color
        val lonely = pet.copy(mood = PET_LONELY)
        assertEquals("fox_low" to false, petLook(lonely, known) to petGrey(lonely))
        assertEquals("fox_joy", petLook(HeroPet("fox", null, 1, false, PET_OVERJOYED), known))
        assertEquals("egg", petLook(lonely.copy(species = "unicorn"), known))
        assertEquals("egg", petLook(null, known))
    }

    @Test
    fun theJoyEndsAfterItsLastDayAlsoOffline() {
        fun shown(pet: String, now: Long): HeroPet? {
            val text = """{"reminders": [], "today": {"day": "2026-12-26", "until": 3600}, "hero": {"pet": {"species": "fox", "level": 1, $pet}}}"""
            return heroNow(KeptReminders(text, 0, emptySet(), null), now)!!.pet
        }
        val joy = """"sad": false, "mood": "overjoyed", "until": "2026-12-27""""
        val hour = 3_600_000L
        assertEquals(PET_OVERJOYED, shown(joy, 0)?.mood)
        assertEquals(PET_OVERJOYED, shown(joy, hour)?.mood)              // the 27th, its last day
        assertNull(shown(joy, hour + DAY_MS)?.mood)
        assertEquals(PET_LONELY, shown(""""sad": true, "mood": "lonely", "until": null""", hour + 5 * DAY_MS)?.mood)
    }

    @Test
    fun aWishIsOnlyForItsOwnDay() {
        val text = """{"reminders": [], "today": {"day": "2026-12-26", "until": 3600},
            "hero": {"pet": {"species": "fox", "level": 1, "wish": {"id": 7, "title": "Water the plants", "done": false}}}}"""
        fun wish(now: Long) = heroNow(KeptReminders(text, 0, emptySet(), null), now)!!.pet!!.wish
        assertEquals(PetWish(7, "Water the plants", done = false), wish(0))
        assertNull(wish(3_600_000L))   // offline over the day change
        assertNull(pet(""""wish": null""").wish)
        assertNull(pet(""""sad": false""").wish)   // an older server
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
