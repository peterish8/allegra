package com.peterish8.luvlyrics.ui

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CrateTest {
    private val t = Deckle(Offset(300f, 500f), 1000f)

    @Test fun `the arm at rest is beside the record and not on it`() { assertFalse(t.onDisc(t.tip(0f))); assertNull(t.part(0f)) }
    @Test fun `the first groove is the start of the song and the last one its end`() { assertEquals(0f, t.part(t.first)!!, .001f); assertEquals(1f, t.part(t.last)!!, .001f); assertTrue(t.last > t.first) }
    @Test fun `every place in a song has its place on the record and back`() { for (p in listOf(.1f, .35f, .5f, .8f)) assertEquals(p, t.part(t.angle(p))!!, .001f) }
    @Test fun `the needle never reaches the label`() { assertTrue((t.tip(t.angle(1f)) - t.disc).getDistance() > t.label) }
    @Test fun `putting it down at the rim starts from the very beginning`() { assertEquals(0f, t.part(t.angle(.02f))!!, 0f) }
    @Test fun `the arm points at the finger`() { for (a in listOf(2f, 12f, 25f)) assertEquals(a, t.angleTo(t.tip(a)), .01f) }
    @Test fun `a touch on the arm is a touch on the arm and the label is not`() { assertTrue(t.onArm(t.tip(10f), 10f, 40f)); assertFalse(t.onArm(t.disc, 0f, 40f)) }

    @Test fun `a long shelf goes round and a short one has ends`() { assertEquals(listOf(-1, 0, 1), Crate.order(0f, 1, 20).sorted()); assertEquals(listOf(0, 1), Crate.order(0f, 1, 5).sorted()); assertEquals(19, Crate.index(-1, 20)); assertEquals(4f, Crate.held(9f, 5), 0f); assertEquals(29f, Crate.held(29f, 20), 0f) }
    @Test fun `the sleeve nearest the eye is drawn last`() { assertEquals(7, Crate.order(7.2f, 3, 20).last()) }
    @Test fun `a sleeve above the eye shows its underside and one below its top`() { val up = Crate.face(100f, 500f, 400f, 300f); assertEquals(100f, up[1], 0f); assertTrue(up[5] > up[1]); val low = Crate.face(900f, 500f, 400f, 300f); assertEquals(900f, low[5], 0f); assertTrue(low[1] < low[5]) }
    @Test fun `a touch finds the sleeve that is there`() { assertEquals(10, Crate.touched(500f, 500f, 10f, 80f, 14f, 40, 7)); assertEquals(12, Crate.touched(660f, 500f, 10f, 80f, 14f, 40, 7)); assertNotNull(Crate.touched(200f, 500f, 10f, 80f, 14f, 40, 7)); assertNull(Crate.touched(2000f, 500f, 10f, 80f, 14f, 40, 7)) }
    @Test fun `a heavy thing gets there the same way at any frame rate`() { var a = 0f; repeat(60) { a = toward(a, 10f, 1f / 60, .2f) }; var b = 0f; repeat(120) { b = toward(b, 10f, 1f / 120, .2f) }; assertEquals(a, b, .001f) }
}
