package com.peterish8.luvlyrics.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrubTest {
    private fun half(x: Float, on: Float = 500f, bulge: Float = 9f) = ScrubMath.half(x, on, 1000f, 12f, bulge, 40f)
    @Test fun `a finger far from the bar moves the time more slowly`() { assertEquals(1, ScrubMath.pace(10f)); assertEquals(2, ScrubMath.pace(60f)); assertEquals(4, ScrubMath.pace(200f)) }
    @Test fun `the bar swells under the finger and nowhere else`() { assertEquals(15f, half(500f), .01f); assertEquals(6f, half(100f), .01f); assertTrue(half(520f) > half(560f)); assertEquals(half(480f), half(520f), .01f) }
    @Test fun `it is an even bar when nobody touches it`() { for (x in 10..990 step 70) assertEquals(6f, half(x.toFloat(), bulge = 0f), .01f) }
    @Test fun `both ends are round, also under a finger`() { assertEquals(0f, half(0f, 0f), .01f); assertEquals(0f, half(1000f, 1000f), .01f); assertTrue(half(3f, bulge = 0f) in 4f..6f) }
}
