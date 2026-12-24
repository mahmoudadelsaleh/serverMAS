package com.mas.server

import android.content.Context
import android.net.Uri
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class FtpMiniServer(private val context: Context) {
    private var socket: ServerSocket? = null
    private val running = AtomicBoolean(false)
    private val pool = Executors.newCachedThreadPool()

    fun isRunning() = running.get()

    fun start(port: Int = ServerStore.config.ftpPort) {
        if (running.getAndSet(true)) return
        pool.execute {
            try {
                socket = ServerSocket(port.coerceIn(1024, 65535), 20, InetAddress.getByName("0.0.0.0"))
                while (running.get()) {
                    val client = socket?.accept() ?: break
                    pool.execute { handleClient(client) }
                }
            } catch (_: Exception) {
            } finally {
                running.set(false)
            }
        }
    }

    fun stop() {
        running.set(false)
        try { socket?.close() } catch (_: Exception) {}
        socket = null
    }

    private fun handleClient(client: Socket) = client.use { s ->
        val reader = BufferedReader(InputStreamReader(s.getInputStream()))
        val writer = OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8)
        fun reply(code: String) {
            writer.write("$code\r\n")
            writer.flush()
        }

        reply("220 MAS FTP Server Ready")
        var currentUser = ""
        var authenticated = !ServerStore.config.requireAuth

        while (true) {
            val line = reader.readLine() ?: break
            val cmd = line.substringBefore(" ").uppercase()
            val arg = line.substringAfter(" ", "").trim()

            when (cmd) {
                "USER" -> {
                    currentUser = arg
                    if (arg.equals("anonymous", true) && ServerStore.config.allowGuest) {
                        authenticated = true
                        reply("230 Guest login ok")
                    } else {
                        reply("331 Password required")
                    }
                }
                "PASS" -> {
                    val ok = ServerStore.users.any { it.username == currentUser && it.password == arg }
                    if (ok) {
                        authenticated = true
                        reply("230 User logged in")
                    } else {
                        reply("530 Login incorrect")
                    }
                }
                "SYST" -> reply("215 UNIX Type: L8")
                "FEAT" -> reply("211-Features:\r\n UTF8\r\n211 End")
                "PWD", "XPWD" -> reply("257 \"/\" is current directory")
                "TYPE" -> reply("200 Type set")
                "PASV" -> reply("502 Passive mode not enabled in lightweight build; use HTTP/RTSP for media")
                "LIST", "NLST" -> {
                    if (!authenticated) { reply("530 Not logged in"); continue }
                    val listing = ServerStore.media.joinToString("\r\n") {
                        "-rw-r--r-- 1 mas mas ${it.sizeBytes} Dec 24 22:00 ${it.fileName}"
                    }
                    reply("150 Opening ASCII mode directory listing")
                    if (listing.isNotEmpty()) {
                        writer.write("$listing\r\n")
                        writer.flush()
                    }
                    reply("226 Transfer complete")
                }
                "RETR" -> {
                    if (!authenticated) { reply("530 Not logged in"); continue }
                    val item = ServerStore.media.firstOrNull { it.fileName.equals(arg, true) }
                    if (item == null) { reply("550 File not found"); continue }
                    val uri = Uri.parse(item.uriString)
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    if (bytes == null) { reply("550 Read error"); continue }
                    reply("150 Opening binary mode transfer")
                    s.getOutputStream().write(bytes)
                    s.getOutputStream().flush()
                    reply("226 Transfer complete")
                }
                "QUIT" -> { reply("221 Goodbye"); break }
                else -> reply("202 Command not implemented")
            }
        }
    }
}

class RtspSignalingServer {
    private var socket: ServerSocket? = null
    private val running = AtomicBoolean(false)
    private val pool = Executors.newCachedThreadPool()

    fun isRunning() = running.get()

    fun start(port: Int = ServerStore.config.rtspPort, httpPort: Int = ServerStore.config.port) {
        if (running.getAndSet(true)) return
        pool.execute {
            try {
                socket = ServerSocket(port.coerceIn(1024, 65535), 20, InetAddress.getByName("0.0.0.0"))
                while (running.get()) {
                    val client = socket?.accept() ?: break
                    pool.execute { handleClient(client, port, httpPort) }
                }
            } catch (_: Exception) {
            } finally {
                running.set(false)
            }
        }
    }

    fun stop() {
        running.set(false)
        try { socket?.close() } catch (_: Exception) {}
        socket = null
    }

    private fun handleClient(client: Socket, rtspPort: Int, httpPort: Int) = client.use { s ->
        val reader = BufferedReader(InputStreamReader(s.getInputStream()))
        val writer = OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8)
        val firstLine = reader.readLine() ?: return
        val parts = firstLine.split(" ")
        val method = parts.getOrNull(0)?.uppercase() ?: return
        val uri = parts.getOrNull(1) ?: "*"

        var cseq = "1"
        while (true) {
            val h = reader.readLine() ?: break
            if (h.isEmpty()) break
            if (h.startsWith("CSeq:", true)) cseq = h.substringAfter(":").trim()
        }

        val response = when (method) {
            "OPTIONS" -> "RTSP/1.0 200 OK\r\nCSeq: $cseq\r\nPublic: OPTIONS, DESCRIBE, SETUP, PLAY, TEARDOWN\r\n\r\n"
            "DESCRIBE" -> {
                val streamId = uri.substringAfterLast("/").ifBlank { "live" }
                val sdp = "v=0\r\no=- 1 1 IN IP4 0.0.0.0\r\ns=MAS-$streamId\r\nc=IN IP4 0.0.0.0\r\nt=0 0\r\nm=video 0 RTP/AVP 96\r\na=control:http://0.0.0.0:$httpPort/media/$streamId\r\n"
                "RTSP/1.0 200 OK\r\nCSeq: $cseq\r\nContent-Type: application/sdp\r\nContent-Length: ${sdp.length}\r\n\r\n$sdp"
            }
            "SETUP" -> "RTSP/1.0 200 OK\r\nCSeq: $cseq\r\nTransport: RTP/AVP;unicast;client_port=5000-5001;server_port=$rtspPort-${rtspPort + 1}\r\nSession: MAS12345\r\n\r\n"
            "PLAY" -> "RTSP/1.0 200 OK\r\nCSeq: $cseq\r\nSession: MAS12345\r\n\r\n"
            else -> "RTSP/1.0 200 OK\r\nCSeq: $cseq\r\n\r\n"
        }
        writer.write(response)
        writer.flush()
    }
}
