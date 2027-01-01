package com.peterish8.luvlyrics.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A song chosen with the wheel: where its cover starts, how it lands, and the light that runs round it. */
class LandingTest {
    private val row = Rect(0f, 200f, 1080f, 1100f); private val big = Rect(0f, 0f, 1080f, 1200f)

    @Test fun `the cover leaves from the place in the row that was touched`() {
        val front = leafAt(4, 4f, row); assertEquals(row.center.x, front.center.x, 1f); assertEquals(row.center.y, front.center.y, 1f); assertEquals(front.width, front.height, 1f)
        val right = leafAt(5, 4f, row); assertTrue("a cover at the side starts at the side", right.center.x > front.center.x + front.width * .3f); assertTrue("and is turned away, so narrow", right.width < front.width * .5f)
    }
    @Test fun `it lands on the big cover, bounces, and leaves no strip beside it`() {
        val from = leafAt(5, 4f, row); val start = Landing.place(from, big, 0f); assertEquals(from.left, start.left, .5f); assertEquals(from.top, start.top, .5f); assertEquals(big, Landing.place(from, big, 1f))
        assertTrue("it grows a little past its place", Landing.place(from, big, 1.1f).width > big.width)
        for (k in listOf(.985f, .99f, 1f, 1.004f, 1.05f)) { val r = Landing.place(from, big, k); assertTrue("at $k: $r", r.left <= 0f && r.top <= 0f && r.right >= big.right && r.bottom >= big.bottom) }
        val way = Landing.place(from, big, .5f); assertTrue("it leaps", way.center.y < Offset((from.center.x + big.center.x) / 2, (from.center.y + big.center.y) / 2).y)
    }
    @Test fun `the light runs round once, stays behind its head and goes out`() {
        assertEquals(0f, Landing.shine(0f), 0f); assertEquals(0f, Landing.shine(1f), 0f); assertTrue(Landing.shine(.12f) > .9f); assertTrue(Landing.shine(.9f) < .1f)
        assertEquals("not there yet", 0f, Landing.bright(200f, 90f), 0f); assertTrue(Landing.bright(85f, 90f) > Landing.bright(10f, 90f)); assertTrue("what it passed keeps glowing", Landing.bright(10f, 300f) > .4f)
        assertEquals("with less motion the whole edge lights at once", Landing.bright(0f, null), Landing.bright(300f, null), 0f)
    }
}
