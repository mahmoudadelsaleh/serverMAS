package com.mas.server

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object ServerStore {
    val config = ServerConfig()
    val users = mutableListOf<UserAccount>()
    val media = mutableListOf<MediaItem>()

    fun init(c: Context) {
        val p = c.getSharedPreferences("mas_store", Context.MODE_PRIVATE)
        p.getString("cfg", null)?.let {
            val o = JSONObject(it)
            config.port = o.optInt("port", 8000)
            config.maxUsers = o.optInt("maxUsers", 10)
            config.allowGuest = o.optBoolean("allowGuest", true)
            config.requireAuth = o.optBoolean("requireAuth", true)
            config.siteTitle = o.optString("siteTitle", "MAS Local Server")
            config.themeMode = runCatching { ThemeMode.valueOf(o.optString("themeMode", "PRO_SITE")) }.getOrDefault(ThemeMode.PRO_SITE)
        }
        if (users.isEmpty()) {
            users.add(UserAccount("admin", "1234", true))
            users.add(UserAccount("guest_user", "1111", false))
        }
        save(c)
    }

    fun save(c: Context) {
        val p = c.getSharedPreferences("mas_store", Context.MODE_PRIVATE)
        val o = JSONObject()
            .put("port", config.port).put("maxUsers", config.maxUsers)
            .put("allowGuest", config.allowGuest).put("requireAuth", config.requireAuth)
            .put("siteTitle", config.siteTitle).put("themeMode", config.themeMode.name)
        val u = JSONArray()
        users.forEach { u.put(JSONObject().put("username", it.username).put("password", it.password).put("isAdmin", it.isAdmin)) }
        p.edit().putString("cfg", o.toString()).putString("users", u.toString()).apply()
    }
}