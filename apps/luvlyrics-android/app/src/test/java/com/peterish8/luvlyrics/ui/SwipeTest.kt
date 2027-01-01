package com.peterish8.luvlyrics.ui

import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.core.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Taking a song out of a playlist: by the row's three dots, and by drawing the row aside. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34]) class SwipeTest {
    init { com.peterish8.luvlyrics.booth.nativeFirst() }
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = rule.activity.application as App
    private fun named(text: String) = SemanticsMatcher("named $text") { n -> n.config.getOrNull(SemanticsActions.OnClick)?.label == text || n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.ContentDescription)?.any { it == text } == true }
    private fun there(text: String) = rule.onAllNodes(named(text)).fetchSemanticsNodes().isNotEmpty()

    @Test fun `left goes to the queue, right shows a button that has to be touched`() {
        var queued = 0; var gone = 0; val open = mutableStateOf<String?>(null); val song = Song("saavn:1", "One", "Someone")
        rule.runOnUiThread { rule.activity.setContent { CompositionLocalProvider(LocalApp provides app) { Swept("1", open, Modifier.testTag("row"), Away("Remove One") { gone++ }, { queued++ }) { Line(song.name, song.by, {}) } } } }; rule.waitForIdle()
        fun draw(by: Float) { rule.onNodeWithTag("row").performTouchInput { down(center); repeat(10) { advanceEventTime(30); moveBy(Offset(by * density / 10, 0f)) }; advanceEventTime(200); up() }; rule.waitForIdle() }
        draw(-40f); assertEquals("a small draw does nothing", 0, queued); draw(-170f); assertEquals(1, queued); assertFalse(there("Remove One"))
        draw(130f); assertEquals("1", open.value); assertEquals("nothing goes before the button is touched", 0, gone)
        rule.runOnUiThread { rule.onNode(named("Remove One")).fetchSemanticsNode().config[SemanticsActions.OnClick].action!!() }; rule.waitForIdle(); assertEquals(1, gone); assertEquals(null, open.value); assertEquals(1, queued)
    }

    /** In the listener's own order the row has a handle beside its dots, and those dots once forgot which playlist they were in. */
    @Test fun `the three dots of a song in a playlist offer to take it out`() {
        val songs = List(2) { Song("saavn:$it", "Song $it", "Someone") }; var asked: Sheet? = null
        rule.runOnUiThread { rule.activity.setContent { CompositionLocalProvider(LocalApp provides app) { Songs("Library/Playlist:p1", "Mine", "", "", songs, playlist = "p1") } } }; rule.waitForIdle()
        rule.runOnUiThread { rule.onNode(named("More for Song 1")).fetchSemanticsNode().config[SemanticsActions.OnClick].action!!(); asked = app.nav.sheet }
        assertEquals(Sheet.SongMenu(songs[1], "p1"), asked)
    }

    @Test fun `what letting go means`() {
        assertTrue(Sweep.queues(-80f)); assertFalse(Sweep.queues(-60f)); assertTrue(Sweep.opens(60f, 0f, true)); assertFalse(Sweep.opens(60f, 0f, false)); assertFalse(Sweep.opens(80f, -900f, true)); assertTrue(Sweep.opens(20f, 900f, true))
        assertEquals(50f, Sweep.follow(30f, 20f, true), 0f); assertEquals("a side with nothing behind it hardly gives", 6f, Sweep.follow(0f, 20f, false), .01f)
    }
}
