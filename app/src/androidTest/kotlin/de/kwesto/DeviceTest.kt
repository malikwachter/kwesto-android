package de.kwesto

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import androidx.work.WorkManager
import de.kwesto.data.Account
import de.kwesto.data.AccountList
import de.kwesto.data.Settings
import de.kwesto.reminders.CheckQueueing
import de.kwesto.reminders.Reminding
import de.kwesto.ui.lock.AppLockGate
import de.kwesto.ui.web.SessionCookie
import de.kwesto.widget.HabitWidgets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.fail
import org.junit.Before
import java.lang.reflect.Field
import java.util.regex.Pattern

/**
 * What every device test needs: the practice server, a clean app and a few helpers. The tests run
 * inside the debug app on an emulator, press its real buttons and read its real screen.
 *
 * Emulator only: they log the app out and change its settings, and one sets a screen lock. On a
 * phone every test fails before it has touched anything.
 */
abstract class DeviceTest {
    protected val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    protected val device: UiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    protected val settings = Settings(context)

    /** The active account's things on the phone. */
    protected fun own() = runBlocking { settings.active() }
    protected lateinit var server: PracticeServer

    @Before
    fun prepare() {
        check(Build.HARDWARE in listOf("ranchu", "goldfish")) { "Device tests only run on an emulator, this is ${Build.MODEL}" }
        device.wakeUp()
        device.executeShellCommand("wm dismiss-keyguard")
        // Android's own questions would lie over the app: answered before it asks.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) grant(Manifest.permission.POST_NOTIFICATIONS)
        if (Build.VERSION.SDK_INT >= 37) grant(LocalNetwork.PERMISSION)
        server = PracticeServer()
        cleanApp()
    }

    @After
    fun tidyUp() {
        if (!::server.isInitialized) return   // not an emulator: nothing was started, nothing is touched
        closeApp()
        cleanApp()
        server.close()
    }

    private fun grant(permission: String) =
        InstrumentationRegistry.getInstrumentation().uiAutomation.grantRuntimePermission(context.packageName, permission)

    /** Logged out, no reminders, no notifications, no app lock: no accounts, but the server's address stays. */
    private fun cleanApp() = runBlocking {
        withContext(Dispatchers.Main) { CookieManager.getInstance().removeAllCookies(null) }
        settings.accounts().list.forEach { account ->
            val own = settings.of(account)
            Reminding.stop(context, own)
            SessionCookie.clear(account)
            HabitWidgets.forgetChoices(context, account.id)
            own.forgetAll()
        }
        settings.editAccounts { AccountList(nextId = it.nextId) }
        // Only the app's own question to the server: the widgets' drawing runs in WorkManager too.
        WorkManager.getInstance(context).cancelUniqueWork(Reminding.WORK_SOON)
        WorkManager.getInstance(context).cancelUniqueWork(CheckQueueing.WORK)
        settings.saveExactAsked()   // the app's own question about exact alarms
        settings.saveNotifyAsked()
        settings.saveIconFollowsScheme(false)
        AppIcon.show(context, USUAL_ICON)
        settings.saveLockOn(false)
        forgetLock()
        context.getSystemService(NotificationManager::class.java).cancelAll()
    }

    /**
     * The app lock reads its setting once per process, and all tests share one. So it is put back to
     * "not read yet" by hand, otherwise only the first test would see a real start.
     */
    protected fun forgetLock() {
        lockField("loaded").setBoolean(AppLockGate, false)
        lockField("stoppedAt").set(AppLockGate, null)
        @Suppress("UNCHECKED_CAST")
        (lockField("_locked").get(AppLockGate) as MutableStateFlow<Boolean?>).value = null
    }

    protected fun lockField(name: String): Field = AppLockGate::class.java.getDeclaredField(name).apply { isAccessible = true }

