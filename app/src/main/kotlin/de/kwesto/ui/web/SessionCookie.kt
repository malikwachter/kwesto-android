package de.kwesto.ui.web

import android.content.Context
import android.os.Build
import android.webkit.WebSettings
import de.kwesto.BuildConfig
import de.kwesto.data.SESSION_COOKIE
import de.kwesto.data.appAgentMark
import de.kwesto.data.Account
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

/**
 * The login lives in one place only: the WebView's cookie store, as the server's own cookie
 * (HttpOnly, Secure). The native login puts it there; the page uses it like in a browser.
 * The app never keeps the password. Each account has its own store (WebProfiles.kt), so two accounts on
 * one server don't share a login. The main thread: Android wants it for a profile's store.
 */
object SessionCookie {
    suspend fun exists(account: Account): Boolean = header(account) != null

    private fun hasSession(cookies: String): Boolean = cookies.split(";").any {
        val (name, value) = it.split("=", limit = 2).let { p -> p[0].trim() to p.getOrElse(1) { "" }.trim() }
        name == SESSION_COOKIE && value.isNotEmpty()
    }

    /**
     * [setCookie] is the server's whole Set-Cookie header (with Path, Max-Age, Secure, HttpOnly).
     * False: this WebView can't open the account's store (any more), nothing was stored.
     */
    suspend fun store(account: Account, setCookie: String): Boolean = withContext(Dispatchers.Main) {
        val cookies = WebProfiles.cookies(account) ?: return@withContext false
        suspendCancellableCoroutine { done -> cookies.setCookie(account.origin, setCookie) { done.resume(Unit) } }
        cookies.flush()   // written to disk now, not some time later: survives the app being closed
        true
    }

    /** The cookies as a browser sends them ("name=value; …"), for the app's own calls as the player. Logged out: null. */
    suspend fun header(account: Account): String? = withContext(Dispatchers.Main) {
        WebProfiles.cookies(account)?.getCookie(account.origin)?.takeIf(::hasSession)
    }

    suspend fun clear(account: Account) {
        store(account, "$SESSION_COOKIE=; Path=/; Max-Age=0")
    }
}

/**
 * The WebView's own User-Agent plus the app's name, version and the phone's model. The server names
 * a login after it in ⚙ ("Kwesto App · Pixel 8"); the native login and the WebView send the same one.
 */
fun appUserAgent(context: Context): String =
    "${WebSettings.getDefaultUserAgent(context)} ${appAgentMark(BuildConfig.VERSION_NAME, Build.MODEL.orEmpty())}"
