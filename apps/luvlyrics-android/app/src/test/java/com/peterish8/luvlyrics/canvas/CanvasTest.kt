package com.peterish8.luvlyrics.canvas

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CanvasTest {
    private val w = Wanted("Copper Kite", "Mira Vale", "Night Ferry")

    @Test fun `moving covers rest while the phone saves something`() { assertEquals(Thrift.Saving.Battery, Thrift.why(true, true, true)); assertEquals(Thrift.Saving.Data, Thrift.why(false, true, true)); assertNull(Thrift.why(false, true, false)); assertNull(Thrift.why(false, false, true)) }
    @Test fun `the studio release beats a remix and a stranger is refused`() {
        val own = CanvasMatch.score(w, "Copper Kite", "Mira Vale", "Night Ferry")!!; val remix = CanvasMatch.score(w, "Copper Kite (Remix)", "Mira Vale", "Remixes")!!
        assertTrue(own > remix); assertTrue(own >= CanvasMatch.ENOUGH); assertNull(CanvasMatch.score(w, "Copper Kite", "Someone Else", "Night Ferry"))
    }
    @Test fun `another song by the same artist is not close enough`() = assertTrue(CanvasMatch.score(w.copy(album = null), "Paper Lantern", "Mira Vale", "Other")!! < CanvasMatch.ENOUGH)
    @Test fun `a joint credit still counts as the artist`() { assertTrue(CanvasMatch.sameArtist("Mira Vale, Tin Lake", "Tin Lake & Oro")); assertFalse(CanvasMatch.sameArtist("Mira Vale", "Oro")); assertFalse(CanvasMatch.sameArtist("", "Oro")) }
    @Test fun `playlists never lend their video`() { assertTrue(CanvasMatch.isCollection("Mira Vale Essentials")); assertFalse(CanvasMatch.isCollection("Night Ferry", null)) }
    @Test fun `extra words in a title are left out`() { assertEquals("Copper Kite", CanvasMatch.plain("Copper Kite (Official Video)")); assertEquals("Copper Kite", CanvasMatch.plain("Copper Kite [feat. Oro]")); assertEquals("Copper Kite (Acoustic)", CanvasMatch.plain("Copper Kite (Acoustic)")) }
    @Test fun `the square video is preferred`() {
        assertEquals("sq", CanvasMatch.video(JSONObject("""{"motionDetailTall":{"video":"tall"},"motionDetailSquare":{"video":"sq"}}"""))); assertNull(CanvasMatch.video(JSONObject("{}"))); assertNull(CanvasMatch.video(null))
    }
    @Test fun `an album id is read from its address`() { assertEquals("123", CanvasMatch.albumId("https://music.apple.com/in/album/night-ferry/123?i=9")); assertNull(CanvasMatch.albumId("https://music.apple.com/in/artist/9")) }
    @Test fun `the picture waits for light, and a dark clip still gets its turn`() {
        val dark = IntArray(384) { 0xFF000000.toInt() }; val some = dark.copyOf().also { for (i in 0 until 48) it[i] = 0xFF808080.toInt() }
        assertFalse(CanvasReveal.lit(dark)); assertTrue(CanvasReveal.lit(some)); assertFalse(CanvasReveal.lit(IntArray(0)))
        assertFalse(CanvasReveal.ready(100, true, true, 400)); assertTrue(CanvasReveal.ready(300, true, true, 400)); assertFalse(CanvasReveal.ready(1000, true, false, 2000)); assertTrue(CanvasReveal.ready(1000, true, false, 2500)); assertTrue(CanvasReveal.ready(1000, false, true, 1500))
    }
}
