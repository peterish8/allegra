package com.peterish8.luvlyrics.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class RiseTest {
    private fun rest(at: Float, v: Float) = Rise.rest(at, v, 1000f, -400f)
    @Test fun `a small pull goes back and a long one leaves`() { assertEquals(0f, rest(200f, 0f)); assertEquals(1000f, rest(400f, 0f)) }
    @Test fun `half-way up it opens, less goes back`() { assertEquals(-400f, rest(-250f, 0f)); assertEquals(0f, rest(-100f, 0f)) }
    @Test fun `a flick goes one stop at a time`() { assertEquals(0f, rest(-400f, 3000f)); assertEquals(1000f, rest(10f, 3000f)); assertEquals(-400f, rest(0f, -3000f)); assertEquals(0f, rest(300f, -3000f)) }
    @Test fun `a sheet with nothing more in it stays where it is`() = assertEquals(0f, Rise.rest(0f, -3000f, 1000f, 0f))
    @Test fun `the finger can't pull it past its ends`() { assertEquals(-400f, Rise.pull(-300f, -200f, 1000f, -400f)); assertEquals(1000f, Rise.pull(900f, 300f, 1000f, -400f)) }
}
