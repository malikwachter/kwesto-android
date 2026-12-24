package de.kwesto.reminders

import android.content.Context
import android.text.format.DateFormat
import de.kwesto.R
import de.kwesto.data.AutoBattle
import de.kwesto.data.BattleReport
import de.kwesto.data.CalendarDay
import de.kwesto.data.Reminder
import de.kwesto.data.calendarLine
import de.kwesto.widget.bossName
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

// The words of the reminder notifications (Notifications.kt shows them). Pure wording, no Android calls but resources.

/** The calendar's words (data/Calendar.kt CALENDAR_KEYS), short names like the page's festival.<key>. */
private val CALENDAR_WORDS = mapOf(
    "moon_full" to R.string.cal_moon_full, "moon_new" to R.string.cal_moon_new,
    "spring_festival" to R.string.cal_spring_festival, "midsummer" to R.string.cal_midsummer,
    "harvest_festival" to R.string.cal_harvest_festival, "night_of_lights" to R.string.cal_night_of_lights,
    "market" to R.string.cal_market, "resolution" to R.string.cal_resolution, "anniversary" to R.string.cal_anniversary,
)

/** The words of one reminder: [title], [private] (with quest titles) and [public] (numbers only). */
internal class ReminderTexts(private val context: Context, private val r: Reminder, battle: AutoBattle?, calendar: CalendarDay? = null) {
    private val res = context.resources
    private val titles = r.titles.joinToString(", ")
    private fun plural(id: Int, n: Int) = res.getQuantityString(id, n, n)
    private fun day(): String = runCatching {
        val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEdMMM")
        LocalDate.parse(r.day).format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
    }.getOrDefault(r.day)

    val title: String
    val private: String
    val public: String

    init {
        when (r.kind) {
            "daily" -> {
                title = res.getString(R.string.remind_daily_title)
                private = titles
                public = plural(R.plurals.remind_daily_public, r.count)
            }
            "evening" -> {
                title = res.getString(R.string.channel_evening)
                private = plural(R.plurals.remind_evening_text, r.count) +
                    if (r.streak > 0) "\n" + plural(R.plurals.remind_streak_at_risk, r.streak) else ""
                public = private
            }
            "battle" -> {
                title = res.getString(R.string.channel_battle)
                private = res.getString(R.string.remind_battle_text)
                public = private
            }
            "result" -> {
                val report = battle?.report
                title = if (report != null) reportTitle(report) else res.getString(R.string.channel_result)
                private = if (report != null) reportLines(report, battle.hpMax) else when (battle?.result) {
                    "victory" -> res.getString(R.string.remind_result_victory, battle.hp, battle.hpMax)
                    "death" -> res.getString(R.string.remind_result_death)
                    else -> res.getString(R.string.remind_result_normal, battle?.hp ?: 0, battle?.hpMax ?: 0)
                }
                public = private
            }
            "hp" -> {
                title = res.getString(R.string.channel_hp)
                private = res.getString(R.string.remind_hp_text, r.hp, r.hpMax)
                public = private
            }
            "lonely" -> {   // its name is the player's own word: not on the lock screen
                title = res.getString(R.string.channel_lonely)
                public = res.getString(R.string.remind_lonely_text)
                private = if (r.pet != null) res.getString(R.string.remind_lonely_name, r.pet, public) else public
            }
            "due" -> {
                title = res.getString(R.string.remind_due_title, day())
                private = titles
                public = plural(R.plurals.remind_due_public, r.count)
            }
            "milestone" -> {
                title = res.getString(R.string.remind_milestone_title, day())
                public = plural(R.plurals.remind_tasks_missing, r.count)
                private = "$titles\n$public"
            }
            "overdue" -> {
                title = res.getString(R.string.channel_overdue)
                private = titles
                public = plural(R.plurals.remind_overdue_public, r.count)
            }
            "morning" -> {   // "Today: 5 quests, 1 deadline, battle waiting" (parts only when there is something)
                title = res.getString(R.string.channel_morning)
                val parts = listOfNotNull(
                    r.count.takeIf { it > 0 }?.let { plural(R.plurals.remind_morning_quests, it) },
                    r.deadlines.takeIf { it > 0 }?.let { plural(R.plurals.remind_morning_deadlines, it) },
                    if (r.battle) res.getString(R.string.channel_battle) else null,
                )
                // "Vollmond · Wochenmarkt": only on days with something (decided 2026-12-20: names only).
                val calendarText = calendarLine(calendar, r.day).mapNotNull { CALENDAR_WORDS[it]?.let(res::getString) }
                    .joinToString(" · ")
                private = res.getString(R.string.remind_morning_text, parts.joinToString(", ")) +
                    if (calendarText.isEmpty()) "" else "\n$calendarText"
                public = private   // nothing private in it
            }
            "review" -> {   // one line each: done, streak, boss (only what there is)
                val week = r.week
                val rate = r.rate
                title = if (week != null && rate != null) res.getString(R.string.review_title, rate) else res.getString(R.string.channel_review)
                private = if (week != null) listOfNotNull(
                    listOfNotNull(
                        plural(R.plurals.review_quests, week.quests),
                        week.bosses.takeIf { it > 0 }?.let { plural(R.plurals.review_bosses, it) },
                    ).joinToString(" · "),
                    r.streak.takeIf { it > 0 }?.let { plural(R.plurals.remind_review_streak, it) },
                    week.rateBefore?.let { res.getString(R.string.review_before, it) },
                ).joinToString("\n") else listOfNotNull(
                    r.rate?.let { res.getString(R.string.remind_review_rate, it) },
                    r.streak.takeIf { it > 0 }?.let { plural(R.plurals.remind_review_streak, it) },
                    if (r.bossHpMax > 0) res.getString(R.string.remind_review_boss, r.bossHp, r.bossHpMax) else null,
                ).joinToString("\n").ifEmpty { res.getString(R.string.remind_review_empty) }
                public = private
            }
            else -> {   // week_goal
                title = res.getString(R.string.channel_week_goal)
                private = titles
                public = plural(R.plurals.remind_week_goal_public, r.count)
            }
        }
    }

