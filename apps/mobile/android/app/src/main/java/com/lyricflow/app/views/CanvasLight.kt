package com.lyricflow.app.views

/**
 * Whether a small reading of the canvas's video surface has a picture in it yet (NativeCanvasWashView).
 *
 * A stream can draw black frames for a moment after its first-frame event; dissolving the canvas in over the cover
 * then reads as the cover fading to black. The canvas layer waits until enough of the picture has light in it. Pure,
 * so it is unit tested without a device.
 */
object CanvasLight {
    /** Brightness (0 to 255) a pixel needs to count as lit: just above the near-black of an empty stream frame. */
    const val LIT_LUMA = 28

    /** The share of pixels that must be lit: an eighth, so a dark clip with one lit subject still counts. */
    const val LIT_SHARE = 8

    /** Rec. 601 brightness of an ARGB pixel, ignoring alpha. */
    fun luma(argb: Int): Int {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }

    /** Whether at least 1/`share` of the pixels are lit. A `share` below 1 has no meaning and reads as not lit. */
    fun isLit(pixels: IntArray, litLuma: Int = LIT_LUMA, share: Int = LIT_SHARE): Boolean {
        if (pixels.isEmpty() || share < 1) return false
        val needed = (pixels.size + share - 1) / share
        var lit = 0
        for (p in pixels) {
            if (luma(p) >= litLuma) {
                lit++
                if (lit >= needed) return true
            }
        }
        return false
    }
}
