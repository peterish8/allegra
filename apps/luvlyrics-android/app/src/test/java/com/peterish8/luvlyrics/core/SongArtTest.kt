package com.peterish8.luvlyrics.core

import org.junit.Assert.assertEquals
import org.junit.Test

class SongArtTest {
    private fun art(url: String, size: Int) = Song("saavn:1", "Heat Waves", "Glass Animals", artwork = url).art(size)

    @Test fun `a small row asks either host for a small picture`() {
        assertEquals("https://c.saavncdn.com/761/x-150x150.jpg", art("https://c.saavncdn.com/761/x-500x500.jpg", 150))
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/a/x.jpg/200x200bb.jpg", art("https://is1-ssl.mzstatic.com/image/thumb/a/x.jpg/600x600bb.jpg", 150))
    }

    @Test fun `a page asks for a large one, whatever size was saved`() {
        assertEquals("https://c.saavncdn.com/761/x-500x500.jpg", art("https://c.saavncdn.com/761/x-150x150.jpg", 500))
        assertEquals("https://is1-ssl.mzstatic.com/image/thumb/a/x.jpg/600x600bb.jpg", art("https://is1-ssl.mzstatic.com/image/thumb/a/x.jpg/1000x1000bb.jpg", 500))
    }
}
