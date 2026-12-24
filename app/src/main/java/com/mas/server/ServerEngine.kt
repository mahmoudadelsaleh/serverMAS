private val sessionTtlMs = 7L * 24 * 60 * 60 * 1000L

private fun issueSession(username: String, isAdmin: Boolean): String {
    val sid = UUID.randomUUID().toString()
    sessions[sid] = Session(username, isAdmin, System.currentTimeMillis() + sessionTtlMs)
    return sid
}

private fun getValidSession(headers: Map<String, String>): Session? {
    val cookieHeader = headers["cookie"] ?: return null
    val sid = cookieHeader.split(";")
        .map { it.trim() }
        .firstOrNull { it.startsWith("SID=") }
        ?.removePrefix("SID=")
        ?: return null
    val now = System.currentTimeMillis()
    val s = sessions[sid] ?: return null
    if (s.expiresAt < now) {
        sessions.remove(sid)
        return null
    }
    // تجديد الجلسة تلقائيًا لمنع الخروج أثناء التصفح
    sessions[sid] = s.copy(expiresAt = now + sessionTtlMs)
    return s
}

private fun setSessionCookieHeader(sid: String): String =
    "Set-Cookie: SID=$sid; Path=/; Max-Age=604800; SameSite=Lax\r\n"

private fun acceptLoop(port: Int) {
    while (running.get()) {
        try {
            val server = serverSocket ?: ServerSocket(port, 32, InetAddress.getByName("0.0.0.0")).also {
                serverSocket = it
                activePort = port
            }
            val client = server.accept()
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
