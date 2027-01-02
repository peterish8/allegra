package com.peterish8.luvlyrics.live

import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Together
import com.peterish8.luvlyrics.play.Repeat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.random.Random

/** The server, as this phone's device sees it. A change throws [Refused]. */
interface Wire {
    /** [timed] is told when this was sent and when its answer came in, where that is known. */
    suspend fun ask(name: String, args: JSONObject, timed: (sent: Long, got: Long) -> Unit = { _, _ -> }): JSONObject
    /** Tells [got] what every device knows, first when all of it has arrived. The returned function ends it. */
    fun watch(device: String, got: (Sight) -> Unit): () -> Unit
}

/** The player on this phone. */
interface Port {
    fun now(): Now
    fun watch(on: (Now) -> Unit): () -> Unit
    suspend fun play()
    /** Returns once the sound has stopped. */
    suspend fun pause()
    suspend fun seek(second: Double)
    suspend fun volume(level: Double)
    /** False when the song cannot be played here. */
    suspend fun load(song: Song, queue: List<Song>, second: Double, play: Boolean): Boolean
    suspend fun next()
    suspend fun back()
    suspend fun shuffle(on: Boolean)
    suspend fun repeat(mode: Repeat)
    /** Replaces what follows the playing song, which carries on untouched. */
    suspend fun queue(songs: List<Song>)
    /** The second that can be heard right now, as exactly as this phone knows it. */
    fun second(): Double = now().second
    /** The song here can be heard, and is not still on its way. */
    val ready: Boolean get() = true
    /** Plays a touch faster or slower to fall into step. Null is the listener's own speed again. */
    fun nudge(rate: Float?) {}
}

data class Me(val id: String, val name: String, val app: String, val canPlay: Boolean)
interface Watch { val wall: Long; val steady: Long }
/** Null [problem] means it moved. */
data class Moved(val problem: String? = null)

/** What a screen shows about the account's playback. */
data class View(
    val ready: Boolean = false, val devices: List<Device> = emptyList(), val active: Device? = null, val activeId: String? = null, val here: Boolean = false,
    val online: Boolean = false, val idle: Boolean = false, val now: Now = Now(), val editable: Boolean = false, val sending: Boolean = false, val target: String? = null, val problem: String? = null, val notice: String? = null, val noticeAt: Long = 0,
    /** The devices that sound at the same time, or nothing. [following]: this one is among them and keeps to the active one. [inStep]: it is as close as ears can tell. */
    val together: Set<String> = emptySet(), val following: Boolean = false, val inStep: Boolean = false,
) {
    /** Another device plays and answers, so this phone is its remote control. */
    val far get() = activeId != null && !here && online && !idle
}

/**
 * One account's playback across its devices, from this phone's side. The rules are packages/connect/src/connectSession.ts:
 * one device plays at a time; a tap elsewhere is sent to it and confirmed; moving playback waits for the old device to pause; a
 * paused device stops being "where the music is" after ten minutes. Everything runs on one thread, so nothing here is locked.
 */
class Session(private val outer: CoroutineScope, private val wire: Wire, private val port: Port, private var me: Me, private val clock: Watch, private val changed: (View) -> Unit) {
    private class Intent(var cue: Cue, val target: String, val epoch: Int, val moves: Boolean, val request: String, val done: CompletableDeferred<Moved>? = null) { var sentAt = 0L; var due: Long? = null }
    private class Finish(val item: Inbox, val token: String, var code: String?, var error: String?, var patch: Change?, var rev: Int?)

    private val scope = outer + SupervisorJob(outer.coroutineContext.job)
    private val time = ServerTime({ clock.wall }, { clock.steady })
    private var over = false
    private var visible = false
    private var listening = false
    private var joining = false
    private var stopWatch: (() -> Unit)? = null
    private var beats: Job? = null
    private var retryJoin: Job? = null
    private var joinMisses = 0
    private var beatAt = 0L
    private var local = port.now()
    private var before = local
    private var sight: Sight? = null
    /** What [sight] says arrived after listening last started. */
    private var fresh = false
    private var restored = false
    private var restoring = false
    private var problem: String? = null
    private var notice: String? = null
    private var noticeAt = 0L
    private var shown: Intent? = null
    private var shownUntil = 0L
    private var pending: Intent? = null
    private var pendingId: String? = null
    private var patience: Job? = null
    private var resend: Job? = null
    private var misses = 0
    private val queue = ArrayDeque<Intent>()
    private var claiming = false
    private var telling = false
    private var tellAgain = false
    private var toldAt = 0L
    private var known: Known? = null
    private var rev: Int? = null
    private var draining = false
    private var drainMisses = 0
    private var handing = false
    private var idleJob: Job? = null
    private var idleFor: Double? = null
    /** Sound started here while this phone was not listening: the listener chose it, so it is claimed when news arrives. */
    private var startedAway = false
    private val done = HashSet<String>()
    private val finishes = HashMap<String, Finish>()
    private val waiting = HashSet<CompletableDeferred<Unit>>()
    private val stopPort: () -> Unit

