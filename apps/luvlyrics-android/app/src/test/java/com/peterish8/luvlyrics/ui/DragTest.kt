package com.peterish8.luvlyrics.ui

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class DragTest {
    /** The other way round the cover stayed where the finger left it, half one song and half the next. */
    @Test fun `the last movement lands before the gesture finishes`() { val order = ArrayList<String>(); runBlocking { follow { order += "move" }; order += "finish" }; assertEquals(listOf("move", "finish"), order) }

    /** Carries a row from place [from] of [n] by [pull] pixels; rows are 100 tall. Gives the place and what is left. */
    private fun carry(n: Int, from: Int, vararg pull: Float): Pair<Int, Float> { var at = from; var left = 0f; for (p in pull) left = Carry.slide(left + p, 100f) { by -> (at + by in 0 until n).also { if (it) at += by } }; return at to left }
    @Test fun `the row stays under the finger while places go by`() { assertEquals(1 to 0f, carry(5, 1, 30f, -30f)); assertEquals(2 to -40f, carry(5, 1, 60f)); assertEquals(4 to 0f, carry(5, 1, 300f)); assertEquals(0 to 20f, carry(5, 3, -280f)) }
    @Test fun `at the ends it gives a little and comes back at once`() { val (at, left) = carry(3, 2, 400f); assertEquals(2, at); assertEquals(70f, left); assertEquals(1, carry(3, 2, 400f, -140f).first) }
    private val rows = (0..5).map { HaulMath.Slot(it, it * 100, 100) }
    @Test fun `a row takes a neighbour's place once it covers half of it`() { assertEquals(2, HaulMath.place(240f, 100, 2, 2, rows)); assertEquals(3, HaulMath.place(260f, 100, 2, 2, rows)); assertEquals(1, HaulMath.place(140f, 100, 2, 2, rows)); assertEquals(5, HaulMath.place(480f, 100, 2, 4, rows)) }
    @Test fun `the list only moves under a row near its edges`() { assertEquals(0f, HaulMath.push(200f, 64, 0, 600), 0f); assert(HaulMath.push(540f, 64, 0, 600) > 0f); assert(HaulMath.push(10f, 64, 0, 600) < 0f) }
    @Test fun `a heading is passed only with the row under it`() { assertEquals(3, HaulMath.wall(4, 2, 4)); assertEquals(5, HaulMath.wall(5, 2, 4)); assertEquals(4, HaulMath.wall(4, 6, 4)); assertEquals(3, HaulMath.wall(3, 2, -1)) }
}
