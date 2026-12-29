package com.mas.server

import android.content.Context
import android.net.Uri
import android.util.Base64
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.InputStream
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

/**
 * The HTTP server students talk to. One request per connection, which is all a
 * LAN page needs. Range requests are supported so video seeking works, every
 * route is access checked against the session, and nothing a visitor receives
 * contains a real path, a real file name or a shared folder's real name: files
 * are addressed by opaque ids and shown by the names the teacher approved.
 */
class HttpServer(private val context: Context) {

    data class Session(val username: String, val isAdmin: Boolean, var expiresAt: Long)

    class Viewer(val key: String, val address: String, val userAgent: String) {
        @Volatile var username: String = ""
        @Volatile var isAdmin: Boolean = false
        @Volatile var connectedAt: Long = System.currentTimeMillis()
        @Volatile var lastSeen: Long = System.currentTimeMillis()
        @Volatile var lastPath: String = "/"
    }

    private data class Request(
        val method: String,
        val path: String,
        val query: Map<String, String>,
        val headers: Map<String, String>,
        val body: String,
        val bodyBytes: ByteArray,
        val target: String
    )

    private val running = AtomicBoolean(false)
    private val pool = Executors.newFixedThreadPool(24) { r -> Thread(r, "mas-http").apply { isDaemon = true } }
    private val sessions = ConcurrentHashMap<String, Session>()
    private val viewers = ConcurrentHashMap<String, Viewer>()
    private val blockedUntil = ConcurrentHashMap<String, Long>()

    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var generation = 0
    @Volatile var activePort: Int = Store.config().port
        private set
    @Volatile var lastError: String? = null
        private set

    fun isRunning(): Boolean = running.get()

    fun start(port: Int = Store.config().port) {
        synchronized(this) {
            if (running.get()) return
            val target = port.coerceIn(1024, 65535)
            generation++
            activePort = target
            lastError = null
            running.set(true)
            val gen = generation
            pool.execute { acceptLoop(target, gen) }
        }
    }

    fun stop() {
        synchronized(this) {
            running.set(false)
            generation++
            runCatching { serverSocket?.close() }
            serverSocket = null
        }
    }

    fun restart(port: Int) {
        stop()
        start(port)
    }

    fun viewers(): List<ClientInfo> {
        evict()
        return viewers.values.map {
            ClientInfo(
                key = it.key,
                address = it.address,
                userAgent = it.userAgent,
                username = if (it.username.isBlank()) GUEST else it.username,
                isAdmin = it.isAdmin,
                connectedAt = it.connectedAt,
                lastSeen = it.lastSeen,
                lastPath = it.lastPath
            )
        }.sortedBy { it.connectedAt }
    }

    /** Drops the session and blocks the address for a while, so a kicked visitor stays out. */
    fun kick(key: String) {
        val viewer = viewers.remove(key)
        if (viewer != null) blockedUntil[viewer.address] = System.currentTimeMillis() + KICK_BLOCK_MS
        sessions.remove(key)
    }

    fun clearBlocks() {
        blockedUntil.clear()
    }

    // ------------------------------------------------------------- transport

    private fun acceptLoop(port: Int, gen: Int) {
        val socket = try {
            ServerSocket(port, 50, InetAddress.getByName("0.0.0.0"))
        } catch (e: Exception) {
            lastError = e.message ?: e.javaClass.simpleName
            running.set(false)
            return
        }
        serverSocket = socket
        while (running.get() && gen == generation) {
            try {
                val client = socket.accept()
                pool.execute { handle(client) }
            } catch (e: Exception) {
                if (!running.get() || gen != generation) break
                lastError = e.message
                runCatching { Thread.sleep(300) }
            }
        }
        runCatching { socket.close() }
        if (serverSocket === socket) serverSocket = null
    }

    private fun handle(client: Socket) {
        runCatching {
            client.use { socket ->
                socket.soTimeout = 20_000
                val input = BufferedInputStream(socket.getInputStream())
                val out = BufferedOutputStream(socket.getOutputStream())
                val request = readRequest(input)
                val address = socket.inetAddress?.hostAddress?.removePrefix("/") ?: "?"
                if (request == null) {
                    sendText(out, 400, "طلب غير صالح")
                    return
                }
                route(request, out, address)
                out.flush()
            }
        }
    }