    init { stopPort = port.watch(::moved) }

    /* ---------- what is known ---------- */

    private val state get() = sight?.state
    private val activeId get() = state?.active
    private val mine get() = activeId != null && activeId == me.id
    private val epoch get() = state?.epoch ?: 0
    private val active get() = sight?.devices?.firstOrNull { it.id == activeId }
    private val activeOnline get() = mine || active?.online == true
    private val pausedAt get() = state?.takeIf { it.active != null && !it.now.playing }?.at
    private val idle get() = pausedAt.let { it != null && pending == null && time.now - it >= IDLE }

    /** Where the song is right now, wherever it plays. */
    fun position(): Double {
        if (mine) return port.now().let { clamp(it.second, it.song?.duration ?: 0) }
        val s = state ?: return 0.0
        // Where you last let go of the bar, until the playing device says where it really is.
        val asked = (listOfNotNull(pending) + queue).lastOrNull { it.cue is Cue.Seek }?.cue as? Cue.Seek
        return clamp(asked?.second ?: (s.now.second + if (s.now.playing) (time.now - s.at).coerceAtLeast(0.0) / 1000 else 0.0), s.now.song?.duration ?: 0)
    }

    fun view(): View {
        var n = state?.now ?: Now()
        // What was just asked for shows at once and is taken back if the other device never answers.
        shown?.takeIf { clock.wall < shownUntil }?.let { n = when (val c = it.cue) {
            Cue.Play -> n.copy(playing = true); Cue.Pause -> n.copy(playing = false); is Cue.Start -> n.copy(song = c.song, queue = c.queue, playing = true); is Cue.Volume -> n.copy(volume = c.level)
            is Cue.Shuffle -> n.copy(shuffle = c.on); is Cue.Repeats -> n.copy(repeat = c.mode); else -> if (c.edits) n.copy(queue = edited(n.queue, c) ?: n.queue) else n } }
        val a = active
        return View(listening && fresh, sight?.devices.orEmpty(), a, activeId, mine, activeOnline, activeId != null && !mine && idle, n, mine || activeOnline && (a?.protocol ?: 1) >= QUEUE_EDITS, pending != null || queue.isNotEmpty(), pending?.takeIf { it.moves }?.target, problem, notice, noticeAt, group, following, inStep)
    }
    private fun tell() { if (!over) changed(view()) }
    private fun wrong(e: Throwable, fallback: String) { problem = if (e is Refused && e.code != null) e.message else fallback; tell() }

    private suspend fun ask(name: String, args: JSONObject): JSONObject { var sent = time.sent(); var got: Long? = null; val o = wire.ask(name, args) { s, g -> sent = s; got = g }; o.optDouble("serverNow").takeIf { it.isFinite() }?.let { time.heard(sent, it, got ?: time.sent()) }; return o }
    private fun mine(vararg more: Pair<String, Any?>) = JSONObject().put("deviceId", me.id).also { o -> for ((k, v) in more) o.putOpt(k, v) }

    /* ---------- being there ---------- */

    private val shouldListen get() = !over && (visible || local.playing || (mine || following) && !idle)
    private fun reconcile() { if (shouldListen) join() else leaveQuietly() }

    private fun register() = JSONObject().put("deviceId", me.id).put("name", me.name).put("kind", "android").put("appVersion", me.app).put("canPlay", me.canPlay).put("protocolVersion", PROTOCOL)

