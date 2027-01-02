package com.peterish8.luvlyrics.live

import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.play.Repeat
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WireTest {
    private fun song(n: String) = Song("saavn:$n", n, "Artist", duration = 200)
    private val a = song("a"); private val b = song("b"); private val c = song("c")

    @Test fun `every cue arrives as it was sent`() {
        for (cue in listOf(Cue.Play, Cue.Pause, Cue.Next, Cue.Back, Cue.Clear, Cue.Seek(12.5), Cue.Volume(.4), Cue.Shuffle(true), Cue.Repeats(Repeat.One), Cue.Start(a, listOf(b, c), 30.0), Cue.Add(listOf(a, b), true), Cue.Remove(2, a.ref), Cue.Move(0, 3, b.ref)))
            Cue.of(cue.kind, JSONObject((cue.args ?: JSONObject()).toString()))!!.let { assertEquals(cue.kind, it.kind); assertEquals(cue.args?.toString(), it.args?.toString()) }
        assertNull(Cue.of("from the future", JSONObject())); assertNull(Cue.of("seek", JSONObject("""{"sec":-4}"""))); assertNull(Cue.of("queue_remove", JSONObject()))
    }

    @Test fun `an edit goes by the song and not by a place that has changed`() {
        assertEquals(listOf(a, c), edited(listOf(a, b, c), Cue.Remove(0, b.ref))); assertNull(edited(listOf(a), Cue.Remove(0, b.ref)))
        assertEquals(listOf(a, b), edited(listOf(a, b, a), Cue.Remove(2, a.ref))); assertEquals(listOf(b, c, a), edited(listOf(a, b, c), Cue.Move(0, 9, a.ref)))
        assertEquals(listOf(c, a, b), edited(listOf(a, b), Cue.Add(listOf(c), next = true))); assertEquals(emptyList<Song>(), edited(listOf(a), Cue.Clear))
    }

    @Test fun `an empty player says nothing that would wipe the account`() {
        val known = Known.of(Now(a, listOf(b), true, 40.0), 0.0); val p = plan(Now(), known, 1000.0, jumped = true, drift = true)
        assertNull(p.song); assertNull(p.queue); assertNull(p.second)
    }

    @Test fun `ordinary playing sends nothing and a jump sends the place`() {
        val known = Known.of(Now(a, listOf(b), true, 10.0), 0.0)
        assertTrue(plan(Now(a, listOf(b), true, 15.2), known, 5_000.0, jumped = true, drift = true).empty)
        assertEquals(90.0, plan(Now(a, listOf(b), true, 90.0), known, 5_000.0, jumped = true, drift = false).second!!, 0.0)
        val next = plan(Now(b, emptyList(), true, 0.0), known, 5_000.0, jumped = false, drift = false); assertEquals(b, next.song); assertEquals(0.0, next.second!!, 0.0); assertEquals(emptyList<Song>(), next.queue)
    }

    @Test fun `one unreadable row does not lose the others`() {
        val rows = JSONArray("""[{"commandId":"2","kind":"pause","createdAt":2},{"kind":"play"},{"commandId":"9","kind":"??","createdAt":0},{"commandId":"1","kind":"play","createdAt":1}]""")
        assertEquals(listOf("1", "2"), Decode.inbox(rows)!!.map { it.id }); assertNull(Decode.inbox(null))
    }

    @Test fun `a phone with the wrong time still agrees with the server`() {
        var steady = 1_000L; val t = ServerTime({ 5L }, { steady }); val sent = t.sent(); steady += 100; t.heard(sent, 900_000.0); steady += 1_000
        assertEquals(901_050.0, t.now, 1.0)
        // A slower answer is worth less than the quick one already held.
        val late = t.sent(); steady += 4_000; t.heard(late, 1.0); assertEquals(905_050.0, t.now, 1.0)
    }

    @Test fun `waiting for the rest of an answer is not taken for distance`() {
        // Two phones as far from the server; the second one hears of its answer 400 ms after it came in.
        var steady = 0L; fun phone(held: Long): Double { steady = 0; val t = ServerTime({ 5L }, { steady }); steady = 100 + held; t.heard(0, 900_000.0, 100); return t.now - steady }
        assertEquals(phone(0), phone(400), .001)
    }
    @Test fun `numbers travel as Convex writes them`() { for (v in listOf(0L, 1L, 255L, 1L shl 40, Long.MAX_VALUE)) assertEquals(v, Live.unpack(Live.pack(v))); assertEquals(0L, Live.unpack("not base64!")) }
}
