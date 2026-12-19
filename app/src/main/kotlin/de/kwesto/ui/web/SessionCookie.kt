package de.kwesto.ui.web

import android.content.Context
import android.os.Build
import android.webkit.CookieManager
import android.webkit.WebSettings
import de.kwesto.BuildConfig
import de.kwesto.data.SESSION_COOKIE
import de.kwesto.data.appAgentMark
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * The login lives in one place only: the WebView's cookie store, as the server's own cookie
 * (HttpOnly, Secure). The native login puts it there; the page uses it like in a browser.
 * The app never keeps the password.
 */
object SessionCookie {
    private val cookies: CookieManager get() = CookieManager.getInstance()

    fun exists(origin: String): Boolean =
        cookies.getCookie(origin).orEmpty().split(";").any {
            val (name, value) = it.split("=", limit = 2).let { p -> p[0].trim() to p.getOrElse(1) { "" }.trim() }
            name == SESSION_COOKIE && value.isNotEmpty()
        }

    /** [setCookie] is the server's whole Set-Cookie header (with Path, Max-Age, Secure, HttpOnly). */
    suspend fun store(origin: String, setCookie: String) {
        suspendCancellableCoroutine { done -> cookies.setCookie(origin, setCookie) { done.resume(Unit) } }
        cookies.flush()   // written to disk now, not some time later: survives the app being closed
    }

    /** The cookies as a browser sends them ("name=value; …"), for the app's own calls as the player. Logged out: null. */
    fun header(origin: String): String? = if (exists(origin)) cookies.getCookie(origin) else null

    suspend fun clear(origin: String) = store(origin, "$SESSION_COOKIE=; Path=/; Max-Age=0")
}

/**
 * The WebView's own User-Agent plus the app's name, version and the phone's model. The server names
 * a login after it in ⚙ ("Kwesto App · Pixel 8"); the native login and the WebView send the same one.
 */
fun appUserAgent(context: Context): String =
    "${WebSettings.getDefaultUserAgent(context)} ${appAgentMark(BuildConfig.VERSION_NAME, Build.MODEL.orEmpty())}"
