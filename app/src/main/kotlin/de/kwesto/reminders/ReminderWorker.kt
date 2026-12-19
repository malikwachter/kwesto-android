package de.kwesto.reminders

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * Started by WorkManager every few hours (see [Reminding.start]), with a network only: asks the
 * server for the reminders of the next hours and sets the alarm. Runs even when the app is closed.
 */
class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Reminding.refresh(applicationContext)
        return Result.success()   // offline is no failure: the next run comes anyway
    }
}