    private fun readRequest(input: BufferedInputStream): Request? {
        val requestLine = readLine(input, 8192) ?: return null
        val parts = requestLine.split(" ")
        if (parts.size < 2) return null
        val method = parts[0].uppercase()
        val target = parts[1]
        val headers = HashMap<String, String>()
        while (true) {
            val line = readLine(input, 8192) ?: break
            if (line.isEmpty()) break
            val idx = line.indexOf(':')
            if (idx > 0) headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
        }
        val contentLength = headers["content-length"]?.toIntOrNull() ?: 0
        val rawPathPeek = target.substringBefore('?')
        val cap = if (rawPathPeek.startsWith("/api/fs/upload/chunk")) MAX_CHUNK_BYTES else 64 * 1024
        val bodyBytes = if (contentLength > 0) readBytes(input, contentLength.coerceAtMost(cap)) else ByteArray(0)
        val body = String(bodyBytes, Charsets.UTF_8)
        val rawPath = target.substringBefore('?')
        val path = runCatching { URLDecoder.decode(rawPath, "UTF-8") }.getOrDefault(rawPath)
        val query = LinkedHashMap<String, String>()
        if ('?' in target) {
            target.substringAfter('?').split('&').forEach { pair ->
                if (pair.isNotBlank()) {
                    val key = runCatching { URLDecoder.decode(pair.substringBefore('='), "UTF-8") }.getOrDefault("")
                    val value = runCatching { URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8") }.getOrDefault("")
                    if (key.isNotEmpty()) query[key] = value
                }
            }
        }
        return Request(method, path, query, headers, body, bodyBytes, target)
    }

    // ---------------------------------------------------------------- routing

    private fun route(req: Request, out: OutputStream, address: String) {
        val cfg = Store.config()
        val isHead = req.method == "HEAD"

        if (req.method != "GET" && req.method != "HEAD" && req.method != "POST") {
            sendText(out, 405, "طريقة غير مسموحة")
            return
        }

        val blocked = blockedUntil[address]
        if (blocked != null) {
            if (blocked > System.currentTimeMillis()) {
                sendHtml(out, 403, Portal.messagePage("تم إيقاف الدخول", "تم إخراجك من الخادم بواسطة المعلم.", "403"))
                return
            }
            blockedUntil.remove(address)
        }

        val sid = cookieValue(req, "SID")
        var session = sid?.let { sessions[it] }
        if (session != null && session.expiresAt < System.currentTimeMillis()) {
            sessions.remove(sid)
            session = null
        }
        if (session != null) session.expiresAt = System.currentTimeMillis() + SESSION_TTL_MS

        if (req.path == "/login" && req.method == "POST") {
            val form = parseForm(req.body)
            val account = Store.authenticate(form["username"].orEmpty().trim(), form["password"].orEmpty())
            if (account == null) {
                sendHtml(out, 200, Portal.loginPage(cfg, "بيانات الدخول غير صحيحة"))
                return
            }
            val newSid = UUID.randomUUID().toString()
            sessions[newSid] = Session(account.username, account.isAdmin, System.currentTimeMillis() + SESSION_TTL_MS)
            touch(req, address, account.username, account.isAdmin, newSid)
            sendRedirect(out, "/", sessionCookie(newSid))
            return
        }

        if (req.path == "/guest") {
            if (!cfg.allowGuest) {
                sendHtml(out, 200, Portal.loginPage(cfg, "الدخول كزائر مقفول حاليًا"))
                return
            }
            if (sid != null) sessions.remove(sid)
            val newSid = UUID.randomUUID().toString()
            sessions[newSid] = Session(GUEST, false, System.currentTimeMillis() + SESSION_TTL_MS)
            touch(req, address, GUEST, false, newSid)
            sendRedirect(out, "/", sessionCookie(newSid))
            return
        }

        if (req.path == "/logout") {
            if (sid != null) sessions.remove(sid)
            sendRedirect(out, "/", "Set-Cookie: SID=; Path=/; HttpOnly; SameSite=Lax; Max-Age=0\r\n")
            return
        }

        if (req.path == "/api/info") {
            sendJson(out, 200, serverInfoJson())
            return
        }

        if (req.path == "/api/pair/request" && req.method == "POST") {
            val body = runCatching { JSONObject(req.body) }.getOrNull()
            val request = Store.requestPair(body?.optString("name", "").orEmpty())
            val json = JSONObject()
                .put("id", request.id)
                .put("state", request.state)
                .put("seconds", 300)
            sendJson(out, 200, json.toString())
            return
        }

        if (req.path == "/api/pair/status") {
            val request = Store.pairStatus(req.query["id"].orEmpty())
            if (request == null) {
                sendJson(out, 404, "{\"error\":\"missing\"}")
                return
            }
            val json = JSONObject().put("state", request.state).put("name", request.name)
            if (request.state == "approved") {
                json.put("token", request.token)
                    .put("server", Store.config().siteTitle)
                    .put("port", activePort)
            }
            sendJson(out, 200, json.toString())
            return
        }

        if (req.path == "/api/pair" && req.method == "POST") {
            pairDevice(req, out)
            return
        }

        if (req.path == "/favicon.ico") {
            sendStatus(out, 204, "No Content")
            return
        }

        // IPTV: these carry their own credentials (query params or HTTP Basic).
        if (req.path == "/playlist.m3u" || req.path == "/get.php") {
            val account = iptvAuth(req)
            if (account == null) {
                sendUnauthorized(out, "اسم المستخدم أو كلمة المرور غلط.")
                return
            }
            sendPlaylist(out, Iptv.playlist(hostOf(req), account.username, videosFor(account)), isHead)
            return
        }

        if (req.path == "/player_api.php") {
            val account = iptvAuth(req)
            if (account == null) {
                sendJson(out, 401, Iptv.authFailed())
                return
            }
            val videos = videosFor(account)
            val host = hostOf(req)
            val action = req.query["action"].orEmpty()
            val body = when (action) {
                "get_live_categories", "get_vod_categories", "get_series_categories" -> Iptv.categoriesJson(videos)
                "get_live_streams" -> Iptv.streamsJson(host, account.username, videos, true)
                "get_vod_streams", "get_series" -> Iptv.streamsJson(host, account.username, videos, false)
                "get_short_epg", "get_simple_data_table" -> Iptv.shortEpg()
                else -> Iptv.userInfo(host, account, videos)
            }
            sendJson(out, 200, body)
            return
        }

        if (req.path.startsWith("/play/")) {
            servePlayToken(req, out, isHead)
            return
        }

        if (req.path.startsWith("/movie/") || req.path.startsWith("/live/") || req.path.startsWith("/series/")) {
            serveXtreamStream(req, out, isHead)
            return
        }

        // The header is for JSON calls; a media widget can only put it in the URL.
        val tokenHeader = (req.headers["x-mas-token"] ?: req.query["token"] ?: "").trim()
        val device = if (tokenHeader.isEmpty()) null else Store.deviceByToken(tokenHeader)
        if (device != null) Store.touchDevice(device.id)

        val user = session?.username ?: if (device != null) GUEST else null
        val isAdmin = session?.isAdmin == true
        val loggedIn = session != null || device != null

        if (cfg.requireAuth && !loggedIn) {
            when {
                req.path.startsWith("/api/") -> sendJson(out, 401, "{\"error\":\"login\"}")
                req.path == "/d" -> sendHtml(out, 403, Portal.messagePage("محتاج تسجيل دخول", "ارجع للصفحة الرئيسية وسجّل الدخول الأول.", "403"))
                req.path.startsWith("/media/") -> sendHtml(out, 403, Portal.messagePage("محتاج تسجيل دخول", "ارجع للصفحة الرئيسية وسجّل الدخول الأول.", "403"))
                else -> sendHtml(out, 200, Portal.loginPage(cfg), isHead)
            }
            return
        }

        evict()
        val key = sid ?: ("ip:" + address)
        if (!viewers.containsKey(key) && !isAdmin && viewers.size >= cfg.maxUsers) {
            sendHtml(out, 503, Portal.messagePage("الخادم ممتلئ", "عدد المتصلين وصل للحد الأقصى. جرّب تاني بعد شوية.", "503"))
            return
        }
        touch(req, address, user ?: GUEST, isAdmin)

        when {
            req.path == "/api/fs/mkdir" && req.method == "POST" -> {
                fsMkdir(req, out, user, isAdmin, loggedIn, device)
                return
            }
            req.path == "/api/fs/rename" && req.method == "POST" -> {
                fsRename(req, out, user, isAdmin, loggedIn, device)
                return
            }
            req.path == "/api/fs/delete" && req.method == "POST" -> {
                fsDelete(req, out, user, isAdmin, loggedIn, device)
                return
            }
            req.path == "/api/fs/upload/init" && req.method == "POST" -> {
                fsUploadInit(req, out, user, isAdmin, loggedIn, device)
                return
            }
            req.path == "/api/fs/upload/chunk" && req.method == "POST" -> {
                fsUploadChunk(req, out, user, isAdmin, loggedIn, device)
                return
            }
            req.path == "/api/fs/upload/status" -> {
                fsUploadStatus(req, out)
                return
            }
            req.path == "/api/fs/upload/finish" && req.method == "POST" -> {
                fsUploadFinish(req, out, user, isAdmin, loggedIn, device)
                return
            }
            req.path == "/api/devices" -> {
                if (!isAdmin) {
                    sendJson(out, 403, "{\"error\":\"forbidden\"}")
                    return
                }
                sendJson(out, 200, devicesJson())
                return
            }
            req.path == "/api/devices/remove" && req.method == "POST" -> {
                if (!isAdmin) {
                    sendJson(out, 403, "{\"error\":\"forbidden\"}")
                    return
                }
                val body = runCatching { JSONObject(req.body) }.getOrNull()
                Store.removeDevice(body?.optString("id", "").orEmpty())
                sendJson(out, 200, "{\"ok\":true}")
                return
            }
            req.path == "/api/pairing/open" && req.method == "POST" -> {
                if (!isAdmin) {
                    sendJson(out, 403, "{\"error\":\"forbidden\"}")
                    return
                }
                Store.openPairing()
                sendJson(out, 200, pairingJson())
                return
            }
            req.path == "/api/pairing/close" && req.method == "POST" -> {
                if (!isAdmin) {
                    sendJson(out, 403, "{\"error\":\"forbidden\"}")
                    return
                }
                Store.closePairing()
                sendJson(out, 200, pairingJson())
                return
            }
            req.path == "/api/version" -> {
                sendJson(out, 200, "{\"version\":" + Store.version.get() + "}")
                return
            }
            req.path == "/api/site" -> {
                val visible = Store.media().filter { canAccess(it, user, isAdmin, loggedIn) }
                sendJson(out, 200, Portal.siteJson(cfg, user ?: GUEST, isAdmin, visible))
                return
            }
            req.path == "/api/browse" -> {
                browse(req, out, cfg, user, isAdmin, loggedIn, device != null)
                return
            }
            req.path == "/d" -> {
                serveDocument(req, out, isHead, user, isAdmin, loggedIn)
                return
            }
            req.path.startsWith("/media/") -> {
                serveMedia(req, out, isHead, user, isAdmin, loggedIn)
                return
            }
            req.path.startsWith("/site/") -> {
                serveSite(req, out, isHead, user, isAdmin, loggedIn)
                return
            }
            req.path == "/" || req.path == "/index.html" || req.path == "/f" -> {
                sendHtml(out, 200, Portal.shell(cfg, user ?: GUEST, isAdmin), isHead)
                return
            }
            else -> {
                sendHtml(out, 404, Portal.messagePage("الصفحة غير موجودة", "الرابط اللي فتحته مش موجود على الخادم.", "404"))
                return
            }
        }
    }



    // ------------------------------------------------------------ write access

    private data class FsTarget(val share: MediaItem, val treeUri: Uri, val docId: String)

    /** Every write goes through here: a writable share, a paired device, and a write grant. */
    private fun fsTarget(req: Request, out: OutputStream, user: String?, isAdmin: Boolean, loggedIn: Boolean, device: PairedDevice?, needsDir: Boolean): FsTarget? {
        val share = Store.findMedia(req.query["s"].orEmpty())
        if (share == null || !share.isFolder) {
            sendJson(out, 404, "{\"error\":\"missing\"}")
            return null
        }
        if (!share.writable) {
            sendJson(out, 403, "{\"error\":\"readonly\"}")
            return null
        }
        val named = loggedIn && !user.isNullOrBlank() && user != GUEST
        if (device == null && !isAdmin && !named) {
            sendJson(out, 403, "{\"error\":\"token\"}")
            return null
        }
        if (!canAccess(share, user, isAdmin, loggedIn)) {
            sendJson(out, 403, "{\"error\":\"forbidden\"}")
            return null
        }
        val treeUri = Uri.parse(share.uriString)
        if (!Documents.hasWriteGrant(context, treeUri)) {
            sendJson(out, 409, "{\"error\":\"nogrant\"}")
            return null
        }
        val rootDocId = runCatching { Documents.rootDocId(treeUri) }.getOrNull() ?: run {
            sendJson(out, 500, "{\"error\":\"tree\"}")
            return null
        }
        val token = req.query["t"]
        val docId = if (token.isNullOrBlank()) rootDocId else Tokens.open(token)
        if (docId == null) {
            sendJson(out, 404, "{\"error\":\"missing\"}")
            return null
        }
        val entry = runCatching { Documents.entry(context, treeUri, docId) }.getOrNull()
        if (entry == null || (needsDir && !entry.isDir)) {
            sendJson(out, 404, "{\"error\":\"missing\"}")
            return null
        }
        return FsTarget(share, treeUri, docId)
    }

    private fun fsMkdir(req: Request, out: OutputStream, user: String?, isAdmin: Boolean, loggedIn: Boolean, device: PairedDevice?) {
        val target = fsTarget(req, out, user, isAdmin, loggedIn, device, true) ?: return
        val body = runCatching { JSONObject(req.body) }.getOrNull()
        val wanted = body?.optString("name", "").orEmpty().trim()
        if (wanted.isEmpty() || wanted.contains('/') || wanted == "." || wanted == "..") {
            sendJson(out, 400, "{\"error\":\"name\"}")
            return
        }
        val existing = Documents.children(context, target.treeUri, target.docId).map { it.name }
        val name = Documents.freeName(existing, wanted)
        val uri = Documents.createDocument(
            context, target.treeUri, target.docId, name,
            android.provider.DocumentsContract.Document.MIME_TYPE_DIR
        )
        if (uri == null) {
            sendJson(out, 500, "{\"error\":\"create\"}")
            return
        }
        Store.bump()
        val created = Documents.documentIdOf(uri).orEmpty()
        sendJson(
            out, 200,
            JSONObject().put("name", name).put("docId", created).put("t", Tokens.seal(created)).toString()
        )
    }

    private fun fsRename(req: Request, out: OutputStream, user: String?, isAdmin: Boolean, loggedIn: Boolean, device: PairedDevice?) {
        val target = fsTarget(req, out, user, isAdmin, loggedIn, device, false) ?: return
        val body = runCatching { JSONObject(req.body) }.getOrNull()
        val wanted = body?.optString("name", "").orEmpty().trim()
        if (wanted.isEmpty() || wanted.contains('/')) {
            sendJson(out, 400, "{\"error\":\"name\"}")
            return
        }
        if (target.docId == Documents.rootDocId(target.treeUri)) {
            sendJson(out, 400, "{\"error\":\"root\"}")
            return
        }
        val parent = Documents.parentDocId(target.treeUri, target.docId)
        val siblings = if (parent == null) emptyList() else Documents.children(context, target.treeUri, parent)
        val taken = siblings.filter { it.docId != target.docId }.map { it.name }
        val name = Documents.freeName(taken, wanted)
        val uri = Documents.documentUri(target.treeUri, target.docId)
        val renamed = Documents.renameDocument(context, uri, name)
        if (renamed == null) {
            sendJson(out, 409, "{\"error\":\"rename\"}")
            return
        }
        Store.bump()
        sendJson(out, 200, JSONObject().put("name", name).put("docId", Documents.documentIdOf(renamed).orEmpty()).toString())
    }

    private fun fsDelete(req: Request, out: OutputStream, user: String?, isAdmin: Boolean, loggedIn: Boolean, device: PairedDevice?) {
        val target = fsTarget(req, out, user, isAdmin, loggedIn, device, false) ?: return
        if (target.docId == Documents.rootDocId(target.treeUri)) {
            sendJson(out, 400, "{\"error\":\"root\"}")
            return
        }
        val uri = Documents.documentUri(target.treeUri, target.docId)
        if (!Documents.deleteDocument(context, uri)) {
            sendJson(out, 409, "{\"error\":\"delete\"}")
            return
        }
        Store.bump()
        sendJson(out, 200, "{\"ok\":true}")
    }

    private fun uploadDir(uid: String) = java.io.File(context.cacheDir, "fs-uploads/" + uid)

    private fun fsUploadInit(req: Request, out: OutputStream, user: String?, isAdmin: Boolean, loggedIn: Boolean, device: PairedDevice?) {
        val target = fsTarget(req, out, user, isAdmin, loggedIn, device, true) ?: return
        val body = runCatching { JSONObject(req.body) }.getOrNull()
        val name = body?.optString("name", "").orEmpty().trim()
        val size = body?.optLong("size", 0L) ?: 0L
        if (name.isEmpty() || name.contains('/') || size <= 0L) {
            sendJson(out, 400, "{\"error\":\"name\"}")
            return
        }
        val free = Documents.freeBytes(target.treeUri)
        val floor = Store.config().minFreeMb.toLong() * 1024L * 1024L
        if (free >= 0L && free - size < floor) {
            val message = JSONObject()
                .put("error", "space")
                .put("free", free)
                .put("need", size + floor)
                .put("minFreeMb", Store.config().minFreeMb)
            sendJson(out, 507, message.toString())
            return
        }
        val uid = UUID.randomUUID().toString().replace("-", "")
        val dir = uploadDir(uid)
        if (!dir.mkdirs()) {
            sendJson(out, 500, "{\"error\":\"temp\"}")
            return
        }
        val meta = JSONObject()
            .put("s", target.share.id)
            .put("t", req.query["t"].orEmpty())
            .put("name", name)
            .put("size", size)
            .put("createdAt", System.currentTimeMillis())
        runCatching { java.io.File(dir, "meta.json").writeText(meta.toString()) }
        sendJson(out, 200, JSONObject().put("uid", uid).put("chunkSize", MAX_CHUNK_BYTES).toString())
    }

    private fun fsUploadChunk(req: Request, out: OutputStream, user: String?, isAdmin: Boolean, loggedIn: Boolean, device: PairedDevice?) {
        val uid = req.query["uid"].orEmpty()
        val index = req.query["i"]?.toIntOrNull() ?: -1
        if (uid.isEmpty() || index < 0 || req.bodyBytes.isEmpty()) {
            sendJson(out, 400, "{\"error\":\"chunk\"}")
            return
        }
        val dir = uploadDir(uid)
        if (!dir.isDirectory) {
            sendJson(out, 404, "{\"error\":\"upload\"}")
            return
        }
        val metaFile = java.io.File(dir, "meta.json")
        val meta = runCatching { JSONObject(metaFile.readText()) }.getOrNull()
        if (meta == null) {
            sendJson(out, 404, "{\"error\":\"upload\"}")
            return
        }
        val share = Store.findMedia(meta.optString("s"))
        if (share == null || !share.writable || (device == null && !isAdmin && user.isNullOrBlank())) {
            sendJson(out, 403, "{\"error\":\"readonly\"}")
            return
        }
        val chunk = java.io.File(dir, index.toString())
        val written = runCatching { chunk.writeBytes(req.bodyBytes) }.isSuccess
        if (!written) {
            sendJson(out, 500, "{\"error\":\"disk\"}")
            return
        }
        sendJson(out, 200, JSONObject().put("i", index).put("received", chunk.length()).toString())
    }

    private fun fsUploadStatus(req: Request, out: OutputStream) {
        val uid = req.query["uid"].orEmpty()
        val dir = uploadDir(uid)
        if (uid.isEmpty() || !dir.isDirectory) {
            sendJson(out, 404, "{\"error\":\"upload\"}")
            return
        }
        val chunks = org.json.JSONArray()
        dir.listFiles()?.forEach { file ->
            val index = file.name.toIntOrNull()
            if (index != null && file.length() > 0L) chunks.put(index)
        }
        val meta = runCatching { JSONObject(java.io.File(dir, "meta.json").readText()) }.getOrNull()
        val json = JSONObject()
            .put("chunks", chunks)
            .put("name", meta?.optString("name").orEmpty())
            .put("size", meta?.optLong("size", 0L) ?: 0L)
            .put("chunkSize", MAX_CHUNK_BYTES)
        sendJson(out, 200, json.toString())
    }

    private fun fsUploadFinish(req: Request, out: OutputStream, user: String?, isAdmin: Boolean, loggedIn: Boolean, device: PairedDevice?) {
        val target = fsTarget(req, out, user, isAdmin, loggedIn, device, true) ?: return
        val body = runCatching { JSONObject(req.body) }.getOrNull()
        val uid = body?.optString("uid", "").orEmpty()
        val dir = uploadDir(uid)
        if (uid.isEmpty() || !dir.isDirectory) {
            sendJson(out, 404, "{\"error\":\"upload\"}")
            return
        }
        val meta = runCatching { JSONObject(java.io.File(dir, "meta.json").readText()) }.getOrNull()
        val name = meta?.optString("name").orEmpty()
        val size = meta?.optLong("size", 0L) ?: 0L
        if (name.isEmpty()) {
            sendJson(out, 404, "{\"error\":\"upload\"}")
            return
        }
        val chunks: List<Int> = dir.listFiles()?.mapNotNull { it.name.toIntOrNull() }?.sorted() ?: emptyList<Int>()
        if (chunks.isEmpty()) {
            sendJson(out, 409, "{\"error\":\"empty\"}")
            return
        }
        val free = Documents.freeBytes(target.treeUri)
        val floor = Store.config().minFreeMb.toLong() * 1024L * 1024L
        if (free >= 0L && free - size < floor) {
            sendJson(
                out, 507,
                JSONObject().put("error", "space").put("free", free).put("need", size + floor)
                    .put("minFreeMb", Store.config().minFreeMb).toString()
            )
            return
        }
        val existing = Documents.children(context, target.treeUri, target.docId).map { it.name }
        val finalName = Documents.freeName(existing, name)
        val mime = Fmt.mimeFor("", finalName).substringBefore(';')
        val created = Documents.createDocument(context, target.treeUri, target.docId, finalName, mime)
        if (created == null) {
            sendJson(out, 500, "{\"error\":\"create\"}")
            return
        }
        val copied = runCatching {
            context.contentResolver.openOutputStream(created, "w")?.use { output ->
                chunks.forEach { index ->
                    val chunk = java.io.File(dir, index.toString())
                    if (chunk.exists()) chunk.inputStream().use { input -> input.copyTo(output) }
                }
            } ?: false
            true
        }.getOrDefault(false)
        if (!copied) {
            runCatching { Documents.deleteDocument(context, created) }
            sendJson(out, 500, "{\"error\":\"write\"}")
            return
        }
        runCatching { dir.deleteRecursively() }
        Store.bump()
        sendJson(
            out, 200,
            JSONObject()
                .put("name", finalName)
                .put("docId", Documents.documentIdOf(created).orEmpty())
                .put("size", size)
                .toString()
        )
    }

    // --------------------------------------------------------------- pairing

    private fun serverInfoJson(): String = JSONObject()
        .put("app", "mas-server")
        .put("name", Store.config().siteTitle)
        .put("version", SERVER_VERSION)
        .put("port", activePort)
        .put("pairing", Store.pairingOpen())
        .toString()

    private fun pairingJson(): String = JSONObject()
        .put("open", Store.pairingOpen())
        .put("code", if (Store.pairingOpen()) Store.pairCode() else "")
        .put("seconds", Store.pairingSecondsLeft())
        .toString()

    private fun devicesJson(): String {
        val array = org.json.JSONArray()
        Store.devices().forEach { device ->
            array.put(
                JSONObject()
                    .put("id", device.id)
                    .put("name", device.name)
                    .put("createdAt", device.createdAt)
                    .put("lastSeen", device.lastSeen)
            )
        }
        return JSONObject().put("devices", array).put("pairing", pairingJson()).toString()
    }

    /** A phone reads the 6 digits from his screen and swaps them for a long lived token. */
    private fun pairDevice(req: Request, out: OutputStream) {
        val body = runCatching { JSONObject(req.body) }.getOrNull()
        val code = body?.optString("code", "").orEmpty().trim()
        val name = body?.optString("name", "").orEmpty().trim()
        if (!Store.pairingOpen()) {
            sendJson(out, 403, "{\"error\":\"closed\"}")
            return
        }
        if (!Store.checkPairCode(code)) {
            sendJson(out, 403, "{\"error\":\"code\"}")
            return
        }
        val device = Store.addDevice(name)
        // One phone per code, so a code read over someone's shoulder is worth nothing.
        Store.closePairing()
        val json = JSONObject()
            .put("token", device.token)
            .put("deviceId", device.id)
            .put("name", device.name)
            .put("server", Store.config().siteTitle)
            .put("port", activePort)
            .toString()
        sendJson(out, 200, json)
    }

    // -------------------------------------------------------------- browsing

    private fun browse(req: Request, out: OutputStream, cfg: ServerConfig, user: String?, isAdmin: Boolean, loggedIn: Boolean, devicePresent: Boolean) {
        val share = Store.findMedia(req.query["s"].orEmpty())
        if (share == null || !share.isFolder) {
            sendJson(out, 404, "{\"error\":\"missing\"}")
            return
        }
        if (!canAccess(share, user, isAdmin, loggedIn)) {
            sendJson(out, 403, "{\"error\":\"forbidden\"}")
            return
        }
        val treeUri = Uri.parse(share.uriString)
        val rootDocId = runCatching { Documents.rootDocId(treeUri) }.getOrNull()
        if (rootDocId == null) {
            sendJson(out, 500, "{\"error\":\"tree\"}")
            return
        }
        val token = req.query["t"]
        val docId = if (token.isNullOrBlank()) rootDocId else Tokens.open(token)
        if (docId == null) {
            sendJson(out, 404, "{\"error\":\"missing\"}")
            return
        }

        val segments = Documents.pathSegments(docId)
        val crumbs = ArrayList<Portal.Crumb>()
        crumbs.add(Portal.Crumb(share.title, "/f?s=" + share.id))
        var accumulated = docId.substringBefore(':') + ":"
        segments.forEach { segment ->
            accumulated = if (accumulated.endsWith(":")) accumulated + segment else accumulated + "/" + segment
            val label = share.entryNames[accumulated] ?: HIDDEN_FOLDER
            crumbs.add(Portal.Crumb(label, "/f?s=" + share.id + "&t=" + Tokens.seal(accumulated)))
        }
        val currentName = if (segments.isEmpty()) share.title else (share.entryNames[docId] ?: HIDDEN_FOLDER)

        val entries = runCatching { Documents.children(context, treeUri, docId) }.getOrDefault(emptyList())
        val items = entries.map { entry ->
            Portal.BrowseItem(
                name = share.entryNames[entry.docId] ?: if (entry.isDir) HIDDEN_FOLDER else HIDDEN_FILE,
                token = Tokens.seal(entry.docId),
                isDir = entry.isDir,
                mime = entry.mime,
                size = entry.size,
                modified = entry.modified
            )
        }
        val canWrite = share.writable && (isAdmin || devicePresent || (loggedIn && user != null && user != GUEST))
        sendJson(out, 200, Portal.browseJson(cfg, user ?: GUEST, isAdmin, share, currentName, crumbs, items, canWrite))
    }


    // ------------------------------------------------------------ static site

    /**
     * A shared folder that holds a web project, served like a normal site under
     * /site/<share>/<path>. The paths here are the site's own asset names, because the
     * HTML and CSS reference them; the share id stays opaque and the names he sets for
     * the listing never touch these paths. No directory listing is ever produced inside
     * a site: a folder without an index falls back to the normal file list.
     */
    private fun serveSite(req: Request, out: OutputStream, headOnly: Boolean, user: String?, isAdmin: Boolean, loggedIn: Boolean) {
        val raw = req.path.removePrefix("/site/")
        val parts = raw.split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) {
            sendHtml(out, 404, Portal.messagePage("الرابط ناقص", "الرابط ده مش كامل.", "404"))
            return
        }
        val share = Store.findMedia(parts.first())
        if (share == null || !share.isFolder) {
            sendHtml(out, 404, Portal.messagePage("المجلد غير موجود", "يمكن المعلم شال المجلد ده.", "404"))
            return
        }
        if (!canAccess(share, user, isAdmin, loggedIn)) {
            sendHtml(out, 403, Portal.messagePage("المجلد مقفول", "المجلد ده مش متاح لحسابك.", "403"))
            return
        }
        val treeUri = Uri.parse(share.uriString)
        val rootDocId = runCatching { Documents.rootDocId(treeUri) }.getOrNull() ?: run {
            sendHtml(out, 404, Portal.messagePage("المجلد غير موجود", "مش قادر أقرأ المجلد ده.", "404"))
            return
        }

        val segments = parts.drop(1)
        var current: String = rootDocId
        var found: Documents.Entry? = null
        var missing = false
        for ((index, segment) in segments.withIndex()) {
            val entries = runCatching { Documents.children(context, treeUri, current) }.getOrDefault(emptyList())
            val match = entries.firstOrNull { it.name == segment }
            if (match == null) {
                missing = true
                break
            }
            if (index == segments.lastIndex) found = match else {
                if (!match.isDir) {
                    missing = true
                    break
                }
                current = match.docId
            }
        }

        if (missing) {
            // A deep link that is not a real file: hand it to the site's own entry point.
            serveSiteFallback(req, out, headOnly, treeUri, rootDocId)
            return
        }

        val resolved = found
        if (resolved == null || resolved.isDir) {
            val dirDocId = resolved?.docId ?: current
            if (!req.target.endsWith("/")) {
                sendRedirect(out, withTrailingSlash(req.target))
                return
            }
            val index = indexEntry(treeUri, dirDocId)
            if (index == null) {
                // No index in this folder: the normal file list, so nothing looks broken.
                val suffix = if (dirDocId == rootDocId) "" else "&t=" + Tokens.seal(dirDocId)
                sendRedirect(out, "/f?s=" + share.id + suffix)
                return
            }
            serveSiteEntry(out, headOnly, treeUri, index, req)
            return
        }

        serveSiteEntry(out, headOnly, treeUri, resolved, req)
    }