    private fun join() {
        if (joining || listening || !shouldListen) return; joining = true
        scope.launch {
            try {
                ask("register", register())
                if (!shouldListen) { outer.launch { runCatching { wire.ask("disconnect", mine()) } }; return@launch }
                beatAt = clock.wall; listening = true; fresh = false; joinMisses = 0; retryJoin?.cancel(); retryJoin = null
                stopWatch = wire.watch(me.id, ::heard)
                beats = scope.launch { while (true) { delay(BEAT); beat() } }
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                wrong(e, "Connect is unavailable right now. Trying again shortly.")
                if (retryJoin?.isActive != true && shouldListen) retryJoin = scope.launch { delay((1_000L shl joinMisses.coerceAtMost(5)).coerceAtMost(30_000)); joinMisses++; retryJoin = null; join() }
            } finally { joining = false }
        }
    }

    private suspend fun beat() {
        try { ask("heartbeat", mine()); beatAt = clock.wall } catch (e: CancellationException) { throw e } catch (e: Exception) {
            // Unknown or signed out a moment ago: join again now, so the other devices keep listing this one.
            if (e is Refused && (e.code == "unauthenticated" || e.code == "device_not_registered")) { scope.launch { stop(); join() } } else wrong(e, "Connect is offline.")
        }
    }

    private fun stop() { stopWatch?.invoke(); stopWatch = null; listening = false; fresh = false; beats?.cancel(); beats = null }
    /** Says goodbye, so the others stop offering this phone now and not when its heartbeats run out. */
    private fun leaveQuietly(): Job? { if (!listening) return null; stop(); return outer.launch { runCatching { wire.ask("disconnect", mine()) } } }

    fun visible(on: Boolean) { visible = on; reconcile(); if (on && listening && clock.wall - beatAt >= BEAT / 2) scope.launch { beat() } }
    /** A room owns this phone's sound while the listener is in one, so the others cannot send music here. */
    fun canPlay(on: Boolean) { if (over || me.canPlay == on) return; me = me.copy(canPlay = on); if (listening) scope.launch { runCatching { ask("register", register()) } } }
    fun rename(name: String) { val n = name.trim().take(80); if (over || n.isEmpty() || n == me.name) return; me = me.copy(name = n); if (listening) scope.launch { runCatching { ask("register", register()) }.onFailure { wrong(it, "Could not rename this phone.") } } }

    /** Ends this phone's part. Waits a moment for the server to hear it, because a signed-out phone can no longer say goodbye. */
    suspend fun leave() {
        if (over) return; val bye = leaveQuietly(); over = true; stopPort(); listOfNotNull(pending).plus(queue).forEach { it.done?.complete(Moved("Connect has ended.")) }; queue.clear(); scope.cancel()
        withTimeoutOrNull(2_000) { bye?.join() }
    }

    /* ---------- news ---------- */

    private fun heard(next: Sight) {
        if (over) return
        val was = mine; sight = next; fresh = true; problem = null
        next.state?.let { known = Known.of(it); if (rev == null || it.rev > rev!!) rev = it.rev }
        outcome(); waiting.toList().forEach { it.complete(Unit) }; waiting.clear()
        if (!restored) {
            restored = true; val s = next.state; val song = s?.now?.song
            // Nothing here yet: this phone shows the account's song, paused.
            if (song != null && local.song == null && !following) { restoring = true; scope.launch { try { port.load(song, s.now.queue, clamp(s.now.second + if (s.now.playing) (time.now - s.at).coerceAtLeast(0.0) / 1000 else 0.0, song.duration), false) } catch (e: CancellationException) { throw e } catch (_: Exception) { } finally { restoring = false; local = port.now(); before = local; tell() } } }
        }
        val away = startedAway && local.playing; startedAway = false
        // One that sounded with the others and is left out of them stops. One whose active device is gone carries the music on.
        val left = followed && !mine && !following && me.canPlay; followed = following
        if (following) copy() else copying?.cancel()
        if (away && !following) { if (mine) report(true) else claim() } else if (left && me.id in group && local.playing) claim() else if ((was || left) && !mine && !following && local.playing) scope.launch { handing = true; try { port.pause() } finally { handing = false; local = port.now(); tell() } }
        step(); armIdle()
        next.state?.let { s -> if (s.handoff != null && s.active == me.id && s.handoffTo != me.id) release(s.handoff, epoch) }
        tell(); drain(); reconcile(); pump()
    }

