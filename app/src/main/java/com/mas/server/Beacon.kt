package com.mas.server

import android.content.Context
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress

/**
 * Announces the server on the local network so a paired client app can find it
 * without anyone typing an IP. A plain UDP broadcast, repeated every few seconds,
 * because it survives the hotspot and router setups that swallow multicast.
 */
object Beacon {

    const val PORT = 47777
    private const val PREFIX = "MAS1"

    @Volatile private var running = false
    private var worker: Thread? = null

    fun start(context: Context, port: Int, name: String) {
        stop()
        running = true
        val cleanName = name.replace('|', ' ').replace('\n', ' ').trim().ifEmpty { "MAS Server" }
        val ip = Net.primary()?.ip.orEmpty()
        val payload = PREFIX + "|" + cleanName + "|" + port + "|" + ip
        worker = Thread({
            val socket = runCatching { DatagramSocket() }.getOrNull() ?: return@Thread
            runCatching { socket.broadcast = true }
            val targets = ArrayList<InetAddress>()
            runCatching { InetAddress.getByName("255.255.255.255") }.getOrNull()?.let { targets.add(it) }
            val subnet = subnetBroadcast(ip)
            if (subnet != null) runCatching { InetAddress.getByName(subnet) }.getOrNull()?.let { targets.add(it) }
            val data = payload.toByteArray(Charsets.UTF_8)
            while (running) {
                targets.forEach { target ->
                    runCatching { socket.send(DatagramPacket(data, data.size, target, PORT)) }
                }
                try {
                    Thread.sleep(3000L)
                } catch (e: InterruptedException) {
                    break
                }
            }
            runCatching { socket.close() }
        }, "mas-beacon").apply { isDaemon = true }
        worker?.start()
    }

    fun stop() {
        running = false
        worker?.interrupt()
        worker = null
    }

    private fun subnetBroadcast(ip: String): String? {
        val parts = ip.split('.')
        if (parts.size != 4) return null
        return parts[0] + "." + parts[1] + "." + parts[2] + ".255"
    }
}
