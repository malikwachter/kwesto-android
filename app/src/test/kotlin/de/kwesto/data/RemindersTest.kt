package de.kwesto.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemindersTest {
    private val minute = 60_000L

    /** An answer like the server's: entries (kind, at, in seconds, count), an auto battle or none. */
    private fun answer(vararg entries: List<Any>, battle: String = "null") = """
        {"reminders": [${entries.joinToString(",") { (kind, at, inSeconds, count) ->
            """{"kind": "$kind", "day": "2026-12-07", "at": "$at", "in": $inSeconds, "count": $count,
                "titles": ["Sports"], "info": {"streak": 4}}"""
        }}],
         "last_auto_battle": $battle, "sticky": null}
    """.trimIndent()

    private fun read(text: String, receivedAt: Long = 0L) = parseReminders(text, receivedAt)!!

    @Test
    fun readsTheServersAnswerAndPlansWithIn() {
        val a = read(answer(listOf("evening", "2026-12-07T21:00:00", 3600, 2)), receivedAt = 1_000_000)
        val r = a.reminders.single()
        assertEquals(1_000_000 + 3_600_000L, r.time)   // "in" counts, not "at": the phone's clock may differ
        assertEquals(listOf("Sports"), r.titles)
        assertEquals(4, r.streak)
        assertEquals("evening@2026-12-07T21:00:00", r.key)
    }

    @Test
    fun unknownKindsAndBrokenAnswersAreLeftOut() {
        assertTrue(read(answer(listOf("morning", "x", 60, 1))).reminders.isEmpty())   // a later app version
        assertNull(parseReminders("<html>not Kwesto</html>", 0))
        assertNull(parseReminders("""{"reminders": [{"kind": "daily"}]}""", 0))
    }

    @Test
    fun theAlarmWaitsForTheNextTime() {
        val a = read(answer(listOf("battle", "b", 600, 1), listOf("evening", "e", 60, 1), listOf("daily", "d", -60, 1)))
        assertEquals(60_000L, nextAlarm(a, now = 0))           // the past one (in < 0) needs no alarm
        assertEquals(600_000L, nextAlarm(a, now = 60_000))
        assertNull(nextAlarm(a, now = 600_000))
    }

    @Test
    fun aDoneQuestRemindsNoMore() {
        val kept = read(answer(listOf("evening", "e", 600, 2)))
        val now = 10 * minute + 2 * minute                     // the alarm came 2 minutes late
        val stillOpen = read(answer(listOf("evening", "e", -120, 1)), receivedAt = now)
        assertEquals(1, dueNow(kept, stillOpen, now, emptySet(), null).single().count)   // the newest count
        val allDone = read(answer(), receivedAt = now)
        assertTrue(dueNow(kept, allDone, now, emptySet(), null).isEmpty())
    }

    @Test
    fun offlineTheKeptAnswerCounts() {
        val kept = read(answer(listOf("daily", "d", 600, 1)))
        assertEquals(1, dueNow(kept, null, 10 * minute, emptySet(), null).size)
    }

    @Test
    fun tooLateOrShownAlreadyShowsNothing() {
        val kept = read(answer(listOf("daily", "d", 600, 1)))
        assertTrue(dueNow(kept, null, 10 * minute + REMINDER_LATE_MS + 1, emptySet(), null).isEmpty())
        assertTrue(dueNow(kept, null, 10 * minute, setOf("daily@d"), null).isEmpty())
    }

    @Test
    fun aQuestAddedSinceTheLastAnswerCountsToo() {
        val kept = read(answer(listOf("evening", "e", 600, 1)))
        val now = 10 * minute
        val fresh = read(answer(listOf("evening", "e", 0, 1), listOf("daily", "d", 30, 1)), receivedAt = now)
        assertEquals(listOf("evening", "daily"), dueNow(kept, fresh, now, emptySet(), null).map { it.kind })
    }

    @Test
    fun theBattleResultOnlyForANewAutoBattleOfThatDay() {
        val kept = read(answer(listOf("result", "r", 300, 1)))
        val now = 5 * minute
        fun battle(event: Int, day: String = "2026-12-07") =
            """{"event": $event, "day": "$day", "result": "normal", "hp": 60, "hp_max": 100}"""
        val fought = read(answer(battle = battle(8)), receivedAt = now)   // its entry is gone after the auto battle
        assertEquals("result", dueNow(kept, fought, now, emptySet(), seenBattle = 7).single().kind)
        assertTrue(dueNow(kept, fought, now, emptySet(), seenBattle = 8).isEmpty())       // fought by hand: no new one
        val older = read(answer(battle = battle(8, day = "2026-12-06")), receivedAt = now)
        assertTrue(dueNow(kept, older, now, emptySet(), seenBattle = 7).isEmpty())         // a missed day's
        assertTrue(dueNow(kept, null, now, emptySet(), seenBattle = 7).isEmpty())          // offline: unknown
    }

    @Test
    fun theFirstAnswerOnlyRemembersTheNewestBattle() {
        val a = read(answer(battle = """{"event": 8, "day": "d", "result": "victory", "hp": 1, "hp_max": 1}"""))
        assertEquals(8L, knownBattle(null, a))
        assertEquals(5L, knownBattle(5, a))
        assertEquals(0L, knownBattle(null, read(answer())))
    }

    @Test
    fun shownKeysAreForgottenWhenTheyCantComeAgain() {
        val a = read(answer(listOf("daily", "d", 0, 1), listOf("evening", "e", 3600, 1)))
        val shown = setOf("daily@d", "evening@e", "battle@gone")
        assertEquals(setOf("daily@d", "evening@e"), keepShown(shown, a, now = 0))
        assertEquals(setOf("evening@e"), keepShown(shown, a, now = REMINDER_LATE_MS + 1))
    }

    @Test
    fun tappingLeadsToTheBattleOrToday() {
        assertEquals("battle", reminderJump("result"))
        assertEquals("today", reminderJump("evening"))
        assertTrue(reminderJump("hp") in JUMPS)
    }

    @Test
    fun thePageHearsThatTheAppCanRemind() {
        assertTrue(JSONObject(pageInfo("0.2.0", emptyList(), emptyList())).getBoolean("reminders"))
    }
}