    /** Playback is moving away: pause for real, then say where. */
    private fun release(id: String, at: Int) {
        if (handing || state?.handoff != id || !mine) return; handing = true; val resume = local.playing
        scope.launch {
            try {
                if (resume) port.pause(); val n = port.now()
                ask("releaseV2", mine("commandId" to id, "expectedOwnershipEpoch" to at, "positionSec" to clamp(n.second, n.song?.duration ?: 0), "resume" to resume)); local = port.now()
            } catch (e: CancellationException) { throw e } catch (e: Exception) { if (resume) runCatching { port.play() } } finally { handing = false; tell() }
        }
    }

    private fun armIdle() {
        val since = if (over) null else pausedAt; if (since == idleFor && (idleJob?.isActive == true || since == null)) return
        idleJob?.cancel(); idleFor = since; val left = (since ?: return) + IDLE - time.now; if (left > 0) idleJob = scope.launch { delay(left.toLong() + 1); idleJob = null; tell(); reconcile() }
    }

    /* ---------- asking the other device ---------- */

    private fun request() = "${me.id.takeLast(18)}-${clock.wall.toString(36)}-${Random.nextLong(Long.MAX_VALUE).toString(36)}".takeLast(64)

    /** Sends [cue] to the device that plays. Only called while [View.far]. */
    fun send(cue: Cue) { val to = activeId ?: return; offer(Intent(cue, to, epoch, false, request())) }
    /** Starts here and says why: the device that had the music does not answer. */
    fun tookOver() { notice = "${active?.name ?: "The other device"} is offline, so this plays here."; noticeAt = clock.wall; tell() }

    /** Moves playback to [id]. */
    suspend fun move(id: String): Moved {
        val d = sight?.devices?.firstOrNull { it.id == id }
        if (over || d?.online != true) return Moved("That device is offline."); if (!d.canPlay) return Moved("That device can’t play right now."); if (d.protocol < 2) return Moved("Update the app on that device first.")
        val done = CompletableDeferred<Moved>(); offer(Intent(Cue.Pause, id, epoch, true, request(), done)); return done.await()
    }

    private fun offer(i: Intent) {
        val last = queue.lastOrNull(); val slides = i.cue is Cue.Seek || i.cue is Cue.Volume
        if (last != null && slides && !last.moves && last.cue.kind == i.cue.kind && last.target == i.target && last.epoch == i.epoch) last.cue = i.cue
        else if (queue.size >= 32) { problem = "Too much at once. Try again in a moment."; i.done?.complete(Moved(problem)) } else queue += i
        tell(); pump()
    }

    private fun pump() {
        while (!over && pending == null && sight != null) {
            val i = queue.removeFirstOrNull() ?: return; val d = sight?.devices?.firstOrNull { it.id == i.target }
            val no = when {
                d?.online != true -> "That device is offline."; !d.canPlay -> "That device can’t play right now."; !i.moves && i.target != activeId || i.epoch != epoch -> "Playback moved to another device."
                d.protocol < (if (i.cue.edits && i.cue !is Cue.Add) QUEUE_EDITS else 2) -> "Update the app on ${d.name} first."; else -> null }
            if (no != null) { problem = no; i.done?.complete(Moved(no)); tell(); continue }
            pending = i; pendingId = null; misses = 0; i.sentAt = clock.wall; if (i.moves) shown = null else { shown = i; shownUntil = i.sentAt + PATIENCE }
            patience = scope.launch { delay(PATIENCE); tired(i) }; tell(); transmit(i)
        }
    }

    private fun transmit(i: Intent) { scope.launch {
        if (pending !== i || pendingId != null) return@launch
        try {
            val base = JSONObject().put("fromDeviceId", me.id).put("requestId", i.request).put("expectedOwnershipEpoch", i.epoch)
            val o = if (i.moves) ask("transferV2", base.put("toDeviceId", i.target)) else ask("sendV2", base.put("targetDeviceId", i.target).put("kind", i.cue.kind).putOpt("args", i.cue.args))
            pendingId = o.optString("commandId"); i.due = clock.wall + (o.optDouble("executeBefore") - o.optDouble("serverNow")).let { if (it.isFinite()) it.toLong().coerceAtLeast(0) else 0L }; misses = 0; tell(); outcome()
        } catch (e: CancellationException) { throw e } catch (e: Exception) {
            if (pending !== i) return@launch
            if ((e as? Refused)?.uncertain != false && clock.wall - i.sentAt < 60_000) { misses++; resend = scope.launch { delay((250L shl misses.coerceAtMost(4)).coerceAtMost(4_000)); transmit(i) }; return@launch }
            if ((e as? Refused)?.code == "stale_ownership") queue.removeAll { it.epoch == i.epoch }
            clear(); wrong(e, "That didn’t reach the other device."); i.done?.complete(Moved(problem)); pump()
        }
    } }

