package de.kwesto.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import de.kwesto.BuildConfig
import de.kwesto.data.AccountSettings
import de.kwesto.data.CheckOff
import de.kwesto.data.CheckOffAnswer
import de.kwesto.data.KeptReminders
import de.kwesto.data.KwestoServer
import de.kwesto.data.PET_PLEASED_MS
import de.kwesto.data.Reminder
import de.kwesto.data.ReminderAnswer
import de.kwesto.data.ReminderFetch
import de.kwesto.data.Settings
import de.kwesto.data.dayClock
import de.kwesto.data.dueNow
import de.kwesto.data.encounterStep
import de.kwesto.data.gameOf
import de.kwesto.data.gameReplaced
import de.kwesto.data.goalStep
import de.kwesto.data.keepShown
import de.kwesto.data.knownBattle
import de.kwesto.data.laterDue
import de.kwesto.data.nextAlarm
import de.kwesto.data.parseReminders
import de.kwesto.data.stickyView
import de.kwesto.data.streakLit
import de.kwesto.data.streakNow
import de.kwesto.data.wishCameTrue
import de.kwesto.data.xpRose
import de.kwesto.ui.web.SessionCookie
import de.kwesto.ui.web.appUserAgent
import de.kwesto.widget.BossWidget
import de.kwesto.widget.HabitWidgets
import de.kwesto.widget.HeroWidget
import de.kwesto.widget.PetWidget
import de.kwesto.widget.ProjectWidget
import de.kwesto.widget.RightNowWidget
import de.kwesto.widget.StageWidget
import de.kwesto.widget.StreakWidget
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/**
 * The reminders' moving parts, in one place (the rules of "when" are in data/Reminders.kt):
 * - [start]: logged in, the game shows. WorkManager asks the server every few hours from now on,
 *   also when the app is closed (only with a network), and survives a restart of the phone.
 * - [refresh]: ask the server, keep the answer, set the one alarm for its next time.
 * - [alarm]: the alarm went off (ReminderReceiver): ask again, show what is still true, next alarm.
 * - [stop]: logged out (or the server has no reminders): nothing kept, no alarm, no asking.
 * - [switchTo]: another account plays: the old one's notifications and alarm go, its plan is kept.
 *
 * All of it is about the active account. Each piece of work gets that account's [AccountSettings] once and
 * keeps it; what it found out is shown only if the account is still the active one by then ([showing]).
 */
object Reminding {
    private const val WORK = "reminders"
    private const val HOURS_BETWEEN = 3L   // the server looks 36 hours ahead: plenty of room for a missed one
    private const val ALARM_WAIT = 6_000L  // an alarm's receiver has 10 seconds in all
    internal const val WORK_SOON = "reminders-soon"
    private const val WINDOW = 10 * 60_000L   // without exact alarms; Android makes shorter windows 10 minutes anyway
    private const val SEEN_WAIT = 3_000L   // "seen" after the badge notification, still inside the alarm's 10 seconds

    /**
     * Is the game in front right now (GameScreen sets it)? Then the page shows new badges itself as
     * toasts and the app stays quiet. Only in memory: a closed app is never "in front".
     */
    @Volatile
    var gameInFront = false

    /** Showing something for the active account and switching to another one take turns: never half of both. */
    private val showing = Mutex()

    /** Runs [show] if [settings]' account is still the active one, and holds a switch back until it is done. */
    private suspend fun ifActive(context: Context, settings: AccountSettings, show: suspend () -> Unit) = showing.withLock {
        if (Settings(context).isActive(settings)) show() else debug("another account plays now: not shown")
    }

    /**
     * [change] makes another account the active one. Before it the old one's notifications and alarm go, after
     * it the widgets draw the new one's. What the old one has planned and what waits for it stays in its file.
     */
    suspend fun switchTo(context: Context, change: suspend () -> Unit) {
        showing.withLock {
            debug("another account: notifications and alarm of the last one go")
            alarms(context).cancel(alarmIntent(context))
            Notifications.cancelAll(context)
            HabitWidgets.forgetMarks()
            change()
            redrawWidgets(context, freshList = true)
        }
        replan(context)
    }

