package com.peterish8.luvlyrics.voice

import com.peterish8.luvlyrics.taste.Mood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** What people say to Allegra, in the five ways they say it. */
class EarsTest {
    private fun hears(vararg said: String, order: Order) = said.forEach { assertEquals("“$it”", order, Ears.hear(it)) }

    @Test fun `next, in every language`() = hears("Next", "Allegra, next song", "skip this", "next please", "adutha paattu podu", "அடுத்த பாட்டு போடு", "agla gaana bajao", "अगला गाना", order = Order.Next)
    @Test fun `stopping and going on`() {
        hears("pause", "stop the music", "paattu niruthu", "நிறுத்து", "gaana band karo", "बंद करो", order = Order.Pause)
        hears("resume", "play", "தொடரு", "chalu karo", "चालू करो", order = Order.Resume)
    }
    @Test fun `a command inside a title is a title`() {
        assertEquals(Order.Play("dont stop me now"), Ears.hear("play Don't Stop Me Now"))
        assertTrue(Ears.hear("don't stop me now") is Order.Play); assertTrue(Ears.hear("next to me") is Order.Play)
    }
    @Test fun `naming a song plays it`() {
        assertEquals(Order.Play("hukum"), Ears.hear("hukum podu")); assertEquals(Order.Play("ஹுக்கும்"), Ears.hear("ஹுக்கும் போடு"))
        assertEquals(Order.Play("kesariya"), Ears.hear("kesariya bajao")); assertEquals(Order.Play("केसरिया"), Ears.hear("केसरिया बजाओ"))
        assertEquals(Order.Play("kesariya arijit singh"), Ears.hear("Allegra play Kesariya by Arijit Singh"))
    }
    @Test fun `a mood is understood with its language`() {
        assertEquals(Order.Feel(Mood.Party, "tamil"), Ears.hear("play tamil party songs")); assertEquals(Order.Feel(Mood.Calm, null), Ears.hear("play something calm"))
        assertEquals(Order.Play("sad eyes"), Ears.hear("play sad eyes"))
    }
    @Test fun `the rest`() {
        assertEquals(Order.Sleep(20), Ears.hear("stop in 20 minutes")); assertEquals(Order.Queue("hukum"), Ears.hear("add hukum to queue")); assertEquals(Order.Find("anirudh"), Ears.hear("search for anirudh"))
        assertEquals(Order.Download("hukum"), Ears.hear("download hukum")); assertEquals(Order.Open("library"), Ears.hear("open my library")); assertEquals(Order.Nothing, Ears.hear("Allegra")); assertEquals(Order.Nothing, Ears.hear("  "))
    }

    private fun song(t: String, by: String, sec: Int = 200) = com.peterish8.luvlyrics.core.Song("saavn:$t$by$sec", t, by, duration = sec)
    @Test fun `an exact title of their own comes first and an artist's name alone is no song`() {
        val own = listOf(song("Leo Das Entry", "Anirudh"), song("Leo", "Anirudh")); org.junit.Assert.assertEquals(listOf("Leo", "Leo Das Entry"), com.peterish8.luvlyrics.voice.Picks.own(own, "leo").map { it.name }); org.junit.Assert.assertEquals(emptyList<Any>(), com.peterish8.luvlyrics.voice.Picks.own(own, "anirudh"))
    }
    @Test fun `what fits leads, the same recording is offered once, and a guess is not called sure`() {
        val found = listOf(song("Other", "X"), song("Leo", "Anirudh"), song("Leo", "Anirudh", 202), song("Leo (Live)", "Anirudh", 300)); val (l, sure) = com.peterish8.luvlyrics.voice.Picks.of(emptyList(), found, "leo anirudh")
        org.junit.Assert.assertEquals(listOf("Leo", "Leo (Live)", "Other"), l.map { it.name }); org.junit.Assert.assertTrue(sure); org.junit.Assert.assertFalse(com.peterish8.luvlyrics.voice.Picks.of(emptyList(), found.take(1), "leo").second)
    }
}