    /** Logged in at the practice server without typing, for tests that are about something else. */
    protected fun logInQuietly() = runBlocking {
        val account = settings.editAccounts { it.loggedIn(server.origin, PracticeServer.NAME) }!!.current!!
        SessionCookie.store(account, "${PracticeServer.COOKIE}; Path=/; Max-Age=86400")
        Unit
    }

    /** The second practice account beside the first one, which stays the active one. */
    protected fun addSecondQuietly(): Account = runBlocking {
        val first = settings.accounts().active
        val second = settings.editAccounts { it.loggedIn(server.origin, PracticeServer.SECOND) }!!.current!!
        SessionCookie.store(second, "${PracticeServer.SECOND_COOKIE}; Path=/; Max-Age=86400")
        settings.editAccounts { it.copy(active = first) }
        second
    }

    /** Like a tap on the app's icon. */
    protected fun openApp() {
        context.startActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .setClass(context, GameActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    /** Ends every open screen of the app and waits until it is really gone. */
    protected fun closeApp() {
        activities().forEach { activity -> InstrumentationRegistry.getInstrumentation().runOnMainSync { activity.finishAndRemoveTask() } }
        waitFor("the app to close") { activities().isEmpty().takeIf { it } }
    }

    protected fun activities(): List<Activity> {
        var open = emptyList<Activity>()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val monitor = ActivityLifecycleMonitorRegistry.getInstance()
            open = Stage.entries.filter { it != Stage.DESTROYED }.flatMap { monitor.getActivitiesInStage(it) }.distinct()
        }
        return open
    }

    /** [view] and everything inside it. */
    protected fun all(view: View): List<View> =
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { all(view.getChildAt(it)) } else emptyList()

    protected fun text(id: Int, vararg values: Any): String = context.getString(id, *values)

    /** Text on the screen, upper or lower case: the app's buttons and titles are written in capitals. */
    protected fun saying(words: String): BySelector = By.text(Pattern.compile(".*" + Pattern.quote(words) + ".*", Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE or Pattern.DOTALL))

    protected fun see(words: String): UiObject2 = see(saying(words), "\"$words\"")

    /** A button with exactly these words: a hint above it may name it too. */
    protected fun seeButton(words: String): UiObject2 =
        see(By.text(Pattern.compile(Pattern.quote(words), Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE)), "the button \"$words\"")

    protected fun see(what: BySelector, name: String): UiObject2 =
        device.wait(Until.findObject(what), WAIT)
            ?: throw AssertionError("Not on the screen: $name. It says ${onScreen()}, the app asked for ${server.requests.map { it.line }.distinct()}")

    /** Every text on the screen, for the message of a failed test: did the page come, and with what? */
    private fun onScreen(): List<String> =
        device.findObjects(By.text(Pattern.compile(".+", Pattern.DOTALL))).mapNotNull { part -> runCatching { part.text }.getOrNull() }   // gone meanwhile

    protected fun gone(words: String) {
        if (device.wait(Until.gone(saying(words)), WAIT) != true) fail("Still on the screen: \"$words\"")
    }

    /** The login's text fields, top to bottom, once there are [count] of them. */
    protected fun fields(count: Int): List<UiObject2> =
        waitFor("$count text fields") { device.findObjects(FIELD).takeIf { it.size == count } }.sortedBy { it.visibleBounds.top }

    /** Asks again and again until there is an answer; none in time: the test fails, naming [what] was missing. */
    protected fun <T : Any> waitFor(what: String, ask: () -> T?): T {
        val end = System.currentTimeMillis() + WAIT
        while (System.currentTimeMillis() < end) {
            ask()?.let { return it }
            Thread.sleep(100)
        }
        throw AssertionError("Waited in vain for $what")
    }

    protected companion object {
        /** Long on purpose: an emulator's first WebView start is slow. A test goes on as soon as it can. */
        const val WAIT = 20_000L

        val FIELD: BySelector = By.clazz("android.widget.EditText")
    }
}
