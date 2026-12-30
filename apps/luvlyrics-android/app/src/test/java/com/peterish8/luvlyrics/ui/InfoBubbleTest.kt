package com.peterish8.luvlyrics.ui

import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.booth.sound
import com.peterish8.luvlyrics.core.Song
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

/** A playlist's description stays off its page until it is asked for. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34])
class InfoBubbleTest {
    init { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1)) }
    private val speaker = sound()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = rule.activity.application as App
    @After fun quiet() { speaker.destroy() }

    private fun pass(ms: Long) { var at = 0L; while (at < ms) { rule.mainClock.advanceTimeByFrame(); at += 16; if (at % 48 == 0L) Thread.sleep(2); shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS) } }

    @Test fun `the words wait behind the button, and the cross puts them away`() {
        rule.mainClock.autoAdvance = false; pass(700)
        val songs = List(8) { Song("saavn:$it", "Song $it", "Singer $it", "Album", "al", "", "/api/stream/$it", 200, "english") }
        rule.runOnUiThread { app.nav.push(Place(Kind.Playlist, app.library.create("night drive", songs, "Made using MCP from the songs you play late."), "night drive")) }; pass(1_500)
        val words = rule.onNodeWithText("Made using MCP", substring = true)
        words.assertDoesNotExist()
        rule.onNodeWithContentDescription("About this playlist").performClick(); pass(900)
        words.assertExists()
        rule.onNode(hasContentDescription("Close") and hasAnyAncestor(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, "About night drive"))).performClick(); pass(900)
        words.assertDoesNotExist()
    }
}
