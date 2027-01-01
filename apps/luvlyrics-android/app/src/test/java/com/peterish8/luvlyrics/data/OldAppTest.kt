package com.peterish8.luvlyrics.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** A small copy of the old app's data, and what arrives from it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class OldAppTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val scope = CoroutineScope(Dispatchers.Default)
    private lateinit var db: Db
    private lateinit var library: Library
    private lateinit var originals: List<File>

    @Before fun makeOldData() {
        db = Room.inMemoryDatabaseBuilder(context, Db::class.java).allowMainThreadQueries().build()
        library = Library(db, scope, "")
        val audio = File(context.filesDir, "music/a1/audio.mp3").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(40_000) { 1 }) }
        val old = File(context.filesDir, "SQLite/lyricflow.db").apply { parentFile!!.mkdirs(); delete() }
        SQLiteDatabase.openOrCreateDatabase(old, null).use { d ->
            listOf(
                "CREATE TABLE songs (id TEXT PRIMARY KEY, title TEXT, artist TEXT, album TEXT, duration INTEGER, date_created TEXT, date_modified TEXT, cover_image_uri TEXT, audio_uri TEXT, is_liked INTEGER, is_hidden INTEGER, origin_id TEXT, cover_remote_uri TEXT, playlist_only INTEGER)",
                "INSERT INTO songs VALUES ('a1','Downloaded','One',NULL,200,'2026-01-02T00:00:00.000Z','2026-01-02T00:00:00.000Z',NULL,'file://${audio.absolutePath}',1,0,'saavn:s1',NULL,0)",
                "INSERT INTO songs VALUES ('a2','Own file','Two',NULL,100,'2026-01-01T00:00:00.000Z','2026-01-01T00:00:00.000Z',NULL,'file:///gone.mp3',0,0,NULL,NULL,0)",
                "CREATE TABLE lyrics (id INTEGER PRIMARY KEY, song_id TEXT, timestamp INTEGER, text TEXT, line_order INTEGER)",
                "INSERT INTO lyrics VALUES (1,'a1',1,'first',0)", "INSERT INTO lyrics VALUES (2,'a1',5,'second',1)",
                "CREATE TABLE playlists (id TEXT PRIMARY KEY, name TEXT, description TEXT, cover_image_uri TEXT, is_default INTEGER, sort_order INTEGER, date_created TEXT, date_modified TEXT)",
                "INSERT INTO playlists VALUES ('default_liked','Liked Songs',NULL,NULL,1,-1,'2026-01-01 00:00:00','2026-01-01 00:00:00')",
                "INSERT INTO playlists VALUES ('p1','Road',NULL,NULL,0,0,'2026-01-03T00:00:00.000Z','2026-01-03T00:00:00.000Z')",
                "CREATE TABLE playlist_songs (playlist_id TEXT, song_id TEXT, added_at TEXT, sort_order INTEGER)",
                "INSERT INTO playlist_songs VALUES ('p1','a1','2026-01-03T00:00:00.000Z',0)", "INSERT INTO playlist_songs VALUES ('p1','a2','2026-01-03T00:00:00.000Z',1)",
                "CREATE TABLE playlist_online_songs (playlist_id TEXT, ref TEXT, title TEXT, artist TEXT, album TEXT, artwork TEXT, duration REAL, added_at INTEGER)",
                "INSERT INTO playlist_online_songs VALUES ('p1','gaana:g1','Online','Three',NULL,'',90,5)",
                "CREATE TABLE playlist_item_order (playlist_id TEXT, song_id TEXT, position INTEGER)",
                "INSERT INTO playlist_item_order VALUES ('p1','stream:gaana:g1',0)", "INSERT INTO playlist_item_order VALUES ('p1','a2',1)", "INSERT INTO playlist_item_order VALUES ('p1','a1',2)",
                "CREATE TABLE listen_log (id INTEGER PRIMARY KEY, song_key TEXT, song_id TEXT, ref TEXT, title TEXT, artist TEXT, album TEXT, artwork TEXT, duration_sec REAL, started_at INTEGER, heard_sec REAL, exit TEXT)",
                "INSERT INTO listen_log VALUES (1,'k','a1',NULL,'Downloaded','One',NULL,NULL,200,${System.currentTimeMillis()},60,'ended')",
                // liked_online_songs is left out: an older version never made it.
            ).forEach(d::execSQL)
        }
        val storage = context.getDatabasePath("RKStorage").apply { parentFile!!.mkdirs(); delete() }
        SQLiteDatabase.openOrCreateDatabase(storage, null).use { d ->
            d.execSQL("CREATE TABLE catalystLocalStorage (key TEXT PRIMARY KEY, value TEXT)")
            fun put(k: String, v: String) = d.execSQL("INSERT INTO catalystLocalStorage VALUES (?, ?)", arrayOf(k, v))
            put("lyricflow-settings", """{"state":{"lyricsSize":30,"lyricsDelay":0.5},"version":7}""")
            put("luvlyrics-search-history", """{"state":{"recent":["leo songs"]},"version":0}""")
            put("luvlyrics-followed-artists", """{"state":{"artists":[{"browseId":"x","name":"One","followedAt":1}]},"version":0}""")
            put("@reels_preferences", """{"preferredLanguages":[{"language":"Tamil","weight":50},{"language":"Hindi","weight":0}]}""")
        }
        originals = listOf(old, storage, audio)
    }

    @After fun close() { scope.cancel(); db.close() }

    @Test fun `somebody who already updated still gets the old Stream history, once`() = runBlocking {
        context.getSharedPreferences("oldapp", Context.MODE_PRIVATE).edit().clear().putBoolean("done", true).commit()
        SQLiteDatabase.openDatabase(context.getDatabasePath("RKStorage").path, null, SQLiteDatabase.OPEN_READWRITE).use { d ->
            d.execSQL("INSERT INTO catalystLocalStorage VALUES (?, ?)", arrayOf("luvlyrics-stream-history", """{"state":{"plays":[{"song":{"id":"s9","source":"Saavn","title":"Streamed","artist":"Nine","highResArt":"","duration":120},"playedAt":1000,"plays":2},{"song":{"id":"w","source":"Wynk","title":"No"},"playedAt":900,"plays":1}]},"version":0}"""))
        }
        val old = OldApp(context, library, Settings(context))
        old.bringStreamed(); old.bringStreamed()
        assertEquals(listOf("saavn:s9"), db.history().recent("", 6).first().map { it.ref })
        assertEquals(1, db.history().plays("", 0).size)
    }

    @Test fun bringsEverythingOnceAndLeavesTheOldFilesAlone() = runBlocking {
        val before = originals.map { it.readBytes() }
        val settings = Settings(context); val old = OldApp(context, library, settings)
        assertTrue(old.waiting)

        val first = old.bring()
        assertNull(first.problem)
        assertEquals(3, first.songs); assertEquals(1, first.likes); assertEquals(1, first.playlists)
        assertFalse(old.waiting)

        val crate = library.pack()
        assertEquals(listOf("saavn:s1"), crate.likes.map { it.first })
        assertEquals(listOf("gaana:g1", "file:a2", "saavn:s1"), crate.lists.single().refs)
        assertEquals(1, crate.plays.size)
        assertEquals(listOf("leo songs"), crate.searches.map { it.text })
        assertEquals(listOf("One"), crate.follows.map { it.name })
        val words = crate.lyrics.single(); assertEquals("saavn:s1", words.ref); assertEquals(500, words.shiftMs)
        val downloaded = library.row("saavn:s1")!!
        assertNotNull(downloaded.file); assertEquals(40_000L, downloaded.bytes)
        assertNull(library.row("file:a2")!!.file)
        assertEquals(30, settings.lyricSize); assertEquals(listOf("tamil"), settings.languages)

        // Run again, as after a failure: nothing is added twice.
        context.getSharedPreferences("oldapp", Context.MODE_PRIVATE).edit().clear().commit()
        assertNull(old.bring().problem)
        val again = library.pack()
        assertEquals(crate.songs.size, again.songs.size); assertEquals(crate.likes, again.likes)
        assertEquals(crate.lists.single().refs, again.lists.single().refs); assertEquals(1, again.plays.size)

        originals.forEachIndexed { i, f -> assertArrayEquals(f.name, before[i], f.readBytes()) }
    }

    /* ---------- a rehearsal with a library of the size people have ---------- */

    private val n = 1_200
    private fun old(run: (SQLiteDatabase) -> Unit) = SQLiteDatabase.openDatabase(File(context.filesDir, "SQLite/lyricflow.db").path, null, SQLiteDatabase.OPEN_READWRITE).use { d -> d.beginTransaction(); run(d); d.setTransactionSuccessful(); d.endTransaction() }
    private fun store(state: String) = SQLiteDatabase.openDatabase(context.getDatabasePath("RKStorage").path, null, SQLiteDatabase.OPEN_READWRITE).use { it.execSQL("UPDATE catalystLocalStorage SET value = ? WHERE key = 'lyricflow-settings'", arrayOf("""{"state":$state,"version":8}""")) }
    /** [n] songs, every third liked, twenty playlists each in an order of its own, and 3,000 plays. */
    private fun fill() = old { d ->
        for (i in 0 until n) d.execSQL("INSERT INTO songs VALUES (?, ?, 'Artist ${i % 40}', NULL, 180, '2026-01-02T00:00:00.000Z', '2026-01-02T00:00:00.000Z', NULL, 'https://old.test/$i.mp3', ${if (i % 3 == 0) 1 else 0}, 0, 'saavn:big$i', NULL, 0)", arrayOf("b$i", "பாட்டு $i 'quoted' 🎵"))
        for (p in 0 until 20) {
            d.execSQL("INSERT INTO playlists VALUES ('big$p','List $p',NULL,NULL,0,$p,'2026-01-03T00:00:00.000Z','2026-01-03T00:00:00.000Z')")
            order(p).forEachIndexed { at, i -> d.execSQL("INSERT INTO playlist_songs VALUES ('big$p','b$i','2026-01-03T00:00:00.000Z',$at)") }
        }
        for (i in 0 until 3_000) d.execSQL("INSERT INTO listen_log VALUES (${i + 10},'k','b${i % n}',NULL,'x','y',NULL,NULL,180,${1_700_000_000_000 + i * 200_000L},100,'ended')")
    }
    private fun order(p: Int) = (0 until 60).map { (it * 37 + p * 11) % n }.distinct()
    private fun whole(c: Crate) {
        assertEquals(n + 3, c.songs.size); assertEquals("no song twice", n + 3, c.songs.distinctBy { it.ref }.size)
        assertEquals((0 until n step 3).map { "saavn:big$it" }.toSet() + "saavn:s1", c.likes.map { it.first }.toSet()); assertEquals(n / 3 + 1, c.likes.size)
        assertEquals(21, c.lists.size); for (p in 0 until 20) assertEquals("the order of list $p", order(p).map { "saavn:big$it" }, c.lists.single { it.id == "big$p" }.refs)
        assertEquals(3_001, c.plays.size); assertEquals("பாட்டு 7 'quoted' 🎵", c.songs.single { it.ref == "saavn:big7" }.title)
    }

    @Test fun `stopped at any step it leaves nothing half done, and the next time brings everything once`() = runBlocking {
        fill(); val old = OldApp(context, library, Settings(context)); val sql = db.openHelper.writableDatabase; db.songs().one("x")
        for (table in listOf("songs", "likes", "playlists", "playlist_songs", "plays", "searches", "follows", "lyrics")) {
            // The write that fails stands for the phone running out of room, or the app being ended there.
            sql.execSQL("CREATE TRIGGER stop BEFORE INSERT ON $table BEGIN SELECT RAISE(ABORT, 'ended'); END")
            assertNotNull(table, old.bring().problem); assertTrue("asked for again after $table", old.waiting)
            val c = library.pack(); assertEquals("nothing of it stays, stopped at $table", 0, c.songs.size + c.likes.size + c.lists.size + c.plays.size + c.searches.size + c.follows.size)
            sql.execSQL("DROP TRIGGER stop")
        }
        assertNull(old.bring().problem); whole(library.pack()); assertFalse(old.waiting)
        // Ended after the library arrived and before that was written down: it all comes a second time.
        repeat(2) { context.getSharedPreferences("oldapp", Context.MODE_PRIVATE).edit().clear().commit(); assertTrue(old.waiting); assertNull(old.bring().problem); whole(library.pack()) }
    }
    @Test fun `what the listener has made here since is not touched by a second try`() = runBlocking {
        fill(); val old = OldApp(context, library, Settings(context)); assertNull(old.bring().problem)
        db.openHelper.writableDatabase.execSQL("UPDATE playlists SET name = 'Renamed here' WHERE id = 'big3'"); db.songs().unlike("", "saavn:big9")
        context.getSharedPreferences("oldapp", Context.MODE_PRIVATE).edit().clear().commit(); old.bring()
        val c = library.pack(); assertEquals("Renamed here", c.lists.single { it.id == "big3" }.name); assertEquals(21, c.lists.size); assertEquals(n + 3, c.songs.size)
    }
    @Test fun `the queue comes back at its song and second, without what can no longer be played`() = runBlocking {
        val q = File(context.filesDir, "native-queue.json"); val settings = Settings(context); var left: OldApp.Left? = null
        fun again() { context.getSharedPreferences("oldapp", Context.MODE_PRIVATE).edit().clear().commit(); left = null; runBlocking { assertNull(OldApp(context, library, settings).bring { left = it }.problem) } }
        q.writeText("""{"v":1,"tag":"library#7","index":2,"positionMs":61500,"shuffle":true,"repeat":"all","items":[{"id":"a1","uri":"file:///x"},{"id":"gone","uri":"https://cdn.test/expired"},{"id":"stream:gaana:g1","uri":"https://cdn.test/1"},{"id":"stream:saavn:new","uri":"https://cdn.test/2","title":"Never kept","artist":"Four","artworkUri":"https://c.test/a.jpg","durationSec":"201"}]}""")
        again(); assertEquals(listOf("saavn:s1", "gaana:g1", "saavn:new"), left!!.songs.map { it.ref }); assertEquals(1, left!!.at); assertEquals(61.5f, left!!.second, .01f)
        assertTrue("the download is played from the phone", left!!.songs[0].stream.startsWith("file://" + File("/").absolutePath.take(1))); assertEquals("Never kept", left!!.songs[2].title); assertEquals(201, left!!.songs[2].duration)
        // The song itself is gone: the next one, from its start.
        q.writeText(q.readText().replace("\"index\":2", "\"index\":1")); again(); assertEquals(0f, left!!.second, 0f)
        for (bad in listOf("", "{", "[]", """{"v":2,"items":[{"id":"a1"}]}""", """{"v":1,"items":[]}""", """{"v":1,"index":-9,"items":"no"}""", "PK\u0003\u0004".repeat(2_000_000))) { q.writeText(bad); again(); assertNull(left) }
        q.delete(); again(); assertNull(left)
    }
    @Test fun `only choices the listener had changed come along, and only the old caches are cleared`() = runBlocking {
        val caches = listOf("stream-cache", "luvs-http").map { File(context.cacheDir, "$it/1.exo").apply { parentFile!!.mkdirs(); writeText("x") } }; val other = File(context.cacheDir, "songs/1.exo").apply { parentFile!!.mkdirs(); writeText("x") }
        store("""{"autoScrollPlainLyrics":true,"keepScreenOn":true,"autoQueueRefill":true,"hapticsEnabled":true,"canvasEnabled":true,"reduceEffects":"auto","libraryStartTab":"Songs","streamCacheLimitMb":"512","widgetPinnedPlaylistIds":[]}""")
        val settings = Settings(context); val before = settings.json().toString(); val old = OldApp(context, library, settings)
        assertNull(old.bring().problem); val now = settings.json().put("languages", ""); assertEquals(org.json.JSONObject(before).put("languages", "").toString(), now.toString())
        assertTrue(caches.none { it.exists() }); assertTrue(other.exists())

        store("""{"autoScrollPlainLyrics":false,"keepScreenOn":false,"autoQueueRefill":false,"hapticsEnabled":false,"canvasEnabled":false,"listeningStats":false,"reduceEffects":"on","libraryStartTab":"Artists","streamCacheLimitMb":"2048","widgetPinnedPlaylistIds":["p1"],"libraryHoldPlaylistId":"p1","downloadDirectoryUri":"content://nobody/allowed/this"}""")
        context.getSharedPreferences("oldapp", Context.MODE_PRIVATE).edit().clear().commit(); assertNull(old.bring().problem)
        settings.run { assertFalse(plainScroll || stayOn || autoplay || haptics || canvas || learning); assertTrue(lessMotion); assertEquals("Artists", libraryShelf); assertEquals(3000, cacheMb); assertEquals(listOf("p1"), pinned); assertEquals("p1", holdPlaylist); assertNull(folder) }
    }
    @Test fun `a damaged database says so, is left as it was, and can be tried again`() = runBlocking {
        val file = File(context.filesDir, "SQLite/lyricflow.db"); val good = file.readBytes(); val old = OldApp(context, library, Settings(context))
        for (bad in listOf(ByteArray(0), "not a database".toByteArray(), good.copyOf(good.size / 3), ByteArray(100_000) { 7 })) { file.writeBytes(bad); assertNotNull(old.bring().problem); assertTrue(old.waiting); assertArrayEquals(bad, file.readBytes()); assertEquals(0, library.pack().songs.size) }
        file.writeBytes(good); assertNull(old.bring().problem); assertEquals(3, library.pack().songs.size)
    }
}
