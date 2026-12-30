package com.peterish8.luvlyrics.ui

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class FanTest {
    private val at = Offset(500f, 300f)

    @Test fun `the front cover is a plain square`() { val q = Fan.quad(0f, at, 200f); assertEquals(listOf(400f, 200f, 600f, 200f, 600f, 400f, 400f, 400f), q.toList()) }
    @Test fun `the two sides mirror each other`() { for (o in listOf(.4f, 1f, 2.5f)) { val r = Fan.quad(o, at, 200f); val l = Fan.quad(-o, at, 200f); assertEquals(1000f, r[2] + l[0], .01f); assertEquals(1000f, r[0] + l[2], .01f); assertEquals(r[3], l[1], .01f) } }
    @Test fun `a turned cover is taller on its outer edge`() { val q = Fan.quad(1f, at, 200f); assertTrue(q[5] - q[3] > q[7] - q[1]) }
    @Test fun `covers further out show beyond the ones before them`() { for (o in 1..4) assertTrue(Fan.quad(o + 1f, at, 200f)[2] > Fan.quad(o.toFloat(), at, 200f)[2]) }
    @Test fun `nothing jumps while a cover comes to the front`() { var was = Fan.quad(1.2f, at, 200f); var o = 1.2f; while (o > -1.2f) { o -= .01f; val q = Fan.quad(o, at, 200f); for (i in 0 until 8) assertTrue("$o", abs(q[i] - was[i]) < 8f); was = q } }
    @Test fun `a touch in the middle is the front cover and beside it the next`() { assertEquals(5, Fan.touched(at, 5f, at, 200f, 20, 4)); assertEquals(6, Fan.touched(Offset(620f, 300f), 5f, at, 200f, 20, 4)); assertEquals(4, Fan.touched(Offset(380f, 300f), 5f, at, 200f, 20, 4)); assertNull(Fan.touched(Offset(500f, 500f), 5f, at, 200f, 20, 4)) }

    private val w = Ring(Offset(100f, 100f), 100f)
    @Test fun `each side of the wheel is its own key`() { assertEquals(Ring.Key.Up, w.key(Offset(100f, 20f))); assertEquals(Ring.Key.Next, w.key(Offset(180f, 100f))); assertEquals(Ring.Key.Down, w.key(Offset(100f, 180f))); assertEquals(Ring.Key.Back, w.key(Offset(20f, 100f))); assertEquals(Ring.Key.Middle, w.key(Offset(110f, 95f))); assertNull(w.key(Offset(195f, 195f))) }
    @Test fun `turning clockwise is forwards`() { assertEquals(90f, w.turned(Offset(100f, 20f), Offset(180f, 100f)), .01f); assertEquals(-90f, w.turned(Offset(180f, 100f), Offset(100f, 20f)), .01f) }
    @Test fun `crossing the left side does not spin the wheel back`() { assertTrue(abs(w.turned(Offset(20f, 104f), Offset(20f, 96f))) < 10f) }
    @Test fun `a slow finger passes a cover for every notch and a quick one up to three`() { assertEquals(1f, Ring.gain(120f), 0f); assertEquals(1f, Ring.gain(-200f), 0f); assertEquals(3f, Ring.gain(-1500f), .001f); assertTrue(Ring.gain(600f) in 1.5f..2.5f) }
    @Test fun `a wheel let go at rest stays and a thrown one rolls on, but not for ever`() { assertEquals(0f, Ring.throws(90f), 0f); assertTrue(Ring.throws(500f) > 1f); assertEquals(-6f, Ring.throws(-9000f), 0f) }
}
