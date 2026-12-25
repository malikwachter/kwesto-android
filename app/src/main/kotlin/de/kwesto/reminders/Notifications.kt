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
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import de.kwesto.AppShortcuts
import de.kwesto.R
import de.kwesto.data.AutoBattle
import de.kwesto.data.CalendarDay
import de.kwesto.data.Reminder
import de.kwesto.data.ReminderButton
import de.kwesto.data.StickyView
import de.kwesto.data.laterChoices
import de.kwesto.data.reminderButton
import de.kwesto.data.reminderJump
import de.kwesto.data.reminderToJson
import de.kwesto.data.schemeOrDefault
import de.kwesto.data.windowOpens
import de.kwesto.ui.theme.ALL_SPRITES
import de.kwesto.ui.theme.SchemeColors
import de.kwesto.ui.theme.framedPixelBitmap
import de.kwesto.ui.theme.spritePalette

/**
 * Android's side of the reminders: one channel per kind, in groups like the switches in the page's ⚙.
 * Sound, importance and "off" per channel are the player's, in Android's settings ([openSettings]).
 * The game's own switches (on/off per kind) are at the account: the server sends only what is on.
 */
object Notifications {
    /** [importance]: the lasting notification is quiet (no sound, no pop-up). */
    private class Kind(val group: String, val name: Int, val importance: Int = NotificationManager.IMPORTANCE_DEFAULT)

    private const val STICKY = "sticky"
    internal const val BADGE = "badge"
    internal const val GOAL = "goal"
    internal const val ENCOUNTER = "encounter"

    private val KINDS = mapOf(
        "daily" to Kind("day", R.string.channel_daily),
        "evening" to Kind("day", R.string.channel_evening),
        "morning" to Kind("day", R.string.channel_morning),
        "battle" to Kind("battle", R.string.channel_battle),
        "result" to Kind("battle", R.string.channel_result),
        "hp" to Kind("battle", R.string.channel_hp),
        "lonely" to Kind("battle", R.string.channel_lonely),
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

    internal fun channel(kind: String) = "remind_$kind"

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

    /** [account]: whose reminder it is, for its buttons. [calendar]: today's calendar, for the morning's calendar line (data/Calendar.kt). */
    fun show(context: Context, account: Int, reminder: Reminder, battle: AutoBattle?, calendar: CalendarDay? = null) {
        val kind = KINDS[reminder.kind] ?: return
        if (!allowed(context)) return
        createChannels(context)
        val texts = ReminderTexts(context, reminder, battle, calendar)
        val tap = tapIntent(context, reminder)
        fun build(text: String) = builder(context, reminder, texts.title, text, tap)
        val notification = build(texts.private)
            .setStyle(NotificationCompat.BigTextStyle().bigText(texts.private))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(build(texts.public).build())   // locked: no quest titles, only numbers
            .apply { buttons(context, account, reminder, tap).forEach(::addAction) }
            .apply { battle?.report?.takeIf { reminder.kind == "result" }?.let { setLargeIcon(reportPicture(context, it.picture)) } }
            .build()
        post(context, reminder, notification)
    }

    /** The battle report's picture: the boss or the hero in a small window of the default scheme, like the drafts. */
    private fun reportPicture(context: Context, name: String): android.graphics.Bitmap {
        val colors = SchemeColors.getValue(schemeOrDefault(null))
        val size = (56 * context.resources.displayMetrics.density).toInt()
        return framedPixelBitmap(ALL_SPRITES.getValue(name), spritePalette(name), colors, size)
    }

    /**
     * "Done" didn't work: the same notification, now saying so (the day is over, or check it in the
     * page). Tapping opens the page, no buttons: what went wrong is better seen there.
     */
    fun showFailed(context: Context, reminder: Reminder, dayOver: Boolean) {
        if (!allowed(context)) return
        val text = context.getString(if (dayOver) R.string.remind_done_day_over else R.string.remind_done_failed)
        val title = ReminderTexts(context, reminder, null).title
        post(context, reminder, builder(context, reminder, title, text, tapIntent(context, reminder)).build())
    }

    fun cancel(context: Context, reminder: Reminder) = NotificationManagerCompat.from(context).cancel(reminder.key, 1)

    /** Another account plays now: nothing of the last one stays in the status bar. */
    fun cancelAll(context: Context) = NotificationManagerCompat.from(context).cancelAll()

    /** Android 16+ can highlight an ongoing notification in the status bar ("live update"). */
    val canPromote: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA

    /**
     * The lasting notification "right now" ([view] from data/Reminders.kt stickyView, null = gone).
     * Ongoing: Android 14+ lets the player swipe even an ongoing one away, so swiping tells the app
     * (delete intent) and it comes right back: off only in the settings (by design). Quest titles only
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
            .setSmallIcon(R.drawable.ic_notification)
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
            .setSmallIcon(R.drawable.ic_notification)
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
    private fun buttons(context: Context, account: Int, reminder: Reminder, tap: PendingIntent): List<NotificationCompat.Action> {
        val code = reminder.key.hashCode()
        val main = when (reminderButton(reminder)) {
            ReminderButton.DONE -> NotificationCompat.Action.Builder(
                0, context.getString(R.string.remind_button_done),
                PendingIntent.getBroadcast(
                    context, code,
                    Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_DONE)
                        .putExtra(EXTRA_REMINDER, reminderToJson(reminder)).putExtra(EXTRA_ACCOUNT, account),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                ),
            ).setAuthenticationRequired(true).build()
            ReminderButton.FIGHT -> NotificationCompat.Action(0, context.getString(R.string.remind_button_fight), tap)
            ReminderButton.OPEN -> NotificationCompat.Action(0, context.getString(R.string.remind_button_open), tap)
        }
        if (laterChoices(reminder, System.currentTimeMillis()).isEmpty()) return listOf(main)
        val later = PendingIntent.getActivity(
            context, code,
            Intent(context, LaterActivity::class.java).putExtra(EXTRA_REMINDER, reminderToJson(reminder)).putExtra(EXTRA_ACCOUNT, account)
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

    /** Whose reminder that is (an account's id). Missing: shown before the update to v0.9, so the first account's. */
    const val EXTRA_ACCOUNT = "de.kwesto.extra.ACCOUNT"
}
