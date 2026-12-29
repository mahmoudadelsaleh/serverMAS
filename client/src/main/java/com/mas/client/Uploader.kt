package com.mas.client

import android.content.ContentResolver
import android.net.Uri
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.Executors

/**
 * Chunked, resumable upload queue for the client. Two files go at a time and each
 * chunk is retried, so a dropped connection picks up from the last chunk the
 * server kept instead of starting the file again.
 */
class Uploader(
    private val resolver: ContentResolver,
    private val base: String,
    private val token: String,
    private val shareId: String,
    private val onUpdate: (Job) -> Unit
) {
    companion object {
        const val CHUNK = 1024 * 1024
        private const val MAX_ACTIVE = 2
    }

    class Job(val uri: Uri, val name: String, val rel: String, val size: Long) {
        @Volatile var sent: Long = 0L
        @Volatile var state: String = "wait"
        @Volatile var error: String = ""
        @Volatile var uid: String = ""
        @Volatile var finalName: String = ""
    }

    @Volatile var rootToken: String = ""

    private val queue = LinkedBlockingQueue<Job>()
    private val dirTokens = ConcurrentHashMap<String, String>()
    private val workers = Executors.newFixedThreadPool(MAX_ACTIVE) { r ->
        Thread(r, "mas-upload").apply { isDaemon = true }
    }

    init {
        repeat(MAX_ACTIVE) {
            workers.execute {
                while (true) {
                    val job = try { queue.take() } catch (e: InterruptedException) { return@execute }
                    run(job)
                }
            }
        }
    }

    fun enqueue(job: Job) {
        onUpdate(job)
        queue.put(job)
    }

    private fun q(token: String?): String {
        var out = "?s=" + Uri.encode(shareId)
        if (!token.isNullOrBlank()) out += "&t=" + Uri.encode(token)
        return out
    }

    private fun run(job: Job) {
        job.state = "prep"
        onUpdate(job)
        try {
            val target = ensureFolder(job.rel)
            val init = Api.post(base, "/api/fs/upload/init" + q(target), token, JSONObject()
                .put("name", job.name).put("size", job.size))
            if (init.code !in 200..299) throw Failure(init)
            val body = init.body ?: throw Failure(init)
            job.uid = body.optString("uid")
            val chunkSize = body.optLong("chunkSize", CHUNK.toLong()).let { if (it <= 0) CHUNK.toLong() else it }
            val total = maxOf(1, ((job.size + chunkSize - 1) / chunkSize).toInt())

            val have = HashSet<Int>()
            val status = Api.get(base, "/api/fs/upload/status?uid=" + Uri.encode(job.uid), token)
            status.body?.optJSONArray("chunks")?.let { array ->
                for (i in 0 until array.length()) have.add(array.optInt(i))
            }

            job.state = "up"
            onUpdate(job)

            val input = resolver.openInputStream(job.uri) ?: throw IllegalStateException("open")
            input.use { stream ->
                val buffer = ByteArray(chunkSize.toInt())
                var position = 0L
                var index = 0
                while (position < job.size) {
                    val want = minOf(chunkSize, job.size - position).toInt()
                    var read = 0
                    while (read < want) {
                        val got = stream.read(buffer, read, want - read)
                        if (got <= 0) break
                        read += got
                    }
                    if (read <= 0) break
                    if (!have.contains(index)) {
                        sendChunk(job, buffer, read, index, target)
                    }
                    position += read
                    job.sent = position
                    onUpdate(job)
                    index++
                    if (index >= total && position >= job.size) break
                }
            }

            val done = Api.post(base, "/api/fs/upload/finish" + q(target), token, JSONObject().put("uid", job.uid))
            if (done.code !in 200..299) throw Failure(done)
            job.finalName = done.body?.optString("name").orEmpty()
            job.state = "done"
            job.sent = job.size
            onUpdate(job)
        } catch (e: Exception) {
            job.state = "fail"
            job.error = describe(e)
            onUpdate(job)
        }
    }

    private fun ensureFolder(rel: String): String {
        if (rel.isBlank()) return rootToken
        var tokenHere = rootToken
        var acc = ""
        rel.split('/').filter { it.isNotBlank() }.forEach { part ->
            acc = if (acc.isEmpty()) part else "$acc/$part"
            val known = dirTokens[acc]
            if (known != null) {
                tokenHere = known
            } else {
                val reply = Api.post(base, "/api/fs/mkdir" + q(tokenHere), token, JSONObject().put("name", part))
                if (reply.code !in 200..299) throw Failure(reply)
                val created = reply.body?.optString("t").orEmpty()
                dirTokens[acc] = created
                tokenHere = created
            }
        }
        return tokenHere
    }

    private fun sendChunk(job: Job, buffer: ByteArray, length: Int, index: Int, target: String) {
        val path = "/api/fs/upload/chunk" + q(target) + "&uid=" + Uri.encode(job.uid) + "&i=" + index
        var attempt = 0
        while (true) {
            attempt++
            val reply = Api.sendBytes(base, path, token, buffer, length)
            if (reply.code in 200..299) return
            if (attempt >= 3) throw Failure(reply)
            Thread.sleep(800)
        }
    }

    private fun describe(e: Exception): String {
        if (e is Failure) return e.message ?: "فشل الرفع"
        return "مش قادر أقرأ الملف"
    }

    private class Failure(reply: Api.Reply) : Exception(text(reply)) {
        companion object {
            fun text(reply: Api.Reply): String {
                val kind = reply.body?.optString("error").orEmpty()
                return when {
                    kind == "space" || reply.code == 507 -> "مساحة الخادم قربت تخلص"
                    kind == "nogrant" -> "المجلد مش متفعّل للكتابة على الخادم"
                    kind == "readonly" -> "المجلد للقراءة بس"
                    kind == "token" -> "محتاج تربط الجهاز تاني"
                    reply.code == 403 -> "مش مسموح"
                    reply.code < 0 -> "الشبكة قطعت"
                    else -> "فشل الرفع (" + reply.code + ")"
                }
            }
        }
    }
}
