package com.peterish8.luvlyrics.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.peterish8.luvlyrics.core.Lyrics
import com.peterish8.luvlyrics.core.Script
import com.peterish8.luvlyrics.core.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** The words on screen, and the ones kept on the phone. What the listener picked or wrote is never replaced by the server. */
class WordsStore(private val scope: CoroutineScope, private val api: Api, private val db: Db, private val settings: Settings) {
    var of by mutableStateOf<String?>(null); private set
    var lyrics by mutableStateOf<Lyrics?>(null); private set
    /** They are written in other letters and this phone can show them in Latin ones. */
    var foreign by mutableStateOf(false); private set
    /** Where the lines stand, when the listener chose it for this song: true in the middle, false at the side. */
    var centred by mutableStateOf<Boolean?>(null); private set
    private var plain: Lyrics? = null
    /** The search for [of] has ended, with or without words. */
    var done by mutableStateOf(false); private set
    /** Seconds added to the song's clock, for words that run early or late. */
    var shift by mutableStateOf(0f); private set
    private var job: Job? = null

    fun want(s: Song, again: Boolean = false) {
        if (of == s.ref && !again && (lyrics != null || job?.isActive == true)) return
        job?.cancel(); of = s.ref; lyrics = null; plain = null; foreign = false; centred = null; done = false; shift = 0f
        job = scope.launch {
            val row = db.songs().lyrics(s.ref); if (row != null) show(row, read(row))
            // A kept copy without timing may have been improved since. A chosen one is final.
            if (row == null || (!row.picked && lyrics?.synced != true && System.currentTimeMillis() - row.at > WEEK)) fetch(s, row, timed = false)
            done = true
            // Words without timing go up at once and timed ones are looked for behind them, once a run. A chosen copy is final.
            if (lyrics?.synced == false && row?.picked != true && s.ref !in looked) fetch(s, row, timed = true)
        }
    }
    /** Songs already asked about for timed words since the app started. */
    private val looked = HashSet<String>()
    private suspend fun fetch(s: Song, old: LyricsRow?, timed: Boolean) {
        val got = try { api.lyrics(s, timed) } catch (_: ApiProblem) { return }
        if (timed) looked.add(s.ref)
        if (got == null) return
        val r = LyricsRow(s.ref, got.toString(), shiftMs = old?.shiftMs ?: 0, align = old?.align, at = System.currentTimeMillis()); val l = read(r)
        // Never trade words on screen for ones that are no better.
        if (timed && l?.synced != true) return
        db.songs().putLyrics(r); show(r, l)
    }
    private suspend fun show(r: LyricsRow, l: Lyrics?) { val other = l != null && Script.able && withContext(Dispatchers.Default) { Script.foreign(l) }; val shown = if (l != null && other && settings.latin) withContext(Dispatchers.Default) { Script.latin(l) } else l
        if (of != r.ref) return; plain = l; foreign = other; lyrics = shown; shift = r.shiftMs / 1000f; centred = r.align?.let { it == "center" } }
    /** Latin letters or the ones they were written in, for this song and the next ones. */
    fun latin(on: Boolean) { settings.latin(on); val l = plain ?: return; val ref = of; scope.launch { val to = if (on) withContext(Dispatchers.Default) { Script.latin(l) } else l; if (of == ref && plain === l) lyrics = to } }
    /** Reading a whole song's words takes a few milliseconds that a moving screen does not have. */
    private suspend fun read(r: LyricsRow) = withContext(Dispatchers.Default) { runCatching { Lyrics.of(JSONObject(r.body)) }.getOrNull() }

    /** With a download, so the words are there without a connection. */
    suspend fun keep(s: Song) { if (db.songs().lyrics(s.ref) == null) api.lyrics(s)?.let { db.songs().putLyrics(LyricsRow(s.ref, it.toString(), at = System.currentTimeMillis())) } }
    /** The listener chose or wrote these. */
    fun choose(s: Song, body: JSONObject, shiftMs: Int = 0, align: String? = null) = put(s, LyricsRow(s.ref, body.toString(), true, shiftMs, align, System.currentTimeMillis()))
    /** Puts a kept copy in place as it is, so a change can be taken back whole. */
    fun put(s: Song, r: LyricsRow) { if (of == s.ref) { job?.cancel(); job = scope.launch { show(r, read(r)); done = true } }; scope.launch { db.songs().learn(listOf(s)); db.songs().putLyrics(r) } }
    /** Moves the words against the song by [seconds]. */
    fun nudge(s: Song, seconds: Float) { val to = (shift + seconds).coerceIn(-15f, 15f); shift = to; scope.launch { db.songs().lyrics(s.ref)?.let { db.songs().putLyrics(it.copy(shiftMs = (to * 1000).toInt())) } } }
    /** Back to what the server has. */
    fun reset(s: Song) { looked.remove(s.ref); scope.launch { db.songs().dropLyrics(s.ref); want(s, true) } }
    suspend fun saved(ref: String): LyricsRow? = db.songs().lyrics(ref)
    private companion object { const val WEEK = 7 * 86_400_000L }
}
