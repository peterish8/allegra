package com.peterish8.luvlyrics.sight

import com.peterish8.luvlyrics.core.Album
import com.peterish8.luvlyrics.core.Song
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Finding a song from a photo of its cover: which words are its name, and whether two pictures are the same cover. */
class SightTest {
    private fun line(text: String, left: Float, top: Float, tall: Float, wide: Float = text.length * tall * .5f) = Line(text, Frame(left, top, left + wide, top + tall))
    private fun song(name: String, by: String) = Song(ref = "saavn:$name-$by", title = name, artist = by)

    /* ---------- words ---------- */
    @Test fun `the player of another app is read as title and artist`() {
        val asks = Print.asks(listOf(line("9:41", .06f, .02f, .018f), line("PLAYING FROM ALBUM", .3f, .06f, .014f), line("Blinding Lights", .07f, .66f, .034f), line("The Weeknd", .07f, .705f, .022f), line("1:12", .07f, .78f, .014f), line("3:20", .86f, .78f, .014f), line("Lyrics", .07f, .93f, .02f), line("Share", .8f, .93f, .02f)))
        assertEquals("Blinding Lights The Weeknd", asks[0]); assertTrue(asks.none { "Lyrics" in it || "PLAYING" in it || ":" in it })
    }
    @Test fun `a cover with its artist above and a title of two lines`() {
        val asks = Print.asks(listOf(line("ANIRUDH", .2f, .1f, .05f), line("KAAVAA", .2f, .5f, .14f), line("LAA", .2f, .66f, .14f), line("PARENTAL ADVISORY", .7f, .92f, .02f), line("EXPLICIT CONTENT", .7f, .95f, .02f)))
        assertTrue("$asks", asks.any { "KAAVAA LAA" in it }); assertTrue("$asks", asks.any { "ANIRUDH" in it }); assertTrue(asks.none { "ADVISORY" in it || "EXPLICIT" in it })
    }
    @Test fun `nothing to read asks for nothing`() { assertEquals(emptyList<String>(), Print.asks(emptyList())); assertEquals(emptyList<String>(), Print.asks(listOf(line("3:20", .1f, .1f, .02f), line("Shuffle", .1f, .3f, .02f), line("48%", .8f, .01f, .02f)))) }
    @Test fun `what is written round a title is taken off it`() { assertEquals("Tum Hi Ho", Print.clean("• Tum Hi Ho (Official Video)")); assertEquals("Hukum", Print.clean("— Hukum |".replace("|", "")) ) }

    /* ---------- pictures ---------- */
    /** A cover nobody has: soft fields of colour with a few hard shapes on them. */
    private fun cover(seed: Int, n: Int = 120): Pixels { val r = Random(seed); val a = IntArray(3) { r.nextInt(30, 226) }; val b = IntArray(3) { r.nextInt(30, 226) }; val slope = r.nextFloat() * 2 - 1; val px = IntArray(n * n); for (y in 0 until n) for (x in 0 until n) { val k = ((x * slope + y) / n).coerceIn(0f, 1f); px[y * n + x] = rgb(IntArray(3) { (a[it] + (b[it] - a[it]) * k).roundToInt() }) }
        repeat(5) { val c = IntArray(3) { r.nextInt(256) }; val cx = r.nextInt(n); val cy = r.nextInt(n); val s = r.nextInt(n / 8, n / 3); val round = r.nextBoolean(); for (y in maxOf(0, cy - s) until minOf(n, cy + s)) for (x in maxOf(0, cx - s) until minOf(n, cx + s)) if (!round || (x - cx) * (x - cx) + (y - cy) * (y - cy) < s * s) px[y * n + x] = rgb(c) }; return Pixels(n, n, px) }
    private fun rgb(c: IntArray) = (255 shl 24) or (c[0].coerceIn(0, 255) shl 16) or (c[1].coerceIn(0, 255) shl 8) or c[2].coerceIn(0, 255)
    /** A photo of [c] in a room: [side] wide at [x], [y], turned by [turn] degrees, in warm and weak light, with noise. */
    private fun photo(c: Pixels, x: Int, y: Int, side: Int, turn: Double = 0.0, w: Int = 200, h: Int = 260, seed: Int = 5): Pixels { val r = Random(seed); val t = Math.toRadians(turn); val px = IntArray(w * h)
        for (j in 0 until h) for (i in 0 until w) { val dx = i - (x + side / 2.0); val dy = j - (y + side / 2.0); val u = (dx * cos(t) + dy * sin(t)) / side + .5; val v = (-dx * sin(t) + dy * cos(t)) / side + .5
            val p = if (u in 0.0..0.999 && v in 0.0..0.999) c.px[(v * c.h).toInt() * c.w + (u * c.w).toInt()] else rgb(intArrayOf(60 + i / 6, 52 + j / 8, 48 + (i + j) / 14)); val n = r.nextInt(-14, 15)
            px[j * w + i] = rgb(intArrayOf((((p shr 16) and 255) * .82 + 26 + n).toInt(), (((p shr 8) and 255) * .74 + 18 + n).toInt(), ((p and 255) * .62 + 10 + n).toInt())) }; return Pixels(w, h, px) }

