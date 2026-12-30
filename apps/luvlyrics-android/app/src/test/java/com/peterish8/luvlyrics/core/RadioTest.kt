package com.peterish8.luvlyrics.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** The radio's answers, written down from the rules as they were before they were made quick. Any other order is a different radio. */
class RadioTest {
    private val names = listOf("Anirudh", "Maya & Co", "A. R. Rahman, Chinmayi", "Olivia Rodrigo", "Pradeep Kumar feat. Kalyani", "Sid Sriram", "Shreya Ghoshal, Arijit Singh", "Ánna", "The Lights x Neon", "Yuvan")
    private val words = listOf("Rain", "Kaadhal", "Night Drive", "நிலா", "Brutal", "Home", "Paper Boat", "Dil", "Glass", "Summer")
    private val tails = listOf("", " (Live)", " - Remix", " (From \"Leo\")", " [Lyrics]", " Reprise")
    private fun songs(n: Int, seed: Int): List<Song> { val r = Random(seed); return List(n) { i -> Song("saavn:$seed-$i", words[r.nextInt(words.size)] + " ${r.nextInt(30)}" + tails[r.nextInt(tails.size)], names[r.nextInt(names.size)], duration = 200, language = listOf("tamil", "hindi", "english", null)[r.nextInt(4)]) } }
    private fun radio(n: Int): Radio { val r = Radio(Song("saavn:seed", "Rain 3", "Anirudh", language = "tamil")); r.taste(Taste(listOf("Sid Sriram" to 4.0, "Yuvan" to 2.0, "Olivia Rodrigo" to 1.0), listOf("english"))); listOf("similar", "mix", "artist", "taste").forEachIndexed { i, s -> r.add(songs(n / 4, i + 1), s) }; return r }
    private fun run(n: Int = 160): List<String> { val r = radio(n); val out = ArrayList<String>(); val heard = songs(6, 1)
        out += r.next(8).map { "${it.song.ref} ${it.why}" }
        heard.forEachIndexed { i, s -> r.record(s, listOf(Verdict.Finished, Verdict.EarlySkip, Verdict.InstantSkip, Verdict.Heard, Verdict.Paused, Verdict.Finished)[i]) }
        out += r.next(8, setOf("saavn:2-3"), heard.last(), .8f).map { "${it.song.ref} ${it.why}" }; out += r.next(6, adventure = .05f).map { it.song.ref }; return out }

    @Test fun `the same songs come in the same order`() = assertEquals(ORDER, run().joinToString("\n"))

    /** Every tap on pause, next and back asks this. */
    @Test fun `asking again costs next to nothing`() { val r = radio(240); r.next(15); repeat(20) { r.next(15) }
        val each = List(9) { System.nanoTime().let { t -> r.next(15); r.needsMore; (System.nanoTime() - t) / 1e6 } }.sorted()[4]; println("RADIO $each ms"); assertTrue("$each ms", each < 4.0) }

    private companion object { val ORDER = """
        saavn:2-3 Like Rain 3
        saavn:2-5 Like Rain 3
        saavn:2-11 Like Rain 3
        saavn:1-0 Like Rain 3
        saavn:2-0 Something new
        saavn:1-4 Like Rain 3
        saavn:1-1 Like Rain 3
        saavn:2-1 Like Rain 3
        saavn:2-9 Like Rain 3
        saavn:2-0 Something new
        saavn:2-6 More A. R. Rahman
        saavn:2-2 Something new
        saavn:4-3 More A. R. Rahman
        saavn:2-4 Something new
        saavn:1-11 Like Rain 3
        saavn:2-7 Something new
        saavn:2-3
        saavn:2-6
        saavn:2-11
        saavn:2-5
        saavn:4-3
        saavn:2-9""".trimIndent().trim() }
}
