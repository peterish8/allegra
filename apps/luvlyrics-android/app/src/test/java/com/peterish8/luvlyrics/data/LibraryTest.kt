package com.peterish8.luvlyrics.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.peterish8.luvlyrics.core.Exit
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.play.Listen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What is taken away comes back exactly where it was. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], application = android.app.Application::class)
class LibraryTest {
    // One after another, as on the main thread in the app.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class) private val scope = CoroutineScope(Dispatchers.Default.limitedParallelism(1)); private lateinit var db: Db; private lateinit var lib: Library
    private fun song(n: String) = Song("saavn:$n", n, "Artist of $n", stream = "/api/stream/$n", duration = 200)
    private val a = song("a"); private val b = song("b"); private val c = song("c")

    @Before fun open() { val context: Context = ApplicationProvider.getApplicationContext(); db = Room.inMemoryDatabaseBuilder(context, Db::class.java).allowMainThreadQueries().build(); lib = Library(db, scope, "") }
    @After fun close() { scope.cancel(); db.close() }

    /** Changes run one after another, so once a later one shows, the earlier ones are in. */
    private var marks = 0
    private suspend fun done() { val id = lib.create("mark ${marks++}", id = "mark"); withTimeout(30_000) { while (db.playlists().one(id).first()?.name != "mark ${marks - 1}") delay(5) } }
    private suspend fun saved() = db.songs().library().first().map { it.title }
    private suspend fun liked() = db.songs().likedSongs("").first().map { it.title }

    @Test fun `a whole copy of the account does not take the songs it can never hold`() = runBlocking {
        val yt = Song("yt:abc", "y", "A", stream = "yt:abc", duration = 200)
        lib.change("u"); lib.toggleLike(yt); done(); val id = lib.create("one", listOf(yt, a)); done()
        // The server refused the YouTube changes, so nothing is left waiting to be sent.
        lib.sent(lib.waiting("u").map { it.opId })
        lib.apply("u", listOf(org.json.JSONObject().put("kind", "playlist").put("playlistId", id).put("name", "one")), emptyMap(), true, 5)
        assertEquals(listOf("y"), db.songs().likedSongs("u").first().map { it.title })
        assertEquals("the catalog song the account no longer lists goes", listOf(yt.ref), db.playlists().rows(id).map { it.ref })
    }

