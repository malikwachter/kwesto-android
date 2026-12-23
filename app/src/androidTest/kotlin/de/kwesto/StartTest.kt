package de.kwesto

import android.view.View
import android.view.ViewGroup
import android.webkit.WebView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Starting the app, logging in by hand, and what "back" does in the game. */
@RunWith(AndroidJUnit4::class)
class StartTest : DeviceTest() {
    @Test
    fun logsInAndShowsTheGame() {
        openApp()
        // The address of an earlier test may still be known: then step 2 shows, and "change" leads back.
        see(FIELD, "the login")
        if (!device.hasObject(saying(text(R.string.server_title)))) see(text(R.string.server_change)).click()
        see(text(R.string.server_title))
        fields(1).single().text = server.origin
        see(text(R.string.server_connect)).click()

        see(text(R.string.login_go))
        fields(2).let { (name, password) ->
            name.text = PracticeServer.NAME
            password.text = "wrong"
        }
        see(text(R.string.login_go)).click()
        see(text(R.string.error_wrong_password))

        fields(2)[1].text = PracticeServer.PASSWORD
        see(text(R.string.login_go)).click()
        see(PracticeServer.GAME)
    }

    /** Else the next account would see the last one's game without a network. */
    @Test
    fun aNewLoginDropsThePagesStoredAnswers() {
        logInQuietly()
        openApp()
        see(PracticeServer.STORE).click()
        see(PracticeServer.STORED)

        see(PracticeServer.LOG_OUT).click()
        see(text(R.string.logged_out))
        fields(2).let { (name, password) ->
            name.text = PracticeServer.NAME
            password.text = PracticeServer.PASSWORD
        }
        see(text(R.string.login_go)).click()
        see(PracticeServer.NOT_STORED)
    }

    @Test
    fun theScreenStaysOnOnlyDuringABattle() {
        logInQuietly()
        openApp()
        see(PracticeServer.BATTLE_ON).click()
        waitFor("the screen to stay on") { staysOn().takeIf { it } }
        see(PracticeServer.BATTLE_OFF).click()
        waitFor("the screen to sleep as usual again") { staysOn().not().takeIf { it } }
    }

    /** Does the page's view ask Android to keep the screen on? */
    private fun staysOn(): Boolean {
        fun all(view: View): Sequence<View> =
            sequenceOf(view) + if (view is ViewGroup) (0 until view.childCount).asSequence().flatMap { all(view.getChildAt(it)) } else emptySequence()
        val open = activities()
        var on = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            on = open.any { activity -> all(activity.window.decorView).any { it is WebView && it.keepScreenOn } }
        }
        return on
    }

    @Test
    fun startsRightIntoTheGameWhenLoggedIn() {
        logInQuietly()
        openApp()
        see(PracticeServer.GAME)
        assertEquals(null, server.asked("POST /api/login"))
    }

    @Test
    fun backLeavesATopicInTheSettingsFirst() {
        logInQuietly()
        openApp()
        see(PracticeServer.GAME)
        see(PracticeServer.OPEN_TOPIC).click()
        see(PracticeServer.TOPIC)

        device.pressBack()
        gone(PracticeServer.TOPIC)
        assertNotNull("The game must still be there", device.findObject(saying(PracticeServer.GAME)))
    }

    @Test
    fun backClosesThePopupFirstThenLeavesTheApp() {
        logInQuietly()
        openApp()
        see(PracticeServer.GAME)
        see(PracticeServer.OPEN_POPUP).click()
        see(PracticeServer.POPUP)

        device.pressBack()
        gone(PracticeServer.POPUP)
        assertNotNull("The game must still be there", device.findObject(saying(PracticeServer.GAME)))

        device.pressBack()
        assertTrue("Back must leave the app", device.wait(Until.gone(By.pkg(context.packageName).depth(0)), WAIT))
    }
}
