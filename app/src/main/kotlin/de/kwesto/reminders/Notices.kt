package de.kwesto.reminders

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import de.kwesto.AppShortcuts
import de.kwesto.R
import de.kwesto.data.BadgeNews
import de.kwesto.data.Encounter
import de.kwesto.data.GoalReward
import de.kwesto.data.topBadge
import de.kwesto.reminders.Notifications.BADGE
import de.kwesto.reminders.Notifications.ENCOUNTER
import de.kwesto.reminders.Notifications.GOAL
import de.kwesto.reminders.Notifications.allowed
import de.kwesto.reminders.Notifications.channel
import de.kwesto.reminders.Notifications.createChannels
import de.kwesto.share.BadgeShare

/**
 * One-off notices beside the reminders: new badges, the goal reward, an encounter. They use the
 * reminders' channels (Notifications.kt) and open the game at their page when tapped.
 */
object Notices {
    /**
     * "New badge" (drafts N2 and M1). One badge: its seal small, opened up big, and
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
            .setSmallIcon(R.drawable.ic_notification)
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
    fun goal(context: Context, goal: GoalReward): Boolean = notice(context, GOAL, go = "shop") {
        setContentTitle(context.getString(R.string.goal_reached_title, goal.title))
            .setContentText(context.getString(R.string.goal_reached_text, goal.gold, goal.cost))
    }

    /**
     * A one-off notice of [kind] (its channel and tag): tapping opens the game at [go] (#go=…), it goes
     * when tapped. [fill] adds the words. Returns whether it was shown (no permission: not).
     */
    private fun notice(context: Context, kind: String, go: String, fill: NotificationCompat.Builder.() -> Unit): Boolean {
        if (!allowed(context)) return false
        createChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val tap = PendingIntent.getActivity(
            context, kind.hashCode(), AppShortcuts.innerJumpIntent(context, go),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, channel(kind))
            .setSmallIcon(R.drawable.ic_notification)
            .setContentIntent(tap)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .apply(fill)
            .build()
        NotificationManagerCompat.from(context).notify(kind, 1, notification)
        return true
    }

    /** The encounters' names, as in the page's `encounter.<key>`. A key the app doesn't know yet: [R.string.encounter_someone]. */
    private val ENCOUNTER_NAMES = mapOf(
        "fairy" to R.string.encounter_fairy, "witch" to R.string.encounter_witch, "spring" to R.string.encounter_spring,
        "smith" to R.string.encounter_smith, "veteran" to R.string.encounter_veteran, "kobold" to R.string.encounter_kobold,
        "librarian" to R.string.encounter_librarian, "playmate" to R.string.encounter_playmate, "dig" to R.string.encounter_dig,
        "healer" to R.string.encounter_healer, "trader" to R.string.encounter_trader, "trainer" to R.string.encounter_trainer,
        "apprentice" to R.string.encounter_apprentice, "map" to R.string.encounter_map, "bounty" to R.string.encounter_bounty,
        "bard" to R.string.encounter_bard, "star" to R.string.encounter_star, "letter" to R.string.encounter_letter,
        "cauldron" to R.string.encounter_cauldron, "robber" to R.string.encounter_robber, "rival" to R.string.encounter_rival,
        "goblin" to R.string.encounter_goblin, "friend" to R.string.encounter_friend,
    )

    /**
     * "<name> is waiting" (data/Encounter.kt). Tapping opens its card in the page (#go=encounter; the quest
     * list if it is gone). Returns whether it was shown: only then it counts as told.
     */
    fun encounter(context: Context, encounter: Encounter): Boolean = notice(context, ENCOUNTER, go = "encounter") {
        setContentTitle(encounterTitle(context, encounter.key))
        // It goes by itself when the visitor moves on, also without a network to ask the server.
        encounter.until?.let { setTimeoutAfter(maxOf(1L, it - System.currentTimeMillis())) }
    }

    /** "Räuber wartet"; an encounter this app doesn't know yet: "Jemand wartet". Also the widget's encounter line. */
    fun encounterTitle(context: Context, key: String): String =
        ENCOUNTER_NAMES[key]?.let { context.getString(R.string.encounter_waiting, context.getString(it)) }
            ?: context.getString(R.string.encounter_someone)

    /** The encounter was answered or moved on (or the player logged out): its notification goes. */
    fun encounterGone(context: Context) = NotificationManagerCompat.from(context).cancel(ENCOUNTER, 1)
}
