package com.peterish8.luvlyrics.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.peterish8.luvlyrics.ui.stepped
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], application = android.app.Application::class)
class SettingsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    @Before fun clean() { context.getSharedPreferences("play", Context.MODE_PRIVATE).edit().clear().commit() }

    @Test fun `choices are still there next time, and travel in a backup`() {
        val s = Settings(context); s.libraryShelf("Artists"); s.openPlayer(true); s.lyricSize(31); s.wheel(true)
        val next = Settings(context); assertEquals("Artists", next.libraryShelf); assertTrue(next.openPlayer)
        val packed = s.json().toString(); clean(); val other = Settings(context); assertEquals("Playlists", other.libraryShelf)
        other.restore(JSONObject(packed)); assertEquals("Artists", other.libraryShelf); assertTrue(other.openPlayer); assertEquals(31, other.lyricSize); assertTrue(other.wheel)
    }
    @Test fun `somebody who had the list keeps it, and everybody else gets two columns`() {
        assertEquals(LibraryView.Two, Settings(context).libraryView)
        context.getSharedPreferences("play", Context.MODE_PRIVATE).edit().putBoolean("libraryGrid", false).commit()
        assertEquals(LibraryView.List, Settings(context).libraryView)
        clean(); context.getSharedPreferences("play", Context.MODE_PRIVATE).edit().putBoolean("libraryGrid", true).commit()
        assertEquals(LibraryView.Two, Settings(context).libraryView)
    }
    @Test fun `the view is kept, and old backups are still read`() {
        val s = Settings(context); s.libraryView(LibraryView.Three); assertEquals(LibraryView.Three, Settings(context).libraryView)
        val packed = s.json().toString(); clean(); val other = Settings(context); other.restore(JSONObject(packed)); assertEquals(LibraryView.Three, other.libraryView)
        other.restore(JSONObject("""{"libraryGrid":false}""")); assertEquals(LibraryView.List, other.libraryView)
        other.restore(JSONObject("""{"libraryGrid":true}""")); assertEquals(LibraryView.Two, other.libraryView)
        other.libraryView(LibraryView.Three); other.restore(JSONObject("""{"libraryGrid":true}""")); assertEquals(LibraryView.Three, other.libraryView)
        other.restore(JSONObject("{}")); assertEquals(LibraryView.Three, other.libraryView)
    }
    @Test fun `a backup with nonsense in it changes nothing it should not`() {
        val s = Settings(context); s.restore(JSONObject("""{"libraryShelf":"Cellar","lyricSize":9000,"cacheMb":-4,"adventure":"NaN","quality":"Gold","languages":"tamil,klingon","voiceLanguage":7}"""))
        assertEquals("Playlists", s.libraryShelf); assertEquals(40, s.lyricSize); assertEquals(300, s.cacheMb); assertEquals(listOf("tamil"), s.languages); assertEquals("en", s.voiceLanguage); assertTrue(s.adventure in 0f..1f)
    }
    @Test fun `a slider moves by tenths from a keyboard and stops at its ends`() { assertEquals(.4f, stepped(.3f, 1, 10), 1e-4f); assertEquals(0f, stepped(.02f, -1, 10), 0f); assertEquals(1f, stepped(1f, 1, 12), 0f) }
}
