package com.peterish8.luvlyrics.ui

import android.os.Looper
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

private const val WIDE = "w1280dp-h800dp-xlarge-land-mdpi"
private const val TALL = "w800dp-h1280dp-xlarge-port-mdpi"
private const val PHONE = "w411dp-h914dp-normal-long-port-mdpi"

/** A tablet gets a layout of its own, by the size of the window, and a phone keeps the one it had. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletTest {
    init { com.peterish8.luvlyrics.booth.nativeFirst() }
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val speaker = com.peterish8.luvlyrics.booth.sound()
    private val app get() = rule.activity.application as App
    private val songs = (0..5).map { Song("saavn:t$it", "Song $it", "Band", duration = 200) }
    private val places = listOf("Stream", "Search", "Library", "More")
    @org.junit.After fun quiet() { rule.runOnUiThread { app.player.pause() }; speaker.destroy() }

    private fun pass(ms: Long) { var at = 0L; while (at < ms) { rule.mainClock.advanceTimeByFrame(); at += 16; shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS) } }
    private fun start(play: Boolean = true) { rule.mainClock.autoAdvance = false; pass(500); if (play) { rule.runOnUiThread { app.player.play(songs, 0, "Test") }; pass(600) } }
    private fun said(n: SemanticsNode) = n.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() + n.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text }
    /** Everything that can be touched and says [name], itself or by what lies in it. */
    private fun keys(name: String) = rule.onAllNodes(SemanticsMatcher("touch $name") { SemanticsActions.OnClick in it.config && name in said(it) }).fetchSemanticsNodes()
    private fun place(name: String): Rect = keys(name).map { it.boundsInRoot }.first { it.width > 0 }
    private fun touch(name: String) = rule.runOnUiThread { keys(name).firstNotNullOf { it.config.getOrNull(SemanticsActions.OnClick)?.action }() }

    @Test fun `the window decides the layout, never the machine`() {
        fun at(w: Int, h: Int) = Space(w.dp, h.dp)
        for ((w, h) in listOf(360 to 800, 411 to 914, 914 to 411, 599 to 960)) { val s = at(w, h); assertFalse("$w x $h is a phone", s.tablet || s.rail || s.split); assertEquals(0.dp, s.side); assertEquals(Gap.nav, s.bar) }
        at(800, 1280).let { assertTrue(it.tablet); assertFalse("upright it keeps the bar", it.rail || it.split) }
        at(1280, 800).let { assertTrue(it.rail && it.split); assertEquals(0.dp, it.bar); assertEquals(it.width, it.side + it.page) }
        at(900, 1200).let { assertTrue(it.rail); assertFalse("upright has no room for two halves", it.split) }
        at(640, 800).let { assertTrue("half of a split screen", it.tablet && !it.split) }
    }

    @Test @Config(qualifiers = WIDE) fun `on its side the song is on the left and its words or the queue on the right`() {
        start(); rule.runOnUiThread { app.nav.deck(Deck.Player) }; pass(900)
        val pause = place("Pause"); val words = place("Lyrics"); val queue = place("Up next")
        assertTrue("the keys are in the left half: $pause", pause.right < 640); assertTrue("$words $queue", words.left > 640 && queue.left > 640)
        touch("Up next"); pass(700); assertEquals(Deck.Queue, app.nav.deck); assertTrue("the song stays where it was", place("Pause").right < 640)
        val rows = rule.onAllNodes(SemanticsMatcher("a queued song") { n -> said(n).any { it.contains("Song 3") } }).fetchSemanticsNodes(); assertTrue("the queue is on the right", rows.isNotEmpty() && rows.all { it.boundsInRoot.left > 640 })
        // The two halves are one place, so back leaves the player at once.
        rule.runOnUiThread { app.nav.back() }; pass(300); assertEquals(Deck.Closed, app.nav.deck)
    }
    @Test @Config(qualifiers = WIDE) fun `on its side the four places stand at the left edge, large enough to touch`() {
        start(play = false); val at = places.map { place(it) }
        assertTrue("$at", at.all { it.right <= 88 && it.width >= 48 && it.height >= 48 }); assertEquals("from the top down", at.map { it.top }, at.map { it.top }.sorted())
        touch("Library"); pass(600); assertEquals(Tab.Library, app.nav.tab)
    }
    @Test fun `the side player needs a wide window and takes its room from the page`() {
        fun at(w: Int, h: Int, on: Boolean = true) = Space(w.dp, h.dp, on)
        at(1280, 800).let { assertTrue(it.panel in 300.dp..360.dp); assertEquals(it.width, it.side + it.page + it.panel); assertTrue(it.two) }
        assertEquals(0.dp, at(1280, 800, false).panel); for ((w, h) in listOf(411 to 914, 914 to 411, 800 to 1280, 900 to 700, 1100 to 1400)) assertEquals("$w x $h", 0.dp, at(w, h).panel)
        assertFalse("too narrow beside it for two columns", at(1000, 700).two)
    }
    @Test @Config(qualifiers = WIDE) fun `on its side the player stands beside the page, can be put away and comes back`() {
        start(); val pause = place("Pause"); assertTrue("at the right edge: $pause", pause.left > 900); assertTrue("what comes next is there", keys("Up next").isNotEmpty())
        touch("Lyrics"); pass(300); assertEquals("its words are in the pane, not over the page", Deck.Closed, app.nav.deck)
        touch("Hide the side player"); pass(900); assertFalse(app.settings.sidePlayer); assertTrue("the small one is under the page", place("Pause").top > 680)
        touch("Show the side player"); pass(900); assertTrue(app.settings.sidePlayer); assertTrue(place("Pause").left > 900)
        rule.runOnUiThread { app.nav.deck(Deck.Player) }; pass(900); assertTrue("it grew into the whole player", place("Pause").right < 640)
        rule.runOnUiThread { app.nav.back() }; pass(900); assertTrue("and went back", place("Pause").left > 900)
    }
    @Test @Config(qualifiers = WIDE) fun `Search's row of songs you love opens the whole list`() {
        start(play = false); rule.runOnUiThread { app.library.toggleLike(songs[0]); songs.drop(1).forEach { app.library.toggleLike(it) } }; pass(600); touch("Search"); pass(900)
        val arrow = app.discover.feature?.let { "See all, ${it.title}" }; assertTrue("$arrow", arrow != null && keys(arrow).isNotEmpty()); touch(arrow!!); pass(600); assertEquals(Kind.Mix, app.nav.top?.kind); assertEquals(app.discover.feature!!.songs.map { it.ref }, app.nav.top!!.songs.map { it.ref })
    }
    @Test @Config(qualifiers = TALL) fun `upright the four places stay along the bottom and the lyrics open over the player`() {
        start(); val at = places.map { place(it) }; assertTrue("$at", at.all { it.top > 1100 && it.height >= 48 })
        rule.runOnUiThread { app.nav.deck(Deck.Lyrics) }; pass(700); rule.runOnUiThread { app.nav.back() }; pass(300); assertEquals(Deck.Player, app.nav.deck)
    }
    @Test @Config(qualifiers = PHONE) fun `a phone keeps its bar`() { start(play = false); val at = places.map { place(it) }; assertTrue("$at", at.all { it.top > 800 && it.height >= 48 }) }

    @Test @Config(qualifiers = TALL, fontScale = 2f) fun `with the largest words an upright tablet still has all four places`() { start(play = false); for (one in places) assertTrue(one, place(one).let { it.width >= 48 && it.height >= 48 && it.right <= 800 }) }
    @Test @Config(qualifiers = WIDE, fontScale = 2f) fun `with the largest words the player's keys stay on the glass`() {
        start(); rule.runOnUiThread { app.nav.deck(Deck.Player) }; pass(900)
        for (one in listOf("Pause", "Lyrics", "Up next")) assertTrue("$one ${place(one)}", place(one).let { it.top >= 0 && it.bottom <= 800 && it.height >= 47 })
    }
}
