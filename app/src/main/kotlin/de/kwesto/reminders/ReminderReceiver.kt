package de.kwesto.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Hears the reminder alarm, and the phone's start and an app update (both make Android forget
 * alarms). A receiver may only work for a few seconds: goAsync() keeps it alive until the short
 * question to the server is answered, at most [LIMIT].
 */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action != ACTION_ALARM && action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                // The question to the server waits 6 s at most (Reminding.alarm); this is only the last safety net.
                withTimeoutOrNull(LIMIT) {
                    if (action == ACTION_ALARM) Reminding.alarm(app) else Reminding.replan(app)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_ALARM = "de.kwesto.action.REMIND"
        private const val LIMIT = 9_000L   // Android ends a receiver after 10 seconds
    }
}
