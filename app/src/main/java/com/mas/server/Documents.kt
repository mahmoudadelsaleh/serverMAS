package com.mas.server

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract

/**
 * Reads a folder the teacher picked through the system file picker. Nothing is
 * copied: the share keeps the tree URI and the persisted read grant, and every
 * file inside is served straight from its original place on internal storage or
 * the SD card.
 */
object Documents {

    data class Entry(
        val docId: String,
        val name: String,
        val mime: String,
        val size: Long,
        val modified: Long,
        val isDir: Boolean
    )

    private val PROJECTION = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED
    )

    fun rootDocId(treeUri: Uri): String = DocumentsContract.getTreeDocumentId(treeUri)

    fun documentUri(treeUri: Uri, docId: String): Uri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)

    fun children(context: Context, treeUri: Uri, parentDocId: String): List<Entry> {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val result = ArrayList<Entry>()
        runCatching {
            context.contentResolver.query(childrenUri, PROJECTION, null, null, null)?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2) ?: "application/octet-stream"
                    val size = if (cursor.isNull(3)) 0L else cursor.getLong(3)
                    val modified = if (cursor.isNull(4)) 0L else cursor.getLong(4)
                    if (name.startsWith(".")) continue
                    result.add(Entry(id, name, mime, size, modified, mime == DocumentsContract.Document.MIME_TYPE_DIR))
                }
            }
        }
        return result.sortedWith(compareBy({ if (it.isDir) 0 else 1 }, { it.name.lowercase() }))
    }

    fun entry(context: Context, treeUri: Uri, docId: String): Entry? {
        val uri = documentUri(treeUri, docId)
        var found: Entry? = null
        runCatching {
            context.contentResolver.query(uri, PROJECTION, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getString(0) ?: docId
                    val name = cursor.getString(1) ?: docId
                    val mime = cursor.getString(2) ?: "application/octet-stream"
                    val size = if (cursor.isNull(3)) 0L else cursor.getLong(3)
                    val modified = if (cursor.isNull(4)) 0L else cursor.getLong(4)
                    found = Entry(id, name, mime, size, modified, mime == DocumentsContract.Document.MIME_TYPE_DIR)
                }
            }
        }
        return found
    }

    fun sizeOf(context: Context, treeUri: Uri, docId: String): Long {
        val uri = documentUri(treeUri, docId)
        val fromProvider = runCatching {
            context.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length }
        }.getOrNull() ?: 0L
        return if (fromProvider > 0L) fromProvider else (entry(context, treeUri, docId)?.size ?: 0L)
    }

    /** "primary:DCIM/Camera" -> ["DCIM", "Camera"] */
    fun pathSegments(docId: String): List<String> =
        docId.substringAfter(':', "").split('/').filter { it.isNotBlank() }

    fun parentDocId(treeUri: Uri, docId: String): String? {
        val segments = pathSegments(docId)
        if (segments.isEmpty()) return null
        if (segments.size == 1) return rootDocId(treeUri)
        val root = docId.substringBefore(':') + ":"
        return root + segments.dropLast(1).joinToString("/")
    }

    /**
     * Walks a picked folder once, breadth first, and records a display name for
     * every entry it finds. The portal only ever shows these approved names, so
     * a visitor never sees the device's own file or folder names.
     */
    fun scan(context: Context, treeUri: Uri, cap: Int = 400): Map<String, String> {
        val names = LinkedHashMap<String, String>()
        val queue = ArrayDeque<String>()
        queue.add(rootDocId(treeUri))
        val visited = HashSet<String>()
        while (queue.isNotEmpty() && names.size < cap) {
            val parent = queue.removeFirst()
            if (!visited.add(parent)) continue
            val entries = runCatching { children(context, treeUri, parent) }.getOrDefault(emptyList())
            entries.forEach { entry ->
                if (names.size >= cap) return@forEach
                names[entry.docId] = entry.name
                if (entry.isDir) queue.add(entry.docId)
            }
        }
        return names
    }

    /** Renames the real file through SAF. Null means the provider refused. */
    fun renameDocument(context: Context, uri: Uri, newName: String): Uri? = runCatching {
        DocumentsContract.renameDocument(context.contentResolver, uri, newName)
    }.getOrNull()

    fun documentIdOf(uri: Uri): String? = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()

    fun hasGrant(context: Context, uri: Uri): Boolean = runCatching {
        context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isReadPermission }
    }.getOrDefault(false)


    /** A share picked before this feature only carries a read grant. */
    fun hasWriteGrant(context: Context, uri: Uri): Boolean = runCatching {
        context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
    }.getOrDefault(false)

    fun createDocument(context: Context, treeUri: Uri, parentDocId: String, name: String, mime: String): Uri? = runCatching {
        val parent = documentUri(treeUri, parentDocId)
        DocumentsContract.createDocument(context.contentResolver, parent, mime, name)
    }.getOrNull()

    fun deleteDocument(context: Context, uri: Uri): Boolean = runCatching {
        DocumentsContract.deleteDocument(context.contentResolver, uri)
    }.getOrDefault(false)

    /** "ملف (2).pdf" when the name is taken, so nothing is ever overwritten by accident. */
    fun freeName(existing: Collection<String>, wanted: String): String {
        val taken = existing.map { it.lowercase() }.toHashSet()
        if (!taken.contains(wanted.lowercase())) return wanted
        val dot = wanted.lastIndexOf('.')
        val base = if (dot > 0) wanted.substring(0, dot) else wanted
        val ext = if (dot > 0) wanted.substring(dot) else ""
        var index = 2
        while (index < 999) {
            val candidate = base + " (" + index + ")" + ext
            if (!taken.contains(candidate.lowercase())) return candidate
            index++
        }
        return base + " (" + System.currentTimeMillis() + ")" + ext
    }

    /** Free bytes on the volume that holds this tree, or -1 when it cannot be read. */
    fun freeBytes(treeUri: Uri): Long = runCatching {
        val docId = rootDocId(treeUri)
        val volume = docId.substringBefore(':', "")
        val path = if (volume == "primary" || volume.isEmpty()) {
            android.os.Environment.getExternalStorageDirectory().absolutePath
        } else {
            "/storage/" + volume
        }
        val stat = android.os.StatFs(path)
        stat.availableBytes
    }.getOrDefault(-1L)

    fun encode(value: String): String = java.net.URLEncoder.encode(value, "UTF-8")
}
