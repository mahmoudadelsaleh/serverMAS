package com.mas.server

enum class ThemeMode(val labelAr: String) {
    HOTSPOT("هوت سبوت"),
    MAGAZINE("مجلة"),
    PRO_SITE("موقع احترافي")
}

data class UserAccount(val username: String, val password: String, val isAdmin: Boolean = false)

data class MediaItem(
    val id: String,
    val title: String,
    val fileName: String,
    val mimeType: String,
    val uriString: String,
    val sizeBytes: Long,
    val publicAccess: Boolean,
    val allowedUsers: MutableSet<String> = mutableSetOf()
)

data class ServerConfig(
    var port: Int = 9999,
    var ftpPort: Int = 2121,
    var rtspPort: Int = 8554,
    var enableHttp: Boolean = true,
    var enableFtp: Boolean = true,
    var enableRtsp: Boolean = true,
    var maxUsers: Int = 10,
    var allowGuest: Boolean = true,
    var requireAuth: Boolean = true,
    var siteTitle: String = "MAS Broadcast Server",
    var themeMode: ThemeMode = ThemeMode.PRO_SITE
)