    @Test fun `the account's recently played is there again after a restart, and not after signing out`() = runBlocking {
        lib.change("u"); lib.pull { listOf(a, b) }
        // A library reads the kept list once, when it opens, so it has to be written by then.
        withTimeout(30_000) { while (db.jobs().meta("recent:u") == null) delay(5) }
        val later = Library(db, scope, "u")
        withTimeout(30_000) { while (later.recent.map { it.title } != listOf("a", "b")) { androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); delay(5) } }
        lib.leave("u"); assertEquals(null, db.jobs().meta("recent:u"))
    }

    @Test fun `a like taken back is where it was`() = runBlocking {
        for (s in listOf(a, b, c)) { lib.toggleLike(s); done(); delay(3) }
        assertEquals(listOf("c", "b", "a"), liked()); val undo = lib.toggleLike(b); done(); assertEquals(listOf("c", "a"), liked()); undo(); done(); assertEquals(listOf("c", "b", "a"), liked())
        lib.toggleLike(b); done(); delay(3); lib.toggleLike(b); done(); assertEquals("a new like is the newest", listOf("b", "c", "a"), liked())
    }

    @Test fun `a song removed from the Library comes back in place, and saved again later it is new`() = runBlocking {
        lib.save(listOf(a, b, c)); done(); assertEquals(listOf("a", "b", "c"), saved())
        val undo = lib.save(listOf(b), false); done(); assertEquals(listOf("a", "c"), saved()); undo(); done(); assertEquals(listOf("a", "b", "c"), saved())
        lib.save(listOf(c), false); done(); delay(5); lib.save(listOf(c)); done(); assertEquals(listOf("c", "a", "b"), saved())
    }

    @Test fun `undoing a save takes out only what that save put in`() = runBlocking {
        lib.save(listOf(a)); done(); val undo = lib.save(listOf(a, b)); done(); undo(); done(); assertEquals(listOf("a"), saved())
    }

    @Test fun `a song taken out of a playlist comes back at its place and with its day`() = runBlocking {
        val id = lib.create("one", listOf(a, b, c)); done(); val before = db.playlists().rows(id)
        val undo = lib.takeFrom(id, b); done(); assertEquals(listOf(a.ref, c.ref), db.playlists().rows(id).map { it.ref }); undo(); done(); assertEquals(before, db.playlists().rows(id))
    }

    @Test fun `several songs taken out of a playlist at once come back at their places`() = runBlocking {
        val id = lib.create("one", listOf(a, b, c)); done(); val before = db.playlists().rows(id)
        val undo = lib.takeFrom(id, listOf(c, a)); done(); assertEquals(listOf(b.ref), db.playlists().rows(id).map { it.ref }); undo(); done(); assertEquals(before, db.playlists().rows(id))
    }

    @Test fun `a song leaves recently played with all its plays, and only its own, and comes back`() = runBlocking {
        for ((i, s) in listOf(a, b, a).withIndex()) db.history().played(com.peterish8.luvlyrics.data.PlayRow(owner = "", ref = s.ref, startedAt = 100L + i, heardSec = 60.0, positionSec = 60.0, durationSec = 200, exit = "ended"))
        lib.save(listOf(a, b)); done(); 
        suspend fun recent() = db.history().recent("", 9).first().map { it.title }
        assertEquals(listOf("a", "b"), recent()); val before = db.history().plays("", 0)
        val undo = lib.forgetPlays(a); done(); assertEquals(listOf("b"), recent()); undo(); done(); assertEquals(before, db.history().plays("", 0))
    }

    @Test fun `adding to a playlist can be taken back and leaves what was there`() = runBlocking {
        val id = lib.create("one", listOf(a)); done(); val undo = lib.addTo(id, listOf(a, b, c)); done(); assertEquals(3, db.playlists().rows(id).size); undo(); done(); assertEquals(listOf(a.ref), db.playlists().rows(id).map { it.ref })
    }

    @Test fun `a deleted playlist comes back whole and does not jump to the front`() = runBlocking {
        val id = lib.create("one", listOf(a, b, c), "about"); done(); lib.reorder(id, listOf(c.ref, a.ref, b.ref)); done(); val was = db.playlists().one(id).first(); val rows = db.playlists().rows(id); delay(5)
        val undo = lib.delete(id); done(); assertEquals(null, db.playlists().one(id).first()); undo(); done(); assertEquals(was, db.playlists().one(id).first()); assertEquals(rows, db.playlists().rows(id))
    }

    @Test fun `a playlist that got a song is the one that changed last`() = runBlocking {
        val id = lib.create("one"); done(); val was = db.playlists().one(id).first()!!.updatedAt; delay(5); lib.addTo(id, listOf(a)); done(); assertTrue(db.playlists().one(id).first()!!.updatedAt > was)
    }

    @Test fun `names, covers and searches can be taken back`() = runBlocking {
        val id = lib.create("one"); done(); val undoName = lib.renamePlaylist(id, "two", "x"); val undoCover = lib.playlistCover(id, "file://x/covers/1.jpg"); done()
        assertEquals("two", db.playlists().one(id).first()!!.name); undoCover(); undoName(); done(); db.playlists().one(id).first()!!.let { assertEquals("one", it.name); assertEquals(null, it.cover) }
        lib.searched("ani"); lib.searched("leo"); done(); val before = db.history().searches("").first(); val undo = lib.forgetSearches(); done(); assertEquals(0, db.history().searches("").first().size); undo(); done(); assertEquals(before, db.history().searches("").first())
    }

    @Test fun `only real listens count`() = runBlocking {
        val now = System.currentTimeMillis(); for ((i, sec) in listOf(5.0, 31.0, 190.0).withIndex()) lib.heard(Listen(a, now - i * 1000L, sec, sec, Exit.Ended, "")); done(); assertEquals(2, lib.timesPlayed(a)); assertEquals(0, lib.timesPlayed(b))
    }

    @Test fun `another version takes the place, and undo gives every place back`() = runBlocking {
        lib.save(listOf(a, b)); lib.toggleLike(a); val one = lib.create("one", listOf(b, a, c)); val both = lib.create("both", listOf(a, c)); val x = song("x"); lib.addTo(both, listOf(x)); done()
        val rows = db.playlists().rows(one) + db.playlists().rows(both); val songs = saved(); val likes = liked()
        val undo = lib.replace(a, x); done(); assertEquals(listOf(b.ref, x.ref, c.ref), db.playlists().rows(one).map { it.ref }); assertEquals(listOf(c.ref, x.ref), db.playlists().rows(both).map { it.ref }); assertEquals(listOf("x"), liked()); assertEquals(listOf("x", "b"), saved())
        undo(); done(); assertEquals(rows, db.playlists().rows(one) + db.playlists().rows(both)); assertEquals(songs, saved()); assertEquals(likes, liked())
    }

    @Test fun `a name the listener gave stays when the catalog speaks again`() = runBlocking {
        val undo = lib.rename(a, "Amma's song", "Us", null); done(); lib.heard(Listen(a, 5, 60.0, 60.0, Exit.Ended, "")); done(); assertEquals("Amma's song", lib.row(a.ref)!!.title)
        undo(); done(); assertEquals("a", lib.row(a.ref)!!.title); lib.heard(Listen(a.copy(title = "A"), 6, 60.0, 60.0, Exit.Ended, "")); done(); assertEquals("A", lib.row(a.ref)!!.title)
    }
}
