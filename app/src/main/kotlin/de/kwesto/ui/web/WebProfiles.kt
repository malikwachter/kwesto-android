package de.kwesto.ui.web

import android.webkit.CookieManager
import android.webkit.WebStorage
import android.webkit.WebView
import androidx.annotation.MainThread
import androidx.webkit.ProfileStore
import androidx.webkit.WebStorageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import de.kwesto.data.Account
import de.kwesto.data.AccountList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Each account's own storage in the WebView (a "profile"): its login cookie, what the page keeps, its offline
 * copy. So nothing has to be swapped or cleared when the player switches, and two accounts on one server never
 * see each other's things. One account ([Account.profile] null) uses the WebView's usual storage, as every app
 * before v0.9 did: after the update nobody has to log in again. Everything here on the main thread.
 */
object WebProfiles {
    /** Can this phone's WebView keep accounts apart? If not, there is only the one account. */
    val supported: Boolean get() = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    /** The account's cookies; null: its profile can't be opened (a WebView that can't do it any more). */
    @MainThread
    fun cookies(account: Account): CookieManager? {
        val name = account.profile ?: return CookieManager.getInstance()
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return null
        return ProfileStore.getInstance().getOrCreateProfile(name).cookieManager
    }

    @MainThread
    private fun storage(account: Account): WebStorage? {
        val name = account.profile ?: return WebStorage.getInstance()
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return null
        return ProfileStore.getInstance().getOrCreateProfile(name).webStorage
    }

    /** Must be the very first thing done with a new [view]: later Android refuses. */
    @MainThread
    fun use(view: WebView, account: Account) {
        val name = account.profile ?: return
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) WebViewCompat.setProfile(view, name)
    }

    /**
     * Logged out: what the page stored goes. Its game state lies in the service worker's cache, and
     * deleteOrigin leaves that one alone (seen on a phone): the page empties it on its own log out, and for
     * the app's log out without the page (error card, no server) the next login does (GameScreen, freshLogin).
     */
    @MainThread
    fun clearPage(account: Account) {
        runCatching { storage(account)?.deleteOrigin(account.origin) }
    }

    /**
     * The account was removed: everything in its storage goes, the service worker's cache too where the
     * WebView can do that. Waited for: the next account may log in to the same storage right after. The empty
     * profile itself is deleted at a later start ([deleteUnused]).
     */
    suspend fun clearAll(account: Account) = withContext(Dispatchers.Main) {
        withTimeoutOrNull(CLEAR_WAIT) {
            suspendCancellableCoroutine { done ->
                fun ready() { if (done.isActive) done.resume(Unit) }
                runCatching {
                    val storage = storage(account)
                    val cookies = cookies(account)
                    if (storage == null || cookies == null) {
                        ready()
                    } else if (WebViewFeature.isFeatureSupported(WebViewFeature.DELETE_BROWSING_DATA)) {
                        WebStorageCompat.deleteBrowsingData(storage) { ready() }
                    } else {
                        storage.deleteAllData()
                        cookies.removeAllCookies { ready() }
                    }
                }.onFailure { ready() }
            }
        }
        Unit
    }

    private const val CLEAR_WAIT = 5_000L

    /** At the app's start, before any profile is used (one in use can't be deleted): those of removed accounts. */
    @MainThread
    fun deleteUnused(accounts: AccountList) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) return
        val used = accounts.list.mapNotNull { it.profile }
        runCatching {
            val store = ProfileStore.getInstance()
            store.allProfileNames.filter { it.startsWith(AccountList.PROFILE_PREFIX) && it !in used }
                .forEach { name -> runCatching { store.deleteProfile(name) } }
        }
    }
}
