package de.kwesto.data

import org.json.JSONObject

/**
 * The reward the player saves for ("Save for this" in the page's shop): `goal` in `GET /api/widget`,
 * servers from 0.10 on, null without one. The app only tells when the gold is enough (a notification,
 * reminders/Notifications.kt goal); the server's wait estimate stays in the page's shop.
 */
data class GoalReward(val id: Long, val title: String, val cost: Int, val gold: Int)

/** Missing or odd: no goal, so nothing is ever announced from a broken answer. */
internal fun parseGoal(json: JSONObject?): GoalReward? {
    if (json == null || !json.has("id") || !json.has("cost")) return null
    return GoalReward(json.getLong("id"), json.optString("title"), json.getInt("cost"), json.optInt("gold"))
}

/**
 * What to do with the goal in a fresh answer. [notified]: the goal the app last told about (kept).
 * Told once when the gold reaches the price. If the gold drops below it again (bought, a debt) or the
 * goal goes, the app may tell again next time it is reached: [GoalStep.keep] is what to keep then.
 */
data class GoalStep(val show: Boolean, val keep: Long?)

/** [quiet]: the game is in front, its shop shows the gold itself: counts as told, no notification. */
fun goalStep(goal: GoalReward?, notified: Long?, quiet: Boolean = false): GoalStep = when {
    goal == null -> GoalStep(false, null)
    goal.gold < goal.cost -> GoalStep(false, null)
    notified == goal.id -> GoalStep(false, notified)
    else -> GoalStep(!quiet, goal.id)
}
