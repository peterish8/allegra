package com.peterish8.luvlyrics.live

import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.play.Repeat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private fun song(n: String) = Song("saavn:$n", n, "Artist", duration = 200)

@OptIn(ExperimentalCoroutinesApi::class)
class SessionTest {
    /** A server that answers what it is told to and writes down what it was asked. */
    private class Server(val time: () -> Long) : Wire {
        val said = ArrayList<Pair<String, JSONObject>>(); var tell: ((Sight) -> Unit)? = null; var answers: (String, JSONObject) -> JSONObject? = { _, _ -> null }
        override suspend fun ask(name: String, args: JSONObject, timed: (Long, Long) -> Unit): JSONObject {
            val sent = time()
            said += name to JSONObject(args.toString()); val o = answers(name, args) ?: JSONObject()
            if (name == "sendV2" || name == "transferV2") o.put("commandId", o.optString("commandId").ifEmpty { "c1" }).put("executeBefore", time() + 24_000.0)
            if (name == "beginV2") o.put("reservationToken", "t").put("executeBefore", time() + 24_000.0)
            if (name == "completeV2") o.put("status", "completed")
            timed(sent, time())
            return o.put("serverNow", time().toDouble())
        }
        override fun watch(device: String, got: (Sight) -> Unit): () -> Unit { tell = got; return { tell = null } }
        fun names() = said.map { it.first }
        fun last(name: String) = said.last { it.first == name }.second
    }
    private class Phone(var n: Now = Now()) : Port {
        var on: (Now) -> Unit = {}; val did = ArrayList<String>()
        private fun set(to: Now, what: String) { did += what; n = to; on(to) }
        override fun now() = n
        override fun watch(on: (Now) -> Unit): () -> Unit { this.on = on; return { this.on = {} } }
        override suspend fun play() = set(n.copy(playing = true), "play")
        override suspend fun pause() = set(n.copy(playing = false), "pause")
        override suspend fun seek(second: Double) = set(n.copy(second = second), "seek $second")
        override suspend fun volume(level: Double) = set(n.copy(volume = level), "volume")
        override suspend fun load(song: Song, queue: List<Song>, second: Double, play: Boolean): Boolean { if (slow > 0) withContext(NonCancellable) { delay(slow) }; set(n.copy(song = song, queue = queue, second = second, playing = play), "load ${song.title} $play"); return true }
        override suspend fun next() = set(n, "next")
        override suspend fun back() = set(n, "back")
        override suspend fun shuffle(on: Boolean) = set(n.copy(shuffle = on), "shuffle")
        override suspend fun repeat(mode: Repeat) = set(n.copy(repeat = mode), "repeat")
        override suspend fun queue(songs: List<Song>) = set(n.copy(queue = songs), "queue")
        /** How long a song takes to load, and nothing can hurry it. */
        var slow = 0L
        var rate: Float? = null
        override fun nudge(rate: Float?) { this.rate = rate }
    }
    private fun device(id: String, online: Boolean = true) = Device(id, id, "web", true, online, PROTOCOL)
    private fun sight(active: String?, now: Now, at: Long, epoch: Int = 1, inbox: List<Inbox> = emptyList(), outcomes: List<Outcome> = emptyList(), online: Boolean = true, handoff: String? = null, to: String? = null) =
        Sight(listOf(device("me"), device("pc", online)), Shared(now, active, at.toDouble(), epoch, epoch, handoff, to), inbox, outcomes)
    private val both = setOf("me", "pc")
    private fun Sight.both(ids: Set<String> = both) = copy(state = state!!.copy(together = ids))
    private inner class Rig(scope: TestScope, first: Now = Now()) {
        val server = Server { scope.testScheduler.currentTime }; val phone = Phone(first); var view = View()
        val session = Session(scope.backgroundScope, server, phone, Me("me", "Phone", "1", true), object : Watch { override val wall get() = scope.testScheduler.currentTime; override val steady get() = scope.testScheduler.currentTime }) { view = it }
        fun hear(s: Sight) = server.tell!!(s)
    }

