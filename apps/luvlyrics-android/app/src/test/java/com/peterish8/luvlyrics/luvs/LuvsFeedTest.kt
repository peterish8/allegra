package com.peterish8.luvlyrics.luvs

import com.peterish8.luvlyrics.core.Song
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LuvsFeedTest {
    private fun song(ref: String, title: String = ref, artist: String = "A", language: String? = null) = Song(ref, title, artist, stream = "/api/stream/$ref", language = language)
    private fun kept(songs: List<Song>, have: List<Song> = emptyList(), seen: Set<String> = emptySet(), hidden: Set<String> = emptySet(), languages: List<String> = emptyList(), devotional: Boolean = false) =
        keep(songs, have, seen, hidden, languages, devotional).map { it.ref }

    @Test fun oneSlowSourceDoesNotHoldUpTheFirstSongs() = runBlocking {
        val t = System.nanoTime(); val found = coroutineScope { soon(listOf(async { delay(60_000); listOf(1) }, async { delay(20); (1..9).toList() }, async { delay(60); listOf(5) }), 200) }
        assertEquals(listOf(emptyList(), (1..9).toList(), listOf(5)), found); assertTrue((System.nanoTime() - t) / 1e6 < 5_000)
        // With too little to begin with it waits for everybody.
        assertEquals(listOf(listOf(1), listOf(2)), coroutineScope { soon(listOf(async { delay(150); listOf(1) }, async { listOf(2) }), 10) })
    }

    @Test fun previewStartsAboutAThirdInAndNeverPastTheEnd() {
        assertEquals(0, previewStart(0)); assertEquals(0, previewStart(89)); assertEquals(30, previewStart(90)); assertEquals(60, previewStart(180)); assertEquals(70, previewStart(900))
        for (s in 0..1000) assertTrue(previewStart(s) <= s)
    }

    @Test fun remakesAreOutAndDevotionalOnlyComesWhenAskedFor() {
        val songs = listOf(song("1", "Vaathi (Sped Up)"), song("2", "Kesariya 8D"), song("3", "Shiva Bhajan"), song("4", "Rambo"))
        assertEquals(listOf("4"), kept(songs))
        assertEquals(listOf("3", "4"), kept(songs, devotional = true))
    }

    @Test fun hiddenRepeatedAndOtherLanguagesAreOut() {
        val songs = listOf(song("1", "One"), song("2", "Two", language = "Hindi"), song("3", "Three", language = "tamil"), song("4", "Three"), song("5", "Five"))
        assertEquals(listOf("3"), kept(songs, have = listOf(song("9", "Five")), hidden = setOf("1"), languages = listOf("tamil")))
    }

    @Test fun heardSongsReturnOnlyWhenLittleElseIsLeft() {
        val songs = (1..5).map { song("$it") }
        assertEquals(listOf("3", "4", "5"), kept(songs, seen = setOf("1", "2")))
        assertEquals(listOf("5", "1", "2", "3", "4"), kept(songs, seen = setOf("1", "2", "3", "4")))
    }

    @Test fun sameArtistIsNotHeardTwiceInARow() {
        val songs = listOf(song("1", artist = "A"), song("2", artist = "A, C"), song("3", artist = "B"))
        assertEquals(listOf("1", "3", "2"), spread(songs).map { it.ref })
        assertEquals("3", spread(songs, song("0", artist = "A")).first().ref)
        assertEquals(listOf(1, 3, 2), interleave(listOf(listOf(1, 2), listOf(3))))
    }

    @Test fun anArtistLaneTakesOnlyThatArtist() {
        assertTrue(credits("Anirudh Ravichander, Jonita", "Anirudh"))
        assertTrue(!credits("Arijit Singh", "Ari"))
    }

    @Test fun leavingAPreviewIsReadFairly() {
        assertNull(judge(0f, 100f, true)); assertEquals(Signal.QuickSkip, judge(2f, 100f, true)); assertNull(judge(2f, 100f, false))
        assertEquals(Signal.Passed, judge(20f, 100f, true)); assertEquals(Signal.Watched, judge(61f, 100f, false))
    }

    @Test fun tasteChangesWhatComesNext() {
        var taste = learn(emptyMap(), "Skipped", Signal.QuickSkip)
        taste = learn(taste, "Skipped", Signal.QuickSkip); taste = learn(taste, "Loved", Signal.Liked)
        assertEquals(setOf("skipped"), avoided(taste))
        assertEquals(listOf("3", "2", "1"), rank(listOf(song("1", artist = "Skipped"), song("2", artist = "New"), song("3", artist = "Loved")), taste).map { it.ref })
    }

    @Test fun memoryIsBoundedAndBelongsToOneListener() {
        var m = Memory("me", taste = learn(emptyMap(), "Loved", Signal.Liked))
        repeat(Memory.SEEN + 5) { m = m.saw("$it") }
        assertEquals(Memory.SEEN, m.seen.size); assertEquals("5", m.seen.first())
        assertEquals(m, Memory.of(m.json(), "me"))
        assertEquals(Memory("you"), Memory.of(m.json(), "you"))
    }

    @Test fun `without a network the downloads are the lane, hidden ones and phone files left out`() {
        val all = (1..6).map { Song("saavn:$it", "Song $it", if (it < 4) "Ann" else "Bob", stream = "/api/stream/$it", duration = 200) } + Song("local:9", "Mine", "Me", stream = "content://9")
        val lane = fromPhone(all + all[0], setOf("saavn:2"), java.util.Random(3)); assertEquals(setOf("saavn:1", "saavn:3", "saavn:4", "saavn:5", "saavn:6"), lane.map { it.ref }.toSet()); assertEquals(5, lane.size)
        assertEquals(emptyList<Song>(), fromPhone(emptyList(), emptySet()))
    }
    @Test fun `past the last song is the end, and a new one takes it away`() {
        val lane = Lane(LaneKind.ForYou, "", "For you"); lane.moveTo(0); assertEquals(false, lane.over); lane.songs = (1..2).map { Song("saavn:$it", "Song $it", "Ann", stream = "/api/stream/$it", duration = 200) }
        lane.moveTo(2); assertEquals(true, lane.over); assertEquals(1, lane.at); lane.songs += Song("saavn:3", "Song 3", "Ann", stream = "/api/stream/3", duration = 200); lane.moveTo(2); assertEquals(false, lane.over); assertEquals(2, lane.at)
    }
}
