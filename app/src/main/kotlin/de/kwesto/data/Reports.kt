package de.kwesto.data

import org.json.JSONObject

/**
 * What the newest auto battle brought, for the notification "battle result" (draft P, decided
 * 2026-12-22): damage, loot, level-up, or what a death cost. The server froze the numbers when the
 * battle ended, so they stay right however late the app asks. An older server sends no report: then
 * the notification keeps its one line.
 */
data class BattleReport(
    val boss: String, val defeated: Boolean, val bossHp: Int, val bossHpMax: Int,
    val dealt: Int, val taken: Int, val hp: Int,
    /** Gained in this battle, 0 = nothing. [items]: only how many, the app has no names for them. */
    val xp: Int = 0, val gold: Int = 0, val items: Int = 0,
    /** The new level, if this battle brought one. */
    val level: Int? = null,
    val death: BattleDeath? = null,
    /** A Lucky Day: nothing done all day, and the pet beat the boss alone (servers from 0.14 on). */
    val lucky: Boolean = false,
) {
    /** The picture beside the text (ui/theme): the boss, or the hero when it fell. */
    val picture: String get() = if (death != null) "hero" else bossSprite(boss)
}

/** The hero fell: the level before and after (the same on level 1) and the gold lost. */
data class BattleDeath(val levelBefore: Int, val level: Int, val goldLost: Int)

/**
 * The week just finished, for the week review on the new week's first morning (draft V2). [rateBefore]:
 * percent done of the week before, null without a complete one. Percent done and streak are the
 * reminder's own ([Reminder.rate], [Reminder.streak]), as from older servers.
 */
data class WeekReview(val quests: Int, val bosses: Int, val rateBefore: Int?)

/** The report in `last_auto_battle`. Missing or not readable: null, so the one-line result still shows. */
fun parseBattleReport(json: JSONObject?): BattleReport? = json?.runCatching {
    BattleReport(
        boss = getString("boss"), defeated = getBoolean("defeated"),
        bossHp = getInt("boss_hp"), bossHpMax = getInt("boss_hp_max"),
        dealt = getInt("dealt"), taken = getInt("taken"), hp = getInt("hp"),
        xp = optInt("xp"), gold = optInt("gold"), items = optInt("items"),
        level = intOrNull("level"),
        death = optJSONObject("death")?.let { BattleDeath(it.getInt("level_before"), it.getInt("level"), it.optInt("gold_lost")) },
        lucky = optBoolean("lucky", false),
    )
}?.getOrNull()

/** The finished week in a review's `info`. Older servers review the running week and send no `bosses`: null. */
fun parseWeekReview(info: JSONObject): WeekReview? =
    if (info.has("bosses")) WeekReview(info.optInt("quests"), info.optInt("bosses"), info.intOrNull("rate_before")) else null
