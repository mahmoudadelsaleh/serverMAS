package com.mas.server

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class ThemeMode(val labelAr: String) {
    HOTSPOT("هوت سبوت"),
    MAGAZINE("مجلة"),
    PRO_SITE("موقع احترافي")
}

/** A phone that paired with this server and holds a long-lived token. */
data class PairedDevice(
    val id: String,
    val name: String,
    val token: String,
    val createdAt: Long,
    var lastSeen: Long = 0L
)

/** A client asking to be let in; the owner approves or rejects it on the server screen. */
class PairRequest(
    val id: String,
    val name: String,
    val createdAt: Long
) {
    @Volatile var state: String = "pending"
    @Volatile var token: String = ""
}

data class UserAccount(
    val username: String,
    val password: String,
    val isAdmin: Boolean = false
)

data class MediaItem(
    val id: String,
    val title: String,
    val fileName: String,
    val mimeType: String,
    val uriString: String,
    val sizeBytes: Long,
    val addedAt: Long,
    val category: String = DEFAULT_CATEGORY,
    val publicAccess: Boolean = false,
    val allowedUsers: Set<String> = emptySet(),
    val isFolder: Boolean = false,
    /** Clients may add, rename and delete inside this share. Read-only by default. */
    val writable: Boolean = false,
    /** Display names the teacher approved for entries inside a shared folder. */
    val entryNames: Map<String, String> = emptyMap()
) {
    companion object {
        /** Empty means "let the app group it by file type". */
        const val DEFAULT_CATEGORY = ""
    }
}

data class ServerConfig(
    var port: Int = 9999,
    var siteTitle: String = "Mahmoud Library Sharing",
    var themeMode: ThemeMode = ThemeMode.PRO_SITE,
    var maxUsers: Int = 10,
    var allowGuest: Boolean = true,
    var requireAuth: Boolean = true,
    var preferredIp: String = "",
    /** An upload that would leave less free space than this is refused. */
    var minFreeMb: Int = 300
)

/** One device that has talked to the server in the last few seconds. */
data class ClientInfo(
    val key: String,
    val address: String,
    val userAgent: String,
    val username: String,
    val isAdmin: Boolean,
    val connectedAt: Long,
    val lastSeen: Long,
    val lastPath: String
)

object Fmt {

    private val dateFormat = SimpleDateFormat("d MMMM yyyy", Locale("ar", "EG"))

    fun size(bytes: Long): String {
        if (bytes <= 0L) return "—"
        val kb = 1024.0
        return when {
            bytes < kb -> "$bytes بايت"
            bytes < kb * kb -> String.format(Locale.US, "%.0f كيلوبايت", bytes / kb)
            bytes < kb * kb * kb -> String.format(Locale.US, "%.1f ميجابايت", bytes / (kb * kb))
            else -> String.format(Locale.US, "%.2f جيجابايت", bytes / (kb * kb * kb))
        }
    }

    fun date(millis: Long): String {
        if (millis <= 0L) return "—"
        return synchronized(dateFormat) { dateFormat.format(Date(millis)) }
    }

    fun ago(millis: Long): String {
        val seconds = ((System.currentTimeMillis() - millis) / 1000L).coerceAtLeast(0L)
        return when {
            seconds < 60 -> "الآن"
            seconds < 3600 -> "${seconds / 60} د"
            else -> "${seconds / 3600} س"
        }
    }

    /** Human label for the media kind, used by the phone screen and the web page. */
    fun kindLabel(mime: String, fileName: String): String {
        val m = mime.lowercase(Locale.US)
        val name = fileName.lowercase(Locale.US)
        return when {
            m == "inode/directory" -> "مجلد"
            m.startsWith("image/") -> "صورة"
            m.startsWith("video/") -> "فيديو"
            m.startsWith("audio/") -> "صوت"
            m == "application/pdf" || name.endsWith(".pdf") -> "PDF"
            name.endsWith(".zip") || name.endsWith(".rar") || name.endsWith(".7z") -> "أرشيف"
            name.endsWith(".doc") || name.endsWith(".docx") -> "Word"
            name.endsWith(".xls") || name.endsWith(".xlsx") -> "Excel"
            name.endsWith(".ppt") || name.endsWith(".pptx") -> "PowerPoint"
            else -> "ملف"
        }
    }

    /** The section a file belongs to: the one the owner named, or the type group. */
    fun sectionOf(item: MediaItem): String {
        if (item.category.isNotBlank()) return item.category.trim()
        return autoSection(item.mimeType, item.fileName)
    }

