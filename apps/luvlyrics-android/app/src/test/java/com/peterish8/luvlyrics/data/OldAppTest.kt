package com.peterish8.luvlyrics.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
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
}
