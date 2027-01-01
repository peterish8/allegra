package com.peterish8.luvlyrics.social

import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.restore.SafeFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HomeCupsTest {
    @get:Rule val dir = TemporaryFolder()
    private fun songs(n: Int) = (1..n).map { Song("saavn:$it", "Song $it", "Singer $it", artwork = "", stream = "js:$it?q=Song+$it+Singer+$it", duration = 200) }
    private fun cup(n: Int) = Kept("home:x", "Mine", songs(n))
    private fun number(e: Entrant) = e.song.ref.substringAfter(':').toInt()
    /** Plays to the end; the lower number always wins. */
    private fun played(n: Int): Cup { var k = cup(n); while (true) { val b = k.cup().current ?: return k.cup(); k = k.copy(picks = k.picks + (b.id to b.sides.minBy(::number).id)) } }

    @Test fun `eight songs make seven battles and one for third place`() {
        val c = played(8); assertTrue(c.done); assertEquals(8, c.votes); assertEquals(8, c.total); assertEquals(3, c.rounds)
        assertEquals(listOf("Quarter-finals", "Quarter-finals", "Quarter-finals", "Quarter-finals", "Semi-finals", "Semi-finals", "Third-place battle", "Final"), c.battles.map { it.round })
        assertEquals(listOf(1, 5, 3), c.podium.map(::number))
    }
    @Test fun `the order is who went further, then who lost to the better song`() { assertEquals(listOf(1, 5, 3, 7, 2, 6, 4, 8), Bracket.ranked(played(8)).map(::number)); assertEquals((1..64).toSet(), Bracket.ranked(played(64)).map(::number).toSet()) }
    @Test fun `the winner knows whom it beat`() { val c = played(8); assertEquals(listOf(2, 3, 5), Bracket.beaten(c, c.podium[0]).map(::number)) }
    @Test fun `an unfinished Cup has no order`() { assertEquals(emptyList<Entrant>(), Bracket.ranked(cup(8).cup())) }

    @Test fun `a pick shown before the server answers is what the server will say`() {
        var k = cup(16); var shown = k.cup()
        while (true) { val b = shown.current ?: break; val w = b.sides[1]; k = k.copy(picks = k.picks + (b.id to w.id)); shown = Bracket.after(shown, b, w); assertEquals(k.cup(), shown) }
        assertTrue(shown.done)
    }
    @Test fun `the third place battle does not name the final`() { var c = cup(8).cup(); repeat(7) { c = Bracket.after(c, c.current!!, c.current!!.sides[0]) }; assertEquals("Final", c.current!!.round) }

    @Test fun `the same song twice is one song`() { val a = songs(8); val copy = a[0].copy(ref = "gaana:9", title = "Song 1 (From \"A Film\")"); assertEquals(8, Bracket.fit(a + copy + a).size) }
    @Test fun `sizes follow how many songs there are`() { assertEquals(emptyList<Int>(), Bracket.sizes(7)); assertEquals(listOf(8, 16), Bracket.sizes(20)); assertEquals(listOf(8, 16, 32, 64), Bracket.sizes(64)) }

    private var who = ""; private val saved = ArrayList<Pair<String, List<Song>>>()
    private fun open() = HomeCups(CoroutineScope(Dispatchers.Unconfined), SafeFiles(dir.root), { who }, { n, s -> saved += n to s })

    @Test fun `a Cup is still there after the app was closed`() = runBlocking<Unit> {
        val cups = open(); var c = cups.make("Liked songs", songs(20), 8); assertNull(cups.going); c = cups.vote(c, c.current!!, c.current!!.sides[1]); c = cups.vote(c, c.current!!, c.current!!.sides[0]); assertEquals(2, c.votes); assertEquals(c.id, cups.going!!.id)
        Thread.sleep(300); val again = open(); assertEquals(emptyList<CupLine>(), again.lines()); assertEquals(c, again.get(c.id)); assertEquals("2 of 8", again.going!!.let { "${it.votes} of ${it.battles}" })
    }
    @Test fun `undo takes back the last pick only, and starting over clears them`() = runBlocking<Unit> {
        val cups = open(); val first = cups.make("A", songs(8), 8); val one = cups.vote(first, first.current!!, first.current!!.sides[0]); val two = cups.vote(one, one.current!!, one.current!!.sides[0])
        assertEquals(one.battles, cups.act(two, "undo").battles); val over = cups.act(two, "restart"); assertTrue(over.ready); assertEquals(0, over.votes); assertTrue(cups.act(over, "start").playing)
    }
    @Test fun `the same pick sent twice counts once`() = runBlocking<Unit> { val cups = open(); val c = cups.make("A", songs(8), 8); val b = c.current!!; cups.vote(c, b, b.sides[0]); assertEquals(1, cups.vote(c, b, b.sides[1]).votes) }
    @Test fun `too few songs is said in words`() { assertThrows(ApiProblem::class.java) { runBlocking { open().make("A", songs(7), 8) } } }
    @Test fun `another listener does not see it, and a guest's comes along`() = runBlocking<Unit> {
        val cups = open(); cups.make("Guest", songs(8), 8); Thread.sleep(300); who = "ann"; val hers = open(); hers.open(); assertEquals(1, hers.lines().size); hers.make("Hers", songs(8), 8); Thread.sleep(300)
        who = "bob"; val his = open(); his.open(); assertEquals(0, his.lines().size)
    }
    @Test fun `the best eight are saved in order, and a removed Cup can come back`() = runBlocking<Unit> {
        val cups = open(); var c = cups.make("Mine", songs(16), 16); while (!c.done) c = cups.vote(c, c.current!!, c.current!!.sides.minBy(::number)); assertEquals("Top 8, Mine", cups.save(c, 8)); assertEquals(Bracket.ranked(c).take(8).map { it.song }, saved.single().second)
        val undo = cups.drop(c.id); assertFalse(cups.lines().any { it.id == c.id }); undo(); assertEquals(c.id, cups.lines().single().id)
    }
}
