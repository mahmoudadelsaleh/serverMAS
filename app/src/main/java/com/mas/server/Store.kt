package com.mas.server

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.SecureRandom
import android.util.Base64
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicLong

/**
 * Durable store for config, accounts and the media library.
 * Everything is kept in one JSON file in the app's private folder and written
 * atomically (temp file + rename), so a crash mid-write cannot corrupt it.
 */
object Store {

    private const val FILE_NAME = "store.json"
    private const val PREFS_NAME = "mas_store"
    private const val PAIR_WINDOW_MS = 5 * 60 * 1000L

    private val lock = Any()
    private val saver = Executors.newSingleThreadExecutor { r -> Thread(r, "mas-store-writer").apply { isDaemon = true } }

    private var file: File? = null
    private var cfg = ServerConfig(siteTitle = "Mahmoud Library Sharing")
    private val userList = ArrayList<UserAccount>()
    private val mediaList = ArrayList<MediaItem>()
    private val sectionOrder = ArrayList<String>()
    private val deviceList = ArrayList<PairedDevice>()
    private var pairCodeValue = ""
    private var pairCodeAt = 0L
    private var secretKey: ByteArray? = null

    /** Bumped on every change so the web page can poll for updates. */
    val version = AtomicLong(1L)

    fun init(context: Context) {
        synchronized(lock) {
            if (file != null) return
            val f = File(context.filesDir, FILE_NAME)
            file = f
            val loaded = f.exists() && load(f)
            if (!loaded) {
                migrateOldPrefs(context)
                writeNow()
            }
            if (userList.isEmpty()) {
                seedAccounts()
                writeNow()
            }
        }
    }

    // ---------------------------------------------------------------- config

    fun config(): ServerConfig = synchronized(lock) { cfg.copy() }

    /** Someone else changed the library from the outside; let the page refresh. */
    fun bump() {
        version.incrementAndGet()
    }

    fun updateConfig(block: (ServerConfig) -> Unit) {
        synchronized(lock) {
            block(cfg)
            bumpAndSave()
        }
    }

    // ----------------------------------------------------------------- users

    fun users(): List<UserAccount> = synchronized(lock) { userList.toList() }

    fun findUser(username: String): UserAccount? =
        synchronized(lock) { userList.firstOrNull { it.username.equals(username, ignoreCase = true) } }

    fun authenticate(username: String, password: String): UserAccount? =
        synchronized(lock) { userList.firstOrNull { it.username == username && it.password == password } }

    fun upsertUser(user: UserAccount) {
        synchronized(lock) {
            userList.removeAll { it.username.equals(user.username, ignoreCase = true) }
            userList.add(user)
            mediaList.replaceAll { item ->
                if (item.allowedUsers.any { it.equals(user.username, ignoreCase = true) }) {
                    val names = item.allowedUsers.map { if (it.equals(user.username, ignoreCase = true)) user.username else it }
                    item.copy(allowedUsers = names.toSet())
                } else item
            }
            bumpAndSave()
        }
    }

    fun changePassword(username: String, newPassword: String): Boolean {
        synchronized(lock) {
            val index = userList.indexOfFirst { it.username == username }
            if (index < 0) return false
            userList[index] = userList[index].copy(password = newPassword)
            bumpAndSave()
            return true
        }
    }

    fun removeUser(username: String) {
        synchronized(lock) {
            if (username == ADMIN) return
            userList.removeAll { it.username == username }
            mediaList.replaceAll { item ->
                if (item.allowedUsers.contains(username)) item.copy(allowedUsers = item.allowedUsers - username) else item
            }
            bumpAndSave()
        }
    }


    // --------------------------------------------------------------- devices

    fun devices(): List<PairedDevice> = synchronized(lock) { deviceList.sortedBy { it.createdAt }.toList() }

    fun deviceByToken(token: String): PairedDevice? {
        if (token.isBlank()) return null
        return synchronized(lock) { deviceList.firstOrNull { it.token == token } }
    }

    fun addDevice(name: String): PairedDevice = synchronized(lock) {
        val device = PairedDevice(
            id = java.util.UUID.randomUUID().toString().replace("-", "").take(10),
            name = name.trim().ifEmpty { "جهاز" }.take(40),
            token = randomToken(),
            createdAt = System.currentTimeMillis()
        )
        deviceList.add(device)
        bumpAndSave()
        device
    }

    fun removeDevice(id: String) {
        synchronized(lock) {
            if (deviceList.removeAll { it.id == id }) bumpAndSave()
        }
    }

