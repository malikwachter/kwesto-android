package de.kwesto.data

import org.json.JSONObject

/**
 * New badges the player hasn't heard of yet (`badges` in `GET /api/widget`, servers from v0.9 on).
 * The server keeps a marker per account: the page toasts them, or the app shows a notification, and
 * then says "seen" (`POST /api/badges/seen` with [BadgeNews.steps]). So each badge comes once, on
 * one device only, also for badges from the day change without a battle.
 */

/** One badge: [key] like "boss", [step] the number in its name, [tier] 0–5 for the seal's look. */
data class NewBadge(val key: String, val step: Int, val day: String, val tier: Int)

/**
 * [steps]: how far the marker may move once shown (the server's count, not the list's length).
 * [count]: how many are new in all; [new]: the newest of them (at most five), newest first.
 */
data class BadgeNews(val steps: Int, val count: Int, val new: List<NewBadge>)

fun parseBadgeNews(json: JSONObject): BadgeNews? {
    val list = json.optJSONArray("new") ?: return null
    val badges = List(list.length()) { list.getJSONObject(it) }.map {
        NewBadge(it.getString("key"), it.optInt("step"), it.optString("day"), it.optInt("tier"))
    }
    if (badges.isEmpty()) return null
    return BadgeNews(json.getInt("steps"), maxOf(json.optInt("count"), badges.size), badges)
}

/** The seal a summary shows: the highest tier, the newest on a tie (the list is newest first). */
fun topBadge(news: BadgeNews): NewBadge = news.new.maxBy { it.tier }   // maxBy keeps the first on a tie
