package com.peterish8.luvlyrics.search

import androidx.compose.ui.text.input.TextFieldValue
import com.peterish8.luvlyrics.core.Album
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.data.ApiProblem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SearchSessionTest {
    private fun song(n: String) = Song("saavn:$n", n, "Artist of $n")
    private class Script : SearchSource {
        val asked = ArrayList<String>(); var wait: (String) -> Long = { 50 }; var fails: ApiProblem? = null
        private fun rows(q: String) = listOf(Song("saavn:$q", "$q song", "Anirudh"), Song("saavn:all", "Anirudhh forever", "Anirudh"))
        override suspend fun quick(query: String): List<Song> { asked += query; delay(wait(query)); fails?.let { throw it }; return rows(query) }
        override suspend fun full(query: String): List<Song> { delay(wait(query)); fails?.let { throw it }; return rows(query) }
        override suspend fun albums(query: String) = emptyList<Album>()
    }
    private fun TestScope.session(s: Script) = SearchSession(backgroundScope, s) { testScheduler.currentTime }
    private fun SearchSession.type(t: String) = type(TextFieldValue(t))

    @Test fun `answers in the wrong order never replace what is typed`() = runTest {
        val source = Script().apply { wait = { q -> if (q.length < 7) 900 else 30 } }; val s = session(source)
        for (t in listOf("Ani", "Anir", "Aniru", "Anirud", "Anirudh", "Anirudhh")) { s.type(t); advanceTimeBy(120) }
        advanceTimeBy(5_000); assertEquals("Anirudhh", s.query); assertEquals("saavn:Anirudhh", s.songs.first().ref); assertEquals(Live.Done, s.live)
    }

    @Test fun `backspace is answered at once, without the network`() = runTest {
        val source = Script(); val s = session(source); s.type("Anirudh"); advanceTimeBy(2_000); s.type("Anirudhh"); advanceTimeBy(2_000); val before = source.asked.size
        s.type("Anirudh"); assertEquals("saavn:Anirudh", s.songs.first().ref); assertEquals(Live.Done, s.live); advanceTimeBy(2_000); assertEquals(before, source.asked.size)
    }

    @Test fun `nothing moves under a finger`() = runTest {
        val s = session(Script()); s.type("Leo"); advanceTimeBy(100); s.touch(true); val held = s.songs; advanceTimeBy(3_000); assertEquals(held, s.songs)
        s.touch(false); assertEquals("saavn:Leo", s.songs.first().ref)
    }

    @Test fun `a late answer held by a finger is dropped once the words change`() = runTest {
        val s = session(Script()); s.type("Leo"); advanceTimeBy(60); s.touch(true); advanceTimeBy(3_000); s.type("Beast"); s.touch(false); assertTrue(s.songs.none { it.ref == "saavn:Leo" })
    }

    @Test fun `a lost connection keeps the rows and says so`() = runTest {
        val source = Script(); val s = session(source); s.type("Leo"); advanceTimeBy(2_000); source.fails = ApiProblem(0, "offline", true); s.type("Leo s"); advanceTimeBy(2_000)
        assertEquals(Live.Offline, s.live); assertTrue(s.songs.isNotEmpty()); source.fails = null; s.retry(); advanceTimeBy(2_000); assertEquals(Live.Done, s.live)
    }

    @Test fun `coming back shows what was there and asks nobody`() = runTest {
        val source = Script(); val s = session(source); s.restore("Leo", 3, 3, true, Scope.Songs, listOf(song("a")), emptyList(), 0); advanceTimeBy(3_000)
        assertEquals("Leo", s.query); assertEquals(Scope.Songs, s.filter); assertEquals(listOf(song("a")), s.songs); assertTrue(source.asked.isEmpty())
    }

    @Test fun `a restore that comes late does not replace typing`() = runTest {
        val s = session(Script()); s.type("Beast"); s.restore("Leo", 0, 0, true, Scope.All, listOf(song("a")), emptyList(), 0); assertEquals("Beast", s.query)
    }

    @Test fun `a server that wakes up late is asked a second time, and nobody hears of it`() = runTest {
        var turns = 0; val source = object : SearchSource {
            override suspend fun quick(query: String): List<Song> = throw ApiProblem(503, "busy")
            override suspend fun full(query: String): List<Song> { if (++turns == 1) throw ApiProblem(0, "late", false); return listOf(song("Leo")) }
            override suspend fun albums(query: String) = emptyList<Album>()
        }
        val s = SearchSession(backgroundScope, source) { testScheduler.currentTime }; s.type("Leo"); advanceTimeBy(1_000); assertEquals(Live.Asking, s.live); advanceTimeBy(1_000); assertEquals(Live.Done, s.live); assertEquals(listOf("Leo"), s.songs.map { it.title })
    }

    @Test fun `a server that is off is not called being offline, and what it said can be read`() = runTest {
        val source = Script().apply { fails = ApiProblem(402, "Not answering", false) }; val s = session(source); s.type("Leo"); advanceTimeBy(5_000); assertEquals(Live.Failed, s.live); assertEquals("Not answering", s.problem)
    }

    @Test fun `a question that hangs is given up and asked again`() = runTest {
        val s = session(Script().apply { wait = { 60_000 } }); s.type("Leo"); advanceTimeBy(SearchSession.PATIENCE_MS * 3 + 3_000); assertEquals(Live.Failed, s.live)
    }

    @Test fun `another listener finds nothing of the last one`() = runTest {
        val s = session(Script()); s.library = listOf(song("mine")); s.type("Leo"); advanceTimeBy(2_000); s.forget(); s.type("mi"); assertTrue(s.songs.isEmpty()); assertTrue(s.own.isEmpty()); assertTrue(s.kept().isEmpty())
    }

    @Test fun `what the listener keeps is there with the letter that finds it`() = runTest {
        val source = Script(); val s = session(source); val list = com.peterish8.luvlyrics.data.Playlist("p", "Leo nights", null, null, 3, 600, false, 0)
        s.library = listOf(song("Badass Leo"), song("Leo")); s.shelves = com.peterish8.luvlyrics.data.OwnShelves.of(listOf(Song("saavn:x", "x", "Leona", "Leo", "7")), emptyList(), listOf(list))
        s.type("Leo"); assertEquals(listOf("Leo", "Badass Leo"), s.own.map { it.title }); assertEquals(listOf("Leona"), s.ownArtists.map { it.name }); assertEquals(listOf("Leo"), s.ownAlbums.map { it.name }); assertEquals(listOf(list), s.ownLists); assertTrue(source.asked.isEmpty())
        s.type("Leo n"); assertEquals(listOf(list), s.ownLists); assertTrue(s.ownArtists.isEmpty()); s.clear(); assertTrue(s.own.isEmpty() && s.ownLists.isEmpty())
    }

    @Test fun `a song saved from its row stays in that row until the next letter`() = runTest {
        val s = session(Script()); s.library = listOf(song("Leo")); s.type("Le"); assertEquals(listOf("Leo"), s.own.map { it.title })
        s.library = listOf(song("Leo"), song("Leona")); assertEquals(listOf("Leo"), s.own.map { it.title })
        s.library = listOf(song("Leona")); assertTrue(s.own.isEmpty()); s.library = listOf(song("Leo"), song("Leona")); assertEquals("undo puts it back", listOf("Leo"), s.own.map { it.title })
        s.type("Leo"); assertEquals(setOf("Leo", "Leona"), s.own.map { it.title }.toSet())
    }

    @Test fun `a library that arrives late is found without another letter`() = runTest {
        val s = session(Script()); s.type("Le"); s.library = listOf(song("Leo")); assertEquals(listOf("Leo"), s.own.map { it.title })
        val late = com.peterish8.luvlyrics.data.Playlist("p", "Leo nights", null, null, 3, 600, false, 0); s.shelves = com.peterish8.luvlyrics.data.OwnShelves.of(s.library, emptyList(), listOf(late)); assertEquals(listOf(late), s.ownLists)
    }
}
