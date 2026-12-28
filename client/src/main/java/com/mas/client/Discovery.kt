package com.mas.client

import android.content.Context
import android.net.wifi.WifiManager
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.SocketTimeoutException

/**
 * Listens for the beacon the server broadcasts on the local network, so nobody
 * has to type an IP. The multicast lock is what Android 13+ needs to let these
 * packets through while the app is in the foreground.
 */
class Discovery(private val onFound: (Found) -> Unit) {

    data class Found(val name: String, val host: String, val port: Int) {
        val base: String get() = "http://" + host + ":" + port
        val id: String get() = host + ":" + port
    }

    @Volatile private var running = false
    private var worker: Thread? = null
    private var lock: WifiManager.MulticastLock? = null

    fun start(context: Context) {
        if (running) return
        running = true
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        lock = runCatching {
            wifi?.createMulticastLock("mas-discovery")?.apply {
                setReferenceCounted(false)
                acquire()
            }
        }.getOrNull()

        worker = Thread({
            val socket = runCatching { DatagramSocket(BeaconPort.PORT) }.getOrNull() ?: return@Thread
            runCatching { socket.soTimeout = 1200 }
            runCatching { socket.broadcast = true }
            val buffer = ByteArray(1024)
            while (running) {
                val packet = DatagramPacket(buffer, buffer.size)
                try {
                    socket.receive(packet)
                } catch (e: SocketTimeoutException) {
                    continue
                } catch (e: Exception) {
                    break
                }
                val text = runCatching { String(packet.data, 0, packet.length, Charsets.UTF_8) }.getOrNull() ?: continue
                val parts = text.split('|')
                if (parts.size < 3 || parts[0] != "MAS1") continue
                val name = parts[1].ifBlank { "خادم" }
                val port = parts[2].toIntOrNull() ?: continue
                val announced = parts.getOrNull(3).orEmpty()
                val host = if (announced.isNotBlank()) announced else packet.address?.hostAddress.orEmpty()
                if (host.isBlank()) continue
                onFound(Found(name, host, port))
            }
            runCatching { socket.close() }
        }, "mas-discovery").apply { isDaemon = true }
        worker?.start()
    }

    fun stop() {
        running = false
        worker?.interrupt()
        worker = null
        runCatching { lock?.release() }
        lock = null
    }
}

/** Kept apart so the client does not depend on the server module. */
object BeaconPort {
    const val PORT = 47777
}
