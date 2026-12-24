package de.kwesto.data

import de.kwesto.ui.theme.ALL_SPRITES
import de.kwesto.ui.theme.FLAG_PICTURES
import de.kwesto.ui.theme.landArena
import de.kwesto.ui.theme.nightArena
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every boss the server can send (BOSSES and OLD_BOSSES in its items.py). */
val BOSS_KEYS = listOf(
    "shuffle_slime", "laundry_golem", "dust_dragon", "sock_hydra", "dish_kraken", "snooze_clock", "cable_spider", "bin_troll",
    "couch_ogre", "mail_mimic", "crumb_king", "doomscroll_eye", "thirsty_plant", "grumble_ghost",
)

class BossWidgetTest {
    private fun answer(boss: String?) =
        parseReminders("""{"reminders": [], ${if (boss == null) "" else "\"boss\": $boss"}}""", receivedAt = 1000)!!

    @Test
    fun readsTheServersBoss() {
        val boss = answer("""{"key": "dust_dragon", "hp": 34, "hp_max": 60, "threatened_hits": 3, "battle_until": 7200}""").boss
        assertEquals(BossCard("dust_dragon", 34, 60, 3, 1000 + 7_200_000), boss)
        // a pause day, or today already closed: no battle tonight
        val calm = answer("""{"key": "dust_dragon", "hp": 34, "hp_max": 60, "threatened_hits": 0, "battle_until": null}""").boss
        assertNull(calm!!.battleAt)
    }

    @Test
    fun noBossWithoutTheFlagOrBeforeTheFirst() {
        assertNull(answer("null").boss)
        assertNull(answer(null).boss)
        assertNull(answer("""{"hp": 3}""").boss)   // no key
    }

    @Test
    fun everyBossAndEncounterHasAPicture() {
        assertEquals(BOSS_KEYS.size, BOSS_KEYS.map(::bossSprite).distinct().size)   // none falls back to the slime
        BOSS_KEYS.forEach { assertTrue(it, bossSprite(it) in ALL_SPRITES) }
        assertEquals("slime", bossSprite("new_boss"))   // a newer server's boss: a known picture
        assertEquals("enc_robber", encounterSprite("robber", ALL_SPRITES.keys))
        assertNull(encounterSprite("comet", ALL_SPRITES.keys))   // unknown: only its text
    }

    @Test
    fun theCountdownInHoursThenMinutes() {
        val now = 0L
        assertEquals(Countdown.Hours(4), countdown(now + 4 * 3_600_000 + 59 * 60_000, now))   // rounded down
        assertEquals(Countdown.Hours(1), countdown(now + 3_600_000, now))
        assertEquals(Countdown.Minutes(40), countdown(now + 40 * 60_000, now))
        assertEquals(Countdown.Now, countdown(now + 30_000, now))
        assertEquals(Countdown.Now, countdown(now - 60_000, now))   // already due, the new answer is on its way
    }

    @Test
    fun daysUntilTheEncounterMovesOn() {
        val day = 24 * 3_600_000L
        assertEquals(1, encounterDaysLeft(5 * 3_600_000, 0))   // leaves at tonight's day change
        assertEquals(2, encounterDaysLeft(day + 5 * 3_600_000, 0))
        assertEquals(1, encounterDaysLeft(-1, 0))   // never less than "today"
    }

    @Test
    fun theCountdownWakesTheAppEveryHour() {
        val hour = 3_600_000L
        val boss = BossCard("slime", 10, 20, 2, 10 * hour)
        val wake = bossWakeUps(boss)
        assertTrue(9 * hour in wake && 10 * hour in wake && 9 * hour + hour / 2 in wake)   // "in 1 h", "in 30 min", "now"
        assertEquals(9 * hour, nextAlarm(answer(null).copy(boss = boss), now = 8 * hour + 1))
        assertTrue(bossWakeUps(boss.copy(battleAt = null)).isEmpty())   // no battle tonight
        assertTrue(bossWakeUps(null).isEmpty())   // no widget placed
    }

    @Test
    fun aPauseDay() {
        assertTrue(answer("""{"key": "slime", "battle_until": null, "paused": true}""").boss!!.paused)
        assertEquals(false, answer("""{"key": "slime", "battle_until": null}""").boss!!.paused)   // closed day, older server
    }

    /** Every boss stands on his ground with his head inside the box, in every size a widget can have. */
    @Test
    fun theBossFitsIntoHisNight() {
        val boxes = listOf(Triple(238, 88, 2f), Triple(238, 53, 2f), Triple(54, 54, 1.5f), Triple(36, 34, 1.5f), Triple(54, 20, 3f))
        for (key in BOSS_KEYS.map(::bossSprite)) for ((width, height, most) in boxes) for (scale in listOf(2f, 2.625f, 3f)) {
            val rows = ALL_SPRITES.getValue(key)
            val dot = arenaBossDot(width, height, rows[0].length, rows.size, most, scale)
            assertTrue("$key $width $height", rows.size * dot <= (height - arenaTurf(height)) * scale && rows[0].length * dot <= width * scale)
            assertFalse(nightArena(width, height, key, (rows[0].length * dot / scale).toInt(), emptyList()).pixels.any { it == 0 })   // no holes
        }
        assertEquals(6, arenaBossDot(238, 88, 28, 28, most = 2f, scale = 3f))
        assertEquals(1, arenaBossDot(54, 20, 28, 28, most = 3f, scale = 3f))
    }

    /** Your land (V2) with the flag and who waits (E2): both inside, not on top of each other, nothing grows there. */
    @Test
    fun flagAndVisitorStandOnYourLand() {
        val visitors = ALL_SPRITES.filterKeys { it.startsWith("enc_") }.values.map { it[0].length to it.size }
        for ((width, height) in listOf(238 to 107, 238 to 60, 80 to 54, 98 to 71, 80 to 34)) for (visitor in visitors) {
            val places = arenaPlaces(width, height, small = width < 150, visitor)
            assertTrue("$width $height $visitor", places.taken[0].last < places.visitorAt!! + 3 * places.visitorDot)   // the pictures are empty at the edge
            assertTrue(places.taken.all { it.first >= 0 && it.last < width })
            assertTrue(visitor.second * places.visitorDot <= height - arenaTurf(height))
        }
        assertNull(arenaPlaces(238, 126, small = false, visitor = null).visitorAt)
        assertEquals(1, arenaPlaces(238, 126, small = false, visitor = null).taken.size)
        // The snowman of the winter land makes room for the flag.
        val free = ArenaPlaces(68, 5, null, 0, 0)
        val sheet = landArena(238, 126, Season.WINTER, free, emptyList())
        assertFalse(sheet.pixels.any { it == 0 })
        assertEquals(sheet[70, 110], sheet[95, 110])   // only the hill behind it
    }

    /** Three flaps, then still: it must not wave all the time. */
    @Test
    fun theFlagMostlyHangsStill() {
        assertEquals(3, FLAG_FRAMES.count { it == 1 })
        assertTrue(FLAG_FRAMES.size * FLAG_MS in 4000..4500)
        assertTrue(FLAG_PICTURES.all { it.size == FLAG_HIGH && it.all { row -> row.length == FLAG_WIDE } })
    }
}
