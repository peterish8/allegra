package com.peterish8.luvlyrics.live

import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.data.SongRow
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The cover another device is sent. A download shows its own file here, which no other device can open. */
@RunWith(RobolectricTestRunner::class)
class CoverTravelTest {
    private val cover = "https://c.saavncdn.com/1/a-500x500.jpg"
    private fun sent(s: Song) = s.snapshot().getString("artwork")

    @Test fun aDownloadedSongSendsItsWebCover() {
        val s = SongRow("saavn:1", "T", "A", null, null, cover, "", 200, null, file = "file:///d/a.m4a", cover = "file:///d/a.jpg").song()
        assertEquals("file:///d/a.jpg", s.artwork)
        assertEquals(cover, sent(s))
        assertEquals("still there after the queue is saved", cover, sent(Song.restore(s.json())!!))
        assertEquals("and after the song is written back", cover, SongRow.of(s).artwork)
    }

    @Test fun anOldPlainLinkIsSentSecure() = assertEquals(cover, sent(Song("saavn:1", "T", "A", artwork = cover.replace("https", "http"))))

    @Test fun aLinkOtherDevicesShouldNotGetIsLeftOut() {
        for (bad in listOf("https://me:pw@host/a.jpg", "https://host/a b.jpg", "https://host/" + "a".repeat(2048)))
            assertEquals("", sent(Song("saavn:1", "T", "A", artwork = bad)))
        assertEquals("HTTPS://host/a.jpg", sent(Song("saavn:1", "T", "A", artwork = "HTTPS://host/a.jpg")))
    }

    @Test fun aSongThatArrivedBlankWearsTheCoverFoundForIt() {
        val blank = Song("saavn:1", "T", "A"); val has = Song("saavn:2", "U", "A", artwork = cover)
        val n = Now(blank, listOf(has, blank)).dressed(mapOf("saavn:1" to "https://x/a.jpg", "saavn:2" to "https://x/b.jpg"))
        assertEquals("https://x/a.jpg", n.song?.artwork)
        assertEquals(listOf(cover, "https://x/a.jpg"), n.queue.map { it.artwork })
    }

    @Test fun aFileWithNoWebCoverSendsNothing() = assertEquals("", sent(Song("saavn:1", "T", "A", artwork = "file:///d/a.jpg")))
}
