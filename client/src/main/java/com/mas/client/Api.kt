package com.mas.client

import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/** Every call to the server goes through here. The token is the whole permission. */
object Api {

    data class Reply(val code: Int, val body: JSONObject?)

    fun get(base: String, path: String, token: String?): Reply =
        request(base, path, token, null)

    fun post(base: String, path: String, token: String?, body: JSONObject): Reply =
        request(base, path, token, body)

    private fun request(base: String, path: String, token: String?, body: JSONObject?): Reply {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(base.trimEnd('/') + path)
            connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = if (body == null) "GET" else "POST"
            connection.connectTimeout = 6000
            connection.readTimeout = 12000
            connection.setRequestProperty("Accept", "application/json")
            if (!token.isNullOrBlank()) connection.setRequestProperty("X-Mas-Token", token)
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.let { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { it.readText() }
            }.orEmpty()
            val json = runCatching { JSONObject(text) }.getOrNull()
            Reply(code, json)
        } catch (e: Exception) {
            Reply(-1, null)
        } finally {
            runCatching { connection?.disconnect() }
        }
    }


    /** Raw bytes, for one upload chunk. */
    fun sendBytes(base: String, path: String, token: String?, bytes: ByteArray, length: Int): Reply {
        var connection: HttpURLConnection? = null
        return try {
            val url = URL(base.trimEnd('/') + path)
            connection = url.openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.connectTimeout = 8000
            connection.readTimeout = 120000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/octet-stream")
            if (!token.isNullOrBlank()) connection.setRequestProperty("X-Mas-Token", token)
            connection.setFixedLengthStreamingMode(length)
            connection.outputStream.use { it.write(bytes, 0, length) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.let { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { it.readText() }
            }.orEmpty()
            Reply(code, runCatching { JSONObject(text) }.getOrNull())
        } catch (e: Exception) {
            Reply(-1, null)
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    /** A URL the media widgets can open directly; the token rides in the query there. */
    fun mediaUrl(base: String, path: String, token: String): String {
        val separator = if (path.contains('?')) "&" else "?"
        return base.trimEnd('/') + path + separator + "token=" + java.net.URLEncoder.encode(token, "UTF-8")
    }
}
