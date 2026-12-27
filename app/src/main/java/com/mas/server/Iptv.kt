package com.mas.server

import org.json.JSONArray
import org.json.JSONObject

/**
 * M3U and Xtream Codes output, so the library opens in TiviMate, IPTV Smarters
 * and anything else that takes a username, a password and a URL.
 *
 * Only videos go in a playlist, only what the account may see, and every stream
 * URL is an opaque token: no path, no real file name.
 */
object Iptv {

    /** Stable numeric id for a published item, derived from its opaque id. */
    fun streamIdOf(item: MediaItem): String {
        val hex = item.id.filter { it.isLetterOrDigit() }.take(8)
        return runCatching { java.lang.Long.parseLong(hex, 16).toString() }
            .getOrElse { (item.id.hashCode().toLong() and 0x7fffffffL).toString() }
    }

    fun streamToken(user: String, item: MediaItem): String = Tokens.seal(user + "|" + item.id)

    fun playUrl(host: String, user: String, item: MediaItem): String =
        "http://" + host + "/play/" + streamToken(user, item)

    fun extensionOf(item: MediaItem): String {
        val ext = item.fileName.substringAfterLast('.', "").lowercase()
        return when {
            ext in setOf("mp4", "m4v", "mkv", "webm", "mov", "avi", "3gp", "ts") -> ext
            item.mimeType.lowercase().startsWith("video/") -> item.mimeType.substringAfter('/').take(4)
            else -> "mp4"
        }
    }

    fun categoriesOf(items: List<MediaItem>): List<String> {
        val used = LinkedHashSet<String>()
        items.forEach { used.add(Fmt.sectionOf(it)) }
        val ordered = ArrayList<String>()
        Store.sections().forEach { name -> if (used.contains(name)) ordered.add(name) }
        used.filter { !ordered.contains(it) }.sorted().forEach { ordered.add(it) }
        return ordered
    }

    fun categoryId(name: String, categories: List<String>): String =
        (categories.indexOf(name) + 1).coerceAtLeast(1).toString()

    // ------------------------------------------------------------------ M3U

    fun playlist(host: String, user: String, items: List<MediaItem>): String {
        val builder = StringBuilder()
        builder.append("#EXTM3U\n")
        val categories = categoriesOf(items)
        items.forEach { item ->
            val title = item.title.replace("\n", " ").trim()
            val category = Fmt.sectionOf(item)
            builder.append("#EXTINF:-1 tvg-id=\"")
                .append(streamIdOf(item))
                .append("\" tvg-name=\"")
                .append(escapeAttr(title))
                .append("\" tvg-logo=\"\" group-title=\"")
                .append(escapeAttr(category))
                .append("\" ")
                .append("container=\"")
                .append(extensionOf(item))
                .append("\",")
                .append(title)
                .append("\n")
            builder.append(playUrl(host, user, item)).append("\n")
        }
        return builder.toString()
    }

    // --------------------------------------------------------------- Xtream

    fun userInfo(host: String, account: UserAccount, items: List<MediaItem>): String {
        val root = JSONObject()
        val info = JSONObject()
            .put("username", account.username)
            .put("password", account.password)
            .put("message", "")
            .put("auth", 1)
            .put("status", "Active")
            .put("exp_date", JSONObject.NULL)
            .put("is_trial", "0")
            .put("active_cons", "0")
            .put("created_at", JSONObject.NULL)
            .put("max_connections", Store.config().maxUsers.toString())
            .put("allowed_output_formats", JSONArray().put("m3u8").put("ts").put("mp4"))
        val server = JSONObject()
            .put("url", host.substringBefore(':'))
            .put("port", host.substringAfter(':', "80"))
            .put("https_port", "")
            .put("server_protocol", "http")
            .put("rtmp_port", "")
            .put("timezone", "Africa/Cairo")
            .put("timestamp_now", System.currentTimeMillis() / 1000L)
            .put("time_now", Fmt.date(System.currentTimeMillis()))
        root.put("user_info", info)
        root.put("server_info", server)
        root.put("categories", categoriesJson(items))
        root.put("total_streams", items.size)
        return root.toString()
    }

    fun authFailed(): String = JSONObject().put(
        "user_info",
        JSONObject().put("auth", 0).put("status", "Disabled").put("message", "بيانات الدخول غير صحيحة")
    ).toString()

    fun categoriesJson(items: List<MediaItem>): String {
        val categories = categoriesOf(items)
        val array = JSONArray()
        categories.forEach { name ->
            array.put(
                JSONObject()
                    .put("category_id", categoryId(name, categories))
                    .put("category_name", name)
                    .put("parent_id", 0)
            )
        }
        return array.toString()
    }

    fun streamsJson(host: String, user: String, items: List<MediaItem>, live: Boolean): String {
        val categories = categoriesOf(items)
        val array = JSONArray()
        items.forEachIndexed { index, item ->
            val category = Fmt.sectionOf(item)
            val url = playUrl(host, user, item)
            array.put(
                JSONObject()
                    .put("num", index + 1)
                    .put("name", item.title)
                    .put("stream_type", if (live) "live" else "movie")
                    .put("stream_id", streamIdOf(item))
                    .put("stream_icon", "")
                    .put("rating", "0")
                    .put("rating_5based", 0)
                    .put("added", (item.addedAt / 1000L).toString())
                    .put("category_id", categoryId(category, categories))
                    .put("container_extension", extensionOf(item))
                    .put("custom_sid", "")
                    .put("direct_source", url)
                    .put("tv_archive", 0)
            )
        }
        return array.toString()
    }

    fun shortEpg(): String = JSONObject().put("epg_listings", JSONArray()).toString()

    private fun escapeAttr(value: String): String = value
        .replace("&", "&amp;")
        .replace("\"", "'")
        .replace("<", " ")
        .replace(">", " ")
}
