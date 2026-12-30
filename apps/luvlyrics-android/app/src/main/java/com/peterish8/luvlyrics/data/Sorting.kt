package com.peterish8.luvlyrics.data

import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Words

/** How a list is shown. Sorting never rewrites the order a listener dragged into place. */
enum class Order(val label: String) { Custom("Your order"), Recent("Recently added"), Title("Title"), Artist("Artist") }

/** [songs] as [by] shows them. [added] says when each joined the list; songs added together show the later place first. */
fun sorted(songs: List<Song>, by: Order, added: Map<String, Long> = emptyMap()): List<Song> = when (by) {
    Order.Custom -> songs
    Order.Recent -> if (added.isEmpty()) songs else songs.asReversed().sortedByDescending { added[it.ref] ?: 0L }
    Order.Title -> songs.sortedBy { it.name.lowercase() }
    Order.Artist -> songs.sortedWith(compareBy({ it.artist.lowercase() }, { it.name.lowercase() }))
}

/** How playlists stand when a song is being put in one. */
enum class Stand(val label: String) { Recent("Recent"), Name("Name"), Most("Most songs") }
fun standing(lists: List<Playlist>, by: Stand): List<Playlist> = when (by) { Stand.Recent -> lists.sortedByDescending { it.updatedAt }; Stand.Name -> lists.sortedBy { it.name.lowercase() }; Stand.Most -> lists.sortedByDescending { it.songs } }

/** The songs whose title, artist or album carries what was typed. */
fun found(songs: List<Song>, typed: String): List<Song> {
    val q = Words.key(typed); if (q.isEmpty()) return songs
    return songs.filter { q in Words.key("${it.name} ${it.artist} ${it.album.orEmpty()}") }
}
