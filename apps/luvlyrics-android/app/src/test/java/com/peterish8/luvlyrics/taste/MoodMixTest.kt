package com.peterish8.luvlyrics.taste

import com.peterish8.luvlyrics.core.Exit
import com.peterish8.luvlyrics.core.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MoodMixTest {
    private fun song(n: String, artist: String = "A$n", language: String? = "tamil") = Song("saavn:$n", n, artist, duration = 200, language = language)
    private fun played(s: Song, exit: Exit = Exit.Ended) = Heard(s, 0, 200.0, 200.0, exit)
    private val found = listOf((1..40).map { song("new$it") })
    private fun mix(mine: List<Heard>, m: Mood = Mood.Calm) = MoodMix.of(m, mine, emptyList(), found, MoodMemory(), 0, 1)

    @Test fun `with plenty of their own music it is mostly theirs`() {
        val out = mix((1..60).map { played(song("mine$it")) })
        val own = out.count { it.title.startsWith("mine") }
        assertEquals(25, own); assertTrue("$own of ${out.size}", own * 100 / out.size in 80..90)
    }

    @Test fun `with little of their own, all of it comes and new songs fill the rest`() {
        val out = mix((1..4).map { played(song("mine$it")) })
        assertEquals(4, out.count { it.title.startsWith("mine") }); assertEquals(MoodMix.SIZE, out.size)
    }

    @Test fun `skipped songs and songs against the mood stay out`() {
        val out = mix(listOf(played(song("Aaluma Kuthu")), played(song("left"), Exit.Skipped), played(song("kept"))))
        assertTrue(out.any { it.title == "kept" }); assertTrue(out.none { it.title == "left" || it.title == "Aaluma Kuthu" })
    }

    @Test fun `their languages are asked for, not a default one`() {
        val heard = listOf(played(song("x", language = "malayalam")))
        assertEquals(listOf("tamil", "malayalam"), MoodMix.languages(listOf("Tamil"), heard))
        assertTrue(MoodMix.asks(Mood.Drive, listOf("tamil"), heard, emptyList()).first().contains("tamil"))
    }

    @Test fun `one artist does not play twice in a row`() {
        val out = mix((1..12).map { played(song("mine$it", "A${it % 3}")) })
        assertTrue(out.take(12).zipWithNext().all { (a, b) -> a.artist != b.artist })
    }
}
