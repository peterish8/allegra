package com.peterish8.luvlyrics.ui

import com.peterish8.luvlyrics.core.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class DealTest {
    private fun song(i: Int, art: String = "https://x/$i.jpg") = Song("saavn:$i", "Song $i", "Singer", artwork = art)

    @Test fun `every song can be reached, not only the first six`() { val songs = (0 until 40).map { song(it) }; val cards = Deal.cards("https://x/own.jpg", songs)
        assertEquals(41, cards.size); assertEquals(songs.toSet(), cards.mapNotNull { it.song }.toSet()); assertEquals((0..40).toSet(), (0..40).map { Deal.front(it.toFloat(), 41) }.toSet()) }
    @Test fun `a list that wears its first song's cover does not show it twice`() { val cards = Deal.cards("https://x/0.jpg", (0 until 5).map { song(it) }); assertEquals(5, cards.size); assertEquals("saavn:0", cards[0].song?.ref) }
    @Test fun `one picture throughout is one card, and so is an empty list`() { assertEquals(1, Deal.cards("https://x/a.jpg", List(9) { song(it, "https://x/a.jpg") }).size); assertEquals(1, Deal.cards("https://x/a.jpg", emptyList()).size) }
    @Test fun `songs without a picture have no card`() = assertEquals(2, Deal.cards("https://x/own.jpg", listOf(song(1), song(2, ""))).size)

    @Test fun `after the last card comes the first, both ways`() { assertEquals(0, Deal.front(5f, 5)); assertEquals(4, Deal.front(-1f, 5)); assertEquals(1f, Deal.off(0, 4f, 5), 1e-4f); assertEquals(-1f, Deal.off(4, 0f, 5), 1e-4f) }
    @Test fun `a pair does not go round`() { assertEquals(0f, Deal.rest(0f, -9f, 2), 0f); assertEquals(1f, Deal.rest(0f, 90f, 2), 0f) }
    @Test fun `a slow finger moves on by one and a quick one by several`() { assertEquals(1f, Deal.rest(.6f, 0f, 30), 0f); assertEquals(0f, Deal.rest(.3f, 0f, 30), 0f); assertTrue(Deal.rest(.5f, 20f, 30) in 3f..5f); assertEquals(7f, Deal.rest(0f, 900f, 30), 0f) }

    // The order of two cards changes exactly half-way. They must lie side by side then, or one would jump over the other.
    @Test fun `two cards change places without covering each other`() { val l = Deal.pose(-.5f, 9); val r = Deal.pose(.5f, 9); assertTrue(r.x - l.x >= (l.size + r.size) / 2) }
    @Test fun `nothing jumps while the hand is leafed through`() { for (n in listOf(2, 3, 4, 5, 6, 7, 12)) for (i in 0 until n) { var was = Deal.pose(Deal.off(i, 0f, n), n); var at = 0f
        while (at < if (Deal.round(n)) n.toFloat() else 1f) { at += .01f; val p = Deal.pose(Deal.off(i, at, n), n); if (p.seen > .03f || was.seen > .03f) assertTrue("$n cards, card $i at $at", abs(p.x - was.x) < .03f && abs(p.turn - was.turn) < .3f && abs(p.seen - was.seen) < .03f); was = p } } }
}
