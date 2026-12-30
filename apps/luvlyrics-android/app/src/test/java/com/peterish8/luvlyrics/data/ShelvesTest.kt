package com.peterish8.luvlyrics.data

import com.peterish8.luvlyrics.core.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class ShelvesTest {
    private fun song(n: String, artist: String, album: String? = null, id: String? = null) = Song("saavn:$n$artist", n, artist, album, id, stream = "/api/stream/$n")
    private fun names(typed: String, vararg all: String) = all.map { Known(it, it) }.fitting(typed)

    @Test fun `a name that begins with the letters comes before one that holds them`() {
        assertEquals(listOf("Leo", "Leo Das", "Badass Leo"), names("leo", "Badass Leo", "Leo", "Leo Das", "Galileo"))
        assertEquals(listOf("காற்றின் கதை"), names("காற்", "காற்றின் கதை", "கதை")); assertEquals(emptyList<String>(), names("  ", "Leo"))
    }
    @Test fun `the words around a name count last`() {
        val all = listOf(Known("song", "Badass", "Anirudh Leo"), Known("title", "Leo theme", "Anirudh")); assertEquals(listOf("title", "song"), all.fitting("leo")); assertEquals(listOf("song"), all.fitting("badass ani"))
    }
    @Test fun `followed artists come first and nobody is there twice`() {
        val songs = listOf(song("a", "Anirudh Kestrel, Meera"), song("b", "anirudh kestrel"), song("c", "Meera")); val got = artistsOf(songs, listOf("Meera" to "m.jpg", "Nisha" to null))
        assertEquals(listOf("Meera", "Nisha", "Anirudh Kestrel"), got.map { it.name }); assertEquals(listOf(1, 0, 2), got.map { it.songs })
    }
    @Test fun `two albums with one name stay two`() {
        val got = albumsOf(listOf(song("a", "X", "Leo", "1"), song("b", "X", "Leo", "2"), song("c", "X", "Leo", "1"), song("d", "Y", null), song("e", "Y", "Beast")))
        assertEquals(listOf("Beast" to 1, "Leo" to 2, "Leo" to 1), got.map { it.name to it.songs.size })
    }
    @Test fun `the letters that were typed are found in the name as it is written`() {
        fun shown(text: String, typed: String) = hits(text, typed).map { text.substring(it) }
        assertEquals(listOf("Pap", "Sk"), shown("Paper Lantern Sky", "pap sk")); assertEquals(listOf("Élo"), shown("Élodie Marchal", "elo")); assertEquals(listOf("காற்"), shown("காற்றின் கதை", "காற்")); assertEquals(emptyList<String>(), shown("Paper", "x"))
    }
}
