package de.kwesto.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GoalRewardTest {
    private fun answer(goal: String?) =
        parseReminders("""{"reminders": [], ${if (goal == null) "" else "\"goal\": $goal"}}""", receivedAt = 0)!!

    @Test
    fun readsTheServersGoal() {
        val goal = answer(
            """{"id": 4, "title": "Kinoabend", "cost": 200, "gold": 128, "days_estimate": 3, "rough": false, "never": false}""",
        ).goal
        assertEquals(GoalReward(4, "Kinoabend", 200, 128), goal)
    }

    @Test
    fun noGoalOrAnOlderServerOrAnOddOne() {
        assertNull(answer("null").goal)
        assertNull(answer(null).goal)   // before 0.10: no field at all
        assertNull(answer("""{"title": "no id"}""").goal)
    }

    private val goal = GoalReward(4, "Kinoabend", 200, 128)

    @Test
    fun toldOnceWhenTheGoldIsEnough() {
        assertEquals(GoalStep(false, null), goalStep(goal, null))   // still saving
        assertEquals(GoalStep(true, 4), goalStep(goal.copy(gold = 200), null))   // exactly the price is enough
        assertEquals(GoalStep(false, 4), goalStep(goal.copy(gold = 250), 4))   // told already
    }

    @Test
    fun quietWhileTheGameIsInFront() {
        assertEquals(GoalStep(false, 4), goalStep(goal.copy(gold = 200), null, quiet = true))   // counts as told
    }

    @Test
    fun toldAgainAfterTheGoldDroppedOrTheGoalChanged() {
        assertEquals(GoalStep(false, null), goalStep(goal, 4))   // bought it or lost gold: may come again
        assertEquals(GoalStep(true, 9), goalStep(GoalReward(9, "Buch", 50, 60), 4))   // a new goal, already enough
        assertEquals(GoalStep(false, null), goalStep(GoalReward(9, "Buch", 500, 60), 4))   // another goal, not reached yet
        assertEquals(GoalStep(false, null), goalStep(null, 4))   // no goal any more
    }
}
