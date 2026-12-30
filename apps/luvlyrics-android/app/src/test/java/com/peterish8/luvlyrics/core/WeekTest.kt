package com.peterish8.luvlyrics.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import com.peterish8.luvlyrics.taste.Heard
import java.util.Calendar
import java.util.TimeZone

class WeekTest {
    private val zone = TimeZone.getTimeZone("Asia/Kolkata")
    private fun at(day: Int, hour: Int, minute: Int = 0): Long = Calendar.getInstance(zone).apply { clear(); set(2026, Calendar.DECEMBER, day, hour, minute) }.timeInMillis
    /** Wednesday evening. */
    private val now = at(30, 23)
    private fun song(n: Int, by: String = "Singer $n") = Song("saavn:$n", "Song $n", by, duration = 200)
    private fun play(s: Song, at: Long, sec: Double = 200.0) = Heard(s, at, sec, sec, Exit.Ended)
    private fun say(vararg h: Heard) = Week.of(h.toList(), now, zone)?.text
    private val old = play(song(1), at(1, 9))

    @Test fun `nothing is said about a week with next to no music`() { assertNull(say()); assertNull(say(old)); assertNull(say(play(song(1), at(29, 9), 120.0))) }
    @Test fun `every evening means all seven`() {
        assertEquals("You came back to Song 1 every evening.", say(*(24..30).map { play(song(1), at(it, 20)) }.toTypedArray()))
        assertEquals("You came back to Song 1 on 6 evenings this week.", say(*(25..30).map { play(song(1), at(it, 20)) }.toTypedArray()))
    }
    @Test fun `after midnight is still last night`() { assertEquals("You came back to Song 2 on 4 nights this week.", say(play(song(2), at(27, 1)), play(song(2), at(28, 0, 30)), play(song(2), at(28, 23)), play(song(2), at(30, 2)))) }
    @Test fun `a song over and over on one day`() { assertEquals("On Monday you played Song 3 6 times.", say(old, *(0..5).map { play(song(3), at(28, 10 + it)) }.toTypedArray())); assertEquals("Today you played Song 3 5 times.", say(old, *(0..4).map { play(song(3), at(30, 10 + it)) }.toTypedArray())) }
    @Test fun `somebody new is a find, but not in the very first week`() {
        val fresh = arrayOf(play(song(5, "Kavin"), at(28, 9)), play(song(6, "Kavin"), at(29, 9)), play(song(7, "Kavin"), at(29, 10)))
        assertEquals("You found Kavin this week, and played 3 of their songs.", say(old, *fresh)); assertEquals("This week sounded most like Kavin.", say(*fresh))
    }
    @Test fun `one day that was all music`() { assertEquals("Saturday was your day for music: 1 h 40 min.", say(old, play(song(1), at(26, 14), 3_000.0), play(song(1), at(26, 16), 3_000.0), play(song(1), at(28, 9)), play(song(1), at(29, 14)))) }
    @Test fun `lengths are said the way people say them`() { assertEquals(listOf("0 min", "59 min", "1 h", "2 h 34 min", "99 h 59 min", "100 h", "3,762 h"), listOf(20.0, 3_599.0, 3_600.0, 9_240.0, 359_940.0, 361_000.0, 13_543_800.0).map(::lengthWords)) }
    @Test fun `a week ago is not this week`() { assertNull(say(*(16..23).map { play(song(1), at(it, 20)) }.toTypedArray())) }
}
