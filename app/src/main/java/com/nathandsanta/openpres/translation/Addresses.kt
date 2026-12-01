package com.nathandsanta.openpres.translation

import java.net.Inet4Address
import java.net.InetAddress

/** Server addresses as people type them: "192.168.1.20", "studio-pc:8787", "http://…". */
object Addresses {
    const val DEFAULT_PORT = 8787

    /** The server's base address ("http://192.168.1.20:8787"), or null if it isn't one. */
    fun normalize(typed: String): String? {
        var text = typed.trim().trimEnd('/')
        if (text.isEmpty()) return null
        if (!text.startsWith("http://") && !text.startsWith("https://")) text = "http://$text"
        val scheme = text.substringBefore("://")
        val rest = text.substringAfter("://").substringBefore('/')
        if (rest.isEmpty() || rest.any { it.isWhitespace() }) return null
        // An IPv6 address without brackets ("fe80::1"): its colons aren't a port.
        if (!rest.startsWith("[") && rest.count { it == ':' } > 1) return null
        val hasPort = if (rest.startsWith("[")) rest.contains("]:") else rest.contains(':')
        val host = if (hasPort) rest.substringBeforeLast(':') else rest
        val port = if (hasPort) rest.substringAfterLast(':').toIntOrNull() ?: return null else DEFAULT_PORT
        if (host.isEmpty() || port !in 1..65535) return null
        return "$scheme://$host:$port"
    }

    /** A found server's address ("http://192.168.1.20:8787"), IPv6 in brackets. */
    fun of(host: String, port: Int): String {
        val h = if (host.contains(':')) "[${host.replace("%", "%25")}]" else host
        return "http://$h:$port"
    }

    /**
     * Whether an address, typed ("fe80::1", "[fe80::1]:8787") or saved ("http://[fe80::1]:8787"),
     * is IPv6. OpenPres servers only listen on IPv4.
     */
    fun isIpv6(address: String): Boolean {
        val rest = address.trim().substringAfter("://").substringBefore('/')
        return rest.startsWith("[") || rest.count { it == ':' } > 1
    }

    /** One of the phone's own networks: its IPv4 address and prefix length (192.168.1.37/24). */
    data class Network(val address: Inet4Address, val prefix: Int)

    /**
     * The address to use of a found server's: an IPv4 one, the one on the phone's own network
     * first (a server can have several: Wi-Fi, cable, a VPN, WSL…). IPv6 ones are left out: the
     * server listens on IPv4 (older servers announced their IPv6 addresses too, often
     * link-local fe80::…). Null: it announced no IPv4 address.
     */
    fun ipv4(addresses: List<InetAddress>, phone: List<Network> = emptyList()): String? {
        val ipv4 = addresses.filterIsInstance<Inet4Address>()
        return (ipv4.firstOrNull { a -> phone.any { sameNetwork(a, it) } } ?: ipv4.firstOrNull())?.hostAddress
    }

    fun sameNetwork(address: Inet4Address, network: Network): Boolean {
        val bits = network.prefix.coerceIn(0, 32)
        if (bits == 0) return true
        val mask = -1 shl (32 - bits)
        return (bitsOf(address) and mask) == (bitsOf(network.address) and mask)
    }

    private fun bitsOf(address: Inet4Address) = address.address.fold(0) { acc, b -> (acc shl 8) or (b.toInt() and 0xFF) }
}
