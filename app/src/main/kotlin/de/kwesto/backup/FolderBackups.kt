package de.kwesto.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.util.Log
import androidx.core.net.toUri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import de.kwesto.BuildConfig
import de.kwesto.data.BackupProblem
import de.kwesto.data.ExportFetch
import de.kwesto.data.ExportFile
import de.kwesto.data.KwestoServer
import de.kwesto.data.AccountSettings
import de.kwesto.data.Settings
import de.kwesto.data.autoBackupName
import de.kwesto.data.backupsToDelete
import de.kwesto.data.isNewGame
import de.kwesto.data.renamesForNewGame
import de.kwesto.data.writeWhole
import de.kwesto.ui.web.SessionCookie
import de.kwesto.ui.web.appUserAgent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.concurrent.TimeUnit

/**
 * The daily backup into a folder the player picked in the page's ⚙ → App (rules: data/FolderBackup.kt).
 * The folder comes from Android's folder picker (Storage Access Framework): the app may write only
 * there, also after a restart (a "persisted" permission), and needs no storage permission. E.g. a
 * folder Syncthing shares, so the backups end up on another device.
 *
 * - [choose]: a folder was picked: keep it, one backup right away, then once a day.
 * - [run]: one backup (WorkManager, only with a network). Logged out or no answer: nothing happens.
 * - [stop]: off (or the account was removed): no more backups, the files stay where they are.
 *   A log out alone stops nothing: [run] finds no login and waits, the same account carries on.
 *
 * Each account has its own folder: two in one would write over each other's files. Only the active account
 * is backed up; [onSwitch] catches up when the player comes back to one.
 */
object FolderBackups {
    private const val WORK = "folder-backup"
    private const val HOURS_BETWEEN = 24L
    private val running = Mutex()   // the first backup after choosing and a WorkManager run never write at once

    /** False: another account on this phone already uses that folder, nothing was changed. */
    suspend fun choose(context: Context, settings: AccountSettings, folder: Uri): Boolean {
        val phone = Settings(context)
        val taken = phone.accounts().list.any { it.id != settings.account?.id && phone.of(it).backupFolder() == folder.toString() }
        if (taken) return false
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val old = settings.backupFolder()
        runCatching { context.contentResolver.takePersistableUriPermission(folder, flags) }
            .onFailure { debug("folder: no lasting permission"); return true }
        if (old != null && old != folder.toString()) release(context, old)
        settings.saveBackupFolder(folder.toString(), withContext(Dispatchers.IO) { folderName(context, folder) })
        // UPDATE: a newly chosen folder starts a new day count, the first backup is now anyway.
        plan(context, ExistingPeriodicWorkPolicy.UPDATE)
        run(context, settings)
        return true
    }

    private fun plan(context: Context, policy: ExistingPeriodicWorkPolicy) {
        val request = PeriodicWorkRequestBuilder<FolderBackupWorker>(HOURS_BETWEEN, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .setInitialDelay(HOURS_BETWEEN, TimeUnit.HOURS)   // the first backup is the one right below, not a second one
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK, policy, request)
    }

    suspend fun stop(context: Context, settings: AccountSettings) {
        if (Settings(context).isActive(settings)) WorkManager.getInstance(context).cancelUniqueWork(WORK)
        settings.backupFolder()?.let { release(context, it) }
        settings.saveBackupFolder(null, null)
    }

    /** [settings]' account plays now: its daily backup goes on, and today's comes at once if there is none yet. */
    suspend fun onSwitch(context: Context, settings: AccountSettings) {
        if (settings.backupFolder() == null) return
        plan(context, ExistingPeriodicWorkPolicy.KEEP)
        if (settings.backupState().last != LocalDate.now().toString()) run(context, settings)
    }

    suspend fun run(context: Context, settings: AccountSettings) = running.withLock {
        val folder = settings.backupFolder()?.toUri() ?: return@withLock
        val account = settings.account ?: return@withLock
        val fetched = try {
            val cookie = SessionCookie.header(account) ?: return@withLock
            KwestoServer(appUserAgent(context)).export(account.origin, cookie)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            debug("server: error ${e.javaClass.simpleName}")
            ExportFetch.NoAnswer
        }
        when (fetched) {
            is ExportFetch.Ok -> {
                val file = fetched.file
                if (file.ahead) return@withLock settings.saveBackupResult(null, BackupProblem.TEST_TIME).also { debug("clock ahead: skipped") }
                val known = settings.backupGame(folder.toString())
                val problem = withContext(Dispatchers.IO) { write(context, folder, file, known) }
                settings.saveBackupResult(if (problem == null) file.day else null, problem, if (problem == null) file.game else null, folder.toString())
                debug(if (problem == null) "written for ${fetched.file.day}" else "not written: ${problem.key}")
            }
            ExportFetch.Failed -> settings.saveBackupResult(null, BackupProblem.FAILED).also { debug("server: no usable file") }
            // Logged out (the next login carries on) or no answer: quiet, tomorrow is the next try.
            ExportFetch.LoggedOut, ExportFetch.NoAnswer -> debug("server: $fetched")
        }
    }

