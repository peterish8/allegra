package com.peterish8.luvlyrics.ui

import android.graphics.Bitmap
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.booth.sound
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

/** The first page of a tab is built once. Going away and coming back only hides it and shows it. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34])
class KeptPagesTest {
    init { Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).copyPixelsToBuffer(java.nio.IntBuffer.allocate(1)); RuntimeEnvironment.setQualifiers("w360dp-h640dp-normal-long-notround-any-mdpi-keyshidden-nonav") }
    private val speaker = sound()
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = rule.activity.application as App

    @After fun quiet() { speaker.destroy() }

    private fun pass(ms: Long) { var at = 0L; while (at < ms) { rule.mainClock.advanceTimeByFrame(); at += 16; if (at % 48 == 0L) Thread.sleep(2); shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS) } }
    private fun go(t: Tab) { rule.runOnUiThread { app.nav.open(t) }; pass(600) }
    private fun title(text: String) = rule.onAllNodes(isHeading() and SemanticsMatcher("says $text") { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { it.text == text } == true }).fetchSemanticsNodes()

    @Test fun `a tab that is opened again is the same page and not a new one`() {
        rule.mainClock.autoAdvance = false; pass(700); go(Tab.Library)
        val first = title("Library").single().id; go(Tab.Stream); assertTrue("a page out of sight is still read out", title("Library").isEmpty())
        go(Tab.Library); assertEquals("Library was built again", first, title("Library").single().id)
        rule.runOnUiThread { app.nav.reset() }; go(Tab.Library); assertNotEquals("the next listener got the page of the last one", first, title("Library").single().id)
    }

    @Test fun `a page keeps its place under one that is opened from it, and back shows it again`() {
        rule.mainClock.autoAdvance = false; pass(700); go(Tab.Library); val first = title("Library").single().id
        rule.runOnUiThread { app.nav.push(Place(Kind.Liked)) }; pass(700); assertTrue(title("Library").isEmpty())
        rule.runOnUiThread { app.nav.back() }; pass(700); assertEquals(first, title("Library").single().id)
    }

    /** Two covers, one colour learned: whoever shows the other cover has nothing to do. */
    @Test fun `the colour of one cover does not draw the pages of all others again`() {
        val seen = java.util.concurrent.atomic.AtomicInteger(); val read = androidx.compose.runtime.snapshots.SnapshotStateObserver { it() }; read.start()
        Glow["https://a.test/one.jpg"]; androidx.compose.runtime.snapshots.Snapshot.takeSnapshot().dispose()
        read.observeReads("a", { _: String -> seen.incrementAndGet() }) { Glow["https://a.test/one.jpg"] }
        rule.runOnUiThread { Glow.teach("https://a.test/two.jpg", androidx.compose.ui.graphics.Color.Red) }; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); assertEquals(0, seen.get())
        rule.runOnUiThread { Glow.teach("https://a.test/one.jpg", androidx.compose.ui.graphics.Color.Red) }; androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); assertEquals(1, seen.get()); read.stop()
    }
}
