package com.peterish8.luvlyrics.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.peterish8.luvlyrics.core.Song
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], application = android.app.Application::class)
class CoverFillTest {
    private lateinit var db: Db; private val asked = ArrayList<String>(); private val copied = ArrayList<String>(); private var clock = 10L * 86_400_000; private var fails = false
    private fun song(ref: String, art: String = "", title: String = ref) = Song(ref, title, "Meera", artwork = art, stream = "/api/stream/$ref", duration = 200)
    private fun fill() = CoverFill(db, { refs -> if (fails) throw ApiProblem(0, "offline"); asked += refs; refs.filter { it != "saavn:gone" }.map { song(it, "https://x/$it-500x500.jpg") } }, { q -> asked += q; listOf(song("saavn:other", "https://x/other.jpg", "Something else"), song("saavn:match", "https://x/match.jpg", "Old one")) }, { s -> copied += s.ref; "file:///c/${s.ref}.jpg" }, { clock })
    @Before fun open() { db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), Db::class.java).allowMainThreadQueries().build() }
    @After fun close() = db.close()

    @Test fun `each song gets the picture it lacks and nothing else is touched`() = runBlocking {
        db.songs().put(listOf(SongRow.of(song("saavn:a")), SongRow.of(song("saavn:b", "https://x/b.jpg"), file = "file:///b"), SongRow.of(song("saavn:c", "https://x/c.jpg")), SongRow.of(song("saavn:d", "https://x/d.jpg"), file = "file:///d").copy(cover = "file:///covers/mine.jpg"), SongRow.of(song("file:1", title = "Old one"), file = null)))
        fill().run({ true }, 0)
        assertEquals("https://x/saavn:a-500x500.jpg", db.songs().one("saavn:a")!!.artwork); assertNull(db.songs().one("saavn:a")!!.cover)
        assertEquals("a download gets its own copy", "file:///c/saavn:b.jpg", db.songs().one("saavn:b")!!.cover); assertEquals("file:///covers/mine.jpg", db.songs().one("saavn:d")!!.cover)
        assertEquals("only the same recording counts", "https://x/match.jpg", db.songs().one("file:1")!!.artwork); assertEquals(setOf("saavn:b", "file:1"), copied.toSet())
    }
    @Test fun `a picture nobody has is asked for once a week`() = runBlocking {
        db.songs().put(listOf(SongRow.of(song("saavn:gone")))); fill().run({ true }, 0); fill().run({ true }, 0); assertEquals(1, asked.size); clock += 8L * 86_400_000; fill().run({ true }, 0); assertEquals(2, asked.size)
    }
    @Test fun `without the catalog nothing is written down`() = runBlocking {
        db.songs().put(listOf(SongRow.of(song("saavn:a")))); fails = true; fill().run({ true }, 0); fails = false; fill().run({ true }, 0); assertEquals("https://x/saavn:a-500x500.jpg", db.songs().one("saavn:a")!!.artwork)
    }
}
