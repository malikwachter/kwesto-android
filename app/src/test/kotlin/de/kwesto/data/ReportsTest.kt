package de.kwesto.data

import de.kwesto.ui.theme.ALL_SPRITES
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportsTest {
    private val report = BattleReport("laundry_golem", defeated = false, bossHp = 24, bossHpMax = 60, dealt = 18, taken = 14, hp = 29)

    @Test
    fun thePictureIsTheBossOrTheFallenHero() {
        assertEquals("golem", report.picture)
        assertEquals("hero", report.copy(death = BattleDeath(12, 11, 120)).picture)
        assertEquals("slime", report.copy(boss = "from_a_newer_server").picture)
    }

    @Test
    fun everyPictureCanBeDrawn() {
        (BOSS_KEYS + "unknown")
            .forEach { assertTrue(report.copy(boss = it).picture in ALL_SPRITES) }
        assertTrue("hero" in ALL_SPRITES)
    }

    private fun battle(report: String?) = parseReminders(
        """{"reminders": [], "last_auto_battle": {"event": 7, "day": "2026-12-22", "result": "normal", "hp": 29, "hp_max": 50
            ${report?.let { """, "report": $it""" } ?: ""}}}""", 0L,
    )!!.lastAutoBattle!!

    private val sent = """{"boss": "laundry_golem", "defeated": false, "boss_hp": 24, "boss_hp_max": 60, "dealt": 18,
        "taken": 14, "hp": 29, "xp": 40, "gold": 12, "items": 1, "level": 13, "death": null}"""

    @Test
    fun readsTheReport() {
        assertEquals(report.copy(xp = 40, gold = 12, items = 1, level = 13), battle(sent).report)
        val death = sent.replace("\"death\": null", """"death": {"level_before": 12, "level": 11, "gold_lost": 120}""")
            .replace("\"level\": 13", "\"level\": null")
        assertEquals(BattleDeath(12, 11, 120), battle(death).report!!.death)
        assertNull(battle(death).report!!.level)
    }

    @Test
    fun aLuckyDayIsOnlyWhatTheServerCallsOne() {
        assertTrue(battle(sent.replace("\"death\"", "\"lucky\": true, \"death\"")).report!!.lucky)
        assertFalse(battle(sent.replace("\"death\"", "\"lucky\": false, \"death\"")).report!!.lucky)
        assertFalse(battle(sent).report!!.lucky)   // an older server
    }

    @Test
    fun withoutAReadableReportTheResultStays() {
        listOf(null, "null", "{}", """{"boss": "laundry_golem"}""").forEach {
            val battle = battle(it)
            assertNull(battle.report)
            assertEquals(29, battle.hp)
        }
    }

    private fun review(info: String, kind: String = "review") = parseReminders(
        """{"reminders": [{"kind": "$kind", "day": "2026-12-21", "at": "2026-12-21T08:00", "in": 60, "info": $info}]}""", 0L,
    )!!.reminders.single()

    @Test
    fun readsTheFinishedWeek() {
        val r = review("""{"rate": 86, "rate_before": 78, "quests": 31, "bosses": 2, "streak": 12, "boss": null}""")
        assertEquals(WeekReview(31, 2, 78), r.week)
        assertEquals(86, r.rate)
        assertEquals(12, r.streak)
        assertNull(review("""{"rate": 86, "rate_before": null, "quests": 31, "bosses": 0}""").week!!.rateBefore)
    }

    @Test
    fun anOlderServersReviewHasNoFinishedWeek() {
        assertNull(review("""{"rate": 80, "streak": 6, "boss": {"key": "x", "hp": 120, "hp_max": 300}}""").week)
        assertNull(review("""{"bosses": 2}""", kind = "morning").week)
    }
}
