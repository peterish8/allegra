package com.peterish8.luvlyrics.core

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsTest {
    private fun sung(at: Float, text: String, to: Float) = Lyric(at, text, listOf(Sung(text.length, at, to)))

    @Test fun `a long way to the first line is a rest`() = assertEquals(listOf("♪", "hello"), Lyrics.breathe(listOf(Lyric(12f, "hello"))).map { it.text })
    @Test fun `a short one is not`() = assertEquals(listOf("hello"), Lyrics.breathe(listOf(Lyric(3f, "hello"))).map { it.text })
    @Test fun `a gap after the last word is a rest, and only where the end of the word is known`() { val a = Lyrics.breathe(listOf(sung(0f, "one", 2f), sung(20f, "two", 22f))); assertEquals(listOf("one", "♪", "two"), a.map { it.text }); assertEquals(2.4f, a[1].at, .001f)
        val plain = listOf(Lyric(0f, "one"), Lyric(20f, "two")); assertEquals(plain.map { it.text }, Lyrics.breathe(plain).map { it.text }) }
    @Test fun `a rest that is written down is not doubled`() = assertEquals(3, Lyrics.breathe(listOf(sung(0f, "one", 2f), Lyric(3f, "♪"), sung(20f, "two", 22f))).size)
    @Test fun `a rest runs out when the next line begins`() { val l = Lyrics(true, listOf(Lyric(0f, "♪"), Lyric(10f, "one")), ""); assertEquals(.5f, l.rested(0, 5f), .001f); assertEquals(1f, l.rested(0, 12f), 0f) }
}
