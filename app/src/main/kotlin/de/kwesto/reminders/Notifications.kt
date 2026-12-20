package de.kwesto.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import de.kwesto.AppShortcuts
import de.kwesto.R
import de.kwesto.data.AutoBattle
import de.kwesto.data.BadgeNews
import de.kwesto.data.CalendarDay
import de.kwesto.data.calendarLine
import de.kwesto.data.Encounter
import de.kwesto.data.GoalReward
import de.kwesto.data.topBadge
import de.kwesto.share.BadgeShare
import de.kwesto.data.Reminder
import de.kwesto.data.ReminderButton
import de.kwesto.data.StickyView
import de.kwesto.data.laterChoices
import de.kwesto.data.reminderButton
import de.kwesto.data.reminderJump
import de.kwesto.data.reminderToJson
import de.kwesto.data.windowOpens
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Android's side of the reminders: one channel per kind, in groups like the switches in the page's ⚙.
 * Sound, importance and "off" per channel are the player's, in Android's settings ([openSettings]).
 * The game's own switches (on/off per kind) are at the account: the server sends only what is on.
 */
object Notifications {
    /** [importance]: the lasting notification is quiet (no sound, no pop-up). */
    private class Kind(val group: String, val name: Int, val importance: Int = NotificationManager.IMPORTANCE_DEFAULT)

    private const val STICKY = "sticky"
    private const val BADGE = "badge"
    private const val GOAL = "goal"
    private const val ENCOUNTER = "encounter"

    private val KINDS = mapOf(
        "daily" to Kind("day", R.string.channel_daily),
        "evening" to Kind("day", R.string.channel_evening),
        "morning" to Kind("day", R.string.channel_morning),
        "battle" to Kind("battle", R.string.channel_battle),
        "result" to Kind("battle", R.string.channel_result),
        "hp" to Kind("battle", R.string.channel_hp),
        BADGE to Kind("battle", R.string.channel_badge),
        ENCOUNTER to Kind("battle", R.string.channel_encounter),
        "due" to Kind("deadlines", R.string.channel_due),
        "milestone" to Kind("deadlines", R.string.channel_milestone),
        "overdue" to Kind("deadlines", R.string.channel_overdue),
        "week_goal" to Kind("deadlines", R.string.channel_week_goal),
        GOAL to Kind("deadlines", R.string.channel_goal),
        "review" to Kind("review", R.string.channel_review),
        STICKY to Kind("review", R.string.channel_sticky, NotificationManager.IMPORTANCE_LOW),
    )
    private val GROUPS = mapOf(
        "day" to R.string.channel_group_day,
        "battle" to R.string.channel_group_battle,
        "deadlines" to R.string.channel_group_deadlines,
        "review" to R.string.channel_group_review,
    )

    private fun channel(kind: String) = "remind_$kind"

