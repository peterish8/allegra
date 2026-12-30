package com.peterish8.luvlyrics.ui

import android.os.Looper
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.booth.sound
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

/** The panel that comes out of the app's mark goes back into it: by the mark, by Back and by a push upwards. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34])
class UpdateDropTest {
    init { android.graphics.Bitmap.createBitmap(1, 1, android.graphics.Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1)); RuntimeEnvironment.setQualifiers("w360dp-h640dp-normal-long-notround-any-mdpi-keyshidden-nonav") }
    private val speaker = sound()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = rule.activity.application as App
    @After fun quiet() { speaker.destroy() }

    private fun pass(ms: Long) { var at = 0L; while (at < ms) { rule.mainClock.advanceTimeByFrame(); at += 16; if (at % 48 == 0L) Thread.sleep(2); shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS) } }
    private fun open() { rule.runOnUiThread { app.nav.show(Sheet.News) }; pass(900); rule.onNodeWithContentDescription("Close updates").assertExists() }
    private fun shut() { pass(900); assertEquals(null, app.nav.sheet); rule.onNodeWithContentDescription("Close updates").assertDoesNotExist() }

    @Test fun `it opens, and closes by its mark, by Back and by a push upwards`() {
        rule.mainClock.autoAdvance = false; pass(900)
        open(); rule.onNodeWithContentDescription("Close updates").performClick(); shut()
        open(); rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; shut()
        // From the mark itself, which stays the handle.
        open(); rule.onNodeWithContentDescription("Close updates").performTouchInput { swipeUp(startY = centerY, endY = centerY - 500f, durationMillis = 120) }; shut()
    }
}