    fun touchDevice(id: String) {
        synchronized(lock) {
            val device = deviceList.firstOrNull { it.id == id } ?: return
            val now = System.currentTimeMillis()
            if (now - device.lastSeen > 60_000L) {
                device.lastSeen = now
                bumpAndSave()
            }
        }
    }


    // ------------------------------------------------------- pairing requests

    private val pairRequests = LinkedHashMap<String, PairRequest>()

    fun requestPair(name: String): PairRequest = synchronized(lock) {
        val now = System.currentTimeMillis()
        pairRequests.entries.removeAll { now - it.value.createdAt > PAIR_WINDOW_MS }
        val request = PairRequest(
            id = java.util.UUID.randomUUID().toString().replace("-", "").take(12),
            name = name.trim().ifEmpty { "جهاز" }.take(40),
            createdAt = now
        )
        pairRequests[request.id] = request
        request
    }

    fun pendingPairs(): List<PairRequest> = synchronized(lock) {
        val now = System.currentTimeMillis()
        pairRequests.values.filter { it.state == "pending" && now - it.createdAt <= PAIR_WINDOW_MS }
    }

    fun pairStatus(id: String): PairRequest? = synchronized(lock) { pairRequests[id] }

    fun approvePair(id: String): PairRequest? = synchronized(lock) {
        val request = pairRequests[id] ?: return null
        if (request.state != "pending") return request
        val device = PairedDevice(
            id = java.util.UUID.randomUUID().toString().replace("-", "").take(10),
            name = request.name,
            token = randomToken(),
            createdAt = System.currentTimeMillis()
        )
        deviceList.add(device)
        request.state = "approved"
        request.token = device.token
        bumpAndSave()
        request
    }

    fun rejectPair(id: String) {
        synchronized(lock) {
            val request = pairRequests[id] ?: return
            request.state = "rejected"
        }
    }

    // --------------------------------------------------------------- pairing

    /** The 6 digits he reads out loud; they only exist while the pairing window is open. */
    fun pairCode(): String = synchronized(lock) {
        val now = System.currentTimeMillis()
        if (pairCodeValue.isEmpty() || now - pairCodeAt > PAIR_WINDOW_MS) {
            pairCodeValue = (100000 + SecureRandom().nextInt(900000)).toString()
            pairCodeAt = now
        }
        pairCodeValue
    }

    fun pairingOpen(): Boolean = synchronized(lock) {
        pairCodeValue.isNotEmpty() && System.currentTimeMillis() - pairCodeAt <= PAIR_WINDOW_MS
    }

    fun pairingSecondsLeft(): Long = synchronized(lock) {
        if (!pairingOpen()) 0L else ((PAIR_WINDOW_MS - (System.currentTimeMillis() - pairCodeAt)) / 1000L)
    }

    fun openPairing(): String = synchronized(lock) {
        pairCodeValue = (100000 + SecureRandom().nextInt(900000)).toString()
        pairCodeAt = System.currentTimeMillis()
        pairCodeValue
    }

    fun closePairing() {
        synchronized(lock) {
            pairCodeValue = ""
            pairCodeAt = 0L
        }
    }

    fun checkPairCode(code: String): Boolean = synchronized(lock) {
        pairingOpen() && code.trim() == pairCodeValue
    }

    private fun randomToken(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return Base64.encodeToString(bytes, Base64.NO_WRAP or Base64.URL_SAFE or Base64.NO_PADDING)
    }
    // ----------------------------------------------------------------- media

    fun media(): List<MediaItem> = synchronized(lock) { mediaList.toList() }

    fun findMedia(id: String): MediaItem? = synchronized(lock) { mediaList.firstOrNull { it.id == id } }

    fun addMedia(item: MediaItem) {
        synchronized(lock) {
            mediaList.add(0, item)
            bumpAndSave()
        }
    }

    fun updateMedia(item: MediaItem) {
        synchronized(lock) {
            val index = mediaList.indexOfFirst { it.id == item.id }
            if (index < 0) return
            mediaList[index] = item
            bumpAndSave()
        }
    }

    fun removeMedia(id: String) {
        synchronized(lock) {
            mediaList.removeAll { it.id == id }
            bumpAndSave()
        }
    }

    /** Every section currently in use, in the order the owner arranged. */
    fun sections(): List<String> = synchronized(lock) { sectionsLocked() }

    private fun sectionsLocked(): List<String> {
        val used = LinkedHashSet<String>()
        mediaList.forEach { used.add(Fmt.sectionOf(it)) }
        val ordered = ArrayList<String>()
        sectionOrder.forEach { name -> if (used.contains(name) && !ordered.contains(name)) ordered.add(name) }
        used.filter { !ordered.contains(it) }.sorted().forEach { ordered.add(it) }
        return ordered
    }

