package de.kwesto

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import de.kwesto.reminders.ReminderReceiver
import de.kwesto.reminders.Reminding
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The whole way of a reminder: the server's answer, the alarm, the notification Android really has. */
@RunWith(AndroidJUnit4::class)
class NotificationsTest : DeviceTest() {
    private val manager = context.getSystemService(NotificationManager::class.java)

    /** Asks the server for the plan, then lets the alarm go off. [then]: its answer by that time. */
    private fun remind(plan: String, then: String = plan) {
        logInQuietly()
        server.widget = plan
        runBlocking { assertTrue(Reminding.refresh(context)) }
        server.widget = then
        context.sendBroadcast(Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_ALARM))
    }

    private fun shown(kind: String): Notification = waitFor("the notification \"$kind\"") {
        manager.activeNotifications.firstOrNull { it.notification.channelId == "remind_$kind" }?.notification
    }

    private val Notification.title get() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private val Notification.words get() = extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString()

    private fun assertSays(words: String, vararg parts: String) =
        parts.forEach { assertTrue("\"$it\" is missing in \"$words\"", it in words) }

    @Test
    fun aDailyHidesItsTitleOnTheLockScreenAndCanBeCheckedOff() {
        remind("""{"last_auto_battle": null, "reminders": [{"kind": "daily", "day": "2026-12-23", "at": "08:00", "in": 30,
            "until": 36000, "count": 1, "titles": ["Read a book"], "check": 7}]}""")
        val daily = shown("daily")
        assertEquals(text(R.string.remind_daily_title), daily.title)
        assertSays(daily.words, "Read a book")
        val public = daily.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertFalse("The locked phone shows the quest's title: \"$public\"", "Read a book" in public)

        daily.actions.first { it.title == text(R.string.remind_button_done) }.actionIntent.send()
        val sent = waitFor("the check at the server") { server.asked("POST /api/quests/7/check") }
        assertSays(sent.body, "2026-12-23")
        waitFor("the notification to go") { manager.activeNotifications.none { it.notification.channelId == "remind_daily" }.takeIf { it } }
    }

    @Test
    fun theLonelyPetHidesItsNameOnTheLockScreen() {
        remind("""{"last_auto_battle": null, "reminders": [{"kind": "lonely", "day": "2026-12-23", "at": "08:00", "in": 30,
            "until": 36000, "count": 1, "titles": [], "info": {"name": "Pip", "species": "fox"}}]}""")
        val lonely = shown("lonely")
        assertEquals(text(R.string.channel_lonely), lonely.title)
        assertSays(lonely.words, "Pip", text(R.string.remind_lonely_text))
        assertEquals(text(R.string.remind_lonely_text), lonely.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
    }

    @Test
    fun theBattleReportTellsWhatHappened() {
        remind(
            plan = """{"last_auto_battle": {"event": 1, "day": "2026-12-21", "result": "normal", "hp": 50, "hp_max": 60},
                "reminders": [{"kind": "result", "day": "2026-12-22", "at": "08:00", "in": 30}]}""",
            then = """{"reminders": [], "last_auto_battle": {"event": 2, "day": "2026-12-22", "result": "victory", "hp": 41, "hp_max": 60,
                "report": {"boss": "laundry_golem", "defeated": true, "boss_hp": 0, "boss_hp_max": 120, "dealt": 37, "taken": 9,
                "hp": 41, "xp": 85, "gold": 23, "items": 1, "level": 12, "death": null}}}""",
        )
        val report = shown("result")
        assertEquals(text(R.string.report_defeated, text(R.string.boss_laundry_golem)), report.title)
        assertSays(
            report.words, text(R.string.report_damage, 37, 9), text(R.string.report_hp, 41, 60),
            text(R.string.report_xp, 85), text(R.string.report_gold, 23), text(R.string.report_level_up, 12),
        )
        assertNotNull("The boss's picture is missing", report.getLargeIcon())
    }

    @Test
    fun aLuckyDaySaysThatThePetWon() {
        remind(
            plan = """{"last_auto_battle": {"event": 1, "day": "2026-12-21", "result": "normal", "hp": 50, "hp_max": 60},
                "reminders": [{"kind": "result", "day": "2026-12-22", "at": "08:00", "in": 30}]}""",
            then = """{"reminders": [], "last_auto_battle": {"event": 2, "day": "2026-12-22", "result": "victory", "hp": 41, "hp_max": 60,
                "report": {"boss": "laundry_golem", "defeated": true, "boss_hp": 0, "boss_hp_max": 120, "dealt": 6, "taken": 9,
                "hp": 41, "xp": 85, "gold": 23, "items": 0, "level": null, "death": null, "lucky": true}}}""",
        )
        val report = shown("result")
        assertEquals(text(R.string.report_lucky), report.title)
        assertSays(
            report.words, text(R.string.report_lucky_pet), text(R.string.report_defeated, text(R.string.boss_laundry_golem)),
            text(R.string.report_damage, 6, 9), text(R.string.report_xp, 85),
        )
    }

    @Test
    fun theWeekReviewTellsTheFinishedWeek() {
        remind("""{"last_auto_battle": null, "reminders": [{"kind": "review", "day": "2026-12-21", "at": "09:00", "in": 30,
            "info": {"rate": 82, "streak": 12, "quests": 41, "bosses": 3, "rate_before": 74}}]}""")
        val review = shown("review")
        assertEquals(text(R.string.review_title, 82), review.title)
        assertSays(
            review.words, context.resources.getQuantityString(R.plurals.review_quests, 41, 41),
            context.resources.getQuantityString(R.plurals.review_bosses, 3, 3), text(R.string.review_before, 74),
        )
    }
}
