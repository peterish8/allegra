package com.peterish8.luvlyrics.ui

import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.core.Song
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The arm of the record player under a finger. It used to ask what was playing when the record was put down, not when the needle was lifted. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], qualifiers = "w411dp-h891dp-xxhdpi") class NeedleTest {
    init { com.peterish8.luvlyrics.booth.nativeFirst() }
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val speaker = com.peterish8.luvlyrics.booth.sound()
    private val app get() = rule.activity.application as App
    @org.junit.After fun quiet() { speaker.destroy() }

    @Test fun `lifting the needle off the record stops the song, and laying it down goes on`() {
        val songs = List(4) { Song("saavn:$it", "Song $it", "Someone", artwork = "https://127.0.0.1/$it.jpg", duration = 200) }
        rule.mainClock.autoAdvance = false
        // What the player says and what the page draws of it take turns, as they do on a phone.
        fun pass(ms: Long) { repeat((ms / 50).toInt()) { rule.mainClock.advanceTimeBy(50); org.robolectric.shadows.ShadowLooper.idleMainLooper() } }
        rule.runOnUiThread { app.settings.lessMotion(true); rule.activity.setContent { CompositionLocalProvider(LocalApp provides app, LocalMoves provides Moves(true)) { Box { RecordsPage(Place(Kind.Records, songs = songs), "records") } } } }; pass(1_000)
        rule.onNode(hasText("Take it out")).performClick(); pass(2_000); rule.onNode(hasText("Put the needle down")).performClick(); pass(2_000); assertTrue("it plays", app.player.playing)
        val table = rule.onNode(hasContentDescription("on the table", substring = true)); val size = table.fetchSemanticsNode().size; val dp = rule.density.density
        // The same table as the page lays out, so the finger knows where the arm is.
        val w = size.width.toFloat(); val h = size.height.toFloat(); val top = 56 * dp; val u = minOf(w, (h - 182 * dp - top) * .92f); val deck = Deckle(Offset(w / 2 - u * .20f, top + u * .56f), u)
        val on = deck.tip(deck.angle(0f)); val off = deck.tip(0f); val later = deck.tip(deck.angle(.5f))
        table.performTouchInput { down(on); moveBy(Offset(30f, 0f)); moveTo(off) }; pass(100); assertFalse("silent as soon as it is in the air, however quick the flick", app.player.playing)
        table.performTouchInput { up() }; pass(1_000); assertFalse("and it stays so", app.player.playing)
        table.performTouchInput { down(off); moveBy(Offset(-30f, 0f)); moveTo(later); up() }; pass(1_000); assertTrue("down again, it plays", app.player.playing); assertTrue("from where the needle was laid", app.player.position() > 60)
    }
}