    fun sectionOrder(): List<String> = synchronized(lock) { sectionOrder.toList() }

    fun setSectionOrder(names: List<String>) {
        synchronized(lock) {
            sectionOrder.clear()
            sectionOrder.addAll(names.distinct())
            bumpAndSave()
        }
    }

    /** Renames a section for every file in it, including files that were grouped by type. */
    fun renameSection(from: String, to: String) {
        val target = to.trim()
        if (target.isEmpty() || from == target) return
        synchronized(lock) {
            mediaList.replaceAll { item ->
                if (Fmt.sectionOf(item) == from) item.copy(category = target) else item
            }
            val index = sectionOrder.indexOf(from)
            if (index >= 0) sectionOrder[index] = target
            bumpAndSave()
        }
    }

    fun moveSection(from: String, delta: Int) {
        synchronized(lock) {
            val order = sectionsLocked().toMutableList()
            val index = order.indexOf(from)
            if (index < 0) return
            val target = (index + delta).coerceIn(0, order.size - 1)
            if (target == index) return
            order.removeAt(index)
            order.add(target, from)
            sectionOrder.clear()
            sectionOrder.addAll(order)
            bumpAndSave()
        }
    }

    fun allUsers(): List<String> = synchronized(lock) { userList.map { it.username } }

    /** Key used to make opaque ids for shared folder entries. Never leaves the phone. */
    fun secret(): ByteArray = synchronized(lock) {
        if (secretKey == null) {
            secretKey = ByteArray(32).also { SecureRandom().nextBytes(it) }
            writeNow()
        }
        secretKey!!
    }

    // ------------------------------------------------------------ persistence

    private fun seedAccounts() {
        userList.add(UserAccount(ADMIN, "1234", true))
        userList.add(UserAccount("guest_user", "1111", false))
    }

