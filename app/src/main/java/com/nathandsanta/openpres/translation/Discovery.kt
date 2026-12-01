package com.nathandsanta.openpres.translation

import android.content.Context
import android.net.ConnectivityManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import java.net.Inet4Address
import java.net.InetAddress

/** An OpenPres server on the network; `id` stays the same when its address changes. */
data class FoundServer(val id: String, val name: String, val address: String, val version: String)

/**
 * Finds OpenPres servers on the network: they announce themselves as "_openpres._tcp" (the
 * desktop manager finds them the same way). Only their IPv4 addresses are used, the one on
 * the phone's network first. Calls `onChange` on the main thread.
 */
class Discovery(context: Context, private val onChange: (List<FoundServer>) -> Unit) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager?
    private val connectivity = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager?
    private var lock: WifiManager.MulticastLock? = null
    private val main = Handler(Looper.getMainLooper())
    private val found = linkedMapOf<String, FoundServer>()
    private val pending = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private var running = false

    private val listener = object : NsdManager.DiscoveryListener {
        override fun onServiceFound(info: NsdServiceInfo) {
            main.post {
                pending.add(info)
                resolveNext()
            }
        }

        override fun onServiceLost(info: NsdServiceInfo) {
            main.post {
                found.remove(info.serviceName)
                publish()
            }
        }

        override fun onDiscoveryStarted(serviceType: String) {}
        override fun onDiscoveryStopped(serviceType: String) {}
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {}
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
    }

    fun start() {
        if (running) return
        running = true
        // Wi-Fi drops multicast packets (the announcements) unless asked not to.
        lock = wifi?.createMulticastLock("openpres-discovery")?.apply {
            setReferenceCounted(false)
            acquire()
        }
        nsd.discoverServices(SERVICE, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    fun stop() {
        if (!running) return
        running = false
        try {
            nsd.stopServiceDiscovery(listener)
        } catch (_: IllegalArgumentException) {
            // It hadn't started.
        }
        lock?.release()
        lock = null
    }

    private fun resolveNext() {
        if (resolving || !running) return
        val info = pending.removeFirstOrNull() ?: return
        resolving = true
        @Suppress("DEPRECATION")
        nsd.resolveService(
            info,
            object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    main.post {
                        resolving = false
                        resolveNext()
                    }
                }

                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    main.post {
                        val host = Addresses.ipv4(addressesOf(serviceInfo), phoneNetworks())
                        if (host != null) {
                            val text = { key: String -> serviceInfo.attributes[key]?.toString(Charsets.UTF_8).orEmpty() }
                            found[serviceInfo.serviceName] = FoundServer(
                                id = text("id"),
                                name = text("name").ifEmpty { serviceInfo.serviceName },
                                address = Addresses.of(host, serviceInfo.port),
                                version = text("version"),
                            )
                            publish()
                        }
                        resolving = false
                        resolveNext()
                    }
                }
            },
        )
    }

    private fun publish() = onChange(found.values.toList())

    /** The phone's own IPv4 networks (Wi-Fi, and any other it's on). */
    @Suppress("DEPRECATION")
    private fun phoneNetworks(): List<Addresses.Network> {
        val manager = connectivity ?: return emptyList()
        return manager.allNetworks
            .mapNotNull { manager.getLinkProperties(it) }
            .flatMap { it.linkAddresses }
            .mapNotNull { link -> (link.address as? Inet4Address)?.let { Addresses.Network(it, link.prefixLength) } }
    }

    /** Every address the server announced (Android 14 on), or the one older versions give. */
    private fun addressesOf(info: NsdServiceInfo): List<InetAddress> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            info.hostAddresses
        } else {
            @Suppress("DEPRECATION")
            listOfNotNull(info.host)
        }

    companion object {
        const val SERVICE = "_openpres._tcp"
    }
}
