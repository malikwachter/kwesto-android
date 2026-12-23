package de.kwesto

import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import de.kwesto.data.OWN_SCREEN_GRACE
import de.kwesto.ui.lock.AppLockGate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The app lock hides the game until Android's own unlock dialog said yes. */
@RunWith(AndroidJUnit4::class)
class AppLockTest : DeviceTest() {
    private var pinSet = false
    private val prompt = By.text(text(R.string.lock_prompt_title))

    /** There is only something to unlock with when the device has a screen lock: a PIN, for this test. */
    @Before
    fun setPin() {
        assumeTrue("The unlock dialog is Android's own from Android 10 on", Build.VERSION.SDK_INT >= 29)
        val said = device.executeShellCommand("locksettings set-pin $PIN")
        pinSet = true
        waitFor("the PIN to be set (Android said: $said)") { AppLockGate.canLock(context).takeIf { it } }
    }

    @After
    fun removePin() {
        if (pinSet) device.executeShellCommand("locksettings clear --old $PIN")
    }

    @Test
    fun hidesTheGameUntilUnlocked() {
        startLocked()

        // Android's dialog comes by itself. Cancelled: the lock screen stays, nothing of the game shows.
        dialogOpens()
        device.pressBack()
        see(text(R.string.lock_locked))
        // The page has loaded below by now, so it is really the lock that hides it.
        pageLoaded()
        assertFalse("The game shows through the lock", device.hasObject(saying(PracticeServer.GAME)))

        // Back leaves the app, it never leads into the game.
        device.pressBack()
        assertTrue("Back must leave the app", device.wait(Until.gone(By.pkg(context.packageName).depth(0)), WAIT))
        openApp()
        // If Android ended the screen meanwhile, a new one starts and asks by itself again: cancelled too.
        if (device.wait(Until.hasObject(prompt), 5_000) == true) {
            Thread.sleep(1_000)
            device.pressBack()
        }
        see(text(R.string.lock_locked))
        assertFalse("The game shows through the lock", device.hasObject(saying(PracticeServer.GAME)))

        see(text(R.string.lock_unlock)).click()
        unlock()
    }

    /** A picker the app opens itself is no leaving, unless the phone lies around in it for long. */
    @Test
    fun anOwnScreenDoesNotLockAtOnce() {
        startLocked()
        unlock()
        openPicker()
        leavePicker()
        see(PracticeServer.GAME)
        assertNotEquals("Locked after the app's own folder picker", true, device.wait(Until.hasObject(prompt), 3_000))

        openPicker()
        // Not really waiting two minutes: the time of leaving is moved back instead.
        lockField("stoppedAt").set(AppLockGate, SystemClock.elapsedRealtime() - (OWN_SCREEN_GRACE + 1) * 1_000L)
        leavePicker()
        unlock()

        device.pressHome()
        left()
        openApp()
        dialogOpens()   // left with Home: locked at once
    }

    /** A dialog is a window of its own and could lie above the lock screen. */
    @Test
    fun noDialogOfTheAppShowsAboveTheLock() {
        startLocked()
        unlock()
        see(PracticeServer.SHOW_ABOUT).click()
        see(text(R.string.about_title))
        device.pressHome()
        left()
        openApp()
        dialogOpens()
        device.pressBack()
        see(text(R.string.lock_locked))
        assertFalse("\"About\" lies above the lock", device.hasObject(saying(text(R.string.about_title))))
    }

    /** With a keyboard: no key reaches the game behind the lock, and the first one does after unlocking. */
    @Test
    fun keysReachTheGameOnlyWhenUnlocked() {
        startLocked()
        dialogOpens()
        device.pressBack()
        see(text(R.string.lock_locked))
        pageLoaded()
        repeat(4) { device.pressKeyCode(KeyEvent.KEYCODE_TAB) }
        device.pressKeyCode(KeyEvent.KEYCODE_A)
        Thread.sleep(2_000)
        assertNull("A key reached the game behind the lock", server.asked(KEY))

        see(text(R.string.lock_unlock)).click()
        unlock()
        device.pressKeyCode(KeyEvent.KEYCODE_TAB)
        waitFor("the key to reach the game") { server.asked(KEY) }
    }

    private fun startLocked() {
        logInQuietly()
        runBlocking {
            settings.saveLockAfter(0)
            settings.saveLockOn(true)
        }
        forgetLock()
        openApp()
    }

    private fun pageLoaded() {
        waitFor("the page to load") { server.requests.firstOrNull { it.line == "GET /" } }
        Thread.sleep(2_000)
    }

    /** Types the PIN into Android's dialog; the game shows. */
    private fun unlock() {
        dialogOpens()
        device.executeShellCommand("input text $PIN")
        device.executeShellCommand("input keyevent KEYCODE_ENTER")
        see(PracticeServer.GAME)
    }

    private fun left() =
        assertTrue("The app must be gone from the screen", device.wait(Until.gone(By.pkg(context.packageName).depth(0)), WAIT))

    private fun openPicker() {
        see(PracticeServer.PICK_FOLDER).click()
        left()
    }

    /** Android's folder picker may need more than one back (its own menus). */
    private fun leavePicker() {
        repeat(4) {
            Thread.sleep(1_000)
            if (device.hasObject(By.pkg(context.packageName).depth(0)) || device.hasObject(prompt)) return
            device.pressBack()
        }
    }

    private fun dialogOpens() {
        see(prompt, "Android's unlock dialog")
        Thread.sleep(1_000)   // it slides in; keys pressed before that are lost
    }

    private companion object {
        const val PIN = "1234"
        const val KEY = "POST /api/practice-key"
    }
}