    /** Creates the groups and channels (again: Android keeps the player's choices, only the names follow the language). */
    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        GROUPS.forEach { (id, name) -> manager.createNotificationChannelGroup(NotificationChannelGroup(id, context.getString(name))) }
        KINDS.forEach { (kind, k) ->
            manager.createNotificationChannel(
                NotificationChannel(channel(kind), context.getString(k.name), k.importance).apply {
                    group = k.group
                    // Only numbers on the lock screen (see the public version in show()).
                    lockscreenVisibility = android.app.Notification.VISIBILITY_PRIVATE
                },
            )
        }
    }

    /** May the app show notifications? Below Android 13 there is nothing to ask. */
    fun allowed(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    /** Android's notification settings for Kwesto: the permission and every channel ("Advanced" in ⚙). */
    fun openSettings(context: Context) {
        createChannels(context)   // so all of them are there to set, even before the first reminder
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /** [calendar]: today's calendar, for the morning's calendar line (data/Calendar.kt). */
    fun show(context: Context, reminder: Reminder, battle: AutoBattle?, calendar: CalendarDay? = null) {
        val kind = KINDS[reminder.kind] ?: return
        if (!allowed(context)) return
        createChannels(context)
        val texts = Texts(context, reminder, battle, calendar)
        val tap = tapIntent(context, reminder)
        fun build(text: String) = builder(context, reminder, texts.title, text, tap)
        val notification = build(texts.private)
            .setStyle(NotificationCompat.BigTextStyle().bigText(texts.private))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(build(texts.public).build())   // locked: no quest titles, only numbers
            .apply { buttons(context, reminder, tap).forEach(::addAction) }
            .build()
        post(context, reminder, notification)
    }

    /**
     * "Done" didn't work: the same notification, now saying so (the day is over, or check it in the
     * page). Tapping opens the page, no buttons: what went wrong is better seen there.
     */
    fun showFailed(context: Context, reminder: Reminder, dayOver: Boolean) {
        if (!allowed(context)) return
        val text = context.getString(if (dayOver) R.string.remind_done_day_over else R.string.remind_done_failed)
        val title = Texts(context, reminder, null).title
        post(context, reminder, builder(context, reminder, title, text, tapIntent(context, reminder)).build())
    }

    fun cancel(context: Context, reminder: Reminder) = NotificationManagerCompat.from(context).cancel(reminder.key, 1)

    /** Android 16+ can highlight an ongoing notification in the status bar ("live update"). */
    val canPromote: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA

    /**
     * The lasting notification "right now" ([view] from data/Reminders.kt stickyView, null = gone).
     * Ongoing: Android 14+ lets the player swipe even an ongoing one away, so swiping tells the app
     * (delete intent) and it comes right back: off only in the settings (Nudel). Quest titles only
     * unlocked, the lock screen gets the public version with numbers. Tapping opens the window "right now" (RightNowActivity) or today's quests,
     * "Fight" while the battle waits. Within the hour of the next time it counts down (chronometer).
     */
    fun sticky(context: Context, view: StickyView?, now: Long) {
        val manager = NotificationManagerCompat.from(context)
        if (view == null || !allowed(context)) return manager.cancel(STICKY, 1)
        createChannels(context)
        val texts = StickyNotification(context, view, now)
        // The window "right now" when it has a list or the celebration (data/RightNow.kt), else the game.
        val tapIntent = if (windowOpens(view)) {
            Intent(context, RightNowActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            AppShortcuts.jumpIntent(context, "today")
        }
        val tap = PendingIntent.getActivity(
            context, STICKY.hashCode(), tapIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        fun base(title: String) = NotificationCompat.Builder(context, channel(STICKY))
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentIntent(tap)
            .setOngoing(true)
            .setOnlyAlertOnce(true)   // a new text doesn't make it sound or pop up
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .apply {
                val countdown = view.countdown
                setShowWhen(countdown != null)
                if (countdown != null) setWhen(countdown).setUsesChronometer(true).setChronometerCountDown(true)
            }
        val promote = view.sticky.promote && canPromote && texts.chip != null
        val notification = base(texts.title)
            .setContentText(texts.text)
            .setSubText(texts.subText)
            .setStyle(texts.dayStyle() ?: texts.listStyle())
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(base(texts.publicTitle()).build())
            .apply {
                if (view.battleUntil != null) addAction(0, context.getString(R.string.remind_button_fight), jump(context, "battle"))
                if (promote) setRequestPromotedOngoing(true).setShortCriticalText(texts.chip)
            }
            .setDeleteIntent(
                PendingIntent.getBroadcast(
                    context, STICKY.hashCode(),
                    Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_STICKY_GONE),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            )
            .build()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED ||
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
        ) {
            manager.notify(STICKY, 1, notification)
        }
    }

    /**
     * "New badge" (designs N2 and M1 with Nudel). One badge: its seal small, opened up big, and
     * "Share". Several: one notification with their names and the highest seal, no "Share" (which
     * one?). Tapping opens the hero's page with the badges. Always the same tag: a newer one replaces
     * it, quietly if it is still there. Returns whether it was shown: only then the server hears "seen".
     */
    fun badges(context: Context, news: BadgeNews): Boolean {
        if (!allowed(context)) return false
        createChannels(context)
        val density = context.resources.displayMetrics.density
        val tap = PendingIntent.getActivity(
            context, BADGE.hashCode(), AppShortcuts.innerJumpIntent(context, "hero"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val top = topBadge(news)
        val builder = NotificationCompat.Builder(context, channel(BADGE))
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setLargeIcon(BadgeShare.seal(top, maxOf(1, (3 * density).toInt())))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SOCIAL)
        val names = news.new.map { BadgeShare.name(context, it) }
        if (news.count == 1) {
            val badge = news.new.first()
            val share = PendingIntent.getActivity(
                context, "$BADGE-share".hashCode(), BadgeShare.intent(context, badge),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.setContentTitle(context.getString(R.string.badge_new_one))
                .setContentText(names.first())
                .setStyle(
                    NotificationCompat.BigPictureStyle()
                        .bigPicture(BadgeShare.wideSeal(badge, maxOf(1, (8 * density).toInt())))
                        .bigLargeIcon(null as android.graphics.Bitmap?),   // opened up: only the big seal
                )
                .addAction(0, context.getString(R.string.badge_share), share)
        } else {
            val res = context.resources
            val inbox = NotificationCompat.InboxStyle()
            names.forEach { inbox.addLine(it) }
            val more = news.count - names.size
            if (more > 0) inbox.setSummaryText(res.getQuantityString(R.plurals.badge_new_more, more, more))
            builder.setContentTitle(res.getQuantityString(R.plurals.badge_new_many, news.count, news.count))
                .setContentText(names.joinToString(", "))
                .setStyle(inbox)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        NotificationManagerCompat.from(context).notify(BADGE, 1, builder.build())
        return true
    }

    /**
     * "Enough gold" for the goal reward (data/GoalReward.kt): its name, gold and price. Tapping opens the
     * shop (#go=shop; an older page just opens). Returns whether it was shown: only then it counts as told.
     */
    fun goal(context: Context, goal: GoalReward): Boolean {
        if (!allowed(context)) return false
        createChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val tap = PendingIntent.getActivity(
            context, GOAL.hashCode(), AppShortcuts.innerJumpIntent(context, "shop"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, channel(GOAL))
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(context.getString(R.string.goal_reached_title, goal.title))
            .setContentText(context.getString(R.string.goal_reached_text, goal.gold, goal.cost))
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .build()
        NotificationManagerCompat.from(context).notify(GOAL, 1, notification)
        return true
    }

    /** The calendar's words (data/Calendar.kt CALENDAR_KEYS), short names like the page's festival.<key>. */
    private val CALENDAR_WORDS = mapOf(
        "moon_full" to R.string.cal_moon_full, "moon_new" to R.string.cal_moon_new,
        "spring_festival" to R.string.cal_spring_festival, "midsummer" to R.string.cal_midsummer,
        "harvest_festival" to R.string.cal_harvest_festival, "night_of_lights" to R.string.cal_night_of_lights,
        "market" to R.string.cal_market, "resolution" to R.string.cal_resolution, "anniversary" to R.string.cal_anniversary,
    )

    /** The encounters' names, as in the page's `encounter.<key>`. A key the app doesn't know yet: [R.string.encounter_someone]. */
    private val ENCOUNTER_NAMES = mapOf(
        "fairy" to R.string.encounter_fairy, "witch" to R.string.encounter_witch, "spring" to R.string.encounter_spring,
        "smith" to R.string.encounter_smith, "veteran" to R.string.encounter_veteran, "kobold" to R.string.encounter_kobold,
        "librarian" to R.string.encounter_librarian, "playmate" to R.string.encounter_playmate, "dig" to R.string.encounter_dig,
        "healer" to R.string.encounter_healer, "trader" to R.string.encounter_trader, "trainer" to R.string.encounter_trainer,
        "apprentice" to R.string.encounter_apprentice, "map" to R.string.encounter_map, "bounty" to R.string.encounter_bounty,
        "bard" to R.string.encounter_bard, "star" to R.string.encounter_star, "letter" to R.string.encounter_letter,
        "cauldron" to R.string.encounter_cauldron, "robber" to R.string.encounter_robber, "rival" to R.string.encounter_rival,
        "goblin" to R.string.encounter_goblin,
    )

    /**
     * "<name> is waiting" (data/Encounter.kt). Tapping opens its card in the page (#go=encounter; the quest
     * list if it is gone). Returns whether it was shown: only then it counts as told.
     */
    fun encounter(context: Context, encounter: Encounter): Boolean {
        if (!allowed(context)) return false
        createChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val tap = PendingIntent.getActivity(
            context, ENCOUNTER.hashCode(), AppShortcuts.innerJumpIntent(context, "encounter"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val title = encounterTitle(context, encounter.key)
        val notification = NotificationCompat.Builder(context, channel(ENCOUNTER))
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            // It goes by itself when the visitor moves on, also without a network to ask the server.
            .apply { encounter.until?.let { setTimeoutAfter(maxOf(1L, it - System.currentTimeMillis())) } }
            .build()
        NotificationManagerCompat.from(context).notify(ENCOUNTER, 1, notification)
        return true
    }

    /** "Räuber wartet"; an encounter this app doesn't know yet: "Jemand wartet". Also the widget's encounter line. */
    fun encounterTitle(context: Context, key: String): String =
        ENCOUNTER_NAMES[key]?.let { context.getString(R.string.encounter_waiting, context.getString(it)) }
            ?: context.getString(R.string.encounter_someone)

    /** The encounter was answered or moved on (or the player logged out): its notification goes. */
    fun encounterGone(context: Context) = NotificationManagerCompat.from(context).cancel(ENCOUNTER, 1)

    /** Opens the game at [target] (#go=…), from the lasting notification. */
    private fun jump(context: Context, target: String) = PendingIntent.getActivity(
        context, "$STICKY-$target".hashCode(), AppShortcuts.jumpIntent(context, target),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun tapIntent(context: Context, reminder: Reminder) = PendingIntent.getActivity(
        context, reminder.kind.hashCode(), AppShortcuts.jumpIntent(context, reminderJump(reminder.kind)),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun builder(context: Context, reminder: Reminder, title: String, text: String, tap: PendingIntent) =
        NotificationCompat.Builder(context, channel(reminder.kind))
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)

    /**
     * The buttons: "Done" (one quest the server allows, data/Reminders.kt reminderButton), else
     * "Fight" or "Open" (both like tapping), and "Later" while it still makes sense (laterChoices).
     * "Done" asks to unlock the phone first: nobody else checks quests off on a locked phone.
     */
    private fun buttons(context: Context, reminder: Reminder, tap: PendingIntent): List<NotificationCompat.Action> {
        val code = reminder.key.hashCode()
        val main = when (reminderButton(reminder)) {
            ReminderButton.DONE -> NotificationCompat.Action.Builder(
                0, context.getString(R.string.remind_button_done),
                PendingIntent.getBroadcast(
                    context, code,
                    Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_DONE)
                        .putExtra(EXTRA_REMINDER, reminderToJson(reminder)),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            ).setAuthenticationRequired(true).build()
            ReminderButton.FIGHT -> NotificationCompat.Action(0, context.getString(R.string.remind_button_fight), tap)
            ReminderButton.OPEN -> NotificationCompat.Action(0, context.getString(R.string.remind_button_open), tap)
        }
        if (laterChoices(reminder, System.currentTimeMillis()).isEmpty()) return listOf(main)
        val later = PendingIntent.getActivity(
            context, code,
            Intent(context, LaterActivity::class.java).putExtra(EXTRA_REMINDER, reminderToJson(reminder))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return listOf(main, NotificationCompat.Action(0, context.getString(R.string.remind_button_later), later))
    }

    /**
     * One per reminder (kind and time): a second daily at another time doesn't replace the first.
     * Checked once more right here: Android wants the permission check next to notify().
     */
    private fun post(context: Context, reminder: Reminder, notification: android.app.Notification) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED ||
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
        ) {
            NotificationManagerCompat.from(context).notify(reminder.key, 1, notification)
        }
    }

    /** The reminder a button is about, as text (data/Reminders.kt reminderToJson). */
    const val EXTRA_REMINDER = "de.kwesto.extra.REMINDER"

    /** The words of one reminder: [title], [private] (with quest titles) and [public] (numbers only). */
    private class Texts(context: Context, private val r: Reminder, battle: AutoBattle?, calendar: CalendarDay? = null) {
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
                    title = res.getString(R.string.channel_result)
                    private = when (battle?.result) {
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
                    // "Vollmond · Wochenmarkt": only on days with something (Nudel, 2026-12-20: names only).
                    val calendarText = calendarLine(calendar, r.day).mapNotNull { CALENDAR_WORDS[it]?.let(res::getString) }
                        .joinToString(" · ")
                    private = res.getString(R.string.remind_morning_text, parts.joinToString(", ")) +
                        if (calendarText.isEmpty()) "" else "\n$calendarText"
                    public = private   // nothing private in it
                }
                "review" -> {   // one line each: done, streak, boss (only what there is)
                    title = res.getString(R.string.channel_review)
                    private = listOfNotNull(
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
    }
}
