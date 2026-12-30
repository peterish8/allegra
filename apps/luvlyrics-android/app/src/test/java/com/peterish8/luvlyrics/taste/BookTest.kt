package com.peterish8.luvlyrics.taste

import com.peterish8.luvlyrics.core.Exit
import com.peterish8.luvlyrics.core.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BookTest {
    private val day = 86_400_000L; private val now = 400 * day
    private fun song(n: String, artist: String, language: String? = null) = Song("saavn:$n", n, artist, duration = 200, language = language)
    private fun heard(s: Song, daysAgo: Int, whole: Boolean = true) = Heard(s, now - daysAgo * day, if (whole) 200.0 else 3.0, if (whole) 200.0 else 3.0, if (whole) Exit.Ended else Exit.Skipped)
    private fun book(heard: List<Heard> = emptyList(), liked: List<Song> = emptyList(), less: Set<String> = emptySet()) = Book.of(heard, liked, emptyList(), emptyList(), emptyList(), less, now) { 20 }

    @Test fun `finished songs raise an artist and skipped ones lower one`() {
        val b = book(List(4) { heard(song("a$it", "Anirudh"), 2) } + List(4) { heard(song("b$it", "Somebody"), 2, whole = false) })
        assertEquals("Anirudh", b.topArtists.first().first); assertTrue(b.score(song("x", "Anirudh"), 2) > b.score(song("y", "Unknown"), 2)); assertTrue(b.score(song("z", "Somebody"), 2) < b.score(song("y", "Unknown"), 2))
    }
    @Test fun `old listening fades`() {
        val b = book(List(3) { heard(song("a$it", "Last Year"), 300) } + heard(song("b", "This Week"), 3)); assertEquals("This Week", b.topArtists.first().first)
    }
    @Test fun `hearing less of an artist means none`() {
        val b = book(liked = listOf(song("a", "Anirudh")), less = setOf("Anirudh")); assertTrue(b.unwanted(song("x", "Anirudh"))); assertTrue(b.pick(listOf(song("x", "Anirudh")), 5, 0f, now, 2).isEmpty()); assertTrue(b.topArtists.isEmpty())
    }
    @Test fun `the slider decides how much is new and no artist crowds the list`() {
        val b = book(liked = listOf("A", "B", "C").flatMap { a -> List(3) { song("$a$it", "Loved $a") } }); val pool = listOf("A", "B", "C", "D", "E").flatMap { a -> List(8) { song("n$a$it", "Loved $a") } } + List(30) { song("new$it", "Stranger $it") }
        fun fresh(v: Float) = b.pick(pool, 10, v, now, 2).count { "Stranger" in it.song.artist || it.song.artist in listOf("Loved D", "Loved E") }
        assertTrue(fresh(0f) < fresh(.5f)); assertTrue(fresh(.5f) < fresh(1f)); assertEquals(10, fresh(1f))
        val picked = b.pick(pool, 20, .4f, now, 2).map { it.song.artist }; assertFalse(picked.zipWithNext().any { (x, y) -> x == y }); assertTrue(picked.windowed(10).all { w -> w.groupingBy { it }.eachCount().values.all { it <= 2 } })
    }
    @Test fun `a song just played is left out`() { val s = song("a", "Anirudh"); val b = book(listOf(Heard(s, now - 60_000, 200.0, 200.0, Exit.Ended))); assertTrue(b.pick(listOf(s), 1, 0f, now, 2).isEmpty()) }
}