    private fun migrateOldPrefs(context: Context) {
        runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString("cfg", null) ?: return
            val o = JSONObject(raw)
            cfg.port = o.optInt("port", cfg.port).coerceIn(1024, 65535)
            cfg.maxUsers = o.optInt("maxUsers", cfg.maxUsers).coerceAtLeast(1)
            cfg.allowGuest = o.optBoolean("allowGuest", cfg.allowGuest)
            cfg.requireAuth = o.optBoolean("requireAuth", cfg.requireAuth)
            cfg.siteTitle = normaliseTitle(o.optString("siteTitle", cfg.siteTitle))
            cfg.themeMode = runCatching { ThemeMode.valueOf(o.optString("themeMode", ThemeMode.PRO_SITE.name)) }
                .getOrDefault(ThemeMode.PRO_SITE)
        }
    }

    private fun load(f: File): Boolean = runCatching {
        val root = JSONObject(f.readText(Charsets.UTF_8))
        root.optString("secret", "").takeIf { it.isNotBlank() }?.let { encoded ->
            runCatching { secretKey = Base64.decode(encoded, Base64.NO_WRAP) }
        }
        root.optJSONObject("config")?.let { o ->
            cfg = ServerConfig(
                port = o.optInt("port", 9999).coerceIn(1024, 65535),
                siteTitle = normaliseTitle(o.optString("siteTitle", DEFAULT_TITLE)),
                themeMode = runCatching { ThemeMode.valueOf(o.optString("themeMode", ThemeMode.PRO_SITE.name)) }
                    .getOrDefault(ThemeMode.PRO_SITE),
                maxUsers = o.optInt("maxUsers", 10).coerceAtLeast(1),
                allowGuest = o.optBoolean("allowGuest", true),
                requireAuth = o.optBoolean("requireAuth", true),
                preferredIp = o.optString("preferredIp", ""),
                minFreeMb = o.optInt("minFreeMb", 300).coerceIn(50, 20000)
            )
        }
        userList.clear()
        root.optJSONArray("users")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("username", "").trim()
                if (name.isEmpty()) continue
                userList.add(UserAccount(name, o.optString("password", ""), o.optBoolean("isAdmin", false)))
            }
        }
        deviceList.clear()
        root.optJSONArray("devices")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "").trim()
                val token = o.optString("token", "").trim()
                if (id.isEmpty() || token.isEmpty()) continue
                deviceList.add(
                    PairedDevice(
                        id = id,
                        name = o.optString("name", "جهاز").trim(),
                        token = token,
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        lastSeen = o.optLong("lastSeen", 0L)
                    )
                )
            }
        }
        sectionOrder.clear()
        root.optJSONArray("sections")?.let { arr ->
            for (i in 0 until arr.length()) {
                val name = arr.optString(i, "").trim()
                if (name.isNotEmpty()) sectionOrder.add(name)
            }
        }
        mediaList.clear()
        root.optJSONArray("media")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id", "").trim()
                val uri = o.optString("uriString", "").trim()
                if (id.isEmpty() || uri.isEmpty()) continue
                val allowed = LinkedHashSet<String>()
                o.optJSONArray("allowedUsers")?.let { names ->
                    for (n in 0 until names.length()) {
                        val name = names.optString(n, "").trim()
                        if (name.isNotEmpty()) allowed.add(name)
                    }
                }
                mediaList.add(
                    MediaItem(
                        id = id,
                        title = o.optString("title", o.optString("fileName", "ملف")),
                        fileName = o.optString("fileName", "ملف"),
                        mimeType = o.optString("mimeType", "application/octet-stream"),
                        uriString = uri,
                        sizeBytes = o.optLong("sizeBytes", 0L),
                        addedAt = o.optLong("addedAt", System.currentTimeMillis()),
                        category = o.optString("category", MediaItem.DEFAULT_CATEGORY).ifBlank { MediaItem.DEFAULT_CATEGORY },
                        publicAccess = o.optBoolean("publicAccess", false),
                        allowedUsers = allowed,
                        isFolder = o.optBoolean("isFolder", false),
                        writable = o.optBoolean("writable", false),
                        entryNames = readNames(o.optJSONObject("entryNames"))
                    )
                )
            }
        }
        true
    }.getOrDefault(false)

    private fun bumpAndSave() {
        version.incrementAndGet()
        saver.execute { synchronized(lock) { writeNow() } }
    }

    private fun writeNow() {
        val target = file ?: return
        runCatching {
            val root = JSONObject()
            root.put(
                "config",
                JSONObject()
                    .put("port", cfg.port)
                    .put("siteTitle", cfg.siteTitle)
                    .put("themeMode", cfg.themeMode.name)
                    .put("maxUsers", cfg.maxUsers)
                    .put("allowGuest", cfg.allowGuest)
                    .put("requireAuth", cfg.requireAuth)
                    .put("preferredIp", cfg.preferredIp)
                    .put("minFreeMb", cfg.minFreeMb)
            )
            val users = JSONArray()
            userList.forEach {
                users.put(
                    JSONObject()
                        .put("username", it.username)
                        .put("password", it.password)
                        .put("isAdmin", it.isAdmin)
                )
            }
            root.put("users", users)
            val media = JSONArray()
            mediaList.forEach { item ->
                val names = JSONArray()
                item.allowedUsers.forEach { name -> names.put(name) }
                media.put(
                    JSONObject()
                        .put("id", item.id)
                        .put("title", item.title)
                        .put("fileName", item.fileName)
                        .put("mimeType", item.mimeType)
                        .put("uriString", item.uriString)
                        .put("sizeBytes", item.sizeBytes)
                        .put("addedAt", item.addedAt)
                        .put("category", item.category)
                        .put("publicAccess", item.publicAccess)
                        .put("allowedUsers", names)
                        .put("isFolder", item.isFolder)
                        .put("writable", item.writable)
                        .put("entryNames", writeNames(item.entryNames))
                )
            }
            root.put("media", media)
            val devices = JSONArray()
            deviceList.forEach {
                devices.put(
                    JSONObject()
                        .put("id", it.id)
                        .put("name", it.name)
                        .put("token", it.token)
                        .put("createdAt", it.createdAt)
                        .put("lastSeen", it.lastSeen)
                )
            }
            root.put("devices", devices)
            val sections = JSONArray()
            sectionOrder.forEach { sections.put(it) }
            root.put("sections", sections)
            secretKey?.let { root.put("secret", Base64.encodeToString(it, Base64.NO_WRAP)) }

            val tmp = File(target.parentFile, target.name + ".tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(root.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    private fun normaliseTitle(value: String): String {
        val trimmed = value.trim()
        if (trimmed.isEmpty() || trimmed == "MAS Broadcast Server" || trimmed == "MAS Local Server") return DEFAULT_TITLE
        return trimmed
    }

    private fun readNames(json: JSONObject?): Map<String, String> {
        if (json == null) return emptyMap()
        val result = LinkedHashMap<String, String>()
        json.keys().forEach { key ->
            val value = json.optString(key, "")
            if (value.isNotBlank()) result[key] = value
        }
        return result
    }

    private fun writeNames(names: Map<String, String>): JSONObject {
        val json = JSONObject()
        names.forEach { (key, value) -> json.put(key, value) }
        return json
    }

    const val ADMIN = "admin"
    const val DEFAULT_TITLE = "Mahmoud Library Sharing"
}
