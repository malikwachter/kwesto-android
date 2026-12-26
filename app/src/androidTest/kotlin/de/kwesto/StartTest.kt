package de.kwesto

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.webkit.WebView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import de.kwesto.ui.web.PetRefreshLayout
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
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

    @Test
    fun aFightHidesThePhonesBars() {
        logInQuietly()
        openApp()
        see(PracticeServer.FIGHT_ON).click()
        waitFor("the phone's bars to go") { barsShow().not().takeIf { it } }
        see(PracticeServer.FIGHT_OFF).click()
        waitFor("the phone's bars to come back") { barsShow().takeIf { it } }

        // A page that loads anew never says that no fight runs.
        see(PracticeServer.FIGHT_ON).click()
        waitFor("the phone's bars to go again") { barsShow().not().takeIf { it } }
        onPage { it.reload() }
        waitFor("the phone's bars to come back after a reload") { barsShow().takeIf { it } }
    }

    private fun barsShow(): Boolean {
        var show = true
        onPage { show = ViewCompat.getRootWindowInsets(it)?.isVisible(WindowInsetsCompat.Type.statusBars()) != false }
        return show
    }

    /** "Kwesto idea" in the share sheet is a name of its own for the app, on once the page knows ideas. */
    @Test
    fun textSharedToKwestoIdeaBecomesAnIdea() {
        logInQuietly()
        openApp()
        see(PracticeServer.GAME)
        val target = ComponentName(context, "de.kwesto.IdeaTarget")
        waitFor("the share target \"Kwesto idea\"") {
            context.packageManager.getComponentEnabledSetting(target).takeIf { it == PackageManager.COMPONENT_ENABLED_STATE_ENABLED }
        }
        context.startActivity(
            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Paint the shed")
                .setComponent(target).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        see("jump: idea")
    }

    /** Does the page's view ask Android to keep the screen on? */
    private fun staysOn(): Boolean {
        var on = false
        onPage { on = it.keepScreenOn }
        return on
    }

    /** Runs [what] with the page's view, on the main thread as Android wants it. */
    private fun onPage(what: (WebView) -> Unit) {
        val open = activities()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            open.flatMap { all(it.window.decorView) }.filterIsInstance<WebView>().firstOrNull()?.let(what)
        }
    }

    /** The value of a line of JavaScript in the page, as JSON. */
    private fun inPage(script: String): String {
        val answer = ArrayBlockingQueue<String>(1)
        onPage { page -> page.evaluateJavascript(script) { answer.offer(it) } }
        return answer.poll(WAIT, TimeUnit.MILLISECONDS) ?: error("The page did not answer")
    }

    /** A field at the end of a long form: the keyboard must cover neither it nor the form's buttons. */
    @Test
    fun theKeyboardLeavesTheFieldInView() {
        // The emulator has a real keyboard and hides Android's own; this setting shows it all the same.
        val before = device.executeShellCommand("settings get secure $ON_SCREEN").trim()
        device.executeShellCommand("settings put secure $ON_SCREEN 1")
        try {
            logInQuietly()
            openApp()
            see(PracticeServer.OPEN_FORM).click()
            see(FIELD, "the form's field").click()
            var keyboard = 0
            waitFor("the on-screen keyboard") {
                onPage { keyboard = ViewCompat.getRootWindowInsets(it)?.getInsets(WindowInsetsCompat.Type.ime())?.bottom ?: 0 }
                keyboard.takeIf { it > 0 }
            }
            Thread.sleep(2_000)   // it slides in, then the page scrolls

            var pageEnd = 0
            var windowEnd = 0
            onPage { page ->
                pageEnd = IntArray(2).also(page::getLocationInWindow)[1] + page.height
                windowEnd = page.rootView.height
                keyboard = ViewCompat.getRootWindowInsets(page)!!.getInsets(WindowInsetsCompat.Type.ime()).bottom
            }
            assertTrue("The keyboard covers the page: page ends at $pageEnd, keyboard starts at ${windowEnd - keyboard}", pageEnd <= windowEnd - keyboard)

            val page = JSONObject(inPage("""(() => {
                const box = (id) => document.getElementById(id).getBoundingClientRect();
                return { top: box("note").top, bottom: box("note").bottom, ok: box("ok").top, okBottom: box("ok").bottom,
                         formTop: box("form").top, height: innerHeight, seen: visualViewport.height, shift: visualViewport.offsetTop };
            })()"""))
            fun at(name: String) = page.getDouble(name)
            assertTrue("The buttons are not in view: $page", at("okBottom") <= at("shift") + at("seen") + 1)
            assertTrue("The field is covered: $page", at("top") >= at("formTop") - 1 && at("bottom") <= at("ok") + 1)
        } finally {
            device.executeShellCommand(if (before == "null") "settings delete secure $ON_SCREEN" else "settings put secure $ON_SCREEN $before")
        }
    }

    private companion object {
        const val ON_SCREEN = "show_ime_with_hard_keyboard"
    }

    /** One launcher entry is on at any time, and it only changes with the switch, when the app is left. */
    @Test
    fun theIconFollowsTheSchemeOnlyWithTheSwitch() {
        logInQuietly()
        openApp()
        see(PracticeServer.GAME)
        inPage("document.documentElement.dataset.theme = 'ocean'")
        waitFor("the app to know the scheme") { runBlocking { settings.loadScheme() }.takeIf { it == "ocean" } }
        device.pressHome()
        Thread.sleep(2_000)   // nothing may happen here, so there is nothing to wait for
        assertEquals(listOf(USUAL_ICON), AppIcon.shown(context))

        openApp()
        see(PracticeServer.GAME)
        switchIcon(true)
        assertEquals(listOf(USUAL_ICON), AppIcon.shown(context))   // not while the game shows
        device.pressHome()
        waitFor("the scheme's icon") { AppIcon.shown(context).takeIf { it == listOf("de.kwesto.IconOcean") } }

        openApp()
        see(PracticeServer.GAME)   // the running game came back, it was not closed
        assertEquals("\"ocean\"", inPage("document.documentElement.dataset.theme"))
        switchIcon(false)
        device.pressHome()
        waitFor("the usual icon") { AppIcon.shown(context).takeIf { it == listOf(USUAL_ICON) } }
    }

    private fun switchIcon(on: Boolean) {
        inPage("tell({type: 'app-icon', on: $on})")
        waitFor("the switch to be saved") { (runBlocking { settings.iconFollowsScheme() } == on).takeIf { it } }
    }

    /** The calendar feed's "Open in calendar app". The monitor catches the link, so the test needs no such app. */
    @Test
    fun aCalendarLinkLeavesForAnotherApp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val calendarLink = IntentFilter(Intent.ACTION_VIEW).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addDataScheme("webcal")
        }
        val monitor = instrumentation.addMonitor(calendarLink, null, true)
        try {
            logInQuietly()
            openApp()
            see(PracticeServer.GAME)
            inPage("""{
                const link = document.createElement("a");
                link.href = location.origin.replace("http", "webcal") + "/api/calendar/key.ics";
                document.body.append(link);
                link.click();
            }""")
            waitFor("the link to leave the app") { (monitor.hits == 1).takeIf { it } }
            see(PracticeServer.GAME)   // the page itself stays
        } finally {
            instrumentation.removeMonitor(monitor)
        }
    }

    @Test
    fun startsRightIntoTheGameWhenLoggedIn() {
        logInQuietly()
        openApp()
        see(PracticeServer.GAME)
        assertEquals(null, server.asked("POST /api/login"))
    }

    /** The pet hangs from the upper edge as far as you pull. Let go too early, nothing happens; pulled enough, the page loads again. */
    @Test
    fun pullingDownLoadsTheGameAgain() {
        logInQuietly()
        openApp()
        see(PracticeServer.GAME)
        fun loads() = server.requests.count { it.line == "GET /" }
        fun pull(share: Float) {
            val from = device.displayHeight / 4
            device.swipe(device.displayWidth / 2, from, device.displayWidth / 2, from + (device.displayHeight * share).toInt(), 40)
        }
        val before = loads()
        pull(0.06f)
        Thread.sleep(1_000)   // there is nothing to wait for: it must stay as it is
        assertEquals(before, loads())
        pull(0.6f)
        waitFor("the page to load again") { loads().takeIf { it > before } }
        see(PracticeServer.GAME)
        waitFor("the pet to be gone") {
            val pulling = activities().flatMap { all(it.window.decorView) }.filterIsInstance<PetRefreshLayout>()
            true.takeIf { pulling.isNotEmpty() && pulling.none { it.isRefreshing } }
        }
    }

    /** Kwesto restarts, its proxy goes on answering: the app's card instead of the proxy's page, then the game by itself. */
    @Test
    fun aProxysErrorPageIsNoGame() {
        logInQuietly()
        server.proxy = 502
        openApp()
        see(text(R.string.page_error))
        server.proxy = null
        see(PracticeServer.GAME)
        gone(text(R.string.page_error))
    }

    @Test
    fun aProxysAnswerDuringTheGameShowsTheOfflineBar() {
        logInQuietly()
        openApp()
        see(PracticeServer.GAME)
        server.proxy = 503
        see(PracticeServer.SAVE).click()
        see(text(R.string.offline))
        assertNotNull("The game must still be there", device.findObject(saying(PracticeServer.GAME)))
        server.proxy = null
        gone(text(R.string.offline))
        see(PracticeServer.GAME)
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
