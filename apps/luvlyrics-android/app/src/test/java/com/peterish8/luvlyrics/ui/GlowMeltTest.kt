package com.peterish8.luvlyrics.ui

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.peterish8.luvlyrics.data.LibraryView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], application = android.app.Application::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlowMeltTest {
    init { com.peterish8.luvlyrics.booth.nativeFirst() }
    /** White is the brightest light a cover can throw: no row or column may step, above all at the edges. */
    @Test fun `the light behind the covers has no line anywhere`() {
        val w = 760; val h = 524; val picture = ImageBitmap(w, h)
        CanvasDrawScope().draw(Density(2f), LayoutDirection.Ltr, Canvas(picture), Size(w.toFloat(), h.toFloat())) { drawRect(Color.Black); coverGlow(Color.White) }
        val b = picture.asAndroidBitmap(); fun at(x: Int, y: Int) = android.graphics.Color.red(b.getPixel(x, y))
        assertTrue("there is light in the middle", at(w / 2, h / 2) > 60)
        for (x in 0 until w) { assertTrue(at(x, 0) <= 2); assertTrue(at(x, h - 1) <= 2) }
        for (y in 0 until h) { assertTrue(at(0, y) <= 2); assertTrue(at(w - 1, y) <= 2) }
        for (x in 0 until w step 7) for (y in 1 until h) assertTrue("a step at $x,$y", abs(at(x, y) - at(x, y - 1)) <= 3)
    }

    @Test fun `the library has two columns, three or a list`() {
        assertEquals(2, libraryColumns(LibraryView.Two, 1f, 411)); assertEquals(3, libraryColumns(LibraryView.Three, 1f, 411)); assertEquals(1, libraryColumns(LibraryView.List, 1f, 411))
        // Large text takes a column away.
        assertEquals(2, libraryColumns(LibraryView.Three, 1.3f, 411)); assertEquals(1, libraryColumns(LibraryView.Two, 2f, 360)); assertEquals(2, libraryColumns(LibraryView.Two, 1.3f, 360))
    }
}
