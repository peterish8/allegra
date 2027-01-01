package com.peterish8.luvlyrics.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LightTest {
    @Test fun `a breath starts and ends at full strength, sinks in between and comes up a little brighter`() {
        assertEquals(1f, LightMath.breath(0f), 1e-4f); assertEquals(1f, LightMath.breath(1f), 1e-4f)
        val all = (0..100).map { LightMath.breath(it / 100f) }; assertTrue(all.min() in .4f.. .5f); assertTrue(all.max() in 1.08f..1.2f)
        // No step a person could see as a flash.
        assertTrue(all.zipWithNext { a, b -> kotlin.math.abs(a - b) }.max() < .035f)
    }
    @Test fun `the colour turns only while the light is low`() {
        assertEquals(0f, LightMath.turned(.1f), 0f); assertEquals(1f, LightMath.turned(.65f), 0f)
        for (i in 0..100) { val x = i / 100f; if (LightMath.turned(x) in .3f.. .7f) assertTrue("at $x", LightMath.breath(x) < .62f) }
    }
    @Test fun `a thrown cover leaves from where it was touched, falls without turning back and lands exactly`() {
        val from = Rect(Offset(700f, 500f), Size(300f, 300f)); val to = Rect(Offset(40f, 2100f), Size(120f, 120f))
        assertEquals(from, Flight.way(from, to, 0f)); val end = Flight.way(from, to, 1f); assertEquals(to.left, end.left, .01f); assertEquals(to.top, end.top, .01f); assertEquals(to.width, end.width, .01f)
        val path = (0..60).map { Flight.way(from, to, it / 60f).center }; assertTrue(path.zipWithNext().all { (a, b) -> b.y >= a.y && b.x <= a.x + .01f })
    }
    @Test fun `a light ends where it was sent`() { val a = Offset(900f, 400f); val b = Offset(80f, 2100f); assertEquals(a, Flight.bend(a, b, 0f)); assertEquals(b, Flight.bend(a, b, 1f)) }
}
