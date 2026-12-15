package de.kwesto.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.InetAddress
import java.net.SocketException
import java.net.UnknownHostException

class NetworkTest {
    // Literal addresses: InetAddress doesn't ask any DNS for these.
    private fun local(address: String) = isLocalAddress(InetAddress.getByName(address))

    @Test
    fun homeNetworksAreLocal() {
        assertTrue(local("192.168.1.20"))
        assertTrue(local("10.0.0.5"))
        assertTrue(local("172.16.3.4"))
        assertTrue(local("169.254.1.1"))
        assertTrue(local("fd12:3456::1"))
        assertTrue(local("fe80::1"))
    }

    @Test
    fun internetIsNotLocal() {
        assertFalse(local("93.184.216.34"))
        assertFalse(local("2a00:1450:4001::1"))
        assertFalse(local("172.32.0.1"))
    }

    @Test
    fun failuresAreSorted() {
        assertEquals(Unreachability.UnknownName, unreachability(UnknownHostException("kwesto.home.example")))
        assertEquals(
            Unreachability.Blocked,
            unreachability(ConnectException("failed to connect").apply { initCause(SocketException("EPERM (Operation not permitted)")) }),
        )
        assertEquals(Unreachability.Other("ConnectException"), unreachability(ConnectException("ECONNREFUSED")))
    }
}
