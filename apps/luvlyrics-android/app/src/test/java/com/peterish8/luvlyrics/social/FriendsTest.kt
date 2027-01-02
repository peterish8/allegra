package com.peterish8.luvlyrics.social

import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A line that answers only what the test makes it answer. */
class FakeWire : Wire {
    val watched = LinkedHashMap<String, (Any?) -> Unit>()
    val asked = ArrayList<Pair<String, JSONObject>>()
    var reply: (String) -> Any? = { null }
    override fun watch(path: String, args: JSONObject, got: (Any?) -> Unit): () -> Unit { watched[path] = got; return { watched.remove(path) } }
    override suspend fun ask(path: String, args: JSONObject): Any? { asked += path to args; return reply(path) }
}

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34])
class FriendsTest {
    private val wire = FakeWire()

    @Test fun `a server without friends leaves them hidden`() {
        val f = Friends(wire); assertTrue("nothing is watched unasked", wire.watched.isEmpty())
        f.need(Friends.ME)
        // Convex answers a function it lacks with a failure, which the live line never hands on.
        assertFalse(f.there); assertNull(f.me)
    }

    @Test fun `a guest learns the server has friends and nothing more`() {
        val f = Friends(wire); f.need(Friends.ME); wire.watched.getValue(Friends.ME)(null)
        assertTrue(f.there); assertNull(f.me)
    }

    @Test fun `a path is watched once and let go with its last user`() {
        val f = Friends(wire); val a = f.need(Friends.ME); val b = f.need(Friends.ME)
        a(); a(); assertEquals(setOf(Friends.ME), wire.watched.keys); b(); assertTrue(wire.watched.isEmpty())
    }

    @Test fun `an old user does not end a watch made after signing out`() {
        var self: Pal? = Pal("old", "Old"); val f = Friends(wire) { self = it }; val old = f.need(Friends.ME)
        wire.watched.getValue(Friends.ME)(JSONObject().put("name", "arun").put("displayName", "Arun"))
        assertEquals("arun", self?.name); f.forget(); assertNull(f.me); assertNull(self); assertTrue(wire.watched.isEmpty())
        f.need(Friends.ME); old(); assertEquals(setOf(Friends.ME), wire.watched.keys)
    }

    @Test fun `a picture is shown to friends only once it has arrived`() = runBlocking {
        var arrives = false; val sent = ArrayList<String>(); val f = Friends(wire, { url, _ -> sent += url; arrives }); wire.reply = { if (it == "faces:begin") JSONObject().put("face", "abc").put("url", "https://faces.example/abc") else null }
        assertNotNull(runCatching { f.picture(ByteArray(3)) }.exceptionOrNull() as? com.peterish8.luvlyrics.live.Refused); assertEquals(listOf("faces:begin"), wire.asked.map { it.first })
        arrives = true; f.picture(ByteArray(3)); assertEquals("faces:finish", wire.asked.last().first); assertEquals("abc", wire.asked.last().second.getString("face")); assertEquals("https://faces.example/abc", sent.last())
    }

    @Test fun `a friend comes with their picture, and one without has none`() {
        assertEquals("https://faces.example/a", Read.pal(JSONObject().put("name", "arun").put("picture", "https://faces.example/a"))?.picture); assertNull(Read.pal(JSONObject().put("name", "arun"))?.picture)
        assertTrue(Read.me(JSONObject().put("name", "arun").put("pictures", true)).pictures); assertFalse(Read.me(JSONObject().put("name", "arun")).pictures)
    }

    @Test fun `names`() {
        assertEquals("arun.k", cleanName("  @Arun.K "))
        assertNull(nameProblem("abc")); assertNull(nameProblem("a_b.9"))
        for (bad in listOf("ab", "a b c", "x".repeat(21), "árun")) assertNotNull(bad, nameProblem(bad))
    }

    @Test fun `the newest choice of colours wins and two devices never undo each other`() {
        assertEquals(Colours.Same, colours("Ocean", "Ocean", null)); assertEquals("nobody has said yet", Colours.Send, colours("Ocean", null, null))
        assertEquals("a new phone takes the account's", Colours.Take, colours("Song", "Ocean", null)); assertEquals("changed here", Colours.Send, colours("Rose", "Ocean", "Ocean")); assertEquals("changed on the other", Colours.Take, colours("Ocean", "Rose", "Ocean"))
        assertEquals("Ocean", Read.pal(JSONObject().put("name", "arun").put("flow", "Ocean"))?.flow)
        assertEquals("conflicting edits adopt the account choice", Colours.Take, colours("Rose", "Gold", "Ocean"))
    }

    @Test fun `a knock waits, is let in, or ends with no answer`() {
        val k = Knocking(Pal("arun", "Arun"), "k1", 1_000)
        assertNull(answered(k, emptyList(), 999))
        assertEquals("", answered(k, emptyList(), 1_000))
        assertNull(answered(k, listOf(Knock("k1", k.to, 1_000)), 10))
        assertEquals("ABCD2345", answered(k, listOf(Knock("k1", k.to, 1_000, "ABCD2345")), 2_000))
    }

    @Test fun `knocking keeps what the server said, with the token only when there is one`() = runBlocking {
        val f = Friends(wire); wire.reply = { JSONObject().put("id", "k1").put("endsAt", 5) }
        f.knock(Pal("arun", "Arun")); assertEquals("k1", f.knocking?.id); assertFalse(wire.asked.last().second.has("token"))
        f.knock(Pal("arun", "Arun"), "t"); assertEquals("t", wire.asked.last().second.getString("token"))
    }

    @Test fun `what is playing is told as nothing for a song only this phone has`() = runBlocking {
        Friends(wire).playing(com.peterish8.luvlyrics.core.Song("local:1", "Home", "Me"), 3f)
        assertEquals(JSONObject.NULL, wire.asked.single().second.get("song"))
    }

    @Test fun `moments are read, and one without a playable song is left out`() {
        val song = JSONObject().put("ref", "saavn:one").put("title", "Twice").put("artist", "Nobody").put("artwork", "").put("duration", 200)
        fun row(s: JSONObject) = JSONObject().put("from", JSONObject().put("name", "arun").put("displayName", "Arun")).put("mine", JSONObject.NULL).put("moment", JSONObject().put("id", "m").put("song", s).put("startSec", 42.5).put("line", "la").put("endsAt", 9).put("createdAt", 1))
        val got = Read.theirs(JSONArray().put(row(song)).put(row(JSONObject().put("ref", "nowhere"))))
        assertEquals(1, got.size); assertEquals(42.5, got[0].moment.startSec, 0.0); assertEquals("la", got[0].moment.line); assertNull(got[0].mine)
    }
}
