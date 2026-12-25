package de.kwesto.data

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import de.kwesto.ui.theme.ALL_SPRITES
import de.kwesto.ui.theme.HandheldColors
import de.kwesto.ui.theme.PET_HIGH_FLAT
import de.kwesto.ui.theme.PET_SPRITES
import de.kwesto.ui.theme.PET_WIDE
import de.kwesto.ui.theme.STAGE_SPRITES
import de.kwesto.ui.theme.SchemeColors
import de.kwesto.ui.theme.THOUGHT_LOW
import de.kwesto.ui.theme.THOUGHT_OVER
import de.kwesto.ui.theme.bedLift
import de.kwesto.ui.theme.blanketRows
import de.kwesto.ui.theme.bowlPixels
import de.kwesto.ui.theme.framedStage
import de.kwesto.ui.theme.spriteColors
import de.kwesto.ui.theme.stagePixels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class StageWidgetTest {
    private val hour = 3_600_000L
    private val fox = """{"species": "fox", "name": "Mio", "level": 4, "sad": false, "mood": null, "until": null, "care": 82, "birthday": false}"""

    /** An answer from 12:00 on game day 2026-12-24 (phone time 0), which ends in 12 hours. */
    private fun kept(
        pet: String = fox, boss: String = """, "days_left": 4""", events: String = "", season: String = "winter", paused: Boolean = false, day: String = "2026-12-24",
    ): KeptReminders {
        val text = """{"reminders": [], "last_auto_battle": null, "today": {"day": "$day", "until": 43200}, "paused": $paused,
            "calendar": {"day": "$day", "moon": null, "events": [$events], "season": "$season"},
            "hero": {"level": 3, "xp": 1, "xp_needed": 9, "hp": 5, "hp_max": 9, "gold": 0, "pet": $pet},
            "boss": {"key": "dust_dragon", "hp": 62, "hp_max": 139, "threatened_hits": 0, "battle_until": 7200, "paused": $paused$boss}}"""
        return KeptReminders(text, 0, emptySet(), null)
    }

    private val view = StageView(BossCard("shuffle_slime", 62, 139, 0, null), HeroPet("fox", "Mio", 4, false, care = 82), 4, Season.WINTER)

    @Test
    fun itReadsWhatTheServerSends() {
        val stage = stageNow(kept(), hour)!!
        assertEquals("dust_dragon", stage.boss?.key)
        assertEquals(4, stage.daysLeft)
        assertEquals(82, stage.pet?.care)
        assertEquals(Season.WINTER, stage.season)
        assertNull(stage.party)
        assertFalse(stage.fireworks)
        assertFalse(stage.asleep)
    }

    @Test
    fun aServerBefore014HasNoStage() {
        assertNull(stageNow(kept(boss = ""), hour))
        assertNull(stageNow(kept(pet = """{"species": "fox", "name": "Mio", "level": 4, "sad": false}"""), hour))
        assertNull(stageNow(KeptReminders(null, 0, emptySet(), null), hour))
    }

    @Test
    fun beforeTheFirstWinThereIsNoPetAndThenItsEgg() {
        val none = stageNow(kept(pet = """null, "egg": false"""), hour)!!
        assertNull(none.pet)
        assertFalse(none.egg)
        assertEquals(PetMood.HAPPY, stageMood(none))
        // Dropped by the first boss: at the border once the next one is there, before that where he stood
        val egg = stageNow(kept(pet = """null, "egg": true"""), hour)!!
        assertTrue(egg.egg)
        assertEquals(stageBorder(350, egg.boss) - 82, stagePetAt(350, egg))
        assertEquals(268, stagePetAt(350, egg.copy(boss = null)))
    }

    /** "boss": null = just beaten, but only if the app asked for the boss: else it is always null. */
    @Test
    fun afterAWinAllTheLandIsYours() {
        fun beaten(pet: String = fox, asked: Boolean = true, firstDay: Boolean = false) =
            kept(pet = pet).let { it.copy(text = it.text!!.replace(Regex(""""boss": \{.*\}\}$"""), "\"boss\": null, \"first_day\": $firstDay}"), bossAsked = asked) }
        assertTrue(beaten().bossGone)
        assertFalse(kept().copy(bossAsked = true).bossGone)   // one is there
        assertFalse(KeptReminders(null, 0, emptySet(), null, bossAsked = true).bossGone)   // logged out
        val won = stageNow(beaten(), hour)!!
        assertNull(won.boss)
        assertEquals(350, stageBorder(350, won.boss))
        assertEquals(140, stagePetAt(350, won))
        assertTrue(stagePetAt(STAGE_HOME + STAGE_NIGHT, won) + STAGE_PET <= STAGE_HOME + STAGE_NIGHT)
        assertFalse(won.firstDay)
        assertTrue(stageNow(beaten(pet = "null", firstDay = true), hour)!!.firstDay)
        assertNull(stageNow(beaten(), 12 * hour))   // the next day has a next boss, only the server knows which
        assertEquals(12 * hour, nextAlarm(beaten().answer!!.copy(dayChangeWake = null), now = 0))   // so the app asks then
        assertNull(nextAlarm(beaten().answer!!.copy(dayChangeWake = null), now = 0, countdown = false))
        val old = beaten().let { it.copy(text = it.text!!.replace(""", "first_day": false""", "")) }
        assertFalse(old.bossGone)   // a server before 0.14: before its first boss
        assertNull(stageNow(beaten(asked = false), hour))
        assertNull(stageNow(beaten(pet = """{"species": "fox", "name": "Mio", "level": 4, "sad": false}"""), hour))   // a server before 0.14
        val sheet = draw(won.copy(fireworks = true))
        assertEquals(Color(0xFF5A3F80).toArgb(), sheet[349, 0])        // no night
        assertEquals(sheet[0, 153], sheet[349, 153])                   // nothing newly won: it is all yours
        assertEquals(sheet[0, 189], sheet[349, 189])                   // one bar
    }

    /** Food (servers from 0.14 on): the bowl stands on your land, the first plant makes room for it. */
    @Test
    fun theBowlStandsThereWhileThereIsFood() {
        fun fed(food: Int, feed: String, care: Int = 82) =
            fox.replace("\"care\": 82", "\"care\": $care, \"food\": $food, \"feed\": \"$feed\"")
        val stage = stageNow(kept(pet = fed(2, "now")), hour)!!
        assertEquals(2, stage.pet?.food)
        assertEquals(FEED_NOW, stage.pet?.feed)
        assertEquals(4, stageBowlAt(350, stage))
        assertNull(stageBowlAt(350, stageNow(kept(), hour)!!))                                  // an older server
        assertNull(stageBowlAt(350, stageNow(kept(pet = fed(0, "now")), hour)!!))
        assertNull(stageBowlAt(350, stageNow(kept(pet = fed(1, "now"), paused = true), hour)!!))   // asleep
        // A decoration keeps its place, if the pet leaves room beside it
        val lights = stage.copy(party = StageParty.NIGHT_OF_LIGHTS)
        assertEquals(76, stageBowlAt(350, lights.copy(boss = lights.boss!!.copy(hp = 20))))
        assertEquals(4, stageBowlAt(350, lights.copy(boss = lights.boss!!.copy(hp = 139))))
        // It is hungry again the next day, as far as its care allows
        assertEquals(FEED_FED, stageNow(kept(pet = fed(1, "fed")), hour)!!.pet?.feed)
        assertEquals(FEED_NOW, stageNow(kept(pet = fed(1, "fed")), 13 * hour)!!.pet?.feed)
        assertEquals(FEED_CARE, stageNow(kept(pet = fed(1, "fed", care = 60)), 13 * hour)!!.pet?.feed)
        assertEquals(FEED_LONELY, stageNow(kept(pet = fed(1, "lonely")), 13 * hour)!!.pet?.feed)
        // The server says from which care on it eats (from 0.14 on), before that it is 75.
        assertEquals(75, stage.pet?.feedCare)
        val lower = stageNow(kept(pet = fed(1, "fed", care = 60).replace("\"food\"", "\"feed_care\": 50, \"food\"")), 13 * hour)!!.pet
        assertEquals(50 to FEED_NOW, lower?.feedCare to lower?.feed)
        val with = draw(stage)
        val without = draw(stage.copy(pet = stage.pet!!.copy(food = 0)))
        assertTrue((4 until 32).any { x -> with[x, 140] != without[x, 140] })                      // the fir is gone
        for (y in 0 until 153) for (x in 60 until 350) assertEquals(without[x, y], with[x, y])     // the others stay
    }

    /** W1: above the pet with its small block, in a low widget without it and down to the ears, never out of the picture. */
    @Test
    fun theThoughtStandsAboveThePet() {
        val wish = ", \"wish\": {\"id\": 7, \"title\": \"Walk\", \"done\": false}}"
        assertEquals("Walk", stageNow(kept(pet = fox.dropLast(1) + wish), hour)!!.pet?.wish?.title)
        val high = THOUGHT_OVER.size
        val low = THOUGHT_LOW.size
        assertEquals(StageThought(114, 62, tail = true), stageThoughtAt(153, 100, rows = 20, high, low))
        assertEquals(StageThought(114, 57, tail = false), stageThoughtAt(STAGE_TALL + 2, 100, rows = 20, high, low))
        for (view in STAGE_TALL + 2..200) for (rows in listOf(12, 16, 20, 21)) {
            val at = stageThoughtAt(view, 100, rows, high, low)
            assertTrue("$view $rows", at.bottom + (if (at.tail) high else low) * STAGE_THOUGHT_DOT <= view)
            assertTrue("$view $rows", at.bottom >= (rows - 3) * STAGE_DOT)
        }
    }

    @Test
    fun theBowlIsGreyWhileThePetCannotEat() {
        val can = bowlPixels(true, emptyList())
        assertEquals(STAGE_BOWL to 30, can.width to can.height)
        assertNotEquals(can.pixels.toList(), bowlPixels(false, emptyList()).pixels.toList())
        val tones = HandheldColors.pixelTones
        assertTrue((bowlPixels(false, tones).pixels.toSet() - tones.map { it.toArgb() }.toSet() - 0).isEmpty())
    }

    @Test
    fun specialDaysDecorateTheLand() {
        assertEquals(StageParty.NIGHT_OF_LIGHTS, stageNow(kept(events = "\"market\", \"night_of_lights\""), hour)!!.party)
        assertEquals(StageParty.BIRTHDAY, stageNow(kept(pet = fox.replace("\"birthday\": false", "\"birthday\": true"), events = "\"midsummer\""), hour)!!.party)
        assertTrue(stageNow(kept(events = "\"anniversary\""), hour)!!.fireworks)
        assertTrue(stageNow(kept(day = "2026-12-31"), hour)!!.fireworks)
    }

    @Test
    fun offlineTheDaysCountDownAndTheDecorationsGo() {
        val lights = kept(events = "\"night_of_lights\"", paused = true)
        assertTrue(stageNow(lights, hour)!!.asleep)
        val tomorrow = stageNow(lights, 13 * hour)!!
        assertEquals(3, tomorrow.daysLeft)
        assertNull(tomorrow.party)
        assertFalse(tomorrow.asleep)
        assertEquals(1, stageNow(lights, 13 * hour + 20 * DAY_MS)!!.daysLeft)
        assertTrue(stageNow(kept(day = "2026-12-30"), 13 * hour)!!.fireworks)
    }

    @Test
    fun theMoodFollowsThePage() {
        fun mood(pet: HeroPet, asleep: Boolean = false) = stageMood(view.copy(pet = pet, asleep = asleep))
        val pet = view.pet!!
        assertEquals(PetMood.HAPPY, mood(pet))
        assertEquals(PetMood.LONELY, mood(pet.copy(sad = true, mood = PET_LONELY)))
        assertEquals(PetMood.SAD, mood(pet.copy(sad = true)))
        assertEquals(PetMood.OVERJOYED, mood(pet.copy(mood = PET_OVERJOYED)))
        assertEquals(PetMood.ASLEEP, mood(pet.copy(sad = true, mood = PET_LONELY), asleep = true))
    }

    /** Every pet sleeps with its face above the blanket, and even a flat widget has room for it. */
    @Test
    fun underItsBlanketThePetKeepsItsFace() {
        val blanket = blanketRows(20)
        assertEquals(listOf("..777777777777777777..", ".75555555555555555557.", "7555555555555555555557"), blanket.take(3))
        assertTrue(blanket.all { it.length == 22 })
        PET_SPRITES.flatMap { listOf(it, it + "_baby", it + "_old") }.filter { it + "_low" in ALL_SPRITES }.also { assertEquals(36, it.size) }.forEach {
            val rows = ALL_SPRITES.getValue(it + "_low")
            val lift = bedLift(rows)
            val belowTheFace = rows.size - 1 - rows.indexOfLast { row -> 'k' in row } + lift
            assertTrue(it, belowTheFace >= blanket.size)
            assertTrue(it, lift < blanket.size)   // no gap between them
            assertTrue(it, rows.size + lift <= PET_HIGH_FLAT)
            assertTrue(it, rows[0].length + 2 <= PET_WIDE)
            assertEquals(it, ALL_SPRITES.getValue(it)[0].length, rows[0].length)   // it doesn't jump when it falls asleep
        }
        assertEquals(4, "5678".map { spriteColors(emptyList(), name = "blanket").getValue(it) }.distinct().size)
        assertTrue("5678".map { spriteColors(HandheldColors.pixelTones, name = "blanket").getValue(it) }.all { it in HandheldColors.pixelTones })
    }

    /** From 22:00 to 6:00 on the phone's clock, as on the page. A pet in trouble stays awake, on a pause day there is no blanket. */
    @Test
    fun atNightOnlyThePetSleeps() {
        val zone = ZoneId.of("Europe/Berlin")
        fun at(time: String) = LocalDateTime.parse("2026-12-24T$time").atZone(zone).toInstant().toEpochMilli()
        assertEquals(
            listOf(false, true, true, true, false), listOf("21:59", "22:00", "00:30", "05:59", "06:00").map { petNight(at(it), zone) },
        )
        assertEquals(at("22:00"), petSleepChangesAt(at("06:00"), zone))
        assertEquals(at("06:00") + DAY_MS, petSleepChangesAt(at("22:00"), zone))
        assertEquals(at("06:00"), petSleepChangesAt(at("00:30"), zone))

        assertTrue(stageNow(kept(), 23 * hour, ZoneId.of("UTC"))!!.night)
        assertFalse(stageNow(kept(), 12 * hour, ZoneId.of("UTC"))!!.night)
        val night = view.copy(night = true)
        val pet = view.pet!!
        fun with(mood: String?, sad: Boolean = false) = night.copy(pet = pet.copy(mood = mood, sad = sad))
        for (sleeps in listOf(night, with(PET_OVERJOYED))) assertEquals(PetMood.ASLEEP to true, stageMood(sleeps) to stageInBed(sleeps))
        assertEquals(PetMood.LONELY to false, with(PET_LONELY, sad = true).let { stageMood(it) to stageInBed(it) })
        assertEquals(PetMood.SAD to false, with(null, sad = true).let { stageMood(it) to stageInBed(it) })
        assertEquals(PetMood.ASLEEP to false, night.copy(asleep = true).let { stageMood(it) to stageInBed(it) })   // a pause day
        assertFalse(stageInBed(view))
        assertFalse(stageInBed(night.copy(pet = null, egg = true)))
    }

    /** The same numbers as borderAt() and the sun's place in the server's stage.js. */
    @Test
    fun theBorderIsTheBosssHealthAndTheSunTheCare() {
        assertEquals(STAGE_HOME, stageBorder(350, 139, 139))
        assertEquals(350 - STAGE_NIGHT, stageBorder(350, 0, 139))
        assertEquals(190, stageBorder(350, 62, 139))
        assertEquals(350 - STAGE_NIGHT, stageBorder(350, 5, 0))   // an odd answer
        assertEquals(listOf(-30, -8, 16, 38, 60), listOf(0, 25, 50, 75, 100).map(::stageSunAt))
        assertEquals(listOf(0, 1, 2, 3, 4), listOf(0, 25, 50, 75, 100).map(::careLevel))
    }

    @Test
    fun flatItLosesTheNumbersAndVerySmallItShrinks() {
        val normal = stageLayout(356f, 196f, line = 3, fontScale = 1f)
        assertEquals(StageLayout(1f, 3, 350, 153, 29), normal)
        assertEquals(356 to 196, normal.fullWidth to normal.fullHeight)
        val flat = stageLayout(356f, 88f, 3, 1f)
        assertTrue(flat.flat)
        assertTrue(flat.view >= STAGE_TALL)   // the tallest boss keeps his head
        assertTrue(stageLayout(356f, 148f, 3, 1f).flat)
        assertEquals(STAGE_VIEW, stageLayout(356f, 149f, 3, 1f).view)   // as high as the page's, with the numbers
        val narrow = stageLayout(150f, 196f, 3, 1f)
        assertEquals(STAGE_HOME + STAGE_NIGHT, narrow.width)   // both of them still fit
        assertTrue(narrow.unit < 1f)
        val low = stageLayout(356f, 60f, 3, 1f)
        assertTrue(low.view >= STAGE_TALL && low.unit < 1f)
        assertTrue(stageLayout(356f, 196f, 3, 1.3f).bars > normal.bars)
        assertEquals(stageLayout(356f, 196f, 3, 1.3f), stageLayout(356f, 196f, 3, 2f))
    }

    @Test
    fun theStageAloneNeedsNoCountdown() {
        val answer = kept().answer!!
        assertEquals(hour, nextAlarm(answer, now = 0))   // the boss widget: "in 1 h"
        assertEquals(12 * hour, nextAlarm(answer, now = 0, countdown = false))   // only the day change
    }

    private fun draw(stage: StageView, colors: String = "glut", height: Float = 196f) = SchemeColors.getValue(colors).let {
        stagePixels(stage, stageLayout(356f, height, 3, 1f), it.pixelTones, it.bossBar, it.border)
    }

    @Test
    fun thePictureShowsBorderSkyAndGround() {
        val sheet = draw(view)
        assertEquals(Color(0xFF5A3F80).toArgb(), sheet[0, 0])          // 82 %: the rose sky
        assertEquals(Color(0xFF14081A).toArgb(), sheet[349, 0])        // the boss's night
        assertEquals(Color(0xFFE6EEF8).toArgb(), sheet[0, 153])        // snow
        assertNotEquals(sheet[0, 153], sheet[150, 153])                // the land won from this boss is brighter
        assertEquals(Color(0xFFFF4130).toArgb(), sheet[200, 188])      // the boss's numbers
        assertNotEquals(sheet[0, 153], draw(view.copy(season = Season.SUMMER))[0, 153])
        assertNotEquals(sheet[0, 0], draw(view.copy(pet = view.pet!!.copy(care = 9)))[0, 0])
    }

    /** The string of lights belongs to your land: at the border (190) it is cut off. */
    @Test
    fun decorationsStayOnTheLand() {
        listOf(StageParty.SPRING_FESTIVAL, StageParty.NIGHT_OF_LIGHTS).forEach { party ->
            val plain = draw(view)
            val decorated = draw(view.copy(party = party))
            for (y in 0 until 40) for (x in 190 until 350) assertEquals(plain[x, y], decorated[x, y])
        }
    }

    /** Nothing may crash and no pixel stay empty, whatever comes together. */
    @Test
    fun everyStageCanBeDrawn() {
        val pets = listOf(null, 0, 24, 25, 50, 75, 100).map { care -> care?.let { view.pet!!.copy(care = it) } }
        for (season in Season.entries) for (party in StageParty.entries + null) for (pet in pets) for (hp in listOf(0, 1, 139)) {
            val stage = view.copy(boss = view.boss!!.copy(hp = hp), pet = pet, season = season, party = party, fireworks = true)
            for (height in listOf(196f, 88f)) for (it in listOf(stage, stage.copy(boss = null))) assertFalse(draw(it, height = height).pixels.any { p -> p == 0 })
        }
        (BOSS_KEYS + "from_a_newer_server").forEach { draw(view.copy(boss = view.boss!!.copy(key = it))) }
    }

    @Test
    fun handheldKeepsToItsFourTones() {
        val tones = HandheldColors.pixelTones.map { it.toArgb() }.toSet()
        val layout = stageLayout(356f, 88f, 2, 1f)
        val sky = stagePixels(view.copy(party = StageParty.BIRTHDAY), layout, HandheldColors.pixelTones, HandheldColors.bossBar, HandheldColors.border)
        // Only the fresh strip of land is mixed lighter, like on the page.
        val others = (0 until layout.view).flatMap { y -> (0 until sky.width).map { x -> sky[x, y] } }.toSet() - tones
        assertTrue("$others", others.isEmpty())
    }

    @Test
    fun theFrameHasSteppedCorners() {
        val framed = framedStage(draw(view), listOf(Color.Black to 3))
        assertEquals(356 to 196, framed.width to framed.height)
        assertEquals(0, framed[0, 0])                                  // see-through
        assertEquals(0, framed[11, 3])
        assertEquals(Color.Black.toArgb(), framed[12, 0])
        assertEquals(Color.Black.toArgb(), framed[4, 4])
        assertEquals(Color(0xFF5A3F80).toArgb(), framed[15, 3])        // the sky begins inside the line
    }

    @Test
    fun everyPictureIsEven() {
        STAGE_SPRITES.forEach { (name, rows) -> assertEquals(name, 1, rows.map { it.length }.toSet().size) }
        assertTrue(ALL_SPRITES.keys.none { it in STAGE_SPRITES })      // the drawing looks into both
    }
}