    private fun withTrailingSlash(target: String): String {
        val path = target.substringBefore('?')
        val query = if ('?' in target) target.substringAfter('?') else ""
        return path + "/" + (if (query.isEmpty()) "" else "?" + query)
    }

    private fun serveSiteFallback(req: Request, out: OutputStream, headOnly: Boolean, treeUri: Uri, rootDocId: String) {
        val last = req.path.substringAfterLast('/')
        val looksLikeFile = last.contains('.') && !last.endsWith(".html", true) && !last.endsWith(".htm", true)
        val index = if (looksLikeFile) null else indexEntry(treeUri, rootDocId)
        if (index == null) {
            sendHtml(out, 404, Portal.messagePage("الصفحة غير موجودة", "الملف ده مش موجود في المجلد.", "404"))
            return
        }
        serveSiteEntry(out, headOnly, treeUri, index, req)
    }

    /** index.html first, then index.htm, at the top of the folder. */
    private fun indexEntry(treeUri: Uri, dirDocId: String): Documents.Entry? {
        val entries = runCatching { Documents.children(context, treeUri, dirDocId) }.getOrDefault(emptyList())
        return entries.firstOrNull { !it.isDir && it.name.equals("index.html", ignoreCase = true) }
            ?: entries.firstOrNull { !it.isDir && it.name.equals("index.htm", ignoreCase = true) }
    }

