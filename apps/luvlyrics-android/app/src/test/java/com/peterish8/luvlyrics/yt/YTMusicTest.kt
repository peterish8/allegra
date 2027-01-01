package com.peterish8.luvlyrics.yt

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** A search row as YouTube Music sends it. The app once read none of them, and every search for an original came back empty. */
@RunWith(RobolectricTestRunner::class)
class YTMusicTest {
    private fun column(vararg runs: String) = """{"musicResponsiveListItemFlexColumnRenderer":{"text":{"runs":[${runs.joinToString(",")}]}}}"""
    private fun run(text: String, browse: String? = null) =
        if (browse == null) """{"text":"$text"}""" else """{"text":"$text","navigationEndpoint":{"browseEndpoint":{"browseId":"$browse"}}}"""

    @Test fun `a search row becomes a song with its artists, album and length`() {
        val second = column(run("Olivia Rodrigo", "UC1"), run(" & "), run("War Child Records", "UC2"), run(" • "), run("HELP(2)", "MPREb_x"), run(" • "), run("4:09"))
        val row = """{"playlistItemData":{"videoId":"1VDc-nO9PXU"},"flexColumns":[${column(run("The Book of Love"))},$second]}"""
        val song = YTMusic.songsIn(JSONObject("""{"any":[{"musicResponsiveListItemRenderer":$row}]}""")).single()
        assertEquals("yt:1VDc-nO9PXU", song.ref)
        assertEquals("The Book of Love", song.title)
        assertEquals("Olivia Rodrigo, War Child Records", song.artist)
        assertEquals("HELP(2)", song.album)
        assertEquals("yt:MPREb_x", song.albumId)
        assertEquals(249, song.duration)
    }
}
