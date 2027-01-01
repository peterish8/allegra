package com.peterish8.luvlyrics.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricSearchTest {
    @Test fun `the first artist alone is tried first`() = assertEquals(LyricSearch.Ask("Naa Ready", "Anirudh", false), LyricSearch.retries("Naa Ready", "Anirudh, Vijay, Asal Kolaar").first())
    @Test fun `listing words leave the name`() {
        assertEquals("Kesariya", LyricSearch.clean("Kesariya (Official Video) [4K]"))
        assertEquals("Kesariya", LyricSearch.clean("Kesariya Lyrical Video | Brahmastra"))
        assertEquals("Perfect", LyricSearch.clean("Perfect - Slowed + Reverb"))
        assertEquals("Husn", LyricSearch.clean("Husn lofi remix"))
    }
    @Test fun `a mashup is looked for as its first song`() = assertEquals("Apna Bana Le", LyricSearch.clean("Apna Bana Le x Kesariya Mashup"))
    @Test fun `a real name keeps its words`() { for (t in listOf("Love Song", "Video Games", "Cover Me", "Lover x Loser")) assertEquals(t, LyricSearch.clean(t)) }
    @Test fun `only a remade recording loses its timing`() { assertTrue(LyricSearch.altered("Husn (Remix)")); assertFalse(LyricSearch.altered("Husn (Official Video)")) }
    @Test fun `other letters are tried in Latin ones`() = assertTrue(LyricSearch.retries("வா", "அனி", latin = { if (it == "வா") "vaa" else if (it == "அனி") "ani" else it }).any { it.title == "vaa" && it.artist == "ani" })
    @Test fun `nothing is asked twice and never more than three times`() { val r = LyricSearch.retries("One - Two (Remix)", "A, B & C"); assertEquals(r.distinct(), r); assertTrue(r.size <= 3); assertTrue(LyricSearch.retries("Song", "Solo").isEmpty()) }
}
