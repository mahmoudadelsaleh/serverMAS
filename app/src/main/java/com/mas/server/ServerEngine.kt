package com.mas.server

import android.content.Context
import android.net.Uri
import java.io.BufferedOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetAddress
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

    @Volatile
    var activePort: Int = 9999
        private set

    @Volatile
    var lastError: String? = null
        private set

    fun isRunning() = run.get()
    fun activeCount() = sess.size

    fun start(port: Int) {
        val validPort = port.coerceIn(1024, 65535)
        if (run.get() && activePort == validPort) return
        stop()

        activePort = validPort
        lastError = null
        run.set(true)

        pool.execute {
            try {
                sock = ServerSocket(validPort, 50, InetAddress.getByName("0.0.0.0"))
                while (run.get()) {
                    val client = sock?.accept() ?: break
                    pool.execute { handle(client) }
                }
            } catch (e: Exception) {
                if (run.get()) {
                    lastError = "فشل فتح البورت $validPort: ${e.message ?: e.javaClass.simpleName}"
                }
            } finally {
                run.set(false)
                try { sock?.close() } catch (_: Exception) {}
                sock = null
            }
        }
    }

    fun restart(port: Int) {
        stop()
        start(port)
    }

    fun stop() {
        run.set(false)
        try { sock?.close() } catch (_: Exception) {}
        sock = null
        sess.clear()
    }

    private fun handle(s: Socket) = s.use {
        s.soTimeout = 20000
        val inp = s.getInputStream()
        val out = BufferedOutputStream(s.getOutputStream())
        val req = readReq(inp) ?: return
        val path = req.path.substringBefore("?")
        val query = req.path.substringAfter("?", "")
        val sid = req.cookies["SID"]
        val now = System.currentTimeMillis()
        sess.entries.removeIf { now - it.value.ts > 1800000L }
        val cur = sid?.let { sess[it] }?.also { it.ts = now }

        when {
            path == "/health" -> send(out, 200, "OK (TX port=$activePort)", "text/plain; charset=utf-8")
            path == "/logout" -> {
                sid?.let { sess.remove(it) }
                redir(out, "/", "SID=; Path=/; Max-Age=0")
            }
            path == "/guest" -> {
                if (!ServerStore.config.allowGuest) {
                    send(out, 403, "الدخول المجهول معطل", "text/plain; charset=utf-8")
                    return
                }
                if (sess.size >= ServerStore.config.maxUsers && cur == null) {
                    send(out, 429, "تم الوصول للحد الأقصى للمستخدمين", "text/plain; charset=utf-8")
                    return
                }
                val id = UUID.randomUUID().toString()
                sess[id] = Sess("زائر", true, now)
                redir(out, "/", "SID=$id; Path=/")
            }
            path == "/login" && req.method == "POST" -> {
                val f = form(req.body)
                val u = ServerStore.users.firstOrNull {
                    it.username == f["username"] && it.password == f["password"]
                } ?: run {
                    val html = WebTemplates.loginPage(
                        ServerStore.config.siteTitle,
                        ServerStore.config.themeMode,
                        ServerStore.config.allowGuest,
                        "بيانات الدخول غير صحيحة"
                    )
                    send(out, 401, html, "text/html; charset=utf-8")
                    return
                }
                if (sess.size >= ServerStore.config.maxUsers && cur == null) {
                    send(out, 429, "تم الوصول للحد الأقصى للمستخدمين", "text/plain; charset=utf-8")
                    return
                }
                val id = UUID.randomUUID().toString()
                sess[id] = Sess(u.username, false, now)
                redir(out, "/", "SID=$id; Path=/")
            }
            path.startsWith("/media/") -> {
                val id = path.removePrefix("/media/")
                val item = ServerStore.media.firstOrNull { it.id == id } ?: run {
                    send(out, 404, "الملف غير موجود", "text/plain; charset=utf-8")
                    return
                }
                if (!allow(item, cur)) {
                    send(out, 403, "غير مصرح لك بالوصول", "text/plain; charset=utf-8")
                    return
                }
                serve(out, item, req.headers["range"], query.contains("dl=1"))
            }
            path == "/" -> {
                if (ServerStore.config.requireAuth && cur == null) {
                    val html = WebTemplates.loginPage(
                        ServerStore.config.siteTitle,
                        ServerStore.config.themeMode,
                        ServerStore.config.allowGuest
                    )
                    send(out, 200, html, "text/html; charset=utf-8")
                    return
                }
                val items = ServerStore.media.filter { allow(it, cur) }
                val html = WebTemplates.portalPage(
                    ServerStore.config.siteTitle,
                    ServerStore.config.themeMode,
                    cur?.user ?: "زائر",
                    items
                )
                send(out, 200, html, "text/html; charset=utf-8")
            }
            else -> send(out, 404, "Not found", "text/plain; charset=utf-8")
        }
    }

    private fun allow(m: MediaItem, s: Sess?): Boolean {
        if (m.publicAccess) return true
        if (s == null || s.guest) return false
        val u = ServerStore.users.firstOrNull { it.username == s.user } ?: return false
        return u.isAdmin || m.allowedUsers.contains(u.username)
    }

    private fun serve(out: OutputStream, m: MediaItem, range: String?, dl: Boolean) {
        val uri = Uri.parse(m.uriString)
        val total = if (m.sizeBytes > 0) m.sizeBytes else {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1L
        }
        val disp = if (dl) "attachment; filename=\"${m.fileName}\"" else "inline; filename=\"${m.fileName}\""

        if (range != null && range.startsWith("bytes=") && total > 0) {
            val parts = range.removePrefix("bytes=").split("-")
            val st = parts[0].toLongOrNull() ?: 0L
            val en = parts.getOrNull(1)?.toLongOrNull()?.coerceAtMost(total - 1) ?: (total - 1)
            val len = (en - st + 1).coerceAtLeast(0L)
            val hdr = "HTTP/1.1 206 Partial Content\r\nContent-Type:${m.mimeType}\r\nAccept-Ranges:bytes\r\nContent-Range:bytes $st-$en/$total\r\nContent-Length:$len\r\nContent-Disposition:$disp\r\nConnection:close\r\n\r\n"
            out.write(hdr.toByteArray())
            context.contentResolver.openInputStream(uri)?.use { stream ->
                stream.skip(st)
                val buf = ByteArray(16384)
                var rem = len
                while (rem > 0) {
                    val n = stream.read(buf, 0, minOf(buf.size.toLong(), rem).toInt())
                    if (n <= 0) break
                    out.write(buf, 0, n)
                    rem -= n
                }
            }
            out.flush()
            return
        }

        val hdr = "HTTP/1.1 200 OK\r\nContent-Type:${m.mimeType}\r\nAccept-Ranges:bytes\r\n${if (total > 0) "Content-Length:$total\r\n" else ""}Content-Disposition:$disp\r\nConnection:close\r\n\r\n"
        out.write(hdr.toByteArray())
        context.contentResolver.openInputStream(uri)?.use { it.copyTo(out, 16384) }
        out.flush()
    }

    private data class Req(
        val method: String,
        val path: String,
        val headers: Map<String, String>,
        val cookies: Map<String, String>,
        val body: String
    )

    private fun readReq(i: InputStream): Req? {
        val sb = StringBuilder()
        while (true) {
            val b = i.read()
            if (b == -1) return null
            sb.append(b.toChar())
            if (sb.endsWith("\r\n\r\n")) break
            if (sb.length > 32768) return null
        }
        val lines = sb.toString().split("\r\n").filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null
        val first = lines[0].split(" ")
        if (first.size < 2) return null

        val h = mutableMapOf<String, String>()
        for (k in 1 until lines.size) {
            val idx = lines[k].indexOf(":")
            if (idx > 0) h[lines[k].substring(0, idx).trim().lowercase()] = lines[k].substring(idx + 1).trim()
        }

        val c = mutableMapOf<String, String>()
        h["cookie"]?.split(";")?.forEach {
            val kv = it.trim().split("=", limit = 2)
            if (kv.size == 2) c[kv[0]] = kv[1]
        }

        val len = h["content-length"]?.toIntOrNull()?.coerceIn(0, 65536) ?: 0
        val buf = ByteArray(len)
        var r = 0
        while (r < len) {
            val n = i.read(buf, r, len - r)
            if (n <= 0) break
            r += n
        }
        return Req(first[0], first[1], h, c, String(buf, 0, r, Charsets.UTF_8))
    }

    private fun form(b: String): Map<String, String> =
        b.split("&").mapNotNull {
            val kv = it.split("=", limit = 2)
            if (kv.size == 2) URLDecoder.decode(kv[0], "UTF-8") to URLDecoder.decode(kv[1], "UTF-8") else null
        }.toMap()

    private fun send(out: OutputStream, code: Int, body: String, ct: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val status = when (code) {
            200 -> "OK"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            429 -> "Too Many Requests"
            else -> "OK"
        }
        val hdr = "HTTP/1.1 $code $status\r\nContent-Type:$ct\r\nContent-Length:${bytes.size}\r\nConnection:close\r\n\r\n"
        out.write(hdr.toByteArray())
        out.write(bytes)
        out.flush()
    }

    private fun redir(out: OutputStream, loc: String, cookie: String) {
        val hdr = "HTTP/1.1 302 Found\r\nLocation:$loc\r\nSet-Cookie:$cookie\r\nContent-Length:0\r\nConnection:close\r\n\r\n"
        out.write(hdr.toByteArray())
        out.flush()
    }
}
