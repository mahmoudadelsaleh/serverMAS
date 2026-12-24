package com.mas.server

import android.content.Context
import android.net.Uri
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class ServerEngine(private val context: Context) {

    data class Session(
        val username: String,
        val isAdmin: Boolean,
        val expiresAt: Long
    )

    private val running = AtomicBoolean(false)
    private val activeClients = AtomicInteger(0)
    private val pool = Executors.newCachedThreadPool()
    private val sessions = ConcurrentHashMap<String, Session>()
    private val sessionTtlMs = 7L * 24 * 60 * 60 * 1000L

    private var serverSocket: ServerSocket? = null
    var activePort: Int = ServerStore.config.port
        private set
    var lastError: String? = null
        private set

    fun isRunning(): Boolean = running.get()
    fun activeCount(): Int = activeClients.get()

    fun start(port: Int = ServerStore.config.port) {
        activePort = port.coerceIn(1024, 65535)
        if (running.getAndSet(true)) return
        lastError = null
        pool.execute { acceptLoop(activePort) }
    }

    fun restart(port: Int) {
        stop()
        start(port)
    }

    fun stop() {
        running.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    private fun acceptLoop(port: Int) {
        while (running.get()) {
            try {
                val socket = serverSocket ?: ServerSocket(port, 32, InetAddress.getByName("0.0.0.0")).also {
                    serverSocket = it
                    activePort = port
                }
                val client = socket.accept()
                pool.execute { handleClient(client) }
            } catch (e: Exception) {
                lastError = e.message
                runCatching { serverSocket?.close() }
                serverSocket = null
                if (!running.get()) break
                Thread.sleep(800L)
            }
        }
    }

    private fun handleClient(client: Socket) {
        activeClients.incrementAndGet()
        client.use { s ->
            s.soTimeout = 30_000
            val input = BufferedInputStream(s.getInputStream())
            val out = s.getOutputStream()

            val requestLine = readLineAscii(input) ?: return
            val parts = requestLine.split(" ")
            val method = parts.getOrNull(0)?.uppercase() ?: return
            val rawTarget = parts.getOrNull(1) ?: "/"

            val headers = LinkedHashMap<String, String>()
            var contentLength = 0
            while (true) {
                val line = readLineAscii(input) ?: return
                if (line.isEmpty()) break
                val idx = line.indexOf(':')
                if (idx > 0) {
                    val key = line.substring(0, idx).trim().lowercase()
                    val value = line.substring(idx + 1).trim()
                    headers[key] = value
                    if (key == "content-length") contentLength = value.toIntOrNull() ?: 0
                }
            }

            val path = rawTarget.substringBefore('?')
            val query = if ('?' in rawTarget) rawTarget.substringAfter('?') else ""

            if (path == "/protocols") {
                handleProtocolsJson(out)
                return
            }

            val cfg = ServerStore.config

            if (method == "POST" && path == "/login") {
                val body = readBody(input, contentLength)
                val form = parseForm(body)
                val user = form["username"].orEmpty().trim()
                val pass = form["password"].orEmpty()
                val account = ServerStore.users.firstOrNull { it.username == user && it.password == pass }
                if (account != null) {
                    val sid = issueSession(account.username, account.isAdmin)
                    sendRedirect(out, "/", setSessionCookieHeader(sid))
                } else {
                    val html = WebTemplates.loginPage(
                        cfg.siteTitle,
                        cfg.themeMode,
                        cfg.allowGuest,
                        "بيانات الدخول غير صحيحة"
                    )
                    sendHtml(out, html)
                }
                return
            }

            if (path == "/guest") {
                if (!cfg.allowGuest) {
                    sendHtml(out, WebTemplates.loginPage(cfg.siteTitle, cfg.themeMode, false, "الدخول المجهول مغلق"))
                    return
                }
                val sid = issueSession("زائر", false)
                sendRedirect(out, "/", setSessionCookieHeader(sid))
                return
            }

            if (path == "/logout") {
                val sid = extractSid(headers)
                if (sid != null) sessions.remove(sid)
                sendRedirect(out, "/", "Set-Cookie: SID=; Path=/; Max-Age=0; SameSite=Lax\r\n")
                return
            }

            val session = getValidSession(headers)
            if (cfg.requireAuth && session == null) {
                sendHtml(out, WebTemplates.loginPage(cfg.siteTitle, cfg.themeMode, cfg.allowGuest))
                return
            }

            val effectiveUser = session?.username ?: "زائر"
            val isAdmin = session?.isAdmin == true

            if (path.startsWith("/media/")) {
                val id = path.removePrefix("/media/")
                val item = ServerStore.media.firstOrNull { it.id == id }
                if (item == null || !canAccess(item, effectiveUser, isAdmin, session != null)) {
                    sendText(out, 403, "Forbidden")
                    return
                }
                val forceDownload = query.split('&').any { it == "dl=1" }
                serveMedia(out, item, headers["range"], method == "HEAD", forceDownload)
                return
            }

            val visibleItems = ServerStore.media.filter { canAccess(it, effectiveUser, isAdmin, session != null) }
            val html = WebTemplates.portalPage(cfg.siteTitle, cfg.themeMode, effectiveUser, visibleItems)
            if (method == "HEAD") {
                sendHead(out, "text/html; charset=utf-8", html.toByteArray(Charsets.UTF_8).size.toLong())
            } else {
                sendHtml(out, html)
            }
        }
        activeClients.decrementAndGet()
    }

    private fun canAccess(item: MediaItem, user: String, isAdmin: Boolean, isAuthenticated: Boolean): Boolean {
        if (isAdmin) return true
        if (item.publicAccess) return true
        return isAuthenticated && item.allowedUsers.contains(user)
    }

    private fun serveMedia(
        out: OutputStream,
        item: MediaItem,
        rangeHeader: String?,
        headOnly: Boolean,
        forceDownload: Boolean
    ) {
        val uri = Uri.parse(item.uriString)
        val totalSize = item.sizeBytes.takeIf { it > 0L }
            ?: context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }?.takeIf { it > 0L }
            ?: 0L

        val encodedName = URLEncoder.encode(item.fileName, "UTF-8").replace("+", "%20")
        val disposition = if (forceDownload) "attachment" else "inline"
        val dispHeader = "Content-Disposition: $disposition; filename*=UTF-8''$encodedName\r\n"

        var start = 0L
        var end = if (totalSize > 0L) totalSize - 1 else -1L
        var partial = false

        if (totalSize > 0L && rangeHeader != null && rangeHeader.startsWith("bytes=")) {
            val spec = rangeHeader.removePrefix("bytes=").substringBefore(',').trim()
            val s = spec.substringBefore('-').toLongOrNull()
            val e = spec.substringAfter('-', "").toLongOrNull()
            if (s != null && s in 0 until totalSize) {
                start = s
                end = if (e != null && e in start until totalSize) e else totalSize - 1
                partial = true
            }
        }

        val contentLen = if (totalSize > 0L) (end - start + 1) else -1L
        val status = if (partial) "206 Partial Content" else "200 OK"
        val headers = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: ${item.mimeType}\r\n")
            append(dispHeader)
            append("Accept-Ranges: bytes\r\n")
            if (partial && totalSize > 0L) append("Content-Range: bytes $start-$end/$totalSize\r\n")
            if (contentLen >= 0L) append("Content-Length: $contentLen\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(headers.toByteArray(Charsets.ISO_8859_1))
        if (headOnly) {
            out.flush()
            return
        }

        context.contentResolver.openInputStream(uri)?.use { input ->
            if (start > 0L) skipFully(input, start)
            val buf = ByteArray(16 * 1024)
            var remaining = if (contentLen >= 0L) contentLen else Long.MAX_VALUE
            while (remaining > 0L) {
                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                val read = input.read(buf, 0, toRead)
                if (read <= 0) break
                out.write(buf, 0, read)
                if (contentLen >= 0L) remaining -= read.toLong()
            }
            out.flush()
        }
    }

    private fun skipFully(input: java.io.InputStream, bytes: Long) {
        var left = bytes
        while (left > 0L) {
            val skipped = input.skip(left)
            if (skipped > 0L) left -= skipped
            else if (input.read() == -1) break
            else left -= 1L
        }
    }

    private fun handleProtocolsJson(out: OutputStream) {
        val cfg = ServerStore.config
        val json = """
            {"http":{"enabled":${cfg.enableHttp},"port":${cfg.port},"running":${isRunning()}},
             "ftp":{"enabled":${cfg.enableFtp},"port":${cfg.ftpPort},"running":${ServerService.ftpServer?.isRunning() == true}},
             "rtsp":{"enabled":${cfg.enableRtsp},"port":${cfg.rtspPort},"running":${ServerService.rtspServer?.isRunning() == true}}}
        """.trimIndent()
        val bytes = json.toByteArray(Charsets.UTF_8)
        val resp = "HTTP/1.1 200 OK\r\nContent-Type: application/json; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(resp.toByteArray(Charsets.ISO_8859_1))
        out.write(bytes)
        out.flush()
    }

    private fun issueSession(username: String, isAdmin: Boolean): String {
        val sid = UUID.randomUUID().toString()
        sessions[sid] = Session(username, isAdmin, System.currentTimeMillis() + sessionTtlMs)
        return sid
    }

    private fun extractSid(headers: Map<String, String>): String? {
        val cookie = headers["cookie"] ?: return null
        return cookie.split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith("SID=") }
            ?.removePrefix("SID=")
    }

    private fun getValidSession(headers: Map<String, String>): Session? {
        val sid = extractSid(headers) ?: return null
        val now = System.currentTimeMillis()
        val s = sessions[sid] ?: return null
        if (s.expiresAt < now) {
            sessions.remove(sid)
            return null
        }
        val renewed = s.copy(expiresAt = now + sessionTtlMs)
        sessions[sid] = renewed
        return renewed
    }

    private fun setSessionCookieHeader(sid: String): String =
        "Set-Cookie: SID=$sid; Path=/; Max-Age=604800; SameSite=Lax\r\n"

    private fun sendRedirect(out: OutputStream, location: String, extraHeaders: String = "") {
        val resp = "HTTP/1.1 302 Found\r\nLocation: $location\r\n${extraHeaders}Content-Length: 0\r\nConnection: close\r\n\r\n"
        out.write(resp.toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }

    private fun sendHtml(out: OutputStream, html: String) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        val resp = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(resp.toByteArray(Charsets.ISO_8859_1))
        out.write(bytes)
        out.flush()
    }

    private fun sendHead(out: OutputStream, contentType: String, len: Long) {
        val resp = "HTTP/1.1 200 OK\r\nContent-Type: $contentType\r\nContent-Length: $len\r\nConnection: close\r\n\r\n"
        out.write(resp.toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }

    private fun sendText(out: OutputStream, code: Int, msg: String) {
        val bytes = msg.toByteArray(Charsets.UTF_8)
        val resp = "HTTP/1.1 $code $msg\r\nContent-Type: text/plain; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(resp.toByteArray(Charsets.ISO_8859_1))
        out.write(bytes)
        out.flush()
    }

    private fun readLineAscii(input: BufferedInputStream): String? {
        val sb = StringBuilder()
        var any = false
        while (true) {
            val b = input.read()
            if (b == -1) return if (any) sb.toString() else null
            any = true
            if (b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }

    private fun readBody(input: BufferedInputStream, len: Int): String {
        if (len <= 0) return ""
        val buf = ByteArray(len.coerceAtMost(64 * 1024))
        var total = 0
        while (total < buf.size) {
            val r = input.read(buf, total, buf.size - total)
            if (r <= 0) break
            total += r
        }
        return String(buf, 0, total, Charsets.UTF_8)
    }

    private fun parseForm(body: String): Map<String, String> =
        body.split('&').filter { it.isNotEmpty() }.associate { pair ->
            val k = URLDecoder.decode(pair.substringBefore('='), "UTF-8")
            val v = URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8")
            k to v
        }
}