    fun start(context: Context) {
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(HOURS_BETWEEN, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        // KEEP: a second start (every time the game shows) doesn't move the plan.
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /**
     * Ask once soon: after the phone started again, or when the player leaves or opens the app (the
     * periodic work may be hours away). REPLACE: asked again and again, it still runs only once.
     * [wait]: not before that many milliseconds.
     */
    fun soon(context: Context, wait: Long = 0) {
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(wait, TimeUnit.MILLISECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_SOON, ExistingWorkPolicy.REPLACE, request)
    }

    /**
     * May the app set exact alarms? Android 12+ asks the player ("Alarms & reminders"), before that
     * every app may. Without it a reminder comes up to [WINDOW] late.
     */
    fun exactAllowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms(context).canScheduleExactAlarms()

    suspend fun stop(context: Context, settings: AccountSettings) {
        debug("stop: no reminders, plan and alarm removed")
        ifActive(context, settings) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK)
            alarms(context).cancel(alarmIntent(context))
            Notices.encounterGone(context)
            Notifications.sticky(context, null, 0)
        }
        settings.saveReminders(settings.loadReminders().copy(text = null, shown = emptySet()))
        settings.editLater { emptyList() }
        settings.saveGoalNotified(null)
        settings.saveEncounterNotified(null)
        settings.savePetPleased(0)
        redrawWidgets(context, freshList = true)   // logged out: the widgets show "Open the game"
    }

    /**
     * All home screen widgets draw again from the kept answer: call it after saving a new one. Glance
     * follows the saved answer only while a widget's session runs, which ends soon after drawing.
     * [freshList]: a new list came, the "right now" widget forgets its own marks.
     */
    private suspend fun redrawWidgets(context: Context, freshList: Boolean) {
        if (freshList) RightNowWidget.freshList(context) else RightNowWidget.redraw(context)
        HeroWidget.redraw(context)
        PetWidget.redraw(context)
        StageWidget.redraw(context)
        BossWidget.redraw(context)
        StreakWidget.redraw(context)
        ProjectWidget.redraw(context)
        HabitWidgets.redraw(context, freshList)
    }

    /** XP went up since the [last] answer (a quest, a beaten boss …): the widget "pet" is pleased for a while. */
    private suspend fun petPleased(settings: AccountSettings, last: ReminderAnswer?, answer: ReminderAnswer, now: Long) {
        // Another game or account may have more XP too: nothing was earned there.
        if (last?.game == answer.game && xpRose(last?.hero, answer.hero)) settings.savePetPleased(now + PET_PLEASED_MS)
    }

    /** For what takes a while and nobody should wait for, e.g. the window "right now" with its badge. */
    private val aside = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** The pet's wish came true: it hops once in every widget with it, as after a tap (M1). */
    private fun petThanks(context: Context) {
        val app = context.applicationContext
        debug("the pet's wish came true: it hops")
        // A widget taken away meanwhile must not crash the app.
        aside.launch { runCatching { if (PetWidget.placed(app)) PetWidget.hop(app) } }
        aside.launch { runCatching { if (StageWidget.placed(app)) StageWidget.hop(app) } }
    }

    /** The lasting notification was swiped away: shown again from the kept answer (no server, at once). */
    suspend fun stickyAgain(context: Context) {
        debug("lasting notification swiped away: shown again")
        val now = System.currentTimeMillis()
        Notifications.sticky(context, stickyView(Settings(context).loadReminders().answer, now), now)
    }

    /** "Later" (LaterActivity): the reminder once more in [minutes], with the alarm moved if it is sooner. */
    suspend fun putOff(context: Context, settings: AccountSettings, reminder: Reminder, minutes: Int) {
        val now = System.currentTimeMillis()
        settings.editLater { list -> list.filter { it.key != reminder.key } + de.kwesto.data.putOff(reminder, now, minutes) }
        debug("later: ${reminder.kind} in $minutes min")
        ifActive(context, settings) { planAll(context, settings, now) }
    }

