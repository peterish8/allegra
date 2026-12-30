package com.peterish8.luvlyrics.data

import com.peterish8.luvlyrics.core.Song
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ImportFileTest {
    private fun zip(vararg files: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> files.forEach { (name, text) -> z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray()); z.closeEntry() } }
    }.toByteArray()
    private fun refused(name: String, data: ByteArray) = try { ImportFile.read(name, data); false } catch (_: ImportFile.Refused) { true }
    private fun song(n: Int) = Song("saavn:$n", "T$n", "A", stream = "/api/stream/$n")

    @Test fun spotifyZipKeepsLikesAndPlaylistsAndSkipsEpisodes() {
        val b = ImportFile.read("my_spotify_data.zip", zip(
            "Spotify Account Data/YourLibrary.json" to """{"tracks":[{"artistName":"A;B","albumName":"X","trackName":" Song "},{"trackName":"No artist"}]}""",
            "Spotify Account Data/Playlist1.json" to """{"playlists":[{"name":"Road","items":[{"track":{"trackName":"Song","artistName":"A, B","duration_ms":200000}},{"track":null,"episode":{"name":"pod"}}]}]}""",
            "Spotify Account Data/Userdata.json" to "{}",
        ))
        assertEquals(listOf(ImportFile.Track("Song", "A, B", "X")), b.liked)
        assertEquals("spotify-export:spotify account data/playlist1.json:0", b.playlists.single().sourceId)
        assertEquals(200.0, b.playlists.single().tracks.single().seconds!!, 0.0)
        assertEquals(2, b.skipped)
        // The same song in both places is asked about once.
        assertEquals(1, ImportFile.chosen(b, true, setOf(b.playlists.single().identity)).size)
    }

    @Test fun csvReadsQuotesMillisecondsAndSkipsBrokenRows() {
        val b = ImportFile.csv("\uFEFFTrack Name,Artist Name(s),Duration (ms)\r\n\"Hello, \"\"you\"\"\",Adele,295000\r\nbad\"row,x,1\r\n,nobody,1\r\n")
        assertEquals(listOf(ImportFile.Track("Hello, \"you\"", "Adele", null, 295.0)), b.liked)
        assertEquals(2, b.skipped)
    }

    @Test fun refusesWhatItCannotRead() {
        assertTrue(refused("notes.txt", "a".toByteArray()))
        assertTrue(refused("x.zip", "not a zip at all, only text".toByteArray()))
        assertTrue(refused("x.json", "hello".toByteArray()))
        val good = zip("YourLibrary.json" to """{"tracks":[{"trackName":"a","artistName":"b"}]}""")
        assertTrue(refused("x.zip", good.copyOf(good.size - 10)))
        assertTrue(refused("x.zip", zip("YourLibrary.json" to " ".repeat((5 shl 20) + 1))))
        assertTrue(refused("x.zip", zip("other.bin" to " ".repeat((30 shl 20) + 1))))
    }

    @Test fun `a table is read however it was written down and whatever it is called`() {
        val table = "Title,Artist\nமலரே,விஜய்\nCafé,Beyoncé\n"; val want = listOf(ImportFile.Track("மலரே", "விஜய்"), ImportFile.Track("Café", "Beyoncé"))
        for ((how, data) in listOf("utf-8" to table.toByteArray(), "with a mark" to "\uFEFF$table".toByteArray(), "two bytes" to "\uFEFF$table".toByteArray(Charsets.UTF_16LE), "two bytes the other way" to "\uFEFF$table".toByteArray(Charsets.UTF_16BE), "two bytes, no mark" to table.toByteArray(Charsets.UTF_16LE)))
            for (name in listOf("songs.csv", "songs.txt", "songs")) assertEquals("$how, $name", want, ImportFile.read(name, data).liked)
        assertEquals("Café", ImportFile.read("old.csv", "Title;Artist\r\nCafé;Beyoncé\r\n".toByteArray(charset("windows-1252"))).liked.single().title)
        assertEquals("A, b", ImportFile.read("tab.csv", "Name\tArtist\nA, b\tC".toByteArray()).liked.single().title)
        val json = """{"tracks":[{"trackName":"a","artistName":"b"}]}""".toByteArray(); assertEquals(1, ImportFile.read("YourLibrary (1)", json).liked.size); assertEquals(1, ImportFile.read("YourLibrary.csv", zip("YourLibrary.json" to String(json))).liked.size)
    }
    @Test fun `a file made to break it is only refused`() {
        for (deep in listOf("[".repeat(200_000), "{\"a\":".repeat(100_000), "{\"tracks\":" + "[".repeat(50_000) + "]".repeat(50_000) + "}")) { assertTrue(refused("x.json", deep.toByteArray())); assertTrue(refused("x.zip", zip("YourLibrary.json" to deep))) }
        assertTrue(refused("many.zip", zip(*(0..260).map { "f$it.txt" to "x" }.toTypedArray())))
        // Names that climb out of a folder are only names: nothing is ever written to a path.
        assertEquals(1, ImportFile.read("x.zip", zip("../../../../data/YourLibrary.json" to """{"tracks":[{"trackName":"a","artistName":"b"}]}""")).liked.size)
        for (junk in listOf(ByteArray(0), ByteArray(1), ByteArray(4_000), ByteArray(4_000) { (it * 31).toByte() }, byteArrayOf(0x50, 0x4b, 3, 4), byteArrayOf(-1, -2), "\"".repeat(9_999).toByteArray(), ",".repeat(9_999).toByteArray())) for (name in listOf("x.csv", "x.json", "x.zip", "x", "")) assertTrue(name + junk.size, refused(name, junk))
        assertEquals("a cell without end is cut", 200, ImportFile.read("x.csv", ("Title,Artist\n" + "a".repeat(400_000) + ",b").toByteArray()).liked.single().title.length)
    }

    @Test fun identityAndPlaylistIdsMatchTheWebsite() {
        assertEquals(ImportFile.key("Badass (From \"Leo\")", "Anirudh & B"), ImportFile.key("badass", "b, ANIRUDH"))
        assertFalse(ImportFile.key("Song (Live)", "A") == ImportFile.key("Song", "A"))
        // sha256("csv:Road") begins with these.
        val hex = java.security.MessageDigest.getInstance("SHA-256").digest("csv:Road".toByteArray()).joinToString("") { "%02x".format(it) }
        assertEquals("import-" + hex.take(12), ImportFile.playlistId("csv", "Road", null))
    }

    @Test fun matchingBatchesRetriesAndAcceptsOnlyExact() = runBlocking {
        val tracks = (0 until 60).associate { "k$it" to ImportFile.Track("T$it", "A") }
        val sizes = ArrayList<Int>(); val results = HashMap<String, ImportFile.Match>(); var limited = true
        val ok = ImportFile.match(tracks.keys.toList(), tracks, { batch ->
            if (limited) { limited = false; throw ApiProblem(429, "slow") }
            sizes += batch.size
            batch.mapIndexed { i, t ->
                val n = t.title.drop(1).toInt()
                ImportFile.Reply(i, song(n).takeIf { n != 2 }, if (n == 1) "close" else "exact", retryable = n == 3 && batch.size > 1)
            }
        }, { results.putAll(it) }, {})
        assertTrue(ok)
        assertEquals(listOf(50, 1, 10), sizes)
        assertTrue(results.getValue("k0").accepted)
        assertTrue(results.getValue("k1").close && !results.getValue("k1").accepted)
        assertEquals(null, results.getValue("k2").song)
        assertFalse(results.getValue("k3").retryable)
    }

    @Test fun matchingPausesWhenTheServerCannotBeReached() = runBlocking {
        val tracks = mapOf("k" to ImportFile.Track("T", "A"))
        assertFalse(ImportFile.match(listOf("k"), tracks, { throw ApiProblem(0, "offline") }, {}, {}))
    }

    @Test fun replyAndSavedJobRoundTrip() {
        val replies = ImportFile.replies(JSONObject("""{"results":[{"index":0,"song":{"ref":"saavn:9","title":"T","artist":"A","artwork":"","duration":10},"confidence":"exact"},{"index":1,"song":null,"confidence":"none"}]}"""))
        assertEquals("/api/stream/9", replies[0].song!!.stream)
        assertEquals(null, replies[1].song)
        val results = mapOf("k" to ImportFile.Match(replies[0].song, false, true))
        assertEquals(results, ImportFile.resultsOf(ImportFile.json(results)))
        val bundle = ImportFile.Bundle("csv", listOf(ImportFile.Track("T", "A", "B", 1.5)), skipped = 2)
        assertEquals(bundle, ImportFile.bundleOf(ImportFile.json(bundle)))
    }

    @Test fun crateTakesOnlyWhatWasAccepted() {
        val b = ImportFile.Bundle("csv", listOf(ImportFile.Track("T1", "A"), ImportFile.Track("T2", "A")), listOf(ImportFile.Listed("Road", null, listOf(ImportFile.Track("T1", "A"), ImportFile.Track("T1", "A")))))
        val results = mapOf(ImportFile.key("T1", "A") to ImportFile.Match(song(1), false, true), ImportFile.key("T2", "A") to ImportFile.Match(song(2), true, false))
        val crate = ImportFile.crate(b, true, setOf("Road"), results, 10_000)
        assertEquals(listOf("saavn:1"), crate.songs.map { it.ref })
        assertEquals(listOf("saavn:1" to 10_000L), crate.likes)
        assertEquals(listOf("saavn:1"), crate.lists.single().refs)
        assertEquals(ImportFile.playlistId("csv", "Road", null), crate.lists.single().id)
    }
}
