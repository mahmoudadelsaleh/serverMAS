package com.mas.server

import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections

/**
 * Finds the addresses this phone can actually be reached on from the local
 * network. The old code took the first non-loopback IPv4, which on a phone with
 * mobile data on is often the cellular interface, so the shown link and the QR
 * were dead. Here cellular and VPN interfaces are ranked last and private LAN
 * addresses win.
 */
object Net {

    data class LocalAddress(
        val interfaceName: String,
        val ip: String,
        val isWifi: Boolean,
        val isCellular: Boolean,
        val isVirtual: Boolean
    ) {
        val label: String
            get() = when {
                isWifi -> "واي فاي / هوت سبوت · $ip"
                isCellular -> "بيانات الموبايل · $ip"
                isVirtual -> "شبكة افتراضية · $ip"
                else -> "$interfaceName · $ip"
            }
    }

    fun candidates(): List<LocalAddress> {
        val found = ArrayList<LocalAddress>()
        val interfaces = runCatching { Collections.list(NetworkInterface.getNetworkInterfaces()) }
            .getOrDefault(emptyList())
        for (nic in interfaces) {
            val name = (nic.name ?: "").lowercase()
            val up = runCatching { nic.isUp }.getOrDefault(false)
            if (!up || nic.isLoopback) continue
            val cellular = CELLULAR.any { name.startsWith(it) }
            val virtual = VIRTUAL.any { name.startsWith(it) }
            val wifi = WIFI.any { name.startsWith(it) }
            for (address in Collections.list(nic.inetAddresses)) {
                if (address !is Inet4Address) continue
                if (address.isLoopbackAddress || address.isLinkLocalAddress) continue
                val host = address.hostAddress ?: continue
                if (found.any { it.ip == host }) continue
                found.add(LocalAddress(nic.name ?: "?", host, wifi, cellular, virtual))
            }
        }
        return found.sortedWith(
            compareBy(
                { if (it.isCellular || it.isVirtual) 1 else 0 },
                { if (it.isWifi) 0 else 1 },
                { if (it.ip.startsWith("192.168.")) 0 else if (it.ip.startsWith("10.")) 1 else 2 },
                { it.interfaceName }
            )
        )
    }

    fun primary(): LocalAddress? = candidates().firstOrNull()

    fun urlFor(ip: String, port: Int): String = "http://$ip:$port"

    private val WIFI = listOf("wlan", "ap", "swlan", "softap", "p2p", "eth")
    private val CELLULAR = listOf("rmnet", "ccmni", "pdp", "clat", "seth", "v4-", "dummy")
    private val VIRTUAL = listOf("tun", "tap", "ppp", "ipsec", "wg")
}
