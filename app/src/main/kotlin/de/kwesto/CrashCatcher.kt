package de.kwesto

import android.content.Context
import android.os.Build
import androidx.webkit.WebViewCompat
import de.kwesto.data.CrashStore
import de.kwesto.data.Device
import de.kwesto.data.crashReport
import de.kwesto.data.webViewCrashReport

/**
 * Crash reports without a tracker: a crash is written to a file on the phone, nothing is sent.
 * At the next start the app asks whether to look at it or share it (by hand, through Android's
 * share menu). The file lives in noBackupFilesDir, so it never ends up in a backup either.
 */
object CrashCatcher {
    @Volatile private var installed = false

    fun store(context: Context) = CrashStore(context.noBackupFilesDir)

    /**
     * Becomes Android's handler for uncaught exceptions: writes the report, then hands the crash on
     * to the previous handler, which closes the app as before. Once per process (the activity is
     * created anew on every rotation). The phone's data is read now, while the app still runs fine.
     */
    fun install(context: Context) {
        if (installed) return
        installed = true
        val app = context.applicationContext
        val store = store(app)
        val device = device(app)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // The report must never stand in the way of the crash itself.
            runCatching { store.save(crashReport(error, device)) }
            previous?.uncaughtException(thread, error)
        }
    }

    /** The page's process crashed (not: was ended to free memory). The app lives on. */
    fun webViewCrashed(context: Context) {
        runCatching { store(context).save(webViewCrashReport(device(context))) }
    }

    private fun device(context: Context) = Device(
        manufacturer = Build.MANUFACTURER,
        model = Build.MODEL,
        android = Build.VERSION.RELEASE,
        sdk = Build.VERSION.SDK_INT,
        appVersion = BuildConfig.VERSION_NAME,
        appCode = BuildConfig.VERSION_CODE,
        webView = runCatching { WebViewCompat.getCurrentWebViewPackage(context)?.versionName }.getOrNull(),
    )
}
