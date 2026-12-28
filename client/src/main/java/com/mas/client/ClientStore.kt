package com.mas.client

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** The servers this phone paired with, kept across restarts. */
object ClientStore {

    private const val PREFS = "mas_client"
    private const val KEY = "servers"

    data class Server(
        val id: String,
        val name: String,
        val base: String,
        val token: String,
        val pairedAt: Long
    )

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun servers(context: Context): List<Server> {
        val raw = prefs(context).getString(KEY, "[]") ?: "[]"
        val array = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = ArrayList<Server>()
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val base = item.optString("base", "")
            val token = item.optString("token", "")
            if (base.isEmpty() || token.isEmpty()) continue
            out.add(
                Server(
                    id = item.optString("id", base),
                    name = item.optString("name", "خادم"),
                    base = base,
                    token = token,
                    pairedAt = item.optLong("pairedAt", 0L)
                )
            )
        }
        return out
    }

    fun save(context: Context, server: Server) {
        val list = servers(context).filterNot { it.id == server.id }.toMutableList()
        list.add(0, server)
        write(context, list)
    }

    fun remove(context: Context, id: String) {
        write(context, servers(context).filterNot { it.id == id })
    }

    private fun write(context: Context, list: List<Server>) {
        val array = JSONArray()
        list.forEach {
            array.put(
                JSONObject()
                    .put("id", it.id)
                    .put("name", it.name)
                    .put("base", it.base)
                    .put("token", it.token)
                    .put("pairedAt", it.pairedAt)
            )
        }
        prefs(context).edit().putString(KEY, array.toString()).apply()
    }
}
