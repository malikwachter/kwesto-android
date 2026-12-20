package de.kwesto.data

import de.kwesto.ui.theme.ALL_SPRITES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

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
        for (key in listOf("shuffle_slime", "laundry_golem", "dust_dragon", "sock_hydra", "grumble_ghost")) {
            assertTrue(key, bossSprite(key) in ALL_SPRITES)
        }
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
}