    /** Nothing has come back yet. A device that has started on it gets until its own deadline; one that has not is out of reach. */
    private suspend fun tired(i: Intent) {
        if (pending !== i) return; val o = sight?.outcomes?.firstOrNull { it.id == pendingId }; val due = i.due
        if (o?.began == true && due != null && clock.wall < due + GRACE) { if (shown === i) shownUntil = due; tell(); delay(due + GRACE - clock.wall); return tired(i) }
        val name = sight?.devices?.firstOrNull { it.id == i.target }?.name ?: "the other device"
        problem = if (pendingId != null) "Couldn’t reach $name." else "Couldn’t send that to $name. Try again."; if (shown === i) shown = null; i.done?.complete(Moved(problem)); tell()
        // The server closes every cue itself. If even that never arrives, the next tap must not wait for ever.
        delay(((due ?: (clock.wall + 26_000)) + GRACE - clock.wall).coerceAtLeast(2_000)); if (pending === i) { clear(); tell(); pump() }
    }

    private fun clear() { pending = null; pendingId = null; shown = null; patience?.cancel(); patience = null; resend?.cancel(); resend = null }

    private fun outcome() {
        val i = pending ?: return; val o = sight?.outcomes?.firstOrNull { it.id == pendingId } ?: return; if (o.status == "pending") return
        clear(); problem = if (o.status == "done") null else o.error ?: "The other device couldn’t do that."; i.done?.complete(Moved(problem)); tell(); pump()
    }

    /* ---------- this phone plays ---------- */

    private fun moved(next: Now) {
        val was = before; before = next; local = next; if (over || restoring) return
        val started = next.playing && !was.playing; val current = listening && fresh
        if (started && !current && next.song != null) startedAway = true
        if (current && following) { asked(was, next); if (started || next.playing != was.playing) { tell(); reconcile() }; return }
        if (current && started && !mine && next.song != null) claim()
        if (current && mine && !handing) report(next.second != was.second)
        armIdle(); if (started || next.playing != was.playing || next.song?.ref != was.song?.ref) tell(); reconcile()
    }

    private fun claim() {
        if (claiming || !local.playing || local.song == null) return; claiming = true
        scope.launch {
            try {
                val n = port.now(); val o = ask("claim", mine("snapshot" to n.json(), "expectedOwnershipEpoch" to epoch)); known = Known.of(n, o.optDouble("serverNow")); rev = maxOf(rev ?: 0, o.optInt("rev")); toldAt = clock.wall; problem = null; tell()
            } catch (e: CancellationException) { throw e } catch (e: Exception) {
                wrong(e, "Other devices can’t see this phone right now.")
                if ((e as? Refused)?.code == "stale_ownership" && !mine && port.now().playing) { runCatching { port.pause() }; local = port.now(); before = local }
            } finally { claiming = false }
        }
    }

    private fun report(jumped: Boolean) {
        if (telling) { tellAgain = true; return }
        val s = state ?: return; if (!mine || local.song == null || handing || over) return
        // Where several sound together, the others come to what is heard here, with whatever the listener set for this speaker.
        val here = port.now().let { if (group.size > 1) it.copy(second = port.second()) else it }
        val server = time.now; val k = known ?: Known.of(s); val p = plan(here, k, server, jumped, clock.wall - toldAt >= 5_000, if (group.size > 1) Together.FAR else OFF); if (p.empty) return
        telling = true
        scope.launch {
            try {
                val o = ask("report", mine("patch" to p.json(), "rev" to (rev ?: s.rev), "expectedOwnershipEpoch" to epoch)); rev = maxOf(rev ?: 0, o.optInt("rev")); known = k.after(p, o.optDouble("serverNow", server)); if (p.second != null) toldAt = clock.wall; problem = null
            } catch (e: CancellationException) { throw e } catch (e: Exception) { when ((e as? Refused)?.code) {
                "stale_ownership" -> { if (port.now().playing) runCatching { port.pause() }; local = port.now(); before = local }
                "stale_revision" -> { e.more?.optInt("currentRev")?.let { rev = maxOf(rev ?: 0, it) }; tellAgain = true }
                else -> wrong(e, "Your other devices may be behind.")
            } } finally { telling = false; if (tellAgain && mine) { tellAgain = false; report(true) } }
        }
    }