    /** "Laundry Golem defeated!", "Laundry Golem holds out", "Your hero has fallen." or "Lucky Day!" */
    private fun reportTitle(b: BattleReport): String = when {
        b.death != null -> res.getString(R.string.remind_result_death)
        b.lucky -> res.getString(R.string.report_lucky)
        b.defeated -> res.getString(R.string.report_defeated, bossName(context, b.boss))
        else -> res.getString(R.string.report_holds_out, bossName(context, b.boss))
    }

    /**
     * Damage and HP, then only the lines there is something for: a death's cost, or boss, loot and level-up.
     * A Lucky Day says first who won, in the page's words but without the pet's name: that is the player's
     * own word, and this text is on the lock screen too.
     */
    private fun reportLines(b: BattleReport, hpMax: Int): String {
        val damage = res.getString(R.string.report_damage, b.dealt, b.taken)
        val death = b.death
        if (death != null) {
            val cost = listOfNotNull(
                if (death.level < death.levelBefore) res.getString(R.string.report_level_lost, death.levelBefore, death.level) else null,
                death.goldLost.takeIf { it > 0 }?.let { res.getString(R.string.report_gold_lost, it) },
            ).joinToString(", ")
            return listOf(damage, cost).filter { it.isNotEmpty() }.joinToString("\n")
        }
        val loot = listOfNotNull(
            b.xp.takeIf { it > 0 }?.let { res.getString(R.string.report_xp, it) },
            b.gold.takeIf { it > 0 }?.let { res.getString(R.string.report_gold, it) },
            b.items.takeIf { it > 0 }?.let { plural(R.plurals.report_items, it) },
        ).joinToString(", ")
        return listOfNotNull(
            if (b.lucky) res.getString(R.string.report_lucky_pet) else null,
            if (b.lucky) res.getString(R.string.report_defeated, bossName(context, b.boss)) else null,
            damage + " · " + res.getString(R.string.report_hp, b.hp, hpMax),
            if (b.defeated) null else res.getString(R.string.remind_review_boss, b.bossHp, b.bossHpMax),
            loot.takeIf { it.isNotEmpty() }?.let { res.getString(R.string.report_loot, it) },
            b.level?.let { res.getString(R.string.report_level_up, it) },
        ).joinToString("\n")
    }
}
