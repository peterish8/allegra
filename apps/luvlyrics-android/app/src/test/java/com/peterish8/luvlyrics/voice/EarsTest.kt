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

    @Test fun `talk around a name is not part of the name`() {
        hears("I want this song Hukum", "I want to listen to Hukum", "can you please play that song Hukum for me", "Hukum, I want this song", "enakku antha Hukum paattu venum", "mujhe Hukum wala gaana sunna hai", "there is this song called Hukum", order = Order.Play("hukum"))
        assertEquals(Order.Play("brutal olivia rodrigo"), Ears.hear("I want this song called Brutal by Olivia Rodrigo")); assertEquals(Order.Play("sad eyes"), Ears.hear("play the song called Sad Eyes"))
    }
    @Test fun `a request that names nothing is not a title`() {
        hears("I want this song", "I want that song", "play this song", "can you play that song for me", "enakku indha paattu venum", "mujhe yeh gaana chahiye", order = Order.Which)
        hears("play some music", "play a song", "oru paattu podu", "koi gaana lagao", order = Order.Any)
    }
    @Test fun `a title that sounds like a request is still looked for whole`() { for (t in listOf("I Want It That Way", "Next to Me", "Give Me Love", "Please Please Please")) assertTrue(t, com.peterish8.luvlyrics.core.Words.key(t) in Ears.readings(t)) }

    private fun best(names: List<String>, vararg from: com.peterish8.luvlyrics.core.Song) = Picks.sort(Picks.near(from.toList(), names, least = 0f), names)
    @Test fun `words that were heard a little wrong find their song`() {
        val all = arrayOf(song("Kaavaalaa", "Anirudh Ravichander, Shilpa Rao"), song("Hukum - Thalaivar Alappara", "Anirudh Ravichander"), song("Blinding Lights", "The Weeknd"), song("brutal", "Olivia Rodrigo"), song("Kesariya", "Pritam, Arijit Singh"), song("Vaathi Coming", "Anirudh Ravichander"), song("Believer", "Imagine Dragons"), song("I Want It That Way", "Backstreet Boys"))
        for ((said, name) in listOf("kavala" to "Kaavaalaa", "kaa vaalaa" to "Kaavaalaa", "blinding lites" to "Blinding Lights", "brutle olivia rodrigo" to "brutal", "kesaria" to "Kesariya", "vathi coming" to "Vaathi Coming", "beliver" to "Believer")) { val names = Ears.readings("I want this song $said"); val (l, sure) = best(names, *all); assertEquals("$names", name, l.first().name); assertTrue("$names is clearly $name: ${names.map { Near.fit(l.first(), it) }}", sure) }
        assertEquals("Hukum - Thalaivar Alappara", best(listOf("hukkum"), *all).first.first().name); assertEquals("I Want It That Way", best(Ears.readings("i want it that way"), *all).first.first().name)
        // What the phone put second may be what was said.
        assertEquals("brutal", best(listOf("brew tall", "brutal"), *all).first.first().name)
    }
    @Test fun `something else altogether is not called sure`() { val (_, sure) = best(listOf("purple rain"), song("brutal", "Olivia Rodrigo"), song("Rain", "Somebody")); org.junit.Assert.assertFalse(sure) }

    private fun song(t: String, by: String, sec: Int = 200) =com.peterish8.luvlyrics.core.Song("saavn:$t$by$sec", t, by, duration = sec)
    @Test fun `an exact title of their own comes first and an artist's name alone is no song`() {
        val own = listOf(song("Leo Das Entry", "Anirudh"), song("Leo", "Anirudh")); assertEquals(listOf("Leo", "Leo Das Entry"), Picks.near(own, listOf("leo")).map { it.song.name }); assertEquals(emptyList<Any>(), Picks.near(own, listOf("anirudh")))
    }
    @Test fun `what fits leads, the same recording is offered once, and a guess is not called sure`() {
        val found = listOf(song("Other", "X"), song("Leo", "Anirudh"), song("Leo", "Anirudh", 202), song("Leo (Live)", "Anirudh", 300)); val (l, sure) = best(listOf("leo anirudh"), *found.toTypedArray())
        assertEquals(listOf("Leo", "Leo (Live)", "Other"), l.map { it.name }); assertTrue(sure); org.junit.Assert.assertFalse(best(listOf("leo"), found[0]).second)
    }
}
