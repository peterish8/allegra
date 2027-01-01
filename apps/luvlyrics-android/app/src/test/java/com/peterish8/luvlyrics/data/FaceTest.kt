package com.peterish8.luvlyrics.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.peterish8.luvlyrics.ui.Tide
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], application = android.app.Application::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class FaceTest {
    @Test fun `a photo becomes the middle of itself, small and square`() {
        val photo = Bitmap.createBitmap(1200, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED); android.graphics.Canvas(this).drawRect(300f, 0f, 900f, 600f, android.graphics.Paint().apply { color = Color.BLUE }) }
        val jpeg = Covers.square(photo); val b = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
        assertEquals(512 to 512, b.width to b.height); assertTrue("under what the server takes", jpeg.size < 300_000)
        for ((x, y) in listOf(6 to 256, 256 to 256, 505 to 256)) { val c = b.getPixel(x, y); assertTrue("only the middle at $x", Color.blue(c) > 200 && Color.red(c) < 60) }
    }

    @Test fun `the chosen colours are kept, go into a backup and come back from one`() { val context = ApplicationProvider.getApplicationContext<Context>()
        val s = Settings(context); s.flow(Tide.Violet); assertEquals(Tide.Violet, Settings(context).flow); val backup = s.json(); s.flow(Tide.Gold); s.restore(backup); assertEquals(Tide.Violet, s.flow)
        s.restore(JSONObject().put("flow", "Nothing")); assertEquals("a colour this version does not know changes nothing", Tide.Violet, s.flow)
    }
}
