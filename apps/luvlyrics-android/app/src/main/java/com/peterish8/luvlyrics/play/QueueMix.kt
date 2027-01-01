package com.peterish8.luvlyrics.play

import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.artistKey

/** Turns what plays next into songs the listener knows, or into songs they have not heard. What played and what is playing never move. */
object QueueMix {
    /** How many songs an empty line-up gets. */
    const val FILL = 20; private const val MOST = 50
    private fun key(s: Song) = s.name.lowercase().trim() + "|" + artistKey(s.leadArtist)
    /** [next] with the wrong kind taken out and filled up from [pool] to the length it had. Null when nothing would change. */
    fun make(done: List<Song>, next: List<Song>, pool: List<Song>, familiar: Boolean, heard: (Song) -> Boolean): List<Song>? {
        val kept = next.filter { heard(it) == familiar }; val want = if (next.isEmpty()) FILL else next.size; val seen = (done + kept).mapTo(HashSet(), ::key); val more = ArrayList<Song>()
        for (s in pool) { if (kept.size + more.size >= want || more.size >= MOST) break; if (heard(s) == familiar && seen.add(key(s))) more += s }
        return (kept + more).takeIf { kept.size != next.size || more.isNotEmpty() }
    }
}
