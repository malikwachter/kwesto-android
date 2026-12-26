package de.kwesto.reminders

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.kwesto.data.AccountSettings
import de.kwesto.data.ERROR_OTHER_GAME
import de.kwesto.data.KwestoServer
import de.kwesto.data.QueueSend
import de.kwesto.data.QueuedCheck
import de.kwesto.data.QueuedTap
import de.kwesto.data.RefusedTap
import de.kwesto.data.Settings
import de.kwesto.data.dayClock
import de.kwesto.data.queueRefusal
import de.kwesto.data.queueWith
import de.kwesto.data.withoutLastTap
import de.kwesto.ui.web.SessionCookie
import de.kwesto.ui.web.appUserAgent
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Offline check-offs, the moving parts (the rules are in data/CheckQueue.kt): [add] keeps a tick that
 * found no server, [send] hands the waiting ones to the server, WorkManager starts it once there is a
 * network again (also with the app closed). What came of each one goes to the page ([results]).
 * The habit widgets' taps wait here too ([addTap], data/HabitWidget.kt), sent after the ticks.
 * What waits lies in its account's own file and is only ever sent with that account's login. While another
 * account plays it stays there; the server takes it up to 3 days later.
 */
object CheckQueueing {
    internal const val WORK = "check-queue"
    private val sending = Mutex()   // the worker and the game's "server is back" never send the same tick twice

    private val sent = MutableSharedFlow<TickAnswer>(extraBufferCapacity = 64)

    /**
     * Each tick that got the server's answer, or couldn't wait at all, for the page shown right now
     * (its "waiting for sync" mark goes, an error shows).
     */
    val results: SharedFlow<TickAnswer> = sent

    /**
     * A tick on game [day] found no server: it waits, if that day is the game day now (the app counts
     * the day change on by itself). Null: waits. Else the error key why not (the page shows its text).
     */
    suspend fun add(context: Context, settings: AccountSettings, quest: Long, day: String): String? {
        val kept = settings.loadReminders()
        val now = System.currentTimeMillis()
        settings.countDayNow(kept, now)
        val refusal = queueRefusal(day, dayClock(kept.text, kept.receivedAt), now, settings.newestDay())
        if (refusal != null) {
            Reminding.debug("queue: tick refused, $refusal")
            sent.tryEmit(TickAnswer(settings.account?.id, QueuedCheck(quest, day), QueueSend.Refused(refusal)))
            return refusal
        }
        settings.editQueue { queueWith(it, QueuedCheck(quest, day)) }
        settings.saveNewestDay(day)
        Reminding.debug("queue: tick waits, ${settings.loadQueue().size} waiting")
        schedule(context)
        return null
    }

    /**
     * A habit widget's tap found no server: it waits, if the app knows the game day now (same rule as a
     * tick: only for the day it is now). Returns the day it waits for, null: it can't wait.
     */
    suspend fun addTap(context: Context, settings: AccountSettings, quest: Long): String? {
        val kept = settings.loadReminders()
        val now = System.currentTimeMillis()
        val day = settings.countDayNow(kept, now) ?: return null
        if (queueRefusal(day, dayClock(kept.text, kept.receivedAt), now, settings.newestDay()) != null) return null
        settings.editTaps { it + QueuedTap(quest, day, UUID.randomUUID().toString()) }
        Reminding.debug("queue: tap waits, ${settings.loadTaps().size} waiting")
        schedule(context)
        return day
    }

    /** ↶ on a tap that still waits: taken out before it is sent. False: none waits (sent already). */
    suspend fun undoTap(settings: AccountSettings, quest: Long, day: String): Boolean = sending.withLock {
        val before = settings.loadTaps()
        val after = withoutLastTap(before, quest, day)
        if (after.size == before.size) return false
        settings.editTaps { after }
        true
    }

    /** Sends what waits, oldest first. Returns how many got an answer; stops at the first that got none. */
    suspend fun send(context: Context, settings: AccountSettings): Int = sending.withLock {
        val queue = settings.loadQueue()
        val taps = settings.loadTaps()
        if (queue.isEmpty() && taps.isEmpty()) return 0
        Reminding.debug("queue: sending ${queue.size} ticks, ${taps.size} taps")
        val account = settings.account ?: return 0.also { Reminding.debug("queue: nobody logged in") }
        val origin = account.origin
        val cookie = runCatching { SessionCookie.header(account) }.getOrNull()
            ?: return 0.also { Reminding.debug("queue: no login cookie") }
        val server = KwestoServer(appUserAgent(context))
        // The game everything waiting was made in: the last one the app saw (a replaced game empties the
        // queues, Reminding.gameSeen). The server refuses what belongs to another game (server 0.12+).
        val game = settings.game()
        var answered = 0
        var reached = true
        for (check in queue) {
            val result = server.queuedCheck(origin, cookie, check, game)
            Reminding.debug("queue: answer ${(result as? QueueSend.Refused)?.error ?: result}")
            if (result == QueueSend.NoServer) { reached = false; break }
            settings.editQueue { list -> list - check }
            sent.tryEmit(TickAnswer(account.id, check, result))
            answered++
            if (otherGame(result)) return@withLock answered.also { otherGame(context, settings) }
        }
        // A refused tap (too old, a pause day, the habit deleted) is dropped, and the habit widgets say so:
        // its "waiting" was shown as coming, so it must not just vanish.
        for (tap in taps.takeIf { reached }.orEmpty()) {
            val result = server.queuedTap(origin, cookie, tap, game)
            Reminding.debug("queue: tap answer ${(result as? QueueSend.Refused)?.error ?: result}")
            if (result == QueueSend.NoServer) break
            settings.editTaps { list -> list.filter { it.id != tap.id } }
            answered++
            if (otherGame(result)) return@withLock answered.also { otherGame(context, settings) }
            if (result is QueueSend.Refused) {
                val today = settings.countDayNow(settings.loadReminders(), System.currentTimeMillis())
                settings.saveTapRefused(RefusedTap(tap.quest, today, result.error))
            }
        }
        if (answered > 0) Reminding.soon(context)   // the lists and the lasting notification change
        answered
    }

    private fun otherGame(result: QueueSend) = (result as? QueueSend.Refused)?.error == ERROR_OTHER_GAME

    /** The server has another game than the waiting ones were made in: none of them means anything there. */
    private suspend fun otherGame(context: Context, settings: AccountSettings) {
        Reminding.forgetGame(context, settings)
        Reminding.soon(context)   // the new game's id, the widgets' new lists
    }

    private fun schedule(context: Context) {
        val request = OneTimeWorkRequestBuilder<CheckQueueWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            // A network, but the server is down: try again, less and less often.
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.KEEP, request)
    }
}

/** What came of one tick, and whose it was ([account]): the page of another account must not hear it. */
data class TickAnswer(val account: Int?, val check: QueuedCheck, val result: QueueSend)

/** Started by WorkManager once there is a network: sends the waiting ticks, tries again if the server didn't answer. */
class CheckQueueWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        Reminding.debug("queue: worker runs (attempt ${runAttemptCount + 1})")
        val settings = Settings(applicationContext).active()
        CheckQueueing.send(applicationContext, settings)
        return if (settings.waitingCount() > 0) Result.retry() else Result.success()
    }
}
