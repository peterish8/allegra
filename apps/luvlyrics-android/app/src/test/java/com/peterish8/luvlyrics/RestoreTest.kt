package com.peterish8.luvlyrics

import android.content.Context
import android.os.Looper
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.ui.Deck
import com.peterish8.luvlyrics.ui.Kind
import com.peterish8.luvlyrics.ui.Place
import com.peterish8.luvlyrics.ui.Sheet
import com.peterish8.luvlyrics.ui.Tab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

/** Android ends the app while something was going on. A second [App] over the same files is what opens next. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34])
class RestoreTest {
    init { com.peterish8.luvlyrics.booth.nativeFirst() }
    private val first get() = RuntimeEnvironment.getApplication() as App
    private val song = Song("saavn:one", "Twice", "Nobody", duration = 200)
    private val places = listOf(Place(Kind.Playlist, "p1", "Evenings"), Place(Kind.Artist, "Anirudh", "Anirudh"))

    /** The app leaves the front, writes down where it was, and is gone. What opens next, before anything has started. */
    private fun killed(): App {
        val file = File(first.filesDir, "screen.json"); file.delete(); first.remember()
        var left = 400; while (!file.exists() && left-- > 0) { shadowOf(Looper.getMainLooper()).idleFor(5, TimeUnit.MILLISECONDS); Thread.sleep(5) }
        assertTrue("the last screen was written", file.exists())
        return opened()
    }
    private fun opened() = App().also { a -> android.app.Application::class.java.getDeclaredMethod("attach", Context::class.java).apply { isAccessible = true }.invoke(a, first.baseContext); a.onCreate(); a.restore() }
    private fun account(who: String) = first.getSharedPreferences("account", Context.MODE_PRIVATE).edit().putString("owner", who).commit()

    @Test fun `with the words of a song open, the same page, song and second come back, and nothing starts to sound`() {
        first.nav.open(Tab.Library); places.forEach(first.nav::push); first.player.preview(song, 71.5f)
        for (deck in Deck.entries) {
            first.nav.deck(deck); val a = killed()
            assertTrue(a.restored); assertEquals(Tab.Library, a.nav.tab); assertEquals(places, a.nav.stack); assertEquals(deck, a.nav.deck)
            assertEquals("Twice", a.player.song?.name); assertEquals(71.5f, a.player.ownPosition(), .01f); assertFalse(a.player.playing)
        }
    }
    @Test fun `half-way through a search, its words and its field come back`() {
        first.nav.open(Tab.Search); first.search.summon(); first.search.type(androidx.compose.ui.text.input.TextFieldValue("aniru", androidx.compose.ui.text.TextRange(2)))
        val a = killed()
        assertEquals(Tab.Search, a.nav.tab); assertEquals("aniru", a.search.query); assertEquals(2, a.search.field.selection.start); assertTrue(a.search.open)
    }
    @Test fun `a sheet does not come back, the page under it does`() {
        first.nav.open(Tab.Library); first.nav.push(places[0]); first.nav.show(Sheet.SongMenu(song)); first.nav.deck(Deck.Closed)
        killed().let { assertNull(it.nav.sheet); assertEquals(places[0], it.nav.top) }
    }
    @Test fun `an invite waits through a closed app and a sign-in, and belongs to nobody after a sign-out`() {
        for (link in listOf("https://allegravibe.vercel.app/blend/join/Ab_c-9" to Place(Kind.BlendJoin, "Ab_c-9"), "https://allegravibe.vercel.app/luvlink/join/LUV42K" to Place(Kind.LuvLink, "LUV42K"))) {
            account(""); assertTrue(first.share.open(link.first)); assertEquals(link.second, killed().nav.top)
            // Signed in, and ended before the next screen was written down: the guest's is still theirs.
            account("u1"); assertEquals(link.second, opened().nav.top)
        }
        // A listener's own screen is never a guest's or another listener's.
        val file = File(first.filesDir, "screen.json"); file.writeText(file.readText().replace("\"owner\":\"\"", "\"owner\":\"u1\""))
        assertEquals(Kind.LuvLink, opened().nav.top?.kind); account("u2"); assertNull(opened().nav.top); account(""); assertNull(opened().nav.top)
    }
    @Test fun `a damaged file opens the app as if new`() {
        val file = File(first.filesDir, "screen.json")
        for (text in listOf("", "{", "[]", "null", "{\"v\":1}", "{\"v\":1,\"tab\":7,\"stacks\":[1],\"spots\":\"x\",\"songs\":{},\"song\":[],\"second\":\"NaN\"}", "\u0000".repeat(5_000))) { file.writeText(text); assertEquals(Tab.Stream, opened().nav.tab) }
    }
}
