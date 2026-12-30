package com.peterish8.luvlyrics.ui

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSimple
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.booth.sound
import com.peterish8.luvlyrics.core.Song
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** The page under the player is there again when the player closes. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34])
class PageBackTest {
    init { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1)); RuntimeEnvironment.setQualifiers("w360dp-h640dp-normal-long-notround-any-mdpi-keyshidden-nonav") }
    private val speaker = sound()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = rule.activity.application as App
    @After fun quiet() { rule.runOnUiThread { app.player.pause() }; speaker.destroy() }

    private fun pass(ms: Long, draw: Boolean = false) { var at = 0L; while (at < ms) { rule.mainClock.advanceTimeByFrame(); at += 16; if (at % 48 == 0L) Thread.sleep(2); shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS); if (draw && at % 160 == 0L) shot().recycle() } }
    private fun shot(): Bitmap { val w = rule.activity.window; val v = w.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); val done = CountDownLatch(1); PixelCopy.request(w, b, { done.countDown() }, Handler(Looper.getMainLooper())); shadowOf(Looper.getMainLooper()).idle(); done.await(5, TimeUnit.SECONDS); return b }
    /** How many of the points of the page, between the clock and the mini player, are not black. */
    private fun lit(b: Bitmap): Int { var n = 0; for (y in b.height / 20 until b.height * 3 / 4 step 2) for (x in 0 until b.width step 2) { val c = b.getPixel(x, y); if (maxOf(c shr 16 and 255, c shr 8 and 255, c and 255) > 90) n++ }; b.recycle(); return n }

    @Test fun `the page is back when the player closes`() {
        rule.mainClock.autoAdvance = false; pass(700)
        val songs = List(8) { Song("saavn:$it", "Song $it", "Singer $it", "Album", "al", "", "/api/stream/$it", 200, "english") }
        rule.runOnUiThread { app.nav.deck(Deck.Closed); app.player.play(songs, 0, "Made for you"); app.nav.open(Tab.Stream) }; pass(900)
        val before = lit(shot()); assertTrue("nothing to look at: $before", before > 200)
        rule.runOnUiThread { app.nav.deck(Deck.Player) }; pass(900, true); rule.runOnUiThread { app.nav.deck(Deck.Closed) }; pass(1_100, true)
        val now = lit(shot()); assertTrue("the page had $before lit points and has $now after the player closed", now > before * .8)
    }

    /** A shape with uneven corners has to be cut as a path, which Android keeps inside what it has already drawn of the page. */
    @Test fun `the page is cut to a shape that needs no path, however far the player is open`() {
        for (k in listOf(0f, .002f, .05f, .3f, .8f, 1f)) { val o = Pushed(20.dp) { k }.createOutline(Size(1080f, 2400f), LayoutDirection.Ltr, Density(3f)) as Outline.Rounded
            assertTrue("$k", o.roundRect.isSimple); assertTrue("its upper corners show at $k", o.roundRect.top <= -o.roundRect.topLeftCornerRadius.y); assertTrue("$k", o.roundRect.height > 0) }
    }
}
