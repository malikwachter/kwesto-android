package de.kwesto.data

import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.URISyntaxException
import java.util.Locale

/** What can be wrong with a typed server address. */
enum class AddressProblem { EMPTY, INVALID, HTTPS_ONLY }

/** The typed address as an origin ("https://kwesto.example.com"), or why it doesn't work. */
sealed interface AddressResult {
    data class Ok(val origin: String) : AddressResult
    data class Error(val problem: AddressProblem) : AddressResult
}

/**
 * Turns what the player typed into the server's origin: scheme, host and port, nothing else.
 * "kwesto.example.com" becomes "https://kwesto.example.com". A path is dropped: the server's page
 * and API always live at the root ("/" and "/api/…"), so a pasted "…/#imprint" still works.
 *
 * Plain HTTP only when [allowHttp] (debug builds, for a local test server): the server sends its
 * login cookie over HTTPS only, so a release build would fail later with a confusing error.
 */
fun parseServerAddress(input: String, allowHttp: Boolean = false): AddressResult {
    val text = input.trim()
    if (text.isEmpty()) return AddressResult.Error(AddressProblem.EMPTY)
    val withScheme = if ("://" in text) text else "https://$text"
    val uri = try {
        URI(withScheme)
    } catch (_: URISyntaxException) {
        return AddressResult.Error(AddressProblem.INVALID)
    }
    val scheme = uri.scheme?.lowercase(Locale.ROOT)
    val host = uri.host?.lowercase(Locale.ROOT)
    if (scheme !in setOf("https", "http") || host.isNullOrEmpty() || uri.rawUserInfo != null) {
        return AddressResult.Error(AddressProblem.INVALID)
    }
    if (scheme == "http" && !allowHttp) return AddressResult.Error(AddressProblem.HTTPS_ONLY)
    val defaultPort = if (scheme == "https") 443 else 80
    val port = if (uri.port == -1 || uri.port == defaultPort) "" else ":${uri.port}"
    return AddressResult.Ok("$scheme://$host$port")
}

/** "https://kwesto.example.com" -> "kwesto.example.com": shorter, for showing it on screen. */
fun shortAddress(origin: String): String = origin.removePrefix("https://")

/**
 * The login cookie from the server's Set-Cookie headers, or null. The server calls it "kw_session";
 * an empty value (after logout) doesn't count.
 */
fun findSessionCookie(setCookieHeaders: List<String>): String? =
    setCookieHeaders.firstOrNull { header ->
        val (name, value) = header.substringBefore(";").split("=", limit = 2).let {
            it[0].trim() to it.getOrElse(1) { "" }.trim()
        }
        name == SESSION_COOKIE && value.isNotEmpty()
    }

/** Name of the server's login cookie. */
const val SESSION_COOKIE = "kw_session"

/**
 * Is [address] in a local network: private IPv4 (10/8, 172.16/12, 192.168/16), link-local,
 * the own device, or an IPv6 unique local address (fc00::/7)? Android 17 guards these.
 */
fun isLocalAddress(address: InetAddress): Boolean =
    address.isSiteLocalAddress || address.isLinkLocalAddress || address.isLoopbackAddress ||
        (address is Inet6Address && (address.address[0].toInt() and 0xFE) == 0xFC)