    @Test fun `a cover is found in a dim, warm and noisy photo, and no other cover is taken for it`() {
        val all = List(40) { Trace(cover(it)) }
        for ((k, c) in listOf(Triple(20, 40, 150), Triple(8, 60, 90), Triple(100, 150, 80)).withIndex()) { val eye = Eye(photo(cover(k), c.first, c.second, c.third)); val hits = all.map { eye.find(it) }
            assertTrue("cover $k is ${hits[k].score}", hits[k].score > Verdict.CERTAIN); val at = hits[k].at; assertEquals(c.first / 200f, at.left, .04f); assertEquals(c.second / 260f, at.top, .04f); assertEquals(c.third / 200f, at.width, .06f)
            val other = hits.filterIndexed { i, _ -> i != k }.maxOf { it.score }; assertTrue("another cover came to $other, the right one to ${hits[k].score}", other < hits[k].score - .05f) }
    }
    @Test fun `a phone held a little askew still sees it`() { for (turn in listOf(-7.0, 4.0, 7.0)) { val s = Eye(photo(cover(3), 30, 60, 140, turn)).find(Trace(cover(3))).score; assertTrue("turned by $turn it is $s", s > Verdict.SAME) } }
    @Test fun `a photo with no cover in it matches none`() { val empty = photo(cover(1), 0, 0, 0 + 1); val eye = Eye(empty); val most = (0 until 40).maxOf { eye.find(Trace(cover(it))).score }; assertTrue("$most", most < Verdict.CERTAIN) }
    @Test fun `it is quick enough to feel instant`() { val traces = List(60) { Trace(cover(it)) }; val p = photo(cover(2), 20, 40, 150); repeat(2) { Eye(p).let { e -> traces.forEach(e::find) } }; val t = System.nanoTime(); Eye(p).let { e -> traces.forEach(e::find) }; val ms = (System.nanoTime() - t) / 1e6; println("SIGHT %.0f ms for 60 covers".format(ms)); assertTrue("$ms ms", ms < 900) }