    /** Automatic grouping for anything the owner did not put in a section of his own. */
    fun autoSection(mime: String, fileName: String): String {
        val m = mime.lowercase(Locale.US)
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        return when {
            m.startsWith("image/") -> "صور"
            m.startsWith("video/") -> "فيديوهات"
            ext in PROGRAMS -> "برامج"
            ext in DOCUMENTS || m == "application/pdf" || m.startsWith("text/") -> "مستندات"
            else -> "ملفات أخرى"
        }
    }

    private val PROGRAMS = setOf(
        "apk", "xapk", "exe", "msi", "dmg", "deb", "rpm", "appimage", "ipa",
        "zip", "rar", "7z", "iso", "tar", "gz", "xz", "bin"
    )
    private val DOCUMENTS = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "md", "rtf", "epub"
    )

    /** Download name built from the owner's own title, never from the device file name. */
    fun downloadName(title: String, realFileName: String): String {
        val clean = title.trim().ifBlank { "ملف" }
        val ext = realFileName.substringAfterLast('.', "")
        if (ext.isEmpty()) return clean
        val suffix = "." + ext
        return if (clean.lowercase().endsWith(suffix.lowercase())) clean else clean + suffix
    }

    fun kindKey(mime: String, fileName: String): String {
        val m = mime.lowercase(Locale.US)
        val name = fileName.lowercase(Locale.US)
        return when {
            m == "inode/directory" -> "folder"
            m.startsWith("image/") -> "image"
            m.startsWith("video/") -> "video"
            m.startsWith("audio/") -> "audio"
            m == "application/pdf" || name.endsWith(".pdf") -> "pdf"
            name.endsWith(".zip") || name.endsWith(".rar") || name.endsWith(".7z") -> "archive"
            else -> "file"
        }
    }

    /** Content type to send to the browser: the stored one when it is usable, else guessed from the name. */
    fun mimeFor(mime: String, fileName: String): String {
        val m = mime.trim().lowercase(Locale.US)
        if (m.isNotEmpty() && m.contains("/") && m != "application/octet-stream" && m != "binary/octet-stream") {
            val normalized = when (m) {
                "application/mp4" -> "video/mp4"
                "application/x-m4a" -> "audio/mp4"
                "application/mp3", "audio/mp3" -> "audio/mpeg"
                "application/ogg" -> "audio/ogg"
                "application/javascript", "application/x-javascript" -> "text/javascript"
                "application/xml" -> "text/xml"
                else -> m
            }
            return withCharset(normalized)
        }
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.US)
        return when (ext) {
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "3gp" -> "video/3gpp"
            "mp3" -> "audio/mpeg"
            "m4a", "aac" -> "audio/mp4"
            "wav" -> "audio/wav"
            "ogg", "oga" -> "audio/ogg"
            "opus" -> "audio/opus"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            "avif" -> "image/avif"
            "svg" -> "image/svg+xml"
            "ico" -> "image/x-icon"
            "pdf" -> "application/pdf"
            "html", "htm" -> "text/html; charset=utf-8"
            "css" -> "text/css; charset=utf-8"
            "js", "mjs" -> "text/javascript; charset=utf-8"
            "map" -> "application/json; charset=utf-8"
            "wasm" -> "application/wasm"
            "woff" -> "font/woff"
            "woff2" -> "font/woff2"
            "ttf" -> "font/ttf"
            "otf" -> "font/otf"
            "xml" -> "text/xml; charset=utf-8"
            "txt" -> "text/plain; charset=utf-8"
            "csv" -> "text/csv; charset=utf-8"
            "json" -> "application/json; charset=utf-8"
            "zip" -> "application/zip"
            "rar" -> "application/vnd.rar"
            "7z" -> "application/x-7z-compressed"
            "doc" -> "application/msword"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xls" -> "application/vnd.ms-excel"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "ppt" -> "application/vnd.ms-powerpoint"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            else -> "application/octet-stream"
        }
    }

    /** Web assets need their encoding spelled out, or Arabic pages render as mojibake. */
    private fun withCharset(type: String): String {
        if (type.contains("charset", ignoreCase = true)) return type
        val text = type.startsWith("text/") || type == "image/svg+xml" ||
            type == "application/json" || type == "application/manifest+json"
        return if (text) type + "; charset=utf-8" else type
    }
}
