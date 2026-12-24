package com.mas.server

import android.content.Context
import android.net.Uri
import java.io.BufferedOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class ServerEngine(private val context: Context) {
    private data class Sess(val user: String, val guest: Boolean, var ts: Long)
    private var sock: ServerSocket? = null
    private val run = AtomicBoolean(false)
    private val pool = Executors.newCachedThreadPool()
    private val sess = ConcurrentHashMap<String, Sess>()

    fun isRunning() = run.get()
    fun activeCount() = sess.size

    fun start(port: Int) {
        if (run.getAndSet(true)) return
        pool.execute {
            try {
                sock = ServerSocket(port)
                while (run.get()) {
                    val c = sock?.accept() ?: break
                    pool.execute { handle(c) }
                }
            } catch (_: Exception) {} finally { run.set(false) }
        }
    }

    fun stop() {
        run.set(false)
        try { sock?.close() } catch (_: Exception) {}
        sess.clear()
    }

    private fun handle(s: Socket) = s.use {
        val inp = s.getInputStream()
        val out = BufferedOutputStream(s.getOutputStream())
        val req = readReq(inp) ?: return
        val path = req.path.substringBefore("?")
        when (path) {
            "/health" -> send(out, 200, "OK", "text/plain")
            else -> send(out, 200, WebTemplates.loginPage(ServerStore.config.siteTitle, ServerStore.config.themeMode, ServerStore.config.allowGuest), "text/html; charset=utf-8")
        }
    }

    private data class Req(val method: String, val path: String, val body: String)
    private fun readReq(i: InputStream): Req? {
        val sb = StringBuilder()
        while (true) {
            val b = i.read()
            if (b == -1) return null
            sb.append(b.toChar())
            if (sb.toString().endsWith("\r\n\r\n")) break
            if (sb.length > 16384) return null
        }
        val line = sb.toString().lines().firstOrNull().orEmpty().split(" ")
        if (line.size < 2) return null
        return Req(line[0], line[1], "")
    }

    private fun send(out: OutputStream, code: Int, body: String, ct: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val hdr = "HTTP/1.1 $code OK\r\nContent-Type: $ct\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(hdr.toByteArray())
        out.write(bytes)
        out.flush()
    }
}