package com.peterish8.luvlyrics.data

import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Words
import kotlinx.coroutines.delay

/**
 * Finds the pictures that are missing, quietly and a few at a time: the catalog's own picture for a catalog song, one found by name for
 * a song that came from elsewhere, and a copy on the phone for every download, so it still has its cover without a connection.
 * What could not be found is not asked for again for a week.
 */
class CoverFill(private val db: Db, private val songs: suspend (List<String>) -> List<Song>, private val search: suspend (String) -> List<Song>, private val copy: suspend (Song) -> String?, private val now: () -> Long = System::currentTimeMillis) {
    private var busy = false; private var done = 0

    suspend fun run(online: () -> Boolean, pause: Long = 400) {
        if (busy) return; busy = true
        try {
            val due = db.songs().bare(ROWS).filter { (db.jobs().meta(KEY + it.ref)?.toLongOrNull() ?: 0L) < now() - WEEK }.take((MOST - done).coerceAtLeast(0)); if (due.isEmpty()) return
            // One question for all the catalog songs.
            val lost = due.filter { it.artwork.isEmpty() && !it.song().onPhone }; val told = lost.map { it.ref }.chunked(40).flatMap { songs(it) }.associateBy { it.ref }
            for (row in due) {
                if (!online()) return; val s = row.song(); val art = row.artwork.ifEmpty { told[row.ref]?.artwork ?: if (s.onPhone) match(s)?.artwork.orEmpty() else "" }
                if (art.isEmpty()) { tried(row.ref); done++; continue }
                if (row.artwork.isEmpty()) db.songs().artwork(row.ref, art)
                if (row.file != null || s.onPhone) copy(s.copy(artwork = art))?.let { path -> if (db.songs().one(row.ref)?.cover == null) db.songs().cover(row.ref, path) } ?: tried(row.ref)
                done++; delay(pause)
            }
        } catch (e: ApiProblem) { /* The next start tries again. */ } finally { busy = false }
    }
    private suspend fun tried(ref: String) = db.jobs().setMeta(MetaRow(KEY + ref, "${now()}"))
    /** The same recording in the catalog, or nothing: a wrong cover is worse than none. */
    private suspend fun match(s: Song): Song? = if (s.artist.isBlank()) null else search("${s.name} ${s.leadArtist}").firstOrNull { it.artwork.isNotEmpty() && Words.sameRecording(it, s) }
    private companion object { const val KEY = "cover:"; const val WEEK = 7 * 86_400_000L; const val ROWS = 200; const val MOST = 40 }
}
