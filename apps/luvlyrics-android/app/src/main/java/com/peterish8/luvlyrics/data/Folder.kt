package com.peterish8.luvlyrics.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.peterish8.luvlyrics.core.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * A second copy of every download in a folder the listener chose, which stays when the app is removed. It is never the only
 * copy and never read back for playing, so losing the folder's permission costs nothing.
 */
class Folder(private val context: Context, private val settings: Settings) {
    /** Keeps the permission the picker just gave. */
    fun use(uri: Uri) { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION); settings.folder("$uri") }
    fun stop() { settings.folder?.let { runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(it), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } }; settings.folder(null) }
    val allowed: Boolean get() = settings.folder?.let { f -> context.contentResolver.persistedUriPermissions.any { "${it.uri}" == f && it.isWritePermission } } ?: false

    /** Copies one song. False when the folder is gone or full; the download itself is not affected. */
    suspend fun copy(s: Song, file: File): Boolean {
        if (!allowed) return false
        return withContext(Dispatchers.IO) { runCatching {
            val tree = Uri.parse(settings.folder); val root = DocumentsContract.getTreeDocumentId(tree); val title = clean("${s.name} - ${s.leadArtist}")
            if (exists(tree, root, title)) return@runCatching true
            val made = DocumentsContract.createDocument(context.contentResolver, DocumentsContract.buildDocumentUriUsingTree(tree, root), type(file), title) ?: return@runCatching false
            val written = context.contentResolver.openOutputStream(made)?.use { out -> file.inputStream().use { it.copyTo(out) } } ?: 0L
            if (written != file.length()) { DocumentsContract.deleteDocument(context.contentResolver, made); false } else true
        }.getOrDefault(false) }
    }
    /** Copies everything already downloaded. Returns how many are in the folder. */
    suspend fun copyAll(songs: List<Song>, files: Map<String, String>): Int = songs.count { s -> files[s.ref]?.takeIf { it.startsWith("file://") }?.let { copy(s, File(it.removePrefix("file://"))) } == true }

    private fun exists(tree: Uri, root: String, title: String): Boolean = context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, root), arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
        while (c.moveToNext()) if (c.getString(0)?.substringBeforeLast('.') == title) return@use true; false } ?: false
    /** What the first bytes say the file is: the server sends both MP3 and MP4 sound. */
    private fun type(f: File): String { val b = ByteArray(12); f.inputStream().use { it.read(b) }; return if (String(b, 4, 4, Charsets.ISO_8859_1) == "ftyp") "audio/mp4" else "audio/mpeg" }
    private fun clean(n: String) = n.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), " ").replace(Regex("\\s+"), " ").trim().take(120)
}
