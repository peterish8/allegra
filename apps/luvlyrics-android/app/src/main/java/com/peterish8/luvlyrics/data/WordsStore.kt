package com.peterish8.luvlyrics.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.peterish8.luvlyrics.core.Lyrics
import com.peterish8.luvlyrics.core.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** The words on screen, and the ones kept on the phone. What the listener picked or wrote is never replaced by the server. */
class WordsStore(private val scope: CoroutineScope, private val api: Api, private val db: Db) {
    var of by mutableStateOf<String?>(null); private set
    var lyrics by mutableStateOf<Lyrics?>(null); private set
    /** The search for [of] has ended, with or without words. */
    var done by mutableStateOf(false); private set
    /** Seconds added to the song's clock, for words that run early or late. */
    var shift by mutableStateOf(0f); private set
    private var job: Job? = null

    fun want(s: Song, again: Boolean = false) {
        if (of == s.ref && !again && (lyrics != null || job?.isActive == true)) return
        job?.cancel(); of = s.ref; lyrics = null; done = false; shift = 0f
        job = scope.launch {
            val row = db.songs().lyrics(s.ref); if (row != null) show(row, read(row))
            // A kept copy without timing may have been improved since. A chosen one is final.
            if (row == null || (!row.picked && lyrics?.synced != true && System.currentTimeMillis() - row.at > WEEK)) {
                val got = try { api.lyrics(s) } catch (_: ApiProblem) { null }
                if (got != null) { val r = LyricsRow(s.ref, got.toString(), shiftMs = row?.shiftMs ?: 0, at = System.currentTimeMillis()); db.songs().putLyrics(r); show(r, read(r)) }
            }
            done = true
        }
    }
    private fun show(r: LyricsRow, l: Lyrics?) { lyrics = l; shift = r.shiftMs / 1000f }
    /** Reading a whole song's words takes a few milliseconds that a moving screen does not have. */
    private suspend fun read(r: LyricsRow) = withContext(Dispatchers.Default) { runCatching { Lyrics.of(JSONObject(r.body)) }.getOrNull() }

    /** With a download, so the words are there without a connection. */
    suspend fun keep(s: Song) { if (db.songs().lyrics(s.ref) == null) api.lyrics(s)?.let { db.songs().putLyrics(LyricsRow(s.ref, it.toString(), at = System.currentTimeMillis())) } }
    /** The listener chose or wrote these. */
    fun choose(s: Song, body: JSONObject, shiftMs: Int = 0) { val r = LyricsRow(s.ref, body.toString(), true, shiftMs, at = System.currentTimeMillis()); if (of == s.ref) { job?.cancel(); show(r, runCatching { Lyrics.of(body) }.getOrNull()); done = true }; scope.launch { db.songs().learn(listOf(s)); db.songs().putLyrics(r) } }
    /** Moves the words against the song by [seconds]. */
    fun nudge(s: Song, seconds: Float) { val to = (shift + seconds).coerceIn(-15f, 15f); shift = to; scope.launch { db.songs().lyrics(s.ref)?.let { db.songs().putLyrics(it.copy(shiftMs = (to * 1000).toInt())) } } }
    /** Back to what the server has. */
    fun reset(s: Song) { scope.launch { db.songs().dropLyrics(s.ref); want(s, true) } }
    suspend fun saved(ref: String): LyricsRow? = db.songs().lyrics(ref)
    private companion object { const val WEEK = 7 * 86_400_000L }
}
