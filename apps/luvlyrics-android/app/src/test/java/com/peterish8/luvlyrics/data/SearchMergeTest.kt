package com.peterish8.luvlyrics.data

import com.peterish8.luvlyrics.core.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchMergeTest {
    private fun song(ref: String, title: String, artist: String) = Song(ref, title, artist)
    private val cover = song("saavn:1", "idea 10", "Gabriel Piano")
    private val original = song("yt:o", "Idea 10", "Gibran Alcocer")

    @Test fun `an original the server only has covers of comes first`() =
        assertEquals(listOf("yt:o", "saavn:1"), mergeSearch("Idea 10", listOf(cover), listOf(original), 5).map { it.ref })

    @Test fun `a song the server has is not listed twice`() =
        assertEquals(listOf("saavn:2"), mergeSearch("idea 10", listOf(song("saavn:2", "Idea 10", "Gibran Alcocer")), listOf(original), 5).map { it.ref })

    @Test fun `what does not match every word goes after the server's songs`() =
        assertEquals(listOf("saavn:1", "yt:o"), mergeSearch("idea 22", listOf(cover), listOf(original), 5).map { it.ref })

    @Test fun `edits and imitations are left out unless asked for`() {
        val remix = song("saavn:3", "Lover (Hypertechno Remix)", "HYPERAVE")
        assertEquals(emptyList<String>(), mergeSearch("lover", listOf(remix), emptyList(), 5).map { it.ref })
        assertEquals(listOf("saavn:3"), mergeSearch("lover hypertechno remix", listOf(remix), emptyList(), 5).map { it.ref })
    }

    @Test fun `naming an artist keeps only their songs, originals first`() {
        val hers = song("yt:t", "Cruel Summer", "Taylor Swift"); val other = song("saavn:4", "Cruel Summer", "PACANI")
        assertEquals(listOf("yt:t"), mergeSearch("Taylor Swift songs", listOf(other), listOf(hers), 5).map { it.ref })
    }
}