    @Test fun `opening the app shows the other device and starts nothing`() = runTest {
        val r = Rig(this); r.session.visible(true); runCurrent(); assertEquals("register", r.server.names().first())
        r.hear(sight("pc", Now(song("a"), playing = true, second = 10.0), testScheduler.currentTime)); runCurrent()
        assertTrue(r.view.far); assertFalse(r.phone.n.playing); assertFalse("claim" in r.server.names()); advanceTimeBy(5_000); assertEquals(15.0, r.session.position(), .1)
    }

    @Test fun `playing here takes over and the other way round stops here`() = runTest {
        val r = Rig(this); r.session.visible(true); runCurrent(); r.hear(sight("pc", Now(song("a")), 0)); runCurrent()
        r.phone.load(song("b"), emptyList(), 0.0, true); runCurrent(); assertEquals(1, r.server.last("claim").getInt("expectedOwnershipEpoch"))
        r.hear(sight("me", Now(song("b"), playing = true), 0, 2)); runCurrent(); assertTrue(r.view.here); assertTrue(r.phone.n.playing)
        r.hear(sight("pc", Now(song("a"), playing = true), 0, 3)); runCurrent(); assertFalse(r.phone.n.playing)
    }

    @Test fun `a tap for the other device shows at once and settles when it answers`() = runTest {
        val r = Rig(this); r.session.visible(true); runCurrent(); val playing = Now(song("a"), playing = true); r.hear(sight("pc", playing, 0)); runCurrent()
        r.session.send(Cue.Pause); runCurrent(); assertFalse(r.view.now.playing); assertTrue(r.view.sending); assertEquals("pause", r.server.last("sendV2").getString("kind")); assertEquals(emptyList<String>(), r.phone.did.filter { it == "pause" })
        r.hear(sight("pc", playing.copy(playing = false), 0, outcomes = listOf(Outcome("c1", "done", true, null, null)))); runCurrent(); assertFalse(r.view.sending); assertNull(r.view.problem)
    }

    @Test fun `a device that never answers is named and the tap is taken back`() = runTest {
        val r = Rig(this); r.session.visible(true); runCurrent(); r.hear(sight("pc", Now(song("a"), playing = true), 0)); runCurrent(); r.session.send(Cue.Pause); advanceTimeBy(4_500)
        assertEquals("Couldn’t reach pc.", r.view.problem); assertTrue(r.view.now.playing); advanceTimeBy(40_000); assertFalse(r.view.sending)
    }

    @Test fun `a request that got lost is sent again as the same request`() = runTest {
        val r = Rig(this); var lost = 2; r.server.answers = { name, _ -> if (name == "sendV2" && lost-- > 0) throw Refused(null, "gone") else null }
        r.session.visible(true); runCurrent(); r.hear(sight("pc", Now(song("a"), playing = true), 0)); runCurrent(); r.session.send(Cue.Next); advanceTimeBy(3_000)
        val sent = r.server.said.filter { it.first == "sendV2" }; assertEquals(3, sent.size); assertEquals(1, sent.map { it.second.getString("requestId") }.toSet().size)
    }

    @Test fun `a cue from another device is done once and answered`() = runTest {
        val r = Rig(this, Now(song("a"), playing = true)); r.session.visible(true); runCurrent()
        val s = sight("me", r.phone.n, 0, inbox = listOf(Inbox("x", Cue.Pause, 0.0, 24_000.0, 1, null, false))); r.hear(s); runCurrent(); r.hear(s); runCurrent()
        assertEquals(1, r.phone.did.count { it == "pause" }); assertEquals(1, r.server.names().count { it == "completeV2" }); assertTrue(r.server.last("completeV2").getJSONObject("outcome").getBoolean("ok"))
    }

