package com.peterish8.luvlyrics.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class GlideTest {
    @Test fun `rows start where they were and all come home`() { val g = Glide(12); g.shift(80f, 4); for (i in 0..11) assertEquals(80f, g.of(i), 0f); g.step(1.6f); assertTrue(g.still) }
    @Test fun `the sung row leads and the ones after it follow`() { val g = Glide(12); g.shift(80f, 4); g.step(.14f); assertTrue(g.of(4) < g.of(5)); assertTrue(g.of(5) < g.of(8)); assertEquals(g.of(4), g.of(1), .01f) }
    @Test fun `a line that comes half-way takes over without a jump`() { val g = Glide(12); g.shift(80f, 4); g.step(.12f); val before = g.of(6); g.shift(60f, 5); assertEquals(before + 60f, g.of(6), .01f); g.step(.004f); assertTrue(abs(g.of(6) - before - 60f) < 4f); g.step(2f); assertTrue(g.still) }
    @Test fun `no row swings far past its place`() { val g = Glide(4); g.shift(100f, 0); var low = 0f; repeat(300) { g.step(.008f); low = minOf(low, g.of(0)) }; assertTrue("$low", low > -3f) }
}
