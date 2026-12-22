package de.kwesto

import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import de.kwesto.ui.lock.AppLockGate
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertFalse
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
        logInQuietly()
        runBlocking { settings.saveLockOn(true) }
        forgetLock()
        openApp()

        // Android's dialog comes by itself. Cancelled: the lock screen stays, nothing of the game shows.
        dialogOpens()
        device.pressBack()
        see(text(R.string.lock_locked))
        // The page has loaded below by now, so it is really the lock that hides it.
        waitFor("the page to load") { server.requests.firstOrNull { it.line == "GET /" } }
        Thread.sleep(2_000)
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
        dialogOpens()
        device.executeShellCommand("input text $PIN")
        device.executeShellCommand("input keyevent KEYCODE_ENTER")
        see(PracticeServer.GAME)
    }

    private fun dialogOpens() {
        see(prompt, "Android's unlock dialog")
        Thread.sleep(1_000)   // it slides in; keys pressed before that are lost
    }

    private companion object {
        const val PIN = "1234"
    }
}
