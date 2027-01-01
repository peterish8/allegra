package com.peterish8.luvlyrics.booth

import android.graphics.Bitmap
import java.nio.IntBuffer

/**
 * Android's drawing code looks up Java's buffer classes the first time it needs them. When its own drawing thread is the first to
 * ask, it cannot find them and takes the whole test process down with it (exit 134, "Class not found: java/nio/LongBuffer").
 * Every test that draws a page calls this first, so that the test's thread asks.
 */
fun nativeFirst() { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(IntBuffer.allocate(1)) }