    @Test fun `music moves here only after the other device has stopped`() = runTest {
        val r = Rig(this); r.server.answers = { name, _ -> if (name == "prepareV2") JSONObject().put("status", "awaiting_release") else null }; r.session.visible(true); runCurrent()
        val there = Now(song("a"), listOf(song("b")), true, 50.0); val cue = Inbox("m", Cue.TakeOver(there, 0.0), 0.0, 24_000.0, 1, null, false)
        r.hear(sight("pc", there, 0, inbox = listOf(cue), handoff = "m", to = "me")); runCurrent(); assertEquals(song("a"), r.phone.n.song); assertFalse("silent until the other stops", r.phone.n.playing)
        r.hear(sight("pc", there, 0, inbox = listOf(cue.copy(released = 52.5, resume = true)), handoff = "m", to = "me")); runCurrent()
        assertEquals(52.5, r.phone.n.second, 0.0); assertTrue(r.phone.n.playing); assertTrue("completeV2" in r.server.names())
    }

    @Test fun `music moving away pauses here before it says so`() = runTest {
        val r = Rig(this, Now(song("a"), playing = true, second = 30.0)); r.session.visible(true); runCurrent(); r.hear(sight("me", r.phone.n, 0)); runCurrent()
        r.hear(sight("me", r.phone.n, 0, handoff = "m", to = "pc")); runCurrent(); assertFalse(r.phone.n.playing); val o = r.server.last("releaseV2"); assertEquals(30.0, o.getDouble("positionSec"), 0.0); assertTrue(o.getBoolean("resume"))
    }

    @Test fun `moving to a device that is off says why`() = runTest {
        val r = Rig(this); r.session.visible(true); runCurrent(); r.hear(sight("me", Now(song("a")), 0, online = false)); runCurrent(); val m = async { r.session.move("pc") }; runCurrent(); assertEquals("That device is offline.", m.await().problem)
    }

    @Test fun `ten quiet minutes and a paused device is no longer where the music is`() = runTest {
        val r = Rig(this); r.session.visible(true); runCurrent(); r.hear(sight("pc", Now(song("a")), 0)); runCurrent(); assertTrue(r.view.far); advanceTimeBy(Session.IDLE.toLong() + 100); assertFalse(r.view.far)
    }

    /* ---------- the same listener's devices, sounding at once ---------- */

    @Test fun `a device that is let in plays what the active one plays from where it has come to and takes nothing over`() = runTest {
        val r = Rig(this); r.session.visible(true); runCurrent(); advanceTimeBy(4_000); val s = sight("pc", Now(song("a"), listOf(song("b")), true, 10.0), 0).both()
        r.hear(s); runCurrent(); assertEquals(song("a"), r.phone.n.song); assertEquals(listOf(song("b")), r.phone.n.queue); assertTrue(r.phone.n.playing); assertEquals(14.0, r.phone.n.second, .2)
        assertTrue(r.view.following); assertFalse("claim" in r.server.names()); assertFalse("report" in r.server.names())
        r.hear(s); runCurrent(); assertEquals("said again, nothing starts anew", 1, r.phone.did.count { it.startsWith("load") })
    }

    @Test fun `it pauses, goes on and changes song with the active one`() = runTest {
        val r = Rig(this); r.session.visible(true); runCurrent(); val a = Now(song("a"), listOf(song("b")), true, 10.0); r.hear(sight("pc", a, 0).both()); runCurrent()
        r.hear(sight("pc", a.copy(playing = false, second = 12.0), 0).both()); runCurrent(); assertFalse(r.phone.n.playing); assertEquals(12.0, r.phone.n.second, .01)
        r.hear(sight("pc", a.copy(second = 12.0), 0).both()); runCurrent(); assertTrue(r.phone.n.playing)
        r.hear(sight("pc", Now(song("b"), playing = true), 0).both()); runCurrent(); assertEquals(song("b"), r.phone.n.song)
        assertFalse("claim" in r.server.names()); assertFalse("sendV2" in r.server.names())
    }

