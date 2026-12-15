package de.kwesto.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerAddressTest {
    private fun ok(input: String, allowHttp: Boolean = false) =
        (parseServerAddress(input, allowHttp) as AddressResult.Ok).origin

    private fun problem(input: String, allowHttp: Boolean = false) =
        (parseServerAddress(input, allowHttp) as AddressResult.Error).problem

    @Test
    fun bareHostGetsHttps() = assertEquals("https://kwesto.example.com", ok("kwesto.example.com"))

    @Test
    fun spacesCapitalsAndPathAreDropped() =
        assertEquals("https://kwesto.example.com", ok("  HTTPS://Kwesto.Example.com/#imprint "))

    @Test
    fun ownPortStaysDefaultPortGoes() {
        assertEquals("https://example.com:8443", ok("example.com:8443"))
        assertEquals("https://example.com", ok("https://example.com:443/"))
    }

    @Test
    fun plainHttpOnlyWhenAllowed() {
        assertEquals(AddressProblem.HTTPS_ONLY, problem("http://192.168.1.20:8080"))
        assertEquals("http://192.168.1.20:8080", ok("http://192.168.1.20:8080", allowHttp = true))
    }

    @Test
    fun brokenAddresses() {
        assertEquals(AddressProblem.EMPTY, problem("   "))
        assertEquals(AddressProblem.INVALID, problem("ftp://example.com"))
        assertEquals(AddressProblem.INVALID, problem("https://user:secret@example.com"))
        assertEquals(AddressProblem.INVALID, problem("not an address"))
    }

    @Test
    fun shortAddressDropsHttps() = assertEquals("kwesto.example.com", shortAddress("https://kwesto.example.com"))

    @Test
    fun sessionCookieIsFound() {
        val header = "kw_session=1.abc.123.sig; Path=/; HttpOnly; SameSite=Lax; Max-Age=7776000; Secure"
        assertEquals(header, findSessionCookie(listOf("other=1; Path=/", header)))
    }

    @Test
    fun emptySessionCookieDoesNotCount() {
        assertNull(findSessionCookie(listOf("kw_session=; Path=/; Max-Age=0")))
        assertNull(findSessionCookie(emptyList()))
    }
}
