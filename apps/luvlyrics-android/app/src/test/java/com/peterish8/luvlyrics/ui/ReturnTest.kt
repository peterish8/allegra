package com.peterish8.luvlyrics.ui

import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.AccessibilityManager
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.data.Discover
import com.peterish8.luvlyrics.search.Scope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/** Back goes to where the listener was, and nothing they had is lost on the way. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34]) class ReturnTest {
    init { com.peterish8.luvlyrics.booth.nativeFirst() }
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val speaker = com.peterish8.luvlyrics.booth.sound()
    private val app get() = rule.activity.application as App
    @org.junit.After fun quiet() { rule.runOnUiThread { app.player.pause() }; speaker.destroy() }
    private fun pass(ms: Long) { var at = 0L; while (at < ms) { rule.mainClock.advanceTimeByFrame(); at += 16; shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS) } }
    private fun touch(name: String) { val m = SemanticsMatcher("named $name") { n -> n.config.getOrNull(SemanticsProperties.ContentDescription)?.any { it == name } == true }
        rule.runOnUiThread { rule.onAllNodes(m).fetchSemanticsNodes().firstNotNullOf { it.config.getOrNull(SemanticsActions.OnClick)?.action }() } }

    @Test fun `a page opened from the lyrics leads back to the lyrics`() {
        val nav = Nav(); nav.push(Place(Kind.Liked)); nav.deck(Deck.Lyrics); nav.push(Place(Kind.LyricsEditor, "a")); assertEquals(Deck.Closed, nav.deck)
        nav.push(Place(Kind.Artist, "b")); nav.back(); assertEquals("one page at a time", Deck.Closed, nav.deck)
        nav.back(); assertEquals(Deck.Lyrics, nav.deck); assertEquals(Kind.Liked, nav.top?.kind); nav.back(); nav.back(); assertEquals(Deck.Closed, nav.deck); nav.back(); assertEquals("only once", Deck.Closed, nav.deck)
    }
    @Test fun `the player stays away when it was closed or left since`() {
        val nav = Nav(); nav.deck(Deck.Player); nav.push(Place(Kind.Artist, "b")); nav.deck(Deck.Player); nav.back(); nav.back(); assertEquals(Deck.Closed, nav.deck); assertTrue(nav.stack.isEmpty())
        nav.deck(Deck.Player); nav.push(Place(Kind.Artist, "b")); nav.open(Tab.Library); nav.open(Tab.Stream); nav.back(); assertEquals(Deck.Closed, nav.deck)
    }

    @Test fun `back from searching the library is back in the library`() {
        rule.mainClock.autoAdvance = false; pass(500); rule.runOnUiThread { app.nav.open(Tab.Library) }; pass(500)
        touch("Search your library"); pass(500); assertEquals(Tab.Search, app.nav.tab); assertEquals(Scope.Library, app.search.filter)
        rule.runOnUiThread { app.search.type(TextFieldValue("nig")) }; pass(300); rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; pass(500)
        assertEquals(Tab.Library, app.nav.tab); assertFalse(app.search.open); assertEquals("the next search looks everywhere", Scope.All, app.search.filter)
        // Search opened by its own button is left for its own page, as before.
        rule.runOnUiThread { app.nav.open(Tab.Search); app.search.summon() }; pass(500); rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; pass(300); assertEquals(Tab.Search, app.nav.tab)
    }

    @Test fun `a message over a sheet is at the top, away from the sheet's buttons`() {
        rule.mainClock.autoAdvance = false; pass(500); rule.runOnUiThread { app.say("Renamed to Rain") {} }; pass(900)
        val tall = rule.activity.window.decorView.height
        fun at() = rule.onAllNodes(hasText("Renamed to Rain")).fetchSemanticsNodes().first().boundsInRoot
        assertTrue("it stands at the foot: ${at()} of $tall", at().top > tall * .6f)
        rule.runOnUiThread { app.nav.show(Sheet.NewPlaylist()) }; pass(900); assertTrue("it lies over the sheet: ${at()} of $tall", at().bottom < tall * .2f)
        rule.runOnUiThread { app.nav.show(null) }; pass(900); assertTrue("it went back down: ${at()}", at().top > tall * .6f)
    }

    @Test fun `Undo waits as long as the listener asked Android for`() {
        rule.mainClock.autoAdvance = false; val slow = object : AccessibilityManager { override fun calculateRecommendedTimeoutMillis(originalTimeoutMillis: Long, containsIcons: Boolean, containsText: Boolean, containsControls: Boolean) = if (containsControls) 30_000L else originalTimeoutMillis }
        rule.runOnUiThread { rule.activity.setContent { CompositionLocalProvider(LocalApp provides app, LocalAccessibilityManager provides slow) { Notes(0.dp, rememberBehind()) } } }; pass(200)
        rule.runOnUiThread { app.say("Deleted Rain") {} }; pass(20_000); assertEquals("Deleted Rain", app.note?.text); pass(12_000); assertEquals(null, app.note)
        rule.runOnUiThread { app.say("Saved") }; pass(5_000); assertEquals("one with nothing to touch goes as before", null, app.note)
    }

    @Test fun `the menu is not read out behind the open player`() {
        rule.mainClock.autoAdvance = false; pass(500); fun menu() = rule.onAllNodes(hasText("Library")).fetchSemanticsNodes().isNotEmpty()
        assertTrue(menu())
        rule.runOnUiThread { app.player.play(listOf(Song("saavn:a", "Rain", "Someone")), 0, "Test"); app.nav.deck(Deck.Player) }; pass(900); assertFalse(menu())
        rule.runOnUiThread { app.nav.back() }; pass(600); assertTrue("it is back with the page", menu())
    }

    @Test fun `an empty first page asks again by itself, and stops once it has something`() = runTest {
        val asked = ArrayList<Long>(); Discover.keepAsking({ false }) { asked += currentTime }; assertEquals(listOf(0L, 2_000L, 7_000L, 22_000L), asked)
        asked.clear(); val from = currentTime; Discover.keepAsking({ asked.size == 2 }) { asked += currentTime - from }; assertEquals(listOf(0L, 2_000L), asked)
    }

    @Test fun `another version is looked for by the song's own name`() {
        fun bare(title: String) = Song("saavn:a", title, "Someone").bare
        assertEquals("Something", bare("Something (Acoustic)")); assertEquals("Something", bare("Something [Live] (Remastered 2009)")); assertEquals("Badass", bare("Badass (From \"Leo\")"))
        assertEquals("a name that is all bracket stays", "(Intro)", bare("(Intro)")); assertEquals("Plain", bare("Plain"))
    }
}
