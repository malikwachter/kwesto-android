package de.kwesto.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.json.JSONObject
import org.junit.Test

class AccountsTest {
    private val home = "https://kwesto.example.org"
    private val other = "https://play.example.org"
    private fun AccountList.with(origin: String, name: String, replaces: Int? = null) = loggedIn(origin, name, replaces)!!

    @Test
    fun theFirstAccountUsesTheWebViewsUsualStorage() {
        val list = AccountList().with(home, "Alex")
        assertEquals(Account(1, home, "Alex", null), list.current)
    }

    @Test
    fun aSecondOneGetsItsOwnStorageAlsoOnTheSameServer() {
        val list = AccountList().with(home, "Alex").with(home, "Robin")
        assertEquals("Robin", list.current?.name)
        assertEquals(listOf(null, "account-2"), list.list.map { it.profile })
    }

    @Test
    fun theSameAccountAgainIsOnlyRenewed() {
        val two = AccountList().with(home, "Alex").with(other, "Alex")
        val again = two.with(home, "Alex")
        assertEquals(two.list, again.list)
        assertEquals(1, again.active)
        // Also when the login was opened for the other one: that one stays.
        assertEquals(two.list, two.with(home, "Alex", replaces = 2).list)
    }

    @Test
    fun anotherNameAtALoggedOutAccountsLoginTakesItsPlace() {
        val list = AccountList().with(home, "Alex").with(home, "Robin", replaces = 1)
        // A new id: nothing kept for Alex can turn up at Robin. The usual storage is free again.
        assertEquals(listOf(Account(2, home, "Robin", null)), list.list)
        assertEquals(2, list.active)
    }

    @Test
    fun idsAreNeverGivenOutTwice() {
        val list = AccountList().with(home, "Alex").with(home, "Robin").without(2)
        assertNull(list.current)
        assertEquals(3, list.with(home, "Robin").active)
    }

    @Test
    fun noMoreThanTheRoomThereIs() {
        val full = (1..ACCOUNTS_MAX).fold(AccountList()) { list, i -> list.with(home, "hero$i") }
        assertNull(full.loggedIn(home, "one-more"))
        assertEquals(1, full.loggedIn(home, "hero1")?.active)
        assertEquals(ACCOUNTS_MAX, full.with(home, "one-more", replaces = 3).list.size)
    }

    @Test
    fun removingAnotherOneLeavesTheActiveOne() {
        assertEquals(2, AccountList().with(home, "Alex").with(home, "Robin").without(1).active)
    }

    @Test
    fun theListSurvivesBeingWrittenDown() {
        val list = AccountList().with(home, "Alex").with(other, "Robin")
        assertEquals(list, AccountList.of(list.json()))
        assertEquals(list.without(2), AccountList.of(list.without(2).json()))
        assertNull(AccountList.of(null))
        assertNull(AccountList.of("nonsense"))
    }

    @Test
    fun theOneAccountOfAnOlderApp() {
        // From v0.5 on the last login's account was kept; the server beside it may only have been typed since.
        assertEquals(Account(1, home, "Alex"), accountBefore("$home\nAlex", other, "Alex"))
        assertEquals(Account(1, home, "Alex"), accountBefore(null, home, "Alex"))
        assertNull(accountBefore(null, home, null))
        assertNull(accountBefore(null, null, null))
    }

    @Test
    fun thePageHearsOnlyHowManyThereAre() {
        val json = JSONObject(Capabilities(notify = true, exact = null, widgets = emptyList(), accounts = 2).json())
        assertEquals(setOf("count", "max"), json.getJSONObject("accounts").keys().asSequence().toSet())
        assertEquals(2, json.getJSONObject("accounts").getInt("count"))
        assertTrue(JSONObject(Capabilities(notify = true, exact = null, widgets = emptyList()).json()).isNull("accounts"))
        assertFalse(json.toString().contains("example"))
    }
}
