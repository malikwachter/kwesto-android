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
import de.kwesto.data.Reminder
import de.kwesto.data.reminderJump
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Android's side of the reminders: one channel per kind, in groups like the switches in the page's ⚙.
 * Sound, importance and "off" per channel are the player's, in Android's settings ([openSettings]).
 * The game's own switches (on/off per kind) are at the account: the server sends only what is on.
 */
object Notifications {
    private class Kind(val group: String, val name: Int)

    private val KINDS = mapOf(
        "daily" to Kind("day", R.string.channel_daily),
        "evening" to Kind("day", R.string.channel_evening),
        "battle" to Kind("battle", R.string.channel_battle),
        "result" to Kind("battle", R.string.channel_result),
        "hp" to Kind("battle", R.string.channel_hp),
        "due" to Kind("deadlines", R.string.channel_due),
        "milestone" to Kind("deadlines", R.string.channel_milestone),
        "overdue" to Kind("deadlines", R.string.channel_overdue),
        "week_goal" to Kind("deadlines", R.string.channel_week_goal),
    )
    private val GROUPS = mapOf(
        "day" to R.string.channel_group_day,
        "battle" to R.string.channel_group_battle,
        "deadlines" to R.string.channel_group_deadlines,
    )

    private fun channel(kind: String) = "remind_$kind"

    /** Creates the groups and channels (again: Android keeps the player's choices, only the names follow the language). */
    fun createChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        GROUPS.forEach { (id, name) -> manager.createNotificationChannelGroup(NotificationChannelGroup(id, context.getString(name))) }
        KINDS.forEach { (kind, k) ->
            manager.createNotificationChannel(
                NotificationChannel(channel(kind), context.getString(k.name), NotificationManager.IMPORTANCE_DEFAULT).apply {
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

    fun show(context: Context, reminder: Reminder, battle: AutoBattle?) {
        val kind = KINDS[reminder.kind] ?: return
        if (!allowed(context)) return
        createChannels(context)
        val texts = Texts(context, reminder, battle)
        val tap = PendingIntent.getActivity(
            context, reminder.kind.hashCode(), AppShortcuts.jumpIntent(context, reminderJump(reminder.kind)),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        fun build(text: String) = NotificationCompat.Builder(context, channel(reminder.kind))
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(texts.title)
            .setContentText(text)
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
        val notification = build(texts.private)
            .setStyle(NotificationCompat.BigTextStyle().bigText(texts.private))
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(build(texts.public).build())   // locked: no quest titles, only numbers
            .build()
        // One per reminder (kind and time): a second daily at another time doesn't replace the first.
        // Checked once more right here: Android wants the permission check next to notify().
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED ||
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU
        ) {
            NotificationManagerCompat.from(context).notify(reminder.key, 1, notification)
        }
    }

    /** The words of one reminder: [title], [private] (with quest titles) and [public] (numbers only). */
    private class Texts(context: Context, private val r: Reminder, battle: AutoBattle?) {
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
                else -> {   // week_goal
                    title = res.getString(R.string.channel_week_goal)
                    private = titles
                    public = plural(R.plurals.remind_week_goal_public, r.count)
                }
            }
        }
    }
}