    @Test fun `a pause from the headset stops every device`() = runTest {
        val r = Rig(this); r.session.visible(true); runCurrent(); r.hear(sight("pc", Now(song("a"), playing = true, second = 10.0), 0).both()); runCurrent(); advanceTimeBy(1_600)
        r.phone.pause(); runCurrent(); assertEquals("pause", r.server.last("sendV2").getString("kind")); assertFalse("claim" in r.server.names())
    }

    @Test fun `a player that falls silent while a slow song loads is not taken for the listener's pause`() = runTest {
        val r = Rig(this); r.session.visible(true); runCurrent(); r.hear(sight("pc", Now(song("a"), playing = true, second = 10.0), 0).both()); runCurrent(); advanceTimeBy(1_600)
        r.phone.slow = 3_000; val b = Now(song("b"), playing = true); val at = testScheduler.currentTime; r.hear(sight("pc", b, at).both()); advanceTimeBy(2_000); r.hear(sight("pc", b, at).both())
        // The first load has ended by now and the second has not.
        advanceTimeBy(2_700); r.phone.pause(); runCurrent(); assertFalse("sendV2" in r.server.names())
    }

    @Test fun `one that has fallen far behind jumps to the shared place`() = runTest {
        val r = Rig(this); r.session.visible(true); runCurrent(); r.hear(sight("pc", Now(song("a"), playing = true, second = 10.0), 0).both()); runCurrent()
        // The player of this test does not move by itself, so it falls behind.
        advanceTimeBy(3_000); assertTrue("${r.phone.did}", r.phone.did.any { it.startsWith("seek") }); assertFalse("claim" in r.server.names())
    }

    @Test fun `the end of it stops the one that followed and leaves the other alone`() = runTest {
        val r = Rig(this); r.session.visible(true); runCurrent(); val a = Now(song("a"), playing = true, second = 10.0); r.hear(sight("pc", a, 0).both()); runCurrent(); assertTrue(r.phone.n.playing)
        r.hear(sight("pc", a, 0)); runCurrent(); assertFalse(r.phone.n.playing); assertFalse(r.view.following); assertFalse("claim" in r.server.names()); assertNull(r.phone.rate)
    }

    @Test fun `when the active device is gone the music carries on here`() = runTest {
        val r = Rig(this); r.session.visible(true); runCurrent(); val a = Now(song("a"), playing = true, second = 10.0); r.hear(sight("pc", a, 0).both()); runCurrent()
        r.hear(sight("pc", a, 0, online = false).both()); runCurrent(); assertTrue(r.phone.n.playing); assertTrue("claim" in r.server.names())
    }

    @Test fun `asking for both names them all and says why when one cannot`() = runTest {
        val r = Rig(this, Now(song("a"), playing = true)); r.session.visible(true); runCurrent(); val s = sight("me", r.phone.n, 0); r.hear(s); runCurrent()
        val ok = async { r.session.together(setOf("pc")) }; runCurrent(); assertNull(ok.await().problem); val ids = r.server.last("setTogether").getJSONArray("deviceIds"); assertEquals(both, setOf(ids.getString(0), ids.getString(1)))
        r.hear(s.copy(devices = s.devices.map { if (it.id == "pc") it.copy(protocol = 3) else it })); runCurrent()
        val old = async { r.session.together(setOf("pc")) }; runCurrent(); assertEquals("Update LuvLyrics on pc first.", old.await().problem); assertEquals(1, r.server.names().count { it == "setTogether" })
    }

    @Test fun `leaving says goodbye`() = runTest {
        val r = Rig(this); r.session.visible(true); runCurrent(); assertNotNull(r.server.tell); r.session.leave(); runCurrent(); assertEquals("disconnect", r.server.names().last()); assertNull(r.server.tell)
    }
}
