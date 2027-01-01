package com.peterish8.luvlyrics.data

import com.peterish8.luvlyrics.core.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class SortingTest {
    private fun song(ref: String, title: String, artist: String) = Song(ref, title, artist, stream = "/api/stream/$ref")
    private val list = listOf(song("1", "banana", "Zed"), song("2", "Apple", "abe"), song("3", "cherry", "Abe"))
    private fun refs(l: List<Song>) = l.joinToString("") { it.ref }

    @Test fun sortsWithoutTouchingTheDraggedOrder() {
        assertEquals("123", refs(sorted(list, Order.Custom)))
        assertEquals("213", refs(sorted(list, Order.Title)))
        assertEquals("231", refs(sorted(list, Order.Artist)))
    }
    @Test fun recentPutsTheNewestFirst() {
        assertEquals("213", refs(sorted(list, Order.Recent, mapOf("1" to 5L, "2" to 9L, "3" to 1L))))
        assertEquals("321", refs(sorted(list, Order.Recent, mapOf("1" to 5L, "2" to 5L, "3" to 5L))))
        assertEquals("123", refs(sorted(list, Order.Recent)))
    }
    @Test fun findsByTitleOrArtist() {
        assertEquals("2", refs(found(list, "app")))
        assertEquals("23", refs(found(list, "abe")))
        assertEquals("123", refs(found(list, "  ")))
    }
    @Test fun playlistsStandInThreeWays() {
        fun list(n: String, songs: Int, at: Long) = Playlist(n, n, null, null, songs, 0, false, at)
        val all = listOf(list("b", 1, 9), list("C", 5, 1), list("a", 3, 5))
        fun ids(by: Stand) = standing(all, by).joinToString("") { it.id }
        assertEquals("baC", ids(Stand.Recent)); assertEquals("abC", ids(Stand.Name)); assertEquals("Cab", ids(Stand.Most))
    }
}
