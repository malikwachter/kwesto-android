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
        assertTrue(read(answer(listOf("someday", "x", 60, 1))).reminders.isEmpty())   // a later app version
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

    /** A reminder with the buttons' fields, read like the server's answer. */
    private fun withButtons(kind: String, until: String, check: String) = read(
        """{"reminders": [{"kind": "$kind", "day": "2026-12-07", "at": "a", "in": 0, "count": 1,
            "titles": ["Walk"], "until": $until, "check": $check, "info": {}}], "last_auto_battle": null}""",
        receivedAt = 1_000,
    ).reminders.single()

    @Test
    fun readsCheckAndUntilAndOldServersWithoutThem() {
        val r = withButtons("daily", until = "3600", check = "7")
        assertEquals(7L, r.check)
        assertEquals(1_000 + 3_600_000L, r.until)   // counts from receiving, like "in"
        val old = read(answer(listOf("daily", "d", 0, 1))).reminders.single()   // a server without them
        assertEquals(null to null, old.check to old.until)
        assertEquals(emptyList<Int>(), laterChoices(old, now = 0))   // no end known: no "later"
    }

    @Test
    fun laterOnlyBeforeTheEnd() {
        val battle = withButtons("battle", until = "7200", check = "null")   // the deadline in 2 hours
        assertEquals(listOf(15, 60), laterChoices(battle, now = 1_000))   // 3 hours would be after it
        assertEquals(emptyList<Int>(), laterChoices(battle, now = 1_000 + 7_200_000L))
        assertEquals(emptyList<Int>(), laterChoices(withButtons("result", "7200", "null"), now = 1_000))   // news
    }

    @Test
    fun thePutOffReminderComesOnceMoreAndGoesAtItsEnd() {
        val daily = withButtons("daily", until = "7200", check = "7")
        val later = putOff(daily, now = 0, minutes = 15)
        assertTrue(later.later && later.key != daily.key)   // its own key: the first one counts as shown
        assertEquals(15 * minute, nextAlarm(read(answer()), now = 0, later = listOf(later)))
        assertEquals(emptyList<Reminder>() to listOf(later), laterDue(listOf(later), now = 0))   // still waits
        assertEquals(listOf(later) to emptyList<Reminder>(), laterDue(listOf(later), now = 15 * minute))
        val ended = putOff(daily, now = 0, minutes = 180)   // after its end (the app wouldn't offer it)
        assertEquals(emptyList<Reminder>() to emptyList<Reminder>(), laterDue(listOf(ended), now = 180 * minute))
    }

    @Test
    fun keptAsTextAndBack() {
        val r = putOff(withButtons("daily", until = "7200", check = "7"), now = 5, minutes = 60)
        assertEquals(r, reminderFromJson(reminderToJson(r)))
        assertNull(reminderFromJson("{}"))
    }

    @Test
    fun theButtonDependsOnWhatTheServerAllows() {
        assertEquals(ReminderButton.DONE, reminderButton(withButtons("daily", "0", "7")))
        assertEquals(ReminderButton.OPEN, reminderButton(withButtons("due", "0", "null")))   // a project
        assertEquals(ReminderButton.FIGHT, reminderButton(withButtons("battle", "0", "null")))
    }

    /** One entry with its own "info", and the lasting count. */
    private fun withInfo(kind: String, info: String, sticky: String = "null") = read(
        """{"reminders": [{"kind": "$kind", "day": "2026-12-07", "at": "a", "in": 60, "until": 86400,
            "count": 5, "titles": [], "check": null, "info": $info}], "last_auto_battle": null, "sticky": $sticky}""",
    )

    @Test
    fun readsTheMorningOverviewAndTheWeekReview() {
        val morning = withInfo("morning", """{"deadlines": 1, "battle": true}""").reminders.single()
        assertEquals(Triple(5, 1, true), Triple(morning.count, morning.deadlines, morning.battle))
        assertEquals(LATER_MINUTES, laterChoices(morning, now = 0))   // the day is still long
        val review = withInfo("review", """{"rate": 80, "streak": 6, "boss": {"key": "x", "hp": 120, "hp_max": 300}}""")
            .reminders.single()
        assertEquals(listOf(80, 6, 120, 300), listOf(review.rate, review.streak, review.bossHp, review.bossHpMax))
        assertEquals(emptyList<Int>(), laterChoices(review, now = 0))   // news: nothing to do later
        val quiet = withInfo("review", """{"rate": null, "streak": 0, "boss": null}""").reminders.single()
        assertEquals(listOf(null, 0), listOf(quiet.rate, quiet.bossHpMax))   // no day settled yet, no boss
        assertEquals(review, reminderFromJson(reminderToJson(review)))
        assertEquals(morning, reminderFromJson(reminderToJson(morning)))
    }

    @Test
    fun theLastingCountAndTheDayChange() {
        val a = withInfo("daily", "{}", sticky = """{"count": 3, "until": 600}""")
        assertEquals(60_000L, nextAlarm(a, now = 0))
        assertEquals(600_000L, nextAlarm(a, now = 60_000))   // the day change wakes the app too
        assertEquals(3, stickyView(a, now = 0)!!.sticky.count)
        assertNull(stickyView(a, now = 600_000))   // a new day, no new answer: yesterday's list is wrong
        val old = withInfo("daily", "{}", sticky = """{"count": 3}""")   // server without "until"
        assertEquals(StickyMood.OPEN, stickyView(old, now = 999_999_999)!!.mood)
        assertNull(nextAlarm(old, now = 60_000))
        assertNull(stickyView(withInfo("daily", "{}"), now = 0))   // switched off
        assertNull(stickyView(null, now = 0))
        assertNull(stickyView(withInfo("daily", "{}", sticky = """{"count": 0}"""), now = 0))   // old server, none open: gone
    }

    /** "right now" as the server 0.8 sends it: Mon 8:00, day change in 20 h. */
    private val rightNow = withInfo(
        "daily", "{}",
        sticky = """{"count": 4, "day": "2026-12-07", "until": 72000, "more": 1, "promote": true,
            "items": [{"id": 1, "title": "Pills", "kind": "daily", "weight": 2, "group": "overdue", "reason": "time",
                       "in": -3600, "days": null, "check": 1},
                      {"id": 2, "title": "Tax", "kind": "todo", "weight": 3, "group": "overdue", "reason": "deadline",
                       "in": null, "days": 2, "check": 2},
                      {"id": 3, "title": "Walk", "kind": "daily", "weight": 2, "group": "time", "reason": "time",
                       "in": 1800, "days": null, "check": 3}],
            "next": {"id": 4, "title": "Teeth", "kind": "daily", "weight": 1, "group": null, "reason": "time",
                     "in": 46800, "days": null, "check": 4},
            "battle": {"day": "2026-12-06", "until": 7200}, "done": null}""",
    )

    @Test
    fun readsRightNowWithItsGroupsAndTimes() {
        val s = rightNow.sticky!!
        assertEquals(listOf("Pills", "Tax", "Walk"), s.items.map { it.title })
        assertEquals(StickyItem(2, "Tax", "overdue", "deadline", days = 2, check = 2), s.items[1])
        assertEquals(listOf(-3_600_000L, null, 1_800_000L), s.items.map { it.time })
        assertEquals(Triple(1, 46_800_000L, 7_200_000L), Triple(s.more, s.next!!.time, s.battleUntil))
        assertTrue(s.promote)
        assertEquals("2026-12-07", s.day)   // the window checks off on this day only
        assertNull(withInfo("daily", "{}", sticky = """{"count": 3, "until": 600}""").sticky!!.day)   // older server
    }

    @Test
    fun countsDownWithinTheHourAndTheBattleGoesAtItsDeadline() {
        val view = stickyView(rightNow, now = 0)!!
        assertEquals(Pair(StickyMood.OPEN, 1_800_000L), Pair(view.mood, view.countdown))   // Walk in 30 min
        assertEquals(7_200_000L, view.battleUntil)
        assertNull(stickyView(rightNow, now = 1_900_000)!!.countdown)   // Walk is due now, the battle is 1.5 h away
        assertNull(stickyView(rightNow, now = 7_200_000)!!.battleUntil)   // fought or over: no row, no "Fight"
    }

    @Test
    fun wakesAtTheShownTimesAnHourBeforeAndWhenTheNextComesNear() {
        val at = generateSequence(0L) { nextAlarm(rightNow, it) }.drop(1).toList()
        // The daily reminder (1 min), Walk (30 min), the battle's countdown (1 h) and deadline (2 h),
        // Teeth enters the window (13 h - 3 h), the day change.
        assertEquals(listOf(60_000L, 1_800_000L, 3_600_000L, 7_200_000L, 36_000_000L, 72_000_000L), at)
    }

    @Test
    fun theDayBarRunsFromDayChangeToDayChange() {
        val bar = dayBar(stickyView(rightNow, now = 0)!!, now = 0)!!
        assertEquals(Pair(24 * 60, 4 * 60), Pair(bar.length, bar.now))   // the day began at 4:00, now is 8:00
        assertEquals(listOf(BarPoint(3 * 60, true), BarPoint(4 * 60 + 30, false), BarPoint(17 * 60, false)), bar.points)
    }

    /** The day without open quests: [done] as the server sends it. */
    private fun doneDay(done: String, battle: String = "null") = stickyView(
        withInfo("daily", "{}", sticky = """{"count": 0, "until": 72000, "items": [], "more": 0, "next": null,
            "battle": $battle, "done": $done}"""),
        now = 0,
    )

    @Test
    fun celebratesOnlyAllDoneElsePlain() {
        val all = doneDay("""{"quests": 6, "of": 6, "xp": 120, "gold": 30, "taps": 2, "streak": 12, "perfect": true,
            "boss": {"hp": 80, "hp_max": 300}, "closed": false}""")!!
        assertEquals(StickyMood.CELEBRATE, all.mood)
        assertEquals(DayDone(6, 6, 120, 30, 2, 12, true, 80, 300, false), all.sticky.done)
        assertEquals(DayBar(24 * 60, 24 * 60, emptyList()), dayBar(all, now = 0))   // the whole bar green
        val closed = """{"quests": 4, "of": 6, "xp": 0, "gold": 0, "taps": 0, "streak": 0, "perfect": false, "boss": null, "closed": true}"""
        assertEquals(StickyMood.CLOSED, doneDay(closed)!!.mood)
        val nothing = """{"quests": 0, "of": 0, "xp": 0, "gold": 0, "taps": 0, "streak": 3, "perfect": true, "boss": null, "closed": false}"""
        assertEquals(StickyMood.EMPTY, doneDay(nothing)!!.mood)   // 0 of 0 is nothing to celebrate
        assertNull(doneDay("null"))   // a pause day
        assertEquals(StickyMood.EMPTY, doneDay("null", battle = """{"day": "x", "until": 600}""")!!.mood)   // … but the battle waits
    }

    @Test
    fun thePageHearsWhatTheAppCanDo() {
        assertTrue(JSONObject(pageInfo("0.2.0", emptyList(), emptyList())).getBoolean("reminders"))
        assertTrue(JSONObject(pageInfo("0.2.0", emptyList(), emptyList(), promote = true)).getBoolean("promote"))
        assertTrue(JSONObject(pageInfo("0.3.0", emptyList(), emptyList())).getBoolean("share_badge"))   // "Share" under a badge
    }
}