    /* ---------- sounding together ---------- */

    private val group get() = state?.together.orEmpty()
    /** Another device has the music, and this one sounds with it. */
    private val following get() = listening && fresh && !mine && me.canPlay && me.id in group && activeOnline
    private var followed = false
    private var copying: Job? = null
    private var keeper: Job? = null
    /** Until then, what the player here does is this class's doing and not the listener's. */
    private var hushed = 0L
    private var inStep = false
    /** How far ahead a jump aims, learnt from where this phone's jumps land. */
    private var lead = .2

    /** Lets [ids] sound at once, this phone among them or not. Empty ends it, and the music stays where it is. */
    suspend fun together(ids: Set<String>): Moved {
        try {
            if (ids.isEmpty()) { ask("setTogether", mine("deviceIds" to JSONArray())); return Moved() }
            // Nobody has the music, or whoever had it is gone: this phone takes it first.
            if (!mine && (activeId == null || !activeOnline || idle)) { if (port.now().song == null) return Moved("Play something first."); port.play(); if (!until { mine }) return Moved("That didn’t get through. Try again.") }
            val all = ids + (activeId ?: return Moved("Play something first."))
            for (d in sight?.devices.orEmpty()) if (d.id in all) { if (!d.online) return Moved("${d.name} is offline."); if (!d.canPlay) return Moved("${d.name} can’t play right now."); if (d.protocol < TOGETHER) return Moved("Update LuvLyrics on ${d.name} first.") }
            ask("setTogether", mine("deviceIds" to JSONArray(all.toList())))
            if (state?.now?.playing == false) { if (mine) port.play() else send(Cue.Play) }
            return Moved()
        } catch (e: Refused) { return Moved(if (e.uncertain) "That didn’t get through. Try again." else e.message) }
    }
    private suspend fun until(what: () -> Boolean): Boolean = withTimeoutOrNull(6_000) { while (!what()) { val news = CompletableDeferred<Unit>(); waiting += news; withTimeoutOrNull(1_000) { news.await() }; waiting -= news }; true } == true

    private fun hush() { hushed = clock.wall + 1_500 }

    /** Makes the player here what the active one's is. Each piece of news starts it anew. */
    private fun copy() { copying?.cancel(); copying = scope.launch { try { for (wait in longArrayOf(0, 2_000, 5_000, 12_000)) { delay(wait); if (!following || alike()) return@launch } } finally { if (hushed == Long.MAX_VALUE && copying === coroutineContext.job) hush() } } }
    /** False when the song did not load. */
    private suspend fun alike(): Boolean {
        val s = state ?: return true; val n = s.now; val song = n.song ?: return true.also { hush(); if (port.now().playing) port.pause() }; var here = port.now()
        if (here.song?.ref != song.ref) {
            val reached = s.reached(time.now)
            // The song ran out here a moment before the active device said so. It says what comes next soon.
            if (n.playing && song.duration > 0 && reached > song.duration - 3 && reached < song.duration + 6 && here.song != null && here.song?.ref == n.queue.firstOrNull()?.ref) return true
            // It is the other way round: the last moment of a song is left to end here by itself.
            val last = here.song; if (last != null && here.playing && n.playing && here.queue.firstOrNull()?.ref == song.ref && reached < 2 && last.duration - here.second < 1.2) { hush(); delay(1_200); here = port.now() }
        }
        if (here.song?.ref != song.ref) {
            hushed = Long.MAX_VALUE; val got = port.load(song, n.queue, clamp(state?.reached(time.now) ?: n.second, song.duration), n.playing)
            // Newer news took this load's place while it ran: what follows is for that one to say.
            currentCoroutineContext().ensureActive(); hush()
            if (!got) { problem = "Couldn’t load ${song.name} here yet. Trying again."; tell(); return false }
            here = port.now()
        } else if (here.queue.map { it.ref } != n.queue.map { it.ref }) port.queue(n.queue)
        if (here.repeat != n.repeat) port.repeat(n.repeat)
        if (here.playing != n.playing) { hush(); if (n.playing) { port.seek(clamp(s.reached(time.now) + lead, song.duration)); port.play() } else { port.pause(); port.seek(n.second) } }
        else if (!n.playing && abs(here.second - n.second) > .1) port.seek(n.second)
        return true
    }