    private fun serveSiteEntry(out: OutputStream, headOnly: Boolean, treeUri: Uri, entry: Documents.Entry, req: Request) {
        val uri = runCatching { Documents.documentUri(treeUri, entry.docId) }.getOrNull()
        if (uri == null) {
            sendHtml(out, 404, Portal.messagePage("الملف غير موجود", "مش قادر أقرأ الملف ده.", "404"))
            return
        }
        val size = entry.size.takeIf { it > 0L } ?: Documents.sizeOf(context, treeUri, entry.docId)
        serveFile(
            out = out,
            headOnly = headOnly,
            uri = uri,
            displayName = entry.name,
            contentType = Fmt.mimeFor(entry.mime, entry.name),
            size = size,
            download = false,
            rangeHeader = req.headers["range"]
        )
    }

    // ------------------------------------------------------------ media files

    // ------------------------------------------------------------------ IPTV

    private fun videosFor(account: UserAccount): List<MediaItem> = Store.media().filter { item ->
        !item.isFolder &&
            Fmt.kindKey(item.mimeType, item.fileName) == "video" &&
            canAccess(item, account.username, account.isAdmin, true)
    }

    private fun iptvAuth(req: Request): UserAccount? {
        val queryUser = req.query["username"]
        val queryPass = req.query["password"]
        if (!queryUser.isNullOrBlank() && queryPass != null) {
            return Store.authenticate(queryUser.trim(), queryPass)
        }
        val header = req.headers["authorization"] ?: return null
        if (!header.startsWith("Basic ", ignoreCase = true)) return null
        val decoded = runCatching {
            String(Base64.decode(header.substring(6).trim(), Base64.DEFAULT), Charsets.UTF_8)
        }.getOrNull() ?: return null
        return Store.authenticate(decoded.substringBefore(':'), decoded.substringAfter(':', ""))
    }

