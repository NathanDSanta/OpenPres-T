package com.nathandsanta.openpres.translation

import java.net.Inet4Address
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressesTest {
    @Test
    fun typedAddressesGetTheDefaultPort() {
        assertEquals("http://192.168.1.20:8787", Addresses.normalize(" 192.168.1.20 "))
        assertEquals("http://studio-pc:9000", Addresses.normalize("studio-pc:9000/"))
        assertEquals("https://openpres.example:8787", Addresses.normalize("https://openpres.example"))
        assertEquals("http://[fe80::1]:8787", Addresses.normalize("[fe80::1]"))
        assertNull(Addresses.normalize(""))
        assertNull(Addresses.normalize("studio pc"))
        assertNull(Addresses.normalize("studio-pc:99999"))
        assertNull("its colons aren't a port", Addresses.normalize("fe80::1"))
    }

    @Test
    fun ipv6AddressesAreRecognized() {
        assertTrue(Addresses.isIpv6("fe80::1"))
        assertTrue(Addresses.isIpv6("fe80::1%wlan0"))
        assertTrue(Addresses.isIpv6("[2001:db8::7]:8787"))
        assertTrue("saved by 0.1.0", Addresses.isIpv6("http://[fe80::1%25wlan0]:8787"))
        assertFalse(Addresses.isIpv6("192.168.1.20:8787"))
        assertFalse(Addresses.isIpv6("http://studio-pc:8787"))
    }

    @Test
    fun foundServersInBrackets() {
        assertEquals("http://192.168.1.20:8787", Addresses.of("192.168.1.20", 8787))
        assertEquals("http://[fe80::1%25wlan0]:8787", Addresses.of("fe80::1%wlan0", 8787))
    }

    @Test
    fun foundServersUseTheirIpv4Address() {
        val ip = { text: String -> InetAddress.getByName(text) }
        assertEquals("192.168.1.20", Addresses.ipv4(listOf(ip("fe80::1"), ip("192.168.1.20"), ip("10.0.0.5"))))
        assertEquals("10.0.0.5", Addresses.ipv4(listOf(ip("10.0.0.5"))))
        assertNull("only IPv6: not used", Addresses.ipv4(listOf(ip("fe80::1"), ip("2001:db8::7"))))
        assertNull(Addresses.ipv4(emptyList()))
    }

    @Test
    fun theAddressOnThePhonesNetworkComesFirst() {
        val ip = { text: String -> InetAddress.getByName(text) }
        val wifi = Addresses.Network(ip("192.168.1.37") as Inet4Address, 24)
        // A computer with WSL, a VPN and the church's Wi-Fi.
        val server = listOf(ip("172.25.160.1"), ip("100.84.3.9"), ip("fe80::1"), ip("192.168.1.20"))
        assertEquals("192.168.1.20", Addresses.ipv4(server, listOf(wifi)))
        assertEquals("none on the phone's network: the first", "172.25.160.1", Addresses.ipv4(server, listOf(Addresses.Network(ip("10.0.0.8") as Inet4Address, 8))))
        assertEquals("172.25.160.1", Addresses.ipv4(server))
    }

    @Test
    fun networksByPrefix() {
        val ip = { text: String -> InetAddress.getByName(text) as Inet4Address }
        assertTrue(Addresses.sameNetwork(ip("192.168.1.20"), Addresses.Network(ip("192.168.1.37"), 24)))
        assertFalse(Addresses.sameNetwork(ip("192.168.2.20"), Addresses.Network(ip("192.168.1.37"), 24)))
        assertTrue(Addresses.sameNetwork(ip("10.20.30.40"), Addresses.Network(ip("10.0.0.1"), 8)))
        assertFalse(Addresses.sameNetwork(ip("192.168.1.21"), Addresses.Network(ip("192.168.1.20"), 32)))
        assertTrue(Addresses.sameNetwork(ip("8.8.8.8"), Addresses.Network(ip("192.168.1.20"), 0)))
    }
}