    /* ---------- both together ---------- */
    @Test fun `another artist's song of that name is never sure, the one that was read is`() {
        val asks = listOf("Blinding Lights The Weeknd", "Blinding Lights"); fun g(s: Song, cover: Float) = Guess(s, Verdict.text(s, asks), hit(cover), Verdict.credited(s, asks))
        val other = song("blinding lights", "The Ambient Home, lone girl"); val right = song("Blinding Lights", "The Weeknd")
        assertFalse(Verdict.of(listOf(g(other, .62f))).sure); val a = Verdict.of(listOf(g(other, .62f), g(right, .35f))); assertEquals(right, a.songs[0].song); assertTrue(a.sure)
    }
    @Test fun `a cover that was seen says whose song it is when only the title was read`() {
        val asks = listOf("Blinding Lights"); val other = Guess(song("blinding lights", "The Ambient Home, lone girl"), .8f, hit(.53f)); val album = Guess(song("After Hours", "The Weeknd"), .1f, hit(.87f), album = Album("1", "After Hours", "The Weeknd", "", "2020"))
        assertEquals(listOf("Blinding Lights The Weeknd"), Verdict.again(listOf(other, album), asks)); val right = song("Blinding Lights", "The Weeknd"); val told = asks + "Blinding Lights The Weeknd"
        val a = Verdict.of(listOf(other, album, Guess(right, Verdict.text(right, told), hit(.5f), Verdict.credited(right, told)))); assertEquals(right, a.songs[0].song); assertTrue(a.sure)
        assertEquals(emptyList<String>(), Verdict.again(listOf(Guess(right, 1f, hit(.8f), true)), told))
    }
    @Test fun `a title and an artist that were read come before an album whose cover fits better`() {
        val asks = listOf("Blinding Lights The Weeknd", "Blinding Lights"); val right = song("Blinding Lights", "The Weeknd"); val album = song("After Hours", "The Weeknd")
        val a = Verdict.of(listOf(Guess(album, .37f, hit(.87f), true, Album("1", "After Hours", "The Weeknd", "", "2020")), Guess(right, Verdict.text(right, asks), hit(.35f), Verdict.credited(right, asks)))); assertEquals(right, a.songs[0].song); assertTrue(a.sure)
    }
    @Test fun `a song with the picture of a compilation gets the cover that is in the photo`() {
        val right = song("Heat Waves", "Glass Animals").copy(artwork = "https://covers.test/skiing.jpg"); val album = song("Dreamland", "Glass Animals").copy(artwork = "https://covers.test/dreamland.jpg"); val other = song("Dreamland", "Somebody").copy(artwork = "https://covers.test/other.jpg")
        fun answer(seen: Song) = Verdict.of(listOf(Guess(seen, .3f, hit(.85f), true, Album("1", "Dreamland", seen.artist, "", "2020")), Guess(right, 1f, hit(.35f), true)))
        val a = answer(album); assertEquals(right.ref, a.songs[0].song.ref); assertEquals("https://covers.test/dreamland.jpg", a.songs[0].song.artwork); assertTrue(a.songs[0].cover >= Verdict.SAME); assertTrue(a.sure)
        assertEquals("another artist's album says nothing about it", "https://covers.test/skiing.jpg", answer(other).songs[0].song.artwork)
    }
    @Test fun `a second reading and single lines are asked for too`() {
        val asks = Print.asks(listOf(line("ETWOOD MAC", .4f, .2f, .054f), line("FUMOUS", .4f, .26f, .051f)), listOf(line("ETWOOD MAC", .4f, .2f, .054f), line("RUMOURS", .4f, .26f, .051f)))
        assertEquals("ETWOOD MAC FUMOUS", asks[0]); assertTrue("$asks", "RUMOURS" in asks); assertEquals(asks.size, asks.distinct().size)
    }
    @Test fun `words that were read badly on the cover do not push out the title under it`() {
        val caption = listOf(line("Heat Waves", .2f, .62f, .030f), line("Glass Animals", .2f, .655f, .022f)); val asks = Print.asks(listOf(line("RASS AIALS", .2f, .2f, .078f), line("SRSAMMD", .3f, .5f, .054f)) + caption, listOf(line("DASS ANAS", .2f, .2f, .078f), line("SRGAMAD", .3f, .5f, .054f)) + caption)
        assertTrue("$asks", "Heat Waves Glass Animals" in asks)
    }
    @Test fun `play is a button when it is small and a name when it is large`() { assertEquals(emptyList<String>(), Print.asks(listOf(line("Play", .4f, .8f, .02f)))); assertEquals(listOf("PLAY"), Print.asks(listOf(line("PLAY", .2f, .4f, .12f)))) }
    @Test fun `the sleeve of a record is its album, even when it was read badly`() {
        val asks = listOf("ETWOOD MAC RUMOURS", "RUMOURS", "ETWOOD MAC"); fun g(s: Song, cover: Float, album: Boolean = false) = Guess(s, Verdict.text(s, asks), hit(cover), Verdict.credited(s, asks), if (album) Album("1", s.title, s.artist, "", "1977") else null)
        val a = Verdict.of(listOf(g(song("Rumours", "Chinna, Manni Sandhu"), .3f), g(song("Rumours", "Fleetwood Mac"), .9f, true), g(song("Dreams", "Fleetwood Mac"), .9f)))
        assertEquals("Fleetwood Mac", a.songs[0].song.artist); assertTrue(a.songs[0].album != null); assertTrue(a.sure)
    }
    private fun hit(s: Float) = Hit(s, Frame(0f, 0f, 1f, 1f))
    @Test fun `words and cover together decide, and an album is not taken for one of its songs`() {
        val asks = listOf("Blinding Lights The Weeknd"); val right = song("Blinding Lights", "The Weeknd"); val cover = song("Blinding Lights", "Some Tribute Band")
        val a = Verdict.of(listOf(Guess(cover, Verdict.text(cover, asks), hit(.3f)), Guess(right, Verdict.text(right, asks), hit(.92f)))); assertEquals(right, a.songs[0].song); assertTrue(a.sure)
        // The words name only the album, and every song of it has that cover.
        val album = listOf("After Hours", "The Weeknd"); val l = listOf("Alone Again", "Too Late", "Hardest To Love").map { song(it, "The Weeknd") }; assertFalse(Verdict.of(l.map { Guess(it, Verdict.text(it, album), hit(.93f)) }).sure)
        assertFalse("a name that was read badly with another cover is only a guess", Verdict.of(listOf(Guess(right, .55f, hit(.4f)))).sure); assertTrue(Verdict.of(emptyList()).songs.isEmpty())
    }
}
