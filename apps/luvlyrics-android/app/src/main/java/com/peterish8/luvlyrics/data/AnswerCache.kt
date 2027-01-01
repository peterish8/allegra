package com.peterish8.luvlyrics.data

import java.io.File
import java.security.MessageDigest

/**
 * Keeps the music server's answers on the phone for a while, so opening the same thing again asks nothing of it.
 * When the server can't answer, an old answer stands in.
 */
class AnswerCache(private val dir: File, private val now: () -> Long = System::currentTimeMillis) {
    /** [keep] is how long an answer counts as fresh. [oldWill] lets a stale one stand in when [fetch] fails. */
    fun get(url: String, keep: Long, oldWill: Boolean, fetch: () -> String): String {
        val file = File(dir, MessageDigest.getInstance("SHA-1").digest(url.toByteArray()).joinToString("") { "%02x".format(it) })
        val held = runCatching { if (file.isFile) file.readText() else null }.getOrNull()?.ifEmpty { null }
        if (held != null && now() - file.lastModified() in 0 until keep) return held
        val fresh = try { fetch() } catch (e: Exception) { if (held != null && oldWill) return held else throw e }
        // Nothing found is not worth remembering: it may be there the next time.
        if (EMPTY.none { it in fresh }) runCatching { dir.mkdirs(); file.writeText(fresh); file.setLastModified(now()); trim() }
        return fresh
    }

    private fun trim() {
        val all = dir.listFiles() ?: return
        if (all.size > MOST) all.sortedBy { it.lastModified() }.take(all.size - MOST * 3 / 4).forEach { it.delete() }
    }

    companion object {
        const val HOUR = 3_600_000L
        private const val MOST = 400
        private val EMPTY = listOf("\"tracks\":[]", "\"results\":[]")
    }
}
