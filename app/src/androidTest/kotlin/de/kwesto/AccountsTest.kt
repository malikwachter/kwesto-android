package de.kwesto

import de.kwesto.data.QueuedCheck
import de.kwesto.reminders.CheckQueueing
import de.kwesto.reminders.Reminding
import de.kwesto.widget.HabitWidgets
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Two accounts on one phone, here on the same server: the hardest case, both use the same cookie name. */
class AccountsTest : DeviceTest() {
    private fun playing(name: String) = see("playing: $name")

    private fun openSwitcher() {
        see(PracticeServer.SHOW_ACCOUNTS).click()
        see(text(R.string.accounts_title))
    }

    private fun logIn(name: String) {
        fields(2).let { (user, password) ->
            user.text = name
            password.text = PracticeServer.PASSWORD
        }
        see(text(R.string.login_go)).click()
    }

    @Test
    fun switchingThereAndBackKeepsBothLogins() {
        logInQuietly()
        addSecondQuietly()
        openApp()
        playing(PracticeServer.NAME)
        see(PracticeServer.STORE).click()
        see(PracticeServer.STORED)

        openSwitcher()
        seeButton(PracticeServer.SECOND).click()
        playing(PracticeServer.SECOND)
        see(PracticeServer.NOT_STORED)   // the first one's offline copy isn't the second one's

        openSwitcher()
        seeButton(PracticeServer.NAME).click()
        playing(PracticeServer.NAME)
        see(PracticeServer.STORED)   // and it is still there
    }

    /** With no screen open: the reminders ask as whoever is active, also with a login in a profile of its own. */
    @Test
    fun theBackgroundAsksAsTheActiveAccount() = runBlocking {
        logInQuietly()
        val second = addSecondQuietly()
        Reminding.refresh(context)
        assertEquals(listOf("tester /api/widget"), server.players.toList())
        server.players.clear()
        Reminding.switchTo(context) { settings.editAccounts { it.copy(active = second.id) } }
        Reminding.refresh(context)
        assertTrue(server.players.isNotEmpty())
        assertTrue(server.players.all { it.startsWith("second ") })
    }

    @Test
    fun aWaitingTickStaysWithItsAccount() = runBlocking {
        logInQuietly()
        val second = addSecondQuietly()
        val first = settings.active()
        first.editQueue { it + QueuedCheck(7, PracticeServer.DAY) }
        Reminding.switchTo(context) { settings.editAccounts { it.copy(active = second.id) } }
        CheckQueueing.send(context, settings.active())
        assertFalse(server.players.any { "/check" in it })
        assertEquals(1, first.waitingCount())

        // A row of the first account's widget, tapped right after the switch: nothing for the second one.
        HabitWidgets.tap(context, first.account!!.id, PracticeServer.HABIT)
        assertFalse(server.players.any { "/tap" in it })

        Reminding.switchTo(context) { settings.editAccounts { it.copy(active = first.account!!.id) } }
        CheckQueueing.send(context, settings.active())
        assertEquals(listOf("tester /api/quests/7/check"), server.players.filter { "/check" in it })
        assertEquals(0, first.waitingCount())
    }

    /** Too old for now, but its day may still be marked as an outage day: the tick waits on, and isn't sent again at once. */
    @Test
    fun aTickThatMayStillCountIsKept() = runBlocking {
        logInQuietly()
        val own = settings.active()
        own.editQueue { it + QueuedCheck(7, OLD_DAY) + QueuedCheck(8, OLD_DAY) }
        server.refuse = "error.late_too_old"
        server.again = true
        repeat(2) { CheckQueueing.send(context, own) }
        assertEquals(1, server.players.count { "/check" in it })   // one answer holds for the whole day
        assertEquals(2, own.waitingCount())
        assertFalse(CheckQueueing.moreToSend(own))
    }

    @Test
    fun anAccountIsAddedAndRemoved() {
        logInQuietly()
        openApp()
        playing(PracticeServer.NAME)
        openSwitcher()
        see(text(R.string.accounts_add)).click()
        see(text(R.string.server_title))
        fields(1).single().text = server.origin
        see(text(R.string.server_connect)).click()
        see(text(R.string.login_go))
        logIn(PracticeServer.SECOND)
        playing(PracticeServer.SECOND)

        openSwitcher()
        seeButton(PracticeServer.NAME).longClick()
        see(text(R.string.accounts_remove_hint))
        seeButton(text(R.string.accounts_remove_go)).click()
        waitFor("only one account to be left") { runBlocking { settings.accounts().list }.singleOrNull()?.takeIf { it.name == PracticeServer.SECOND } }
        // Its login ends at the server too, and only its own.
        waitFor("the server to hear of it") { server.players.filter { "/logout" in it }.takeIf { it == listOf("tester /api/logout") } }
        device.pressBack()
        playing(PracticeServer.SECOND)
    }

    /** Back while adding an account: the game of the one that still plays. */
    @Test
    fun backFromAddingLeadsToTheGame() {
        logInQuietly()
        openApp()
        openSwitcher()
        see(text(R.string.accounts_add)).click()
        see(text(R.string.server_title))
        device.pressBack()
        playing(PracticeServer.NAME)
    }

    @Test
    fun loggingOutOffersTheOthers() {
        logInQuietly()
        addSecondQuietly()
        openApp()
        see(PracticeServer.LOG_OUT).click()
        see(text(R.string.accounts_logged_out))
        see(text(R.string.accounts_log_in_again))   // the first one stays in the list
        seeButton(PracticeServer.SECOND).click()
        playing(PracticeServer.SECOND)
    }

    private companion object {
        /** Not [PracticeServer.DAY]: the app leaves this day alone for an hour, also in the tests after this one. */
        const val OLD_DAY = "2026-12-18"
    }
}
