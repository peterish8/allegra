package com.peterish8.luvlyrics.share

import com.peterish8.luvlyrics.core.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Links come from anywhere: a chat, a web page, a printed code. Only what is ours and well formed opens anything. */
class LinksTest {
    private fun of(url: String) = Links.parse(url)

    @Test fun `a link opens the player on the side it names`() {
        for (scheme in listOf("lyricflow", "luvnext", "LYRICFLOW")) {
            assertEquals(Target.Player(), of("$scheme://player")); assertEquals(Target.Player("lyrics"), of("$scheme://player?lyrics=1"))
            for (s in listOf("menu", "together", "queue", "timer", "devices")) assertEquals(Target.Player(s), of("$scheme://player?sheet=$s&instant=1"))
        }
        assertEquals("a side it does not have", Target.Player(), of("lyricflow://player?sheet=../../secret")); assertEquals(Target.Player("queue"), of("luvnext://player/?sheet=QUEUE"))
    }
    @Test fun `a link plays a song by its name, with its words if it asks`() {
        assertEquals(Target.Play("why this kolaveri"), of("lyricflow://play?q=why%20this+kolaveri")); assertEquals(Target.Play("மலரே", true), of("luvnext://play?q=%E0%AE%AE%E0%AE%B2%E0%AE%B0%E0%AF%87&lyrics=1"))
        assertNull(of("lyricflow://play?q=%20%20")); assertNull(of("lyricflow://play")); assertEquals(200, (of("lyricflow://play?q=" + "a".repeat(9_000)) as Target.Play).query.length)
    }
    @Test fun `invites, songs and lists of the website open here`() {
        assertEquals(Target.Blend("Ab_c-9"), of("https://allegravibe.vercel.app/blend/join/Ab_c-9?x=1#y")); assertEquals(Target.Room("LUV42K"), of("https://allegra.music/luvlink/join/LUV42K")); assertEquals(Target.Echo("ABCD"), of("lyricflow://together?code=ABCD"))
        assertEquals(Target.List("abcdef23"), of("https://www.allegravibe.vercel.app/shared/ABCDEF23"))
        val s = Song("saavn:aB_1", "பாடல் & Co?", "A/B"); assertEquals(Target.OneSong(s.ref, s.name, s.artist), of(Links.song(s)))
        assertEquals(Target.OneSong(null, "Only here", "Me"), of(Links.song(Song("local:7", "Only here", "Me"))))
        assertEquals(Target.OneSong("yt:dQw4w9WgXcQ", "Never", "Rick"), of(Links.song(Song("yt:dQw4w9WgXcQ", "Never", "Rick"))))
    }
    @Test fun `anything else opens nothing`() {
        for (url in listOf("", "   ", "javascript:alert(1)", "file:///data/data/x/databases/luv.db", "content://com.other/1", "intent://open/library#Intent;end", "https://allegravibe.vercel.app.evil.test/song/saavn/1", "https://evil.test/allegravibe.vercel.app/song/saavn/1",
            "https://allegravibe.vercel.app@evil.test/song/saavn/1", "https://allegravibe.vercel.app/song/saavn/..%2f..%2fadmin", "https://allegravibe.vercel.app/song/other/1", "https://allegravibe.vercel.app/shared/%ZZ", "https://allegravibe.vercel.app/shared/${"a".repeat(500)}",
            "https://allegravibe.vercel.app/blend/join/${"a".repeat(65)}", "https://allegravibe.vercel.app/blend/join/a%20b%3Cscript%3E", "https://allegravibe.vercel.app/api/me/delete", "https://allegravibe.vercel.app", "lyricflow://", "lyricflow://style?fps=1", "lyricflow://diagnose", "luvnext://blend/join?code=", "x".repeat(100_000)))
            assertNull(url.take(80), of(url))
    }
}
