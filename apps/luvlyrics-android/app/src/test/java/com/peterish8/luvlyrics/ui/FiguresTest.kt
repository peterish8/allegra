package com.peterish8.luvlyrics.ui

import com.peterish8.luvlyrics.core.Exit
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.taste.Heard
import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FiguresTest {
    private val zone = TimeZone.getTimeZone("UTC")
    private fun at(day: Int, hour: Int) = Calendar.getInstance(zone).apply { clear(); set(2026, Calendar.JUNE, day, hour, 10) }.timeInMillis
    private fun song(n: String, art: String = "a-$n") = Song(ref = "saavn:$n", title = n, artist = "x", album = null, albumId = null, duration = 200, artwork = art, stream = "")
    private fun heard(s: Song, at: Long, sec: Double) = Heard(s, at, sec, sec, Exit.Ended)

    @Test fun `each hour and weekday keeps its time and the song heard most`() {
        val leo = song("Leo"); val sky = song("Sky")
        // 1 June 2026 is a Monday.
        val b = StatsMath.buckets(listOf(heard(leo, at(1, 21), 100.0), heard(sky, at(1, 21), 60.0), heard(leo, at(2, 21), 30.0), heard(sky, at(7, 8), 40.0)), zone)
        assertEquals(190.0, b.hours[21].seconds, 0.0); assertEquals("Leo", b.hours[21].song?.title); assertEquals("Sky", b.hours[8].song?.title); assertNull(b.hours[3].song)
        assertEquals(160.0, b.weekdays[0].seconds, 0.0); assertEquals(30.0, b.weekdays[1].seconds, 0.0); assertEquals(40.0, b.weekdays[6].seconds, 0.0)
        assertEquals(3, b.days.size)
    }

    @Test fun `a listener with nothing has twenty four quiet hours`() {
        val b = StatsMath.buckets(emptyList(), zone); assertEquals(24, b.hours.size); assertTrue(b.hours.all { it.seconds == 0.0 && it.song == null })
        assertTrue(StatsMath.shape(b.hours.map { it.seconds }).all { it == 0f })
    }

    @Test fun `a finger picks the part it is on and never one outside`() {
        assertEquals(0, StatsMath.pick(0f, 240f, 24)); assertEquals(21, StatsMath.pick(215f, 240f, 24)); assertEquals(23, StatsMath.pick(240f, 240f, 24))
        assertEquals(0, StatsMath.pick(-30f, 240f, 24)); assertEquals(23, StatsMath.pick(900f, 240f, 24)); assertEquals(0, StatsMath.pick(10f, 0f, 24))
    }

    @Test fun `heights run from nothing to the loudest`() = assertArrayEquals(floatArrayOf(0f, .5f, 1f), StatsMath.shape(listOf(0.0, 30.0, 60.0)), 0f)

    @Test fun `a quiet hour borrows the colour beside it`() {
        val has = List(24) { it == 2 || it == 20 }
        val near = StatsMath.nearest(has); assertEquals(2, near[3]); assertEquals(20, near[18]); assertEquals(20, near[22]); assertEquals("midnight is nearer to 2 than to 20", 2, near[0])
        assertEquals(2, StatsMath.nearest(has, round = false)[5]); assertTrue(StatsMath.nearest(List(7) { false }).all { it == -1 })
    }

    @Test fun `the sun is up by day and the moon by night`() {
        val noon = StatsMath.sky(12); val evening = StatsMath.sky(19); val dawn = StatsMath.sky(5); val night = StatsMath.sky(1)
        assertTrue(!noon.moon && noon.y > .95f); assertTrue(!evening.moon && evening.y < noon.y && evening.x > .7f); assertTrue(!dawn.moon && dawn.y < .2f && dawn.x < .2f)
        assertTrue(night.moon && night.y > .4f)
        for (h in 0..23) StatsMath.sky(h).let { assertTrue("$h", it.x in 0f..1f && it.y in 0f..1f) }
    }

    @Test fun `only what is on screen counts toward the light`() {
        assertEquals(50f, StatsMath.seen(-50f, 150f, 100f, 900f), 0f); assertEquals(0f, StatsMath.seen(950f, 1000f, 100f, 900f), 0f); assertEquals(800f, StatsMath.seen(0f, 2000f, 100f, 900f), 0f)
    }
}
