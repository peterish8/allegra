package com.peterish8.luvlyrics.luvs

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.json
import com.peterish8.luvlyrics.restore.SafeFiles
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/* ---------- the rules ---------- */

/** Newest first, each song once, and never more than [VAULT_MOST]. */
fun vaultAdd(list: List<Song>, s: Song): List<Song> = (listOf(s) + list.filterNot { it.ref == s.ref }).take(VAULT_MOST)
/** Puts a removed song back where it was, unless it has been saved again since. */
fun vaultRestore(list: List<Song>, s: Song, at: Int): List<Song> = if (list.any { it.ref == s.ref }) list else list.toMutableList().apply { add(at.coerceIn(0, size), s) }
fun vaultJson(owner: String, list: List<Song>): JSONObject = JSONObject().put("owner", owner).put("songs", list.json())
/** Somebody else's file counts as no file. What a guest saved comes along when they sign in. */
fun vaultOf(o: JSONObject?, owner: String): List<Song> =
    if (o == null || (o.optString("owner") != owner && o.optString("owner") != "")) emptyList() else Song.restoreList(o.optJSONArray("songs")).take(VAULT_MOST)
const val VAULT_MOST = 500

/**
 * The songs kept from Luvs, in their own small file: the old app's vault. It is not the Library, so saving a preview does not
 * fill the Library with songs, and it is kept whether or not learning is on.
 */
class LuvsVault(private val scope: CoroutineScope, private val files: SafeFiles, private val disk: CoroutineDispatcher, private val current: () -> String) {
    var songs by mutableStateOf<List<Song>>(emptyList()); private set
    private var owner = ""
    /** Nothing is written until the file has been read, so an early tap cannot replace what was kept. */
    private var read = false

    fun has(s: Song) = songs.any { it.ref == s.ref }

    fun load(who: String) {
        owner = who; read = false; songs = emptyList()
        scope.launch {
            val kept = withContext(disk) { vaultOf(files.read(FILE), who) }
            if (owner != who || read) return@launch
            // Anything saved while the file was being read stays on top.
            val early = songs; songs = early.foldRight(kept) { s, all -> vaultAdd(all, s) }; read = true
            if (early.isNotEmpty()) save()
        }
    }
    fun add(s: Song) { songs = vaultAdd(songs, s); save() }
    /** Takes [s] out and hands back the way to undo that. */
    fun remove(s: Song): () -> Unit {
        val at = songs.indexOfFirst { it.ref == s.ref }; val who = owner; songs = songs.filterNot { it.ref == s.ref }; save()
        return { if (at >= 0 && owner == who) { songs = vaultRestore(songs, s, at); save() } }
    }
    private fun save() {
        if (!read || owner != current()) return
        val text = vaultJson(owner, songs).toString(); scope.launch(disk) { runCatching { files.write(FILE, text) } }
    }

    private companion object { const val FILE = "luvs-vault.json" }
}
