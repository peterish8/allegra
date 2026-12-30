package com.peterish8.luvlyrics.ui

import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StageTest {
    private fun contrast(c: Int) = 1.05f / (StageMath.light(c) + .05f)

    @Test fun `white words can be read on every colour a cover leaves behind`() {
        for (c in listOf(0xFFFFFFFF, 0xFFFFE94A, 0xFF40E070, 0xFF6FD8FF, 0xFFFF8070, 0xFF9A9A9A)) assertTrue("%08x".format(c), contrast(StageMath.calm(c.toInt())) >= 4.5f)
    }
    @Test fun `a second line of not quite white can be read too`() { for (c in listOf(0xFFFFFFFF, 0xFFFFE600, 0xFFB6FF1A)) { val under = StageMath.calm(c.toInt()); fun over(s: Int) = (255 * .86f + (under shr s and 255) * .14f).toInt() shl s
        assertTrue("%08x".format(c), (StageMath.light(over(16) or over(8) or over(0)) + .05f) / (StageMath.light(under) + .05f) >= 4.5f) } }
    @Test fun `only a bright top is deepened`() { assertEquals(0f, StageMath.shade(.2f, .3f)); assertTrue(StageMath.shade(1f, .3f) > .3f) }
    @Test fun `a dark colour is not touched`() = assertEquals(0xFF2A1040.toInt(), StageMath.calm(0xFF2A1040.toInt()))
    @Test fun `half way between two places is half of both`() = assertEquals(Rect(5f, 10f, 60f, 110f), StageMath.mix(Rect(0f, 0f, 20f, 20f), Rect(10f, 20f, 100f, 200f), .5f))
    @Test fun `a short slow drag falls back and a long or quick one goes on`() { assertFalse(StageMath.commits(-40f, 0f, 1000f)); assertTrue(StageMath.commits(-600f, 0f, 1000f)); assertTrue(StageMath.commits(-120f, -3000f, 1000f)) }
    @Test fun `the centre of a wide picture is cut to the frame`() = assertEquals(Rect(50f, 0f, 150f, 100f), StageMath.crop(200, 100, 50f, 50f))
}