    /**
     * "Done" (ReminderReceiver): checks the quest off at the server. Done: the notification goes and
     * the plan is asked again (the evening's count changes). Else the notification says it didn't work.
     * [account]: whose notification it was. If another one plays by now, nothing is ticked.
     */
    suspend fun checkOff(context: Context, account: Int, reminder: Reminder) {
        val quest = reminder.check ?: return
        val settings = Settings(context).active()
        if (settings.account?.id != account) return Notifications.cancel(context, reminder)
        val result = ask(context, settings, quest, reminder.day).result
        debug("done button: $result")
        if (result == CheckOff.DONE || result == CheckOff.QUEUED) {
            Notifications.cancel(context, reminder)
            if (result == CheckOff.DONE) soon(context)
        } else {
            Notifications.showFailed(context, reminder, dayOver = result == CheckOff.DAY_OVER)
        }
    }

    /**
     * The window "right now" (RightNowActivity) checks a quest off on the list's game [day]. Done: the
     * server is asked again at once, so the notification and the window show what comes next.
     * [refresh] = false: the home screen widget asks again itself, after its badge "+12 XP".
     * [settings]: the account whose list it is.
     */
    suspend fun checkFromWindow(context: Context, settings: AccountSettings, quest: Long, day: String?, refresh: Boolean = true): CheckOffAnswer {
        val answer = ask(context, settings, quest, day)
        debug("window check: ${answer.result}")
        if (refresh && (answer.result == CheckOff.DONE || answer.result == CheckOff.DAY_OVER)) refresh(context)   // day over: the new day's list
        return answer
    }

    /**
     * Checks [quest] off at the server. Any error on the way counts as "failed". No server at all: the
     * tick waits for it (QUEUED, data/CheckQueue.kt), if [day] is the game day now; else "day over".
     */
    private suspend fun ask(context: Context, settings: AccountSettings, quest: Long, day: String?): CheckOffAnswer {
        val answer = try {
            val account = settings.account
            val cookie = account?.let { SessionCookie.header(it) }
            if (account == null || cookie == null) CheckOffAnswer(CheckOff.FAILED)
            else KwestoServer(appUserAgent(context)).checkOff(account.origin, cookie, quest, day)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            CheckOffAnswer(CheckOff.FAILED)
        }
        if (answer.result != CheckOff.OFFLINE) return answer
        if (day == null) return CheckOffAnswer(CheckOff.FAILED)   // a server before game days: can't wait
        return CheckOffAnswer(if (CheckQueueing.add(context, settings, quest, day) == null) CheckOff.QUEUED else CheckOff.DAY_OVER)
    }

    /** The one alarm for the next time: in the kept answer or put off. */
    private suspend fun planAll(context: Context, settings: AccountSettings, now: Long) {
        val kept = settings.loadReminders()
        plan(context, nextAlarm(kept.answer ?: ReminderAnswer(emptyList(), null), now, kept.later, BossWidget.placed(context)))
    }

