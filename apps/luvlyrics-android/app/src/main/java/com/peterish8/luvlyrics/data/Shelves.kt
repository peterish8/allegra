package com.peterish8.luvlyrics.data

import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Words

/** An artist the listener follows or has songs of. [image] is only known for a followed one. */
data class OwnArtist(val name: String, val image: String?, val follows: Boolean, val songs: Int)
/** An album the listener has songs of. It may not be whole: [songs] are the ones they have. */
data class OwnAlbum(val name: String, val id: String?, val by: String, val songs: List<Song>) { fun art(size: Int) = songs.firstOrNull { it.artwork.isNotEmpty() }?.art(size).orEmpty() }

/** The artists behind [songs], those followed first. */
fun artistsOf(songs: List<Song>, follows: List<Pair<String, String?>>): List<OwnArtist> {
    val by = songs.filter { it.leadArtist.isNotBlank() }.groupBy { Words.key(it.leadArtist) }
    val first = follows.map { (name, image) -> OwnArtist(name, image, true, by[Words.key(name)]?.size ?: 0) }.distinctBy { Words.key(it.name) }; val had = first.mapTo(HashSet()) { Words.key(it.name) }
    return first + by.filterKeys { it !in had }.map { (_, s) -> OwnArtist(s.first().leadArtist, null, false, s.size) }
}
/** The albums behind [songs], by name. Two films can share a name, so the catalog's own number decides when there is one. */
fun albumsOf(songs: List<Song>): List<OwnAlbum> = songs.filter { !it.album.isNullOrBlank() }.groupBy { it.albumId ?: Words.key(it.album!!) }.values
    .map { l -> OwnAlbum(l.first().album!!, l.firstNotNullOfOrNull { it.albumId }, l.first().by, l) }.sortedBy { it.name.lowercase() }

/** Something that can be found by its name, or by [others] around it. The words are worked out once, not at every letter. */
class Known<T>(val it: T, title: String, others: String = "") { private val key = Words.key(title); private val own = Words.of(title); private val all = if (others.isEmpty()) own else own + Words.of(others)
    /** How well it answers what was typed: it begins with it, holds it in its own words, or only with the words around it. Null when it does not fit. */
    fun fit(typed: String, wanted: List<String>): Int? = if (wanted.isEmpty()) null else if (key.startsWith(typed)) 0 else if (Words.match(own, wanted)) 1 else if (all !== own && Words.match(all, wanted)) 2 else null }
/** Those that fit, best first; equal ones keep their order. */
fun <T> List<Known<T>>.fitting(typed: String): List<T> { val key = Words.key(typed); val wanted = Words.of(typed); return mapNotNull { k -> k.fit(key, wanted)?.let { it to k.it } }.sortedBy { it.first }.map { it.second } }

/** Everything the listener keeps besides songs, ready to be searched. */
class OwnShelves(val artists: List<Known<OwnArtist>> = emptyList(), val albums: List<Known<OwnAlbum>> = emptyList(), val lists: List<Known<Playlist>> = emptyList()) { companion object {
    fun of(songs: List<Song>, follows: List<Pair<String, String?>>, lists: List<Playlist>) = OwnShelves(artistsOf(songs, follows).map { Known(it, it.name) }, albumsOf(songs).map { Known(it, it.name, it.by) }, lists.map { Known(it, it.name) }) } }

/** The stretches of [text] that are the letters typed, so a row can show why it is there. */
fun hits(text: String, typed: String): List<IntRange> { val wanted = Words.of(typed); if (wanted.isEmpty()) return emptyList()
    return WORD.findAll(text).mapNotNull { m -> val key = Words.key(m.value); val w = wanted.filter { key.startsWith(it) }.maxByOrNull { it.length } ?: return@mapNotNull null
        // Accents and joined letters can make the written word longer than what is compared.
        val n = (1..m.value.length).firstOrNull { Words.key(m.value.substring(0, it)).length >= w.length } ?: m.value.length; m.range.first until m.range.first + n }.toList() }
private val WORD = Regex("[\\p{L}\\p{M}\\p{N}]+")
