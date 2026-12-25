package de.kwesto.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import de.kwesto.data.FIRST_ACCOUNT
import de.kwesto.data.reminderFromJson
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Hears the reminder alarm, a notification's "done" button, the lasting notification swiped away, the phone's start and an app update
 * (both make Android forget alarms), and the player allowing exact alarms. A receiver may only work for a few seconds: goAsync() keeps it alive until the short
 * question to the server is answered, at most [LIMIT].
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != ACTION_ALARM && action != ACTION_DONE && action != ACTION_STICKY_GONE && action !in REPLAN) return
        val app = context.applicationContext
        val done = intent.getStringExtra(Notifications.EXTRA_REMINDER)?.let(::reminderFromJson)
        val account = intent.getIntExtra(Notifications.EXTRA_ACCOUNT, FIRST_ACCOUNT)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // The question to the server waits 6 s at most (Reminding.alarm); this is only the last safety net.
                withTimeoutOrNull(LIMIT) {
                    when (action) {
                        ACTION_ALARM -> Reminding.alarm(app)
                        ACTION_DONE -> done?.let { Reminding.checkOff(app, account, it) }
                        ACTION_STICKY_GONE -> Reminding.stickyAgain(app)
                        else -> Reminding.replan(app)
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_ALARM = "de.kwesto.action.REMIND"
        /** A notification's "done" button (Notifications.buttons). */
        const val ACTION_DONE = "de.kwesto.action.REMIND_DONE"
        /** The player swiped the lasting notification away (Notifications.sticky): it comes back. */
        const val ACTION_STICKY_GONE = "de.kwesto.action.STICKY_GONE"
        /** The alarm is set again: after a restart, an update, and when exact alarms were just allowed. */
        private val REPLAN = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED",   // Android 12+
        )
        private const val LIMIT = 9_000L   // Android ends a receiver after 10 seconds
    }
}