    private fun hostOf(req: Request): String {
        val raw = req.headers["host"]?.trim().orEmpty()
        if (raw.isNotEmpty() && raw.matches(HOST_PATTERN)) return raw
        val ip = Net.primary()?.ip ?: "127.0.0.1"
        return ip + ":" + activePort
    }

    private fun servePlayToken(req: Request, out: OutputStream, headOnly: Boolean) {
        val token = req.path.removePrefix("/play/").substringBefore('/')
        val payload = Tokens.open(token)
        if (payload == null || '|' !in payload) {
            sendHtml(out, 404, Portal.messagePage("الرابط غير صالح", "الرابط ده مش من الخادم.", "404"))
            return
        }
        val username = payload.substringBefore('|')
        val itemId = payload.substringAfter('|')
        val account = Store.findUser(username)
        val item = Store.findMedia(itemId)
        if (account == null || item == null || item.isFolder) {
            sendHtml(out, 404, Portal.messagePage("الملف غير موجود", "يمكن المعلم حذف الملف ده.", "404"))
            return
        }
        if (!canAccess(item, account.username, account.isAdmin, true)) {
            sendHtml(out, 403, Portal.messagePage("الملف مقفول", "الملف ده مش متاح للحساب ده.", "403"))
            return
        }
        val uri = Uri.parse(item.uriString)
        val size = item.sizeBytes.takeIf { it > 0L } ?: sizeOf(uri)
        serveFile(
            out = out,
            headOnly = headOnly,
            uri = uri,
            displayName = Fmt.downloadName(item.title, item.fileName),
            contentType = Fmt.mimeFor(item.mimeType, item.fileName),
            size = size,
            download = false,
            rangeHeader = req.headers["range"]
        )
    }