    /** The headset and the notification only reach the player here. What they ask of it is meant for the music on every device. */
    private fun asked(was: Now, next: Now) {
        val s = state ?: return; if (clock.wall < hushed) return; val song = s.now.song ?: return
        if (s.now.playing && song.duration > 0 && s.reached(time.now) > song.duration - 3) return
        if (was.song?.ref != next.song?.ref) { if (next.song != null && next.song.ref == s.now.queue.firstOrNull()?.ref) { hush(); send(Cue.Next) } else copy() }
        else if (next.playing != was.playing && next.playing != s.now.playing) { hush(); send(if (next.playing) Cue.Play else Cue.Pause) }
    }

    /** Starts and ends the keeping together, as the devices that sound together change. */
    private fun step() {
        val on = following || mine && group.size > 1
        if (on && keeper?.isActive != true) keeper = scope.launch { launch { clocks() }; keep() } else if (!on && keeper != null) { keeper?.cancel(); keeper = null; inStep = false; port.nudge(null) }
    }
    /** The quickest answer wins, so the clock only gets better. */
    private suspend fun clocks() { var n = 0; while (true) { try { ask("clock", mine()) } catch (e: CancellationException) { throw e } catch (_: Exception) { }; delay(if (++n < 5) 400 else 30_000) } }

    /** Holds the sound here to where the server says the song is. The active device does the same, so all of them meet at one place. */
    private suspend fun keep() {
        val gaps = ArrayDeque<Double>(); var jumped = false
        while (true) {
            delay(400)
            val s = state; val here = port.now(); val song = s?.now?.song; val k = if (mine) known else s?.let(Known::of)
            // Quiet here while the others play, and nobody asked for it: it joins them again.
            if (following && s?.now?.playing == true && !here.playing && clock.wall >= hushed && pending == null && queue.isEmpty() && copying?.isActive != true) copy()
            // A song's last moments are left to end by themselves.
            val ending = song != null && song.duration > 0 && s.reached(time.now) > song.duration - 2
            if (k == null || song == null || ending || !time.synced || !here.playing || !k.playing || !port.ready || here.song?.ref != k.ref) { port.nudge(1f); gaps.clear(); jumped = false; continue }
            gaps.addLast(k.expected(time.now) - port.second()); if (gaps.size < 3) continue; if (gaps.size > 3) gaps.removeFirst()
            // The middle one of the last three, so one odd reading moves nothing.
            val gap = gaps.sorted()[1]
            if (jumped) { lead = Together.lead(lead, gap); jumped = false }
            val close = abs(gap) < if (inStep) .12 else .06; if (close != inStep) { inStep = close; tell() }
            // The active one never jumps: it says where it is, and the others come there.
            if (!Together.far(gap)) port.nudge(Together.rate(gap)) else if (mine) report(true) else { port.seek(k.expected(time.now) + lead); jumped = true; gaps.clear(); delay(1_500) }
        }
    }

    /* ---------- cues for this phone ---------- */

    private fun drain() {
        if (draining || over) return; draining = true
        scope.launch {
            try {
                while (true) {
                    val next = sight?.inbox?.firstOrNull { it.id !in done } ?: break
                    try { finishes[next.id]?.let { deliver(it) } ?: run(next); done += next.id; drainMisses = 0 } catch (e: CancellationException) { throw e } catch (e: Exception) {
                        // Refused for good: that cue is over, whatever it was.
                        if (e is Refused && !e.uncertain) { done += next.id; finishes.remove(next.id); continue }
                        wrong(e, "A request from another device didn’t arrive."); drainMisses++; scope.launch { delay((250L shl drainMisses.coerceAtMost(4)).coerceAtMost(4_000)); drain() }; break
                    }
                }
            } finally { draining = false }
        }
    }

