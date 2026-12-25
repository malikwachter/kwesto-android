package de.kwesto.data

import org.json.JSONArray
import org.json.JSONObject

/*
 * Several accounts on one phone, on any mix of servers. One of them is active: the game, the widgets, the
 * reminders and the offline ticks are its. The others keep their things and wait. Here the list and its
 * rules; what is kept for each account is in AccountSettings.kt.
 */

/** So many accounts fit on one phone. */
const val ACCOUNTS_MAX = 6

/** The account made from what an app before v0.9 kept (it knew only one). */
const val FIRST_ACCOUNT = 1

/**
 * One account on this phone. [id]: never given out twice, so nothing kept for a removed account can turn
 * up at a later one. [name]: as typed at the login (the server tells upper and lower case apart).
 * [profile]: its own storage in the WebView (ui/web/WebProfiles.kt), null = the WebView's usual one.
 */
data class Account(val id: Int, val origin: String, val name: String, val profile: String? = null) {
    fun isAt(origin: String, name: String) = this.origin == origin && this.name == name
}

/** The [list], which one is [active] (null: none, e.g. the active one was removed) and the [nextId] to give out. */
data class AccountList(val list: List<Account> = emptyList(), val active: Int? = null, val nextId: Int = FIRST_ACCOUNT) {
    val current: Account? get() = list.firstOrNull { it.id == active }

    fun byId(id: Int?): Account? = list.firstOrNull { it.id == id }

    /**
     * Somebody logged in as [name] at [origin]: their account is the active one now. [replaces]: the login
     * was for this account (it was logged out). Another name there takes its place, as in the app before v0.9.
     * Null [replaces] adds an account. The same account again is only renewed.
     * Null: no room for one more.
     */
    fun loggedIn(origin: String, name: String, replaces: Int? = null): AccountList? {
        list.firstOrNull { it.isAt(origin, name) }?.let { return copy(active = it.id) }
        val kept = list.filter { it.id != replaces }
        if (kept.size >= ACCOUNTS_MAX) return null
        // The WebView's usual storage is for one account; whoever comes while it is free gets it. So with one
        // account nothing is different from before, also on a WebView that can't do more.
        val profile = if (kept.none { it.profile == null }) null else "$PROFILE_PREFIX$nextId"
        return AccountList(kept + Account(nextId, origin, name, profile), nextId, nextId + 1)
    }

    fun without(id: Int): AccountList = copy(list = list.filter { it.id != id }, active = active.takeIf { it != id })

    fun json(): String = JSONObject()
        .put("active", active ?: JSONObject.NULL)
        .put("next", nextId)
        .put("list", JSONArray(list.map {
            JSONObject().put("id", it.id).put("origin", it.origin).put("name", it.name).put("profile", it.profile ?: JSONObject.NULL)
        }))
        .toString()

    companion object {
        const val PROFILE_PREFIX = "account-"

        /** Null: no list yet (or nothing readable in it). */
        fun of(text: String?): AccountList? = runCatching {
            val json = JSONObject(text ?: return null)
            val list = json.getJSONArray("list")
            AccountList(
                List(list.length()) { list.getJSONObject(it) }.map {
                    Account(it.getInt("id"), it.getString("origin"), it.getString("name"), if (it.isNull("profile")) null else it.getString("profile"))
                },
                if (json.isNull("active")) null else json.getInt("active"),
                json.getInt("next"),
            )
        }.getOrNull()
    }
}

/**
 * The one account of an app before v0.9, from what it kept: [account] = server and name of its last login
 * ("origin\nname", from v0.5 on), before that [origin] and [name] on their own. Null: nobody ever logged in.
 * The server alone means nothing: it was saved as soon as its address was typed.
 */
fun accountBefore(account: String?, origin: String?, name: String?): Account? {
    val at = account?.substringBefore('\n', "")?.takeIf { it.isNotEmpty() } ?: origin
    val who = account?.substringAfter('\n', "")?.takeIf { it.isNotEmpty() } ?: name
    return if (at.isNullOrEmpty() || who.isNullOrEmpty()) null else Account(FIRST_ACCOUNT, at, who)
}