    /** The conventional Xtream path, for apps that build the stream URL themselves. */
    private fun serveXtreamStream(req: Request, out: OutputStream, headOnly: Boolean) {
        val parts = req.path.split('/').filter { it.isNotEmpty() }
        if (parts.size < 4) {
            sendHtml(out, 404, Portal.messagePage("الرابط غير صالح", "الرابط ناقص.", "404"))
            return
        }
        val account = Store.authenticate(parts[1], parts[2])
        if (account == null) {
            sendUnauthorized(out, "اسم المستخدم أو كلمة المرور غلط.")
            return
        }
        val wanted = parts[3].substringBefore('.')
        val item = videosFor(account).firstOrNull { Iptv.streamIdOf(it) == wanted }
        if (item == null) {
            sendHtml(out, 404, Portal.messagePage("الملف غير موجود", "الملف ده مش موجود.", "404"))
            return
        }
        val uri = Uri.parse(item.uriString)
        val size = item.sizeBytes.takeIf { it > 0L } ?: sizeOf(uri)
        serveFile(
            out = out,
            headOnly = headOnly,
            uri = uri,
            displayName = Fmt.downloadName(item.title, item.fileName),
            contentType = Fmt.mimeFor(item.mimeType, item.fileName),
            size = size,
            download = false,
            rangeHeader = req.headers["range"]
        )
    }

