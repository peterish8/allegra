package com.peterish8.luvlyrics.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoodsTest {
    @Test fun `every hour offers every mood once, and the languages keep their places at the end`() {
        for (h in 0..23) for (w in listOf(false, true)) { val m = Discover.moods(h, w).map { it.first }; assertEquals(m.distinct(), m); assertTrue(m.containsAll(Discover.MOODS.map { it.first })); assertEquals(listOf("Tamil", "Hindi", "Malayalam", "Telugu", "Punjabi", "English"), m.takeLast(6)) }
    }
    @Test fun `listening moves a feeling forward, names favourite artists and orders the languages`() {
        val quiet = Discover.moods(8, false).map { it.first }; assertEquals("Calm", quiet.first()); assertEquals("Devotional", quiet[quiet.size - 7])
        val m = Discover.moods(8, false, mapOf("Devotional" to 9.0, "Party" to 5.0), mapOf("hindi" to 9.0), listOf("Anirudh")).map { it.first }
        assertEquals(listOf("Devotional", "Anirudh", "Party"), m.take(3)); assertEquals("Hindi", m[m.size - 6])
    }
    @Test fun `night offers calm and sleep first, a Friday evening a party`() { assertEquals(listOf("Calm", "Sleep"), Discover.moods(23, false).take(2).map { it.first }); assertEquals("Party", Discover.moods(19, true).first().first); assertNotEquals("Party", Discover.moods(19, false).first().first) }
    @Test fun `asking again asks something else each time, in the listener's languages first`() {
        assertEquals("calm soothing songs", Discover.ask("calm soothing songs", 0, listOf("Tamil"))); assertEquals("calm soothing songs tamil", Discover.ask("calm soothing songs", 1, listOf("Tamil", "Hindi")))
        assertEquals(4, (1..4).map { Discover.ask("calm", it, listOf("Tamil", "Hindi")) }.distinct().size)
        // A mood that is a language already is not asked for in itself.
        assertEquals("tamil hits hindi", Discover.ask("tamil hits", 1, listOf("Tamil", "Hindi")))
    }
}