    /**
     * Writes the day's file (over the same day's older one), then removes the oldest of the app's own files.
     * [known]: the game last written here. A new game: first the old game's files get names the cleanup
     * leaves alone (data/FolderBackup.kt isNewGame).
     * A folder app that can't rename: nothing is written (the old game's files would go), the page shows "failed".
     */
    private fun write(context: Context, tree: Uri, file: ExportFile, known: String?): BackupProblem? {
        val resolver = context.contentResolver
        return try {
            val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            var children = children(context, tree) ?: return BackupProblem.FOLDER_GONE
            if (isNewGame(known, file.game, children.keys)) {
                for ((old, new) in renamesForNewGame(children.keys.toList())) {
                    DocumentsContract.renameDocument(resolver, children.getValue(old), new) ?: return BackupProblem.FAILED
                }
                children = children(context, tree) ?: return BackupProblem.FOLDER_GONE   // renamed files have new addresses
            }
            val name = autoBackupName(file.day)
            val target = children[name]
                // "application/octet-stream" keeps the name as it is: with a JSON type some folder apps add ".json" again.
                ?: DocumentsContract.createDocument(resolver, parent, "application/octet-stream", name)
                ?: return BackupProblem.FAILED
            // "wt": write over the whole file, a shorter text must not leave the old end behind.
            val written = writeWhole(
                file.text, created = name !in children, open = { resolver.openOutputStream(target, "wt") },
                remove = { DocumentsContract.deleteDocument(resolver, target) },
            )
            if (!written) return BackupProblem.FAILED
            for (old in backupsToDelete(children.keys + name)) {
                val uri = children[old] ?: continue
                try {
                    DocumentsContract.deleteDocument(resolver, uri)
                } catch (_: Exception) {
                    // it stays: one old file too many does no harm, the next day tries again
                }
            }
            null
        } catch (e: SecurityException) {
            debug("folder: ${e.javaClass.simpleName}")
            BackupProblem.FOLDER_GONE   // the permission was taken back
        } catch (e: java.io.FileNotFoundException) {
            debug("folder: ${e.javaClass.simpleName}")
            BackupProblem.FOLDER_GONE   // the folder was deleted
        } catch (e: Exception) {
            debug("folder: ${e.javaClass.simpleName}")
            BackupProblem.FAILED
        }
    }

    /** The files in the folder by name (only those, no subfolders); null: the folder can't be read. */
    private fun children(context: Context, tree: Uri): Map<String, Uri>? {
        val list = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE)
        return context.contentResolver.query(list, columns, null, null, null)?.use { rows ->
            buildMap {
                while (rows.moveToNext()) {
                    if (rows.getString(2) == Document.MIME_TYPE_DIR) continue
                    val name = rows.getString(1) ?: continue
                    put(name, DocumentsContract.buildDocumentUriUsingTree(tree, rows.getString(0)))
                }
            }
        }
    }

    /**
     * The folder's name as the folder picker showed it ("Kwesto"); its last path part if it has none.
     * Never empty: the page reads an empty name as "off".
     */
    private fun folderName(context: Context, tree: Uri): String {
        val id = DocumentsContract.getTreeDocumentId(tree)
        val document = DocumentsContract.buildDocumentUriUsingTree(tree, id)
        val name = runCatching {
            context.contentResolver.query(document, arrayOf(Document.COLUMN_DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }.getOrNull()
        return name?.takeIf { it.isNotBlank() } ?: id.substringAfterLast(':').substringAfterLast('/').ifBlank { "/" }
    }

    /** Gives back the lasting permission: Android allows an app only a limited number of them. */
    private fun release(context: Context, folder: String) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            context.contentResolver.releasePersistableUriPermission(folder.toUri(), flags)
        } catch (_: SecurityException) {
            // the permission was already gone
        }
    }

    /** Debug app only, into logcat: what the backup did. Never the file's content. */
    private fun debug(text: String) {
        if (BuildConfig.DEBUG) Log.i("KwestoBackup", text)
    }
}

/** Started by WorkManager once a day, with a network only (see [FolderBackups.choose]). */
class FolderBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        FolderBackups.run(applicationContext, Settings(applicationContext).active())
        return Result.success()   // a missed day is no failure: tomorrow comes anyway
    }
}
