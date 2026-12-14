package com.lyricflow.app.views

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CanvasLightTest {
    private fun argb(r: Int, g: Int, b: Int, a: Int = 255) = (a shl 24) or (r shl 16) or (g shl 8) or b
    private fun frame(size: Int, lit: Int, litColor: Int, rest: Int = argb(0, 0, 0)) =
        IntArray(size) { if (it < lit) litColor else rest }

    @Test fun `luma weighs green most and ignores alpha`() {
        assertEquals(0, CanvasLight.luma(argb(0, 0, 0)))
        assertEquals(255, CanvasLight.luma(argb(255, 255, 255)))
        assertTrue(CanvasLight.luma(argb(0, 200, 0)) > CanvasLight.luma(argb(200, 0, 0)))
        assertTrue(CanvasLight.luma(argb(200, 0, 0)) > CanvasLight.luma(argb(0, 0, 200)))
        assertEquals(CanvasLight.luma(argb(90, 90, 90)), CanvasLight.luma(argb(90, 90, 90, 0)))
    }

    @Test fun `an all black or empty surface is not lit`() {
        assertFalse(CanvasLight.isLit(IntArray(384)))
        assertFalse(CanvasLight.isLit(frame(384, 0, argb(255, 255, 255))))
        assertFalse(CanvasLight.isLit(IntArray(0)))
    }

    @Test fun `a near black frame from a stream's first moments is not lit`() {
        assertFalse(CanvasLight.isLit(frame(384, 384, argb(12, 12, 14))))
    }

    @Test fun `a picture with enough light across it is lit`() {
        assertTrue(CanvasLight.isLit(frame(384, 384, argb(120, 80, 60))))
        // An eighth of the picture is enough: a dark clip with one lit subject still counts.
        assertTrue(CanvasLight.isLit(frame(384, 48, argb(200, 200, 200))))
    }

    @Test fun `a few bright pixels on black are not enough`() {
        assertFalse(CanvasLight.isLit(frame(384, 47, argb(255, 255, 255))))
    }

    @Test fun `a share below one reads as not lit instead of dividing by zero`() {
        val white = frame(384, 384, argb(255, 255, 255))
        assertFalse(CanvasLight.isLit(white, share = 0))
        assertFalse(CanvasLight.isLit(white, share = -4))
    }
}
