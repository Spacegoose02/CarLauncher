package com.spacegoose.carlauncher.extras

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One video in the picked folder. */
data class VideoFile(val name: String, val uri: Uri)

/** Which files count as videos, and their order. Pure, so it can be unit tested. */
object VideoFiles {
    private val EXTENSIONS = setOf("mp4", "m4v", "mkv", "webm", "3gp", "mov", "ts")

    fun isVideo(name: String, mime: String?): Boolean =
        mime?.startsWith("video/") == true || name.substringAfterLast('.', "").lowercase() in EXTENSIONS

    /** Natural order, so "Episode 2" comes before "Episode 10". */
    fun sorted(names: List<String>): List<String> = names.sortedWith(NaturalOrder)

    val NaturalOrder = Comparator<String> { a, b ->
        val chunks = Regex("\\d+|\\D+")
        val x = chunks.findAll(a.lowercase()).map { it.value }.toList()
        val y = chunks.findAll(b.lowercase()).map { it.value }.toList()
        for (i in 0 until minOf(x.size, y.size)) {
            val p = x[i]
            val q = y[i]
            val c = if (p[0].isDigit() && q[0].isDigit()) {
                p.trimStart('0').length.compareTo(q.trimStart('0').length).takeIf { it != 0 } ?: p.trimStart('0').compareTo(q.trimStart('0'))
            } else p.compareTo(q)
            if (c != 0) return@Comparator c
        }
        x.size.compareTo(y.size)
    }
}

/**
 * Videos from a folder picked with the system's file picker: on the tablet, an SD card or a USB stick. The
 * launcher keeps the permission to read it, and looks one level of sub-folders deep.
 */
class VideoLibrary(context: Context) {
    private val app = context.applicationContext

    /** Keeps the permission to read [tree] across restarts. */
    fun remember(tree: Uri): String {
        runCatching {
            app.contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return runCatching {
            val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            app.contentResolver.query(doc, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: "Videos"
    }

    fun forget(tree: String) {
        if (tree.isBlank()) return
        runCatching {
            app.contentResolver.releasePersistableUriPermission(Uri.parse(tree), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    /** The videos in [tree], or an empty list when the stick is out or the permission is gone. */
    suspend fun list(tree: String): List<VideoFile> = withContext(Dispatchers.IO) {
        if (tree.isBlank()) return@withContext emptyList()
        runCatching {
            val root = Uri.parse(tree)
            val found = mutableListOf<VideoFile>()
            fun walk(docId: String, depth: Int) {
                val children = DocumentsContract.buildChildDocumentsUriUsingTree(root, docId)
                val cols = arrayOf(
                    DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE,
                )
                val folders = mutableListOf<String>()
                app.contentResolver.query(children, cols, null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0) ?: continue
                        val name = c.getString(1) ?: continue
                        val mime = c.getString(2)
                        when {
                            name.startsWith(".") -> Unit
                            mime == DocumentsContract.Document.MIME_TYPE_DIR -> folders += id
                            VideoFiles.isVideo(name, mime) ->
                                found += VideoFile(name, DocumentsContract.buildDocumentUriUsingTree(root, id))
                        }
                    }
                }
                if (depth < MAX_DEPTH) folders.forEach { walk(it, depth + 1) }
            }
            walk(DocumentsContract.getTreeDocumentId(root), 0)
            found.sortedWith(compareBy(VideoFiles.NaturalOrder) { it.name })
        }.getOrDefault(emptyList())
    }

    private companion object {
        const val MAX_DEPTH = 1
    }
}
