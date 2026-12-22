package de.kwesto

import androidx.test.ext.junit.runners.AndroidJUnit4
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
    private val field = By.clazz("android.widget.EditText")

    private fun fields(count: Int) = waitFor("$count text fields") { device.findObjects(field).takeIf { it.size == count } }
        .sortedBy { it.visibleBounds.top }

    @Test
    fun logsInAndShowsTheGame() {
        openApp()
        // The address of an earlier test may still be known: then step 2 shows, and "change" leads back.
        see(field, "the login")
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