    /** Asks the server. Returns false if there are no reminders to plan (logged out, old server). */
    suspend fun refresh(context: Context): Boolean {
        val settings = Settings(context).active()
        return when (val fetch = fetch(context, settings)) {
            is ReminderFetch.Ok -> {
                val now = System.currentTimeMillis()
                val answer = parseReminders(fetch.text, now) ?: return true.also { debug("answer unreadable") }
                debug("plan: " + answer.reminders.joinToString(", ") { "${it.kind} ${clock(it.time)}" }.ifEmpty { "nothing" })
                val kept = settings.loadReminders()
                petPleased(settings, kept.answer, answer, now)
                dayClock(fetch.text, now)?.let { settings.saveServerDay(it.day) }   // offline ticks: no earlier day after this
                settings.saveReminders(
                    KeptReminders(fetch.text, now, keepShown(kept.shown, answer, now), knownBattle(kept.seenBattle, answer), bossAsked = fetch.bossAsked),
                )
                ifActive(context, settings) {
                    plan(context, nextAlarm(answer, now, kept.later, BossWidget.placed(context)))
                    Notifications.sticky(context, stickyView(answer, now), now)
                    redrawWidgets(context, freshList = true)   // an encounter answered, a pause day …
                    newBadges(context, settings, answer)
                    goalReached(context, settings, answer)
                    encounterWaits(context, settings, answer)
                    if (kept.answer?.game == answer.game && wishCameTrue(kept.answer?.hero, answer.hero)) petThanks(context)
                    // The same game, and today counts since the last answer: the streak's flame flares up.
                    if (kept.answer?.game == answer.game && streakLit(streakNow(kept, now), streakNow(settings.loadReminders(), now))) {
                        aside.launch { runCatching { StreakWidget.flare(context.applicationContext) } }
                    }
                }
                true
            }
            ReminderFetch.LoggedOut, ReminderFetch.Unsupported -> {
                stop(context, settings)
                false
            }
            ReminderFetch.Failed -> true   // keep the plan as it is, WorkManager tries again later
        }
    }

    /**
     * Another game than last time (an import, a new game; data/HabitWidget.kt gameReplaced): what the
     * phone keeps by quest id goes, before a widget can tap or a queue can send the wrong quest.
     */
    private suspend fun gameSeen(context: Context, settings: AccountSettings, game: String?) {
        if (game == null) return
        if (gameReplaced(settings.game(), game)) forgetGame(context, settings)
        settings.saveGame(game)
    }

    /** What the phone keeps by quest id, gone: the habit widgets' choices, the waiting ticks and taps. */
    internal suspend fun forgetGame(context: Context, settings: AccountSettings) {
        debug("another game: the habit widgets' choices and the waiting ticks and taps go")
        settings.editQueue { emptyList() }
        settings.editTaps { emptyList() }
        settings.saveTapRefused(null)
        settings.account?.let {
            HabitWidgets.forgetChoices(context, it.id)
            ProjectWidget.forgetChoices(context, it.id)
        }
    }

    /** The alarm went off: what is still true now is shown, then the alarm for the next time. */
    suspend fun alarm(context: Context) {
        val settings = Settings(context).active()
        val account = settings.account?.id ?: return
        val kept = settings.loadReminders()
        val now = System.currentTimeMillis()
        settings.countDayNow(kept, now)   // e.g. the alarm at the day change: offline ticks no longer go before it
        // Put off by the player: shown as they are, the player chose them (see laterDue).
        var laterNow = emptyList<Reminder>()
        settings.editLater { list -> laterDue(list, now).also { laterNow = it.first }.second }
        ifActive(context, settings) { laterNow.forEach { Notifications.show(context, account, it, null) } }
        val keptAnswer = kept.answer ?: return ifActive(context, settings) { planAll(context, settings, now) }
        // A hanging server (or a slow name lookup) must not cost the notification and the next alarm:
        // after ALARM_WAIT the app goes on with what it has, the late answer is dropped.
        val asking = CoroutineScope(Dispatchers.IO).async { fetch(context, settings) }
        val fetch = withTimeoutOrNull(ALARM_WAIT) { asking.await() } ?: ReminderFetch.Failed
        if (fetch == ReminderFetch.LoggedOut || fetch == ReminderFetch.Unsupported) return stop(context, settings)
        val fresh = (fetch as? ReminderFetch.Ok)?.let { parseReminders(it.text, now) }
        val due = dueNow(keptAnswer, fresh, now, kept.shown, kept.seenBattle)
        debug("ALARM went off: shows " + (due + laterNow).joinToString(", ") { it.kind }.ifEmpty { "nothing (done meanwhile?)" } +
            (if (fresh == null) ", server not reached: kept plan" else "") +
            (if (Notifications.allowed(context)) "" else ", BUT notifications are not allowed"))
        val battle = fresh?.lastAutoBattle?.takeIf { b -> due.any { it.kind == "result" } }?.event
        val answer = fresh ?: keptAnswer
        ifActive(context, settings) {
            due.forEach { Notifications.show(context, account, it, fresh?.lastAutoBattle, answer.calendar) }
            // Also the alarms at the day change and at a shown quest's time (data/Reminders.kt stickyWakeUps).
            Notifications.sticky(context, stickyView(answer, now), now)
            fresh?.let { newBadges(context, settings, it) }   // e.g. from the day change's auto battle
            fresh?.let { goalReached(context, settings, it) }
            fresh?.let { encounterWaits(context, settings, it) }
            fresh?.let { petPleased(settings, keptAnswer, it, now) }
            val shown = keepShown(kept.shown + due.map { it.key }, answer, now)
            if (fetch is ReminderFetch.Ok && fresh != null) dayClock(fetch.text, now)?.let { settings.saveServerDay(it.day) }
            settings.saveReminders(
                if (fetch is ReminderFetch.Ok && fresh != null) {
                    KeptReminders(fetch.text, now, shown, battle ?: kept.seenBattle, bossAsked = fetch.bossAsked)
                } else {
                    kept.copy(shown = shown)
                },
            )
            // After saving: they read the kept answer. The same times change them ("since 14:00", the new
            // day, the boss's countdown, a pause day's end).
            redrawWidgets(context, freshList = false)
            planAll(context, settings, now)
        }
    }