    private fun sendPlaylist(out: OutputStream, body: String, headOnly: Boolean) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 200 OK\r\nContent-Type: audio/x-mpegurl; charset=utf-8\r\n" +
            "Content-Disposition: inline; filename=\"playlist.m3u\"\r\n" +
            "Content-Length: ${bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        if (!headOnly) out.write(bytes)
        out.flush()
    }

    private fun sendUnauthorized(out: OutputStream, message: String) {
        val bytes = Portal.messagePage("محتاج تسجيل دخول", message, "401").toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 401 Unauthorized\r\nContent-Type: text/html; charset=utf-8\r\n" +
            "WWW-Authenticate: Basic realm=\"Mahmoud Library\", charset=\"UTF-8\"\r\n" +
            "Content-Length: ${bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        out.write(bytes)
        out.flush()
    }

    private fun serveMedia(req: Request, out: OutputStream, headOnly: Boolean, user: String?, isAdmin: Boolean, loggedIn: Boolean) {
        val id = req.path.removePrefix("/media/").substringBefore('/')
        val item = Store.findMedia(id)
        if (item == null) {
            sendHtml(out, 404, Portal.messagePage("الملف غير موجود", "يمكن المعلم حذف الملف ده.", "404"))
            return
        }
        if (item.isFolder) {
            sendHtml(out, 404, Portal.messagePage("ده مجلد", "افتح المجلد من الصفحة الرئيسية.", "404"))
            return
        }
        if (!canAccess(item, user, isAdmin, loggedIn)) {
            sendHtml(out, 403, Portal.messagePage("الملف مقفول", "الملف ده مش متاح لحسابك.", "403"))
            return
        }
        val uri = Uri.parse(item.uriString)
        val size = item.sizeBytes.takeIf { it > 0L } ?: sizeOf(uri)
        serveFile(
            out = out,
            headOnly = headOnly,
            uri = uri,
            displayName = Fmt.downloadName(item.title, item.fileName),
            contentType = Fmt.mimeFor(item.mimeType, item.fileName),
            size = size,
            download = req.query["dl"] == "1",
            rangeHeader = req.headers["range"]
        )
    }

    /** A file inside a shared folder, served from where it already lives on the phone. */
    private fun serveDocument(req: Request, out: OutputStream, headOnly: Boolean, user: String?, isAdmin: Boolean, loggedIn: Boolean) {
        val share = Store.findMedia(req.query["s"].orEmpty())
        if (share == null || !share.isFolder) {
            sendHtml(out, 404, Portal.messagePage("المجلد غير موجود", "يمكن المعلم شال المجلد ده.", "404"))
            return
        }
        if (!canAccess(share, user, isAdmin, loggedIn)) {
            sendHtml(out, 403, Portal.messagePage("المجلد مقفول", "المجلد ده مش متاح لحسابك.", "403"))
            return
        }
        val docId = Tokens.open(req.query["t"].orEmpty())
        if (docId == null) {
            sendHtml(out, 404, Portal.messagePage("الملف غير موجود", "الرابط ده مش صالح.", "404"))
            return
        }
        val treeUri = Uri.parse(share.uriString)
        val uri = runCatching { Documents.documentUri(treeUri, docId) }.getOrNull()
        val entry = runCatching { Documents.entry(context, treeUri, docId) }.getOrNull()
        if (uri == null || entry == null || entry.isDir) {
            sendHtml(out, 404, Portal.messagePage("الملف غير موجود", "الملف ده مش موجود في المجلد.", "404"))
            return
        }
        val display = share.entryNames[docId] ?: HIDDEN_FILE
        val size = entry.size.takeIf { it > 0L } ?: Documents.sizeOf(context, treeUri, docId)
        serveFile(
            out = out,
            headOnly = headOnly,
            uri = uri,
            displayName = Fmt.downloadName(display, entry.name),
            contentType = Fmt.mimeFor(entry.mime, entry.name),
            size = size,
            download = req.query["dl"] == "1",
            rangeHeader = req.headers["range"]
        )
    }

    private fun sizeOf(uri: Uri): Long = runCatching {
        context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
    }.getOrDefault(0L)

    private fun serveFile(
        out: OutputStream,
        headOnly: Boolean,
        uri: Uri,
        displayName: String,
        contentType: String,
        size: Long,
        download: Boolean,
        rangeHeader: String?
    ) {
        val encoded = URLEncoder.encode(displayName, "UTF-8").replace("+", "%20")
        val asciiName = displayName.map { if (it.code in 32..126 && it != '"') it else '_' }.joinToString("")
        val disposition = (if (download) "attachment" else "inline") +
            "; filename=\"" + asciiName + "\"; filename*=UTF-8''" + encoded

        var start = 0L
        var end = if (size > 0L) size - 1L else -1L
        var partial = false
        var unsatisfiable = false

        if (size > 0L && rangeHeader != null && rangeHeader.startsWith("bytes=")) {
            val spec = rangeHeader.removePrefix("bytes=").substringBefore(',').trim()
            val startPart = spec.substringBefore('-').trim()
            val endPart = spec.substringAfter('-', "").trim()
            if (startPart.isEmpty()) {
                val suffix = endPart.toLongOrNull()
                if (suffix != null && suffix > 0L) {
                    start = (size - suffix).coerceAtLeast(0L)
                    end = size - 1L
                    partial = true
                }
            } else {
                val from = startPart.toLongOrNull()
                if (from == null || from >= size) {
                    unsatisfiable = true
                } else {
                    start = from
                    val to = endPart.toLongOrNull()
                    end = if (to == null) size - 1L else to.coerceAtMost(size - 1L)
                    if (end < start) unsatisfiable = true else partial = true
                }
            }
        }

        if (unsatisfiable) {
            val headers = buildString {
                append("HTTP/1.1 416 Range Not Satisfiable\r\n")
                append("Content-Range: bytes */$size\r\n")
                append("Content-Length: 0\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(headers.toByteArray(Charsets.ISO_8859_1))
            out.flush()
            return
        }

        val length = if (size > 0L) end - start + 1L else -1L
        val status = if (partial) "206 Partial Content" else "200 OK"
        val headers = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Disposition: $disposition\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Cache-Control: private, max-age=0, no-cache\r\n")
            if (partial && size > 0L) append("Content-Range: bytes $start-$end/$size\r\n")
            if (length >= 0L) append("Content-Length: $length\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(headers.toByteArray(Charsets.ISO_8859_1))
        if (headOnly) {
            out.flush()
            return
        }

        val stream: InputStream? = runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
        if (stream == null) {
            out.flush()
            return
        }
        stream.use { input ->
            if (start > 0L) skipFully(input, start)
            val buffer = ByteArray(64 * 1024)
            var remaining = if (length >= 0L) length else Long.MAX_VALUE
            while (remaining > 0L) {
                val want = minOf(buffer.size.toLong(), remaining).toInt()
                val read = input.read(buffer, 0, want)
                if (read <= 0) break
                out.write(buffer, 0, read)
                if (length >= 0L) remaining -= read.toLong()
            }
            out.flush()
        }
    }

    private fun skipFully(input: InputStream, bytes: Long) {
        var left = bytes
        while (left > 0L) {
            val skipped = input.skip(left)
            if (skipped > 0L) {
                left -= skipped
            } else if (input.read() == -1) {
                break
            } else {
                left -= 1L
            }
        }
    }

    // ---------------------------------------------------------------- helpers

    private fun touch(req: Request, address: String, username: String, isAdmin: Boolean, explicitKey: String? = null) {
        val key = explicitKey ?: cookieValue(req, "SID") ?: ("ip:" + address)
        val viewer = viewers.getOrPut(key) { Viewer(key, address, req.headers["user-agent"] ?: "") }
        viewer.username = username
        viewer.isAdmin = isAdmin
        viewer.lastSeen = System.currentTimeMillis()
        viewer.lastPath = req.path
    }

    private fun evict() {
        val cutoff = System.currentTimeMillis() - VIEWER_WINDOW_MS
        viewers.values.removeIf { it.lastSeen < cutoff }
    }

    private fun canAccess(item: MediaItem, user: String?, isAdmin: Boolean, loggedIn: Boolean): Boolean {
        if (isAdmin) return true
        if (item.publicAccess) return true
        if (!loggedIn || user == null) return false
        return item.allowedUsers.any { it.equals(user, ignoreCase = true) }
    }

    private fun sessionCookie(sid: String): String =
        "Set-Cookie: SID=$sid; Path=/; HttpOnly; SameSite=Lax; Max-Age=604800\r\n"

    private fun cookieValue(req: Request, name: String): String? {
        val cookie = req.headers["cookie"] ?: return null
        return cookie.split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith(name + "=") }
            ?.substringAfter('=')
            ?.takeIf { it.isNotBlank() }
    }

    private fun parseForm(body: String): Map<String, String> {
        if (body.isBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        body.split('&').forEach { pair ->
            if (pair.isBlank()) return@forEach
            val key = runCatching { URLDecoder.decode(pair.substringBefore('='), "UTF-8") }.getOrDefault("")
            val value = runCatching { URLDecoder.decode(pair.substringAfter('=', ""), "UTF-8") }.getOrDefault("")
            if (key.isNotEmpty()) result[key] = value
        }
        return result
    }

    private fun readLine(input: InputStream, max: Int): String? {
        val builder = StringBuilder()
        var any = false
        while (true) {
            val b = input.read()
            if (b == -1) return if (any) builder.toString() else null
            any = true
            if (b == '\n'.code) break
            if (b != '\r'.code) builder.append(b.toChar())
            if (builder.length > max) return null
        }
        return builder.toString()
    }

    private fun readBytes(input: InputStream, length: Int): ByteArray {
        if (length <= 0) return ByteArray(0)
        val buffer = ByteArray(length)
        var total = 0
        while (total < length) {
            val read = input.read(buffer, total, length - total)
            if (read <= 0) break
            total += read
        }
        return if (total == length) buffer else buffer.copyOf(total)
    }

    private fun reason(code: Int): String = when (code) {
        200 -> "OK"
        204 -> "No Content"
        302 -> "Found"
        400 -> "Bad Request"
        401 -> "Unauthorized"
        403 -> "Forbidden"
        404 -> "Not Found"
        405 -> "Method Not Allowed"
        416 -> "Range Not Satisfiable"
        500 -> "Internal Server Error"
        503 -> "Service Unavailable"
        else -> "OK"
    }

    private fun sendStatus(out: OutputStream, code: Int, text: String) {
        val response = "HTTP/1.1 $code $text\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        out.write(response.toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }

    private fun sendHtml(out: OutputStream, code: Int, html: String, headOnly: Boolean = false) {
        val bytes = html.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $code ${reason(code)}\r\nContent-Type: text/html; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        if (!headOnly) out.write(bytes)
        out.flush()
    }

    private fun sendJson(out: OutputStream, code: Int, json: String) {
        val bytes = json.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $code ${reason(code)}\r\nContent-Type: application/json; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        out.write(bytes)
        out.flush()
    }

    private fun sendText(out: OutputStream, code: Int, message: String) {
        val bytes = message.toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $code ${reason(code)}\r\nContent-Type: text/plain; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        out.write(bytes)
        out.flush()
    }

    private fun sendRedirect(out: OutputStream, location: String, extra: String = "") {
        val response = "HTTP/1.1 302 Found\r\nLocation: $location\r\n${extra}Content-Length: 0\r\nConnection: close\r\n\r\n"
        out.write(response.toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }

    companion object {
        const val SERVER_VERSION = "2.5.0"
        private const val MAX_CHUNK_BYTES = 4 * 1024 * 1024
        const val GUEST = "زائر"
        private const val HIDDEN_FOLDER = "مجلد"
        private const val HIDDEN_FILE = "ملف"
        private const val SESSION_TTL_MS = 7L * 24 * 60 * 60 * 1000L
        private const val VIEWER_WINDOW_MS = 12_000L
        private const val KICK_BLOCK_MS = 10L * 60 * 1000L
        private val HOST_PATTERN = Regex("^[A-Za-z0-9._-]{1,80}(:[0-9]{1,5})?$")
    }
}
