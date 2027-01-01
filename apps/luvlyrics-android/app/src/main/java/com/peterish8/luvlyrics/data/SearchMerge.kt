package com.peterish8.luvlyrics.data

import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.luvs.credits

/** Somebody's edit or imitation of a song. Shown only to someone who asks for that kind. */
private val JUNK = Regex("""\b(remix|sped up|slowed|reverb|lo-?fi|nightcore|8d|bass boosted|mashup|karaoke|instrumental|originally perf\w+|made popular by|tribute|covers?|hypertechno|techno mix|piano version|ringtone)\b""", RegexOption.IGNORE_CASE)

internal fun legit(query: String, songs: List<Song>): List<Song> =
    songs.filter { s -> JUNK.findAll("${s.title} ${s.artist} ${s.album.orEmpty()}").all { query.contains(it.value, true) } }

/**
 * The music server's songs with YouTube Music's beside them, for what the server only has as covers.
 * Edits and imitations are left out. A search that names an artist keeps only songs that artist is on.
 * YouTube Music's best answer goes first when it is what was asked for and the server has no such song by that artist.
 */
internal fun mergeSearch(query: String, server: List<Song>, youtube: List<Song>, extra: Int, serverMost: Int = Int.MAX_VALUE): List<Song> {
    fun plain(s: String) = s.lowercase().replace(Regex("[^\\p{L}\\p{M}\\p{N}]+"), " ").trim()
    fun key(s: Song) = plain(s.title) + "|" + plain(s.leadArtist)
    val asked = " ${plain(query)} "
    val originals = legit(query, youtube)
    // Two words at least, so that a song called Believer is not taken for a band of that name.
    val artist = originals.map { it.leadArtist }.firstOrNull { val n = plain(it); ' ' in n && " $n " in asked }
    val mine = legit(query, server).filter { artist == null || credits(it.artist, artist) }.take(serverMost)
    val have = mine.mapTo(HashSet(), ::key)
    val added = originals.filter { have.add(key(it)) }
    // By an artist who was named, the originals stand before everything.
    if (artist != null) return added.filter { credits(it.artist, artist) } + mine
    val words = plain(query).split(' ').filter { it.isNotEmpty() }
    val lead = added.firstOrNull()?.takeIf { best -> best === originals.first() && plain("${best.title} ${best.artist}").let { said -> words.all { it in said } } }
    return listOfNotNull(lead) + mine + added.filter { it !== lead }.take(extra)
}