    /**
     * New badges in the answer (data/BadgeNews.kt): a notification, then "seen" to the server. Not
     * while the game is in front (the page toasts them) and not without the notification permission:
     * then they wait for the page, nothing is lost. "seen" not reached: the next answer brings them
     * again and the notification is renewed (quietly, if it is still there).
     */
    private suspend fun newBadges(context: Context, settings: AccountSettings, answer: ReminderAnswer) {
        val news = answer.badges ?: return
        if (gameInFront || !Notices.badges(context, news)) return
        val account = settings.account ?: return
        val seen = withTimeoutOrNull(SEEN_WAIT) {
            try {
                SessionCookie.header(account)?.let { KwestoServer(appUserAgent(context)).badgesSeen(account.origin, it, news.steps) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            }
        }
        debug("new badges: ${news.count} shown, seen " + if (seen == true) "told" else "not told")
    }

    /**
     * The gold reached the goal reward's price (data/GoalReward.kt): told once. Without the notification
     * permission nothing is kept, so it comes once it is allowed. Not while the game is in front (its
     * shop shows the gold): then it counts as told. The page's switch off: the server sends no goal.
     */
    private suspend fun goalReached(context: Context, settings: AccountSettings, answer: ReminderAnswer) {
        val step = goalStep(answer.goal, settings.goalNotified(), quiet = gameInFront)
        if (step.show && !Notices.goal(context, answer.goal!!)) return
        settings.saveGoalNotified(step.keep)
    }

    /**
     * A random encounter waits (data/Encounter.kt): told once, removed once it is answered or gone.
     * Not while the game is in front (the page shows it) or with the page's switch off: then it counts as told.
     * Without the notification permission nothing is kept, so it comes once it is allowed.
     */
    private suspend fun encounterWaits(context: Context, settings: AccountSettings, answer: ReminderAnswer) {
        val step = encounterStep(answer.encounter, settings.encounterNotified(), quiet = gameInFront)
        if (step.remove) Notices.encounterGone(context)
        if (step.show && !Notices.encounter(context, answer.encounter!!)) return
        settings.saveEncounterNotified(step.keep)
    }

    /** After a restart of the phone or an app update Android has forgotten the alarm: set it again. */
    suspend fun replan(context: Context) {
        val settings = Settings(context).active()
        if (settings.loadReminders().answer == null) return
        ifActive(context, settings) { planAll(context, settings, System.currentTimeMillis()) }
        soon(context)
    }

    /**
     * Only a missing cookie means "logged out". Any error on the way (the WebView's cookie store or
     * User-Agent in the background) counts as "failed": the plan stays, it is tried again later.
     * Before, an error here counted as logged out, and stop() threw the whole plan away.
     */
    private suspend fun fetch(context: Context, settings: AccountSettings): ReminderFetch {
        val account = settings.account ?: return ReminderFetch.LoggedOut
        val result = try {
            val cookie = SessionCookie.header(account) ?: return ReminderFetch.LoggedOut
            KwestoServer(appUserAgent(context))
                .reminders(
                    account.origin, cookie, home = RightNowWidget.placed(context),
                    hero = HeroWidget.placed(context) || PetWidget.placed(context) || StageWidget.placed(context),
                    boss = BossWidget.placed(context) || StageWidget.placed(context), habits = HabitWidgets.placed(context),
                    streak = StreakWidget.placed(context), projects = ProjectWidget.placed(context),
                )
        } catch (e: CancellationException) {
            throw e   // the job was stopped (a newer one replaced it): no error, let it end
        } catch (e: Exception) {
            debug("server: error ${e.javaClass.simpleName}")
            ReminderFetch.Failed
        }
        debug(
            "server: " + when (result) {
                is ReminderFetch.Ok -> "answered"
                ReminderFetch.LoggedOut -> "logged out"
                ReminderFetch.Unsupported -> "has no reminders (older than v0.8)"
                ReminderFetch.Failed -> "not reached"
            },
        )
        // First the game's id: what waits for a game that was replaced meanwhile must not be sent at all.
        if (result is ReminderFetch.Ok) gameSeen(context, settings, runCatching { gameOf(JSONObject(result.text)) }.getOrNull())
        // The server answers: waiting offline ticks go now, not only when WorkManager tries again (after
        // a network came back its first try often finds no name lookup yet, the next one is a minute later).
        if (result is ReminderFetch.Ok && settings.waitingCount() > 0) CheckQueueing.send(context, settings)
        return result
    }

    /**
     * A line in Android's log (logcat), only in the debug app: what the reminders did and when.
     * Never quest titles or the cookie, only kinds, numbers and times.
     */
    internal fun debug(text: String) {
        if (BuildConfig.DEBUG) Log.i("KwestoReminders", text)
    }

    /** A time for the log, as a person reads it: "Fri 22:15 (in 10 min)". */
    private fun clock(time: Long): String {
        val at = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault())
        val seconds = (time - System.currentTimeMillis()) / 1000
        val left = when {
            seconds < 0 -> "${-seconds} s ago"
            seconds < 60 -> "in $seconds s"
            seconds < 3600 -> "in ${seconds / 60} min"
            else -> "in ${seconds / 3600} h ${seconds % 3600 / 60} min"
        }
        return "${at.format(DateTimeFormatter.ofPattern("EEE HH:mm", Locale.getDefault()))} ($left)"
    }

    /**
     * Only ever one alarm: the next time. With the player's permission an exact one, which goes off
     * on time even when the phone sleeps deeply. Without it a window of [WINDOW]: no permission
     * needed, but in deep sleep Android may wait longer. (An inexact alarm, setAndAllowWhileIdle,
     * may wait up to 3/4 of the time until it: hours for a reminder planned in the morning.)
     */
    private fun plan(context: Context, time: Long?) {
        val intent = alarmIntent(context)
        val alarms = alarms(context)
        if (time == null) {
            debug("alarm: none, nothing ahead")
            return alarms.cancel(intent)
        }
        try {
            if (exactAllowed(context)) {
                debug("alarm set: ${clock(time)}, exact")
                return alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, intent)
            }
        } catch (_: SecurityException) {
            // taken back just now: the window below
        }
        debug("alarm set: ${clock(time)}, up to 10 min later (exact alarms not allowed)")
        alarms.setWindow(AlarmManager.RTC_WAKEUP, time, WINDOW, intent)
    }

    private fun alarms(context: Context) = context.getSystemService(AlarmManager::class.java)

    /** The same PendingIntent every time: setting it again replaces the old alarm. */
    private fun alarmIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_ALARM),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