    private suspend fun run(item: Inbox) {
        val o = try { ask("beginV2", mine("commandId" to item.id)) } catch (e: Refused) {
            val code = when (e.code) { "command_expired" -> "expired"; "stale_ownership" -> "superseded"; "target_cannot_play" -> "cannot_play"; else -> throw e }; return finish(item, "", code, e.message)
        }
        val token = o.optString("reservationToken"); val due = item.before ?: o.optDouble("executeBefore")
        if (time.now >= due) return finish(item, token, "expired"); if (!me.canPlay) return finish(item, token, "cannot_play"); if (item.epoch != null && item.epoch != epoch) return finish(item, token, "superseded")
        try {
            val cue = item.cue; if (cue is Cue.TakeOver) return take(item, cue, token, due)
            val was = port.now(); if (!act(cue)) return finish(item, token, "not_found", if (cue.edits) "That song is no longer in the queue." else "That song can’t be played on ${me.name}.")
            if (time.now >= due) return finish(item, token, "expired"); finish(item, token, null, patch = between(was, port.now()))
        } catch (e: CancellationException) { throw e } catch (e: Refused) { throw e } catch (e: Exception) { finish(item, token, "command_failed") }
    }

    private suspend fun act(cue: Cue): Boolean { when (cue) {
        Cue.Play -> port.play(); Cue.Pause -> port.pause(); is Cue.Seek -> port.seek(cue.second); is Cue.Volume -> port.volume(cue.level); is Cue.Shuffle -> port.shuffle(cue.on); is Cue.Repeats -> port.repeat(cue.mode); Cue.Next -> port.next(); Cue.Back -> port.back()
        is Cue.Start -> return port.load(cue.song, cue.queue, cue.second, true); is Cue.TakeOver -> return false; else -> port.queue(edited(port.now().queue, cue) ?: return false)
    }; return true }

    /** Playback comes to this phone: load it silently, wait for the other one to stop, then carry on from the same second. */
    private suspend fun take(item: Inbox, cue: Cue.TakeOver, token: String, due: Double) {
        val n = cue.now; val song = n.song ?: return finish(item, token, "not_found")
        if (!port.load(song, n.queue, clamp(n.second + if (n.playing) (time.now - cue.at).coerceAtLeast(0.0) / 1000 else 0.0, song.duration), false)) return finish(item, token, "not_found")
        val o = ask("prepareV2", mine("commandId" to item.id, "reservationToken" to token)); var second = o.optDouble("positionSec"); var resume = o.optBoolean("resume")
        if (o.optString("status") == "awaiting_release") {
            val until = minOf(due, time.now + 15_000)
            while (true) {
                val r = sight?.inbox?.firstOrNull { it.id == item.id }; if (r?.released != null) { second = r.released; resume = r.resume; break }
                val left = until - time.now; if (left <= 0) return finish(item, token, "owner_unreachable")
                val news = CompletableDeferred<Unit>(); waiting += news; withTimeoutOrNull(left.toLong() + 1) { news.await() }; waiting -= news
            }
        }
        port.seek(second); if (resume) port.play(); val s = state
        finish(item, token, null, patch = between(s?.now ?: Now(), port.now().copy(second = second, playing = resume)), at = s?.rev)
    }

    private suspend fun finish(item: Inbox, token: String, code: String?, error: String? = null, patch: Change? = null, at: Int? = null) = deliver(finishes.getOrPut(item.id) { Finish(item, token, code, error, patch?.takeIf { !it.empty }, at ?: state?.rev) })

    /** The answer must arrive, so it is repeated until the server takes it or the cue no longer matters. */
    private suspend fun deliver(f: Finish) {
        var tries = 0
        while (true) {
            try {
                val outcome = JSONObject().put("ok", f.code == null).putOpt("code", f.code).putOpt("error", f.error)
                val o = ask("completeV2", mine("commandId" to f.item.id, "reservationToken" to f.token, "outcome" to outcome, "patch" to f.patch?.json(), "rev" to f.rev.takeIf { f.patch != null }))
                if (o.optString("status") == "completed") { finishes.remove(f.item.id); return }; f.rev = o.optInt("currentRev"); tries = 0
            } catch (e: Refused) {
                if (f.code == null && (e.code == "device_not_active" || e.code == "stale_ownership")) { f.code = "superseded"; f.error = "Playback moved before this finished."; f.patch = null; f.rev = null; tries = 0 } else if (!e.uncertain) throw e
            }
            val news = CompletableDeferred<Unit>(); waiting += news; withTimeoutOrNull((250L shl (tries++).coerceAtMost(4)).coerceAtMost(4_000)) { news.await() }; waiting -= news
        }
    }

    companion object {
        const val BEAT = 60_000L
        /** How long a paused device stays where the music is. */
        const val IDLE = 10 * 60_000.0
        /** How long the other device has to pick a cue up. */
        private const val PATIENCE = 4_000L
        private const val GRACE = 2_000L
    }
}
