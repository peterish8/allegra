package com.peterish8.luvlyrics.live

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.BuildConfig
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Together
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.strings
import com.peterish8.luvlyrics.core.text
import com.peterish8.luvlyrics.play.Outside
import com.peterish8.luvlyrics.play.Repeat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import kotlin.math.abs

data class Gathering(val id: String, val host: String, val leader: String, val epoch: Int, val speaker: Boolean, val people: Int, val handoffFrom: String?, val privateRoom: Boolean = false)
data class Person(val id: String, val name: String, val host: Boolean, val listens: Boolean, val controls: Boolean, val suggests: Boolean, /** The colours of their circle, a [com.peterish8.luvlyrics.ui.Tide]'s name. */ val flow: String? = null)
/** What this phone's player does for the room: it is heard, it runs unheard, or it rests. */
enum class Part { Heard, Unheard, Rests }
/** [quiet] is the listener wanting only a remote. The one that [leads] runs on unheard, because only its player can tell that a song has ended. */
fun partOf(speaker: Boolean, leads: Boolean, listens: Boolean, quiet: Boolean) = when { speaker -> if (leads) Part.Heard else Part.Rests; !listens -> Part.Rests; !quiet -> Part.Heard; leads -> Part.Unheard; else -> Part.Rests }
data class Entry(val id: String, val song: Song, val by: String)
data class RoomPick(val song: Song, val shared: Boolean, val mine: Boolean)

/** Where the room's song is: [second] at the server's time [at], moving while [playing]. [sequence] goes up with every change; [track] with every new song. */
data class Anchor(val leader: String, val epoch: Int, val sequence: Int, val track: Int, val entry: String?, val applied: Int, val pending: Boolean, val song: Song?, val second: Double, val playing: Boolean, val at: Double, val rate: Double) {
    fun position(server: Double) = clamp(second + if (playing) (server - at).coerceAtLeast(0.0) / 1000 * rate else 0.0, song?.duration ?: 0)
}

/** What the server says about a room, as this app reads it. */
object RoomDecode {
    fun room(o: JSONObject) = Gathering(o.optString("roomId"), o.optString("hostUserId"), o.optString("leaderUserId"), o.optInt("leaderEpoch"), o.optString("mode") == "speaker", o.optInt("memberCount"), o.text("handoffFromUserId"), o.optBoolean("privateRoom"))
    fun people(v: Any?) = (v as? JSONArray).objects().map { Person(it.optString("userId"), it.optString("displayName"), it.optString("role") == "host", it.optString("mode") == "listen", it.optBoolean("canControl"), it.optBoolean("canSuggest"), it.text("flow")) }
    fun entries(o: JSONObject) = o.optJSONArray("entries").objects().mapNotNull { e -> e.optJSONObject("song")?.let(Song::fromSnapshot)?.let { Entry(e.optString("entryId"), it, e.optString("addedByName")) } }
    fun anchor(o: JSONObject) = Anchor(o.optString("leaderUserId"), o.optInt("leaderEpoch"), o.optInt("sequence"), o.optInt("trackEpoch"), o.text("queueEntryId"), o.optInt("outputAppliedSequence"), o.optBoolean("barrierPending"), o.optJSONObject("song")?.let(Song::fromSnapshot), o.optDouble("positionSec", 0.0), o.optBoolean("playing"), o.optDouble("effectiveAtMs", 0.0), o.optDouble("playbackRate", 1.0))
    fun picks(o: JSONObject, me: String) = o.optJSONArray("picks").objects().mapNotNull { p -> p.optJSONObject("song")?.let(Song::fromSnapshot)?.let { RoomPick(it, p.optString("kind") == "shared", me in p.optJSONArray("forUserIds").strings()) } }
}

/** How long a LuvLink code is. */
const val CODE = 8
/** The code in what was typed or pasted: the code itself, however it is spaced, or the whole invite link with words around it. */
fun codeIn(typed: String): String { val link = Regex("/join/([A-Za-z0-9]+)").find(typed)?.groupValues?.get(1); return (link ?: typed).uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(CODE) }

/**
 * LuvLink: people listening to the same song at the same second, each on their own phone or all through one speaker. The server
 * keeps one anchor (docs/luvlink-contract.md); this class makes the phone's player follow it and turns every button into a
 * change of it. It never listens to its own player for orders, except for the headset and the notification, which only it can hear.
 */
class LinkRoom(private val app: App) {
    private val box = app.getSharedPreferences("room", Context.MODE_PRIVATE)
    var room by mutableStateOf<Gathering?>(null); private set
    var people by mutableStateOf<List<Person>>(emptyList()); private set
    var entries by mutableStateOf<List<Entry>>(emptyList()); private set
    var anchor by mutableStateOf<Anchor?>(null); private set
    var present by mutableStateOf<Set<String>>(emptySet()); private set
    var picks by mutableStateOf<List<RoomPick>?>(null); private set
    var code by mutableStateOf<String?>(null); private set
    var busy by mutableStateOf(false); private set
    var problem by mutableStateOf<String?>(null)
    /** A room this phone was in when the app closed. It is only entered again when the listener says so. */
    var left by mutableStateOf<String?>(null); private set
    private var id by mutableStateOf<String?>(null)
    val on get() = id != null

    private var scope: CoroutineScope? = null
    private var stops: List<() -> Unit> = emptyList()
    private var applying: Job? = null
    private var quietUntil = 0L
    private var revision = 0
    private var ended = -1
    private var handed = -1
    private var token: String? = null
    private var loop = Repeat.Off
    private val order = Mutex()
    private val time = ServerTime({ System.currentTimeMillis() }, { SystemClock.elapsedRealtime() })

    private val meId get() = app.account.owner
    val me get() = people.firstOrNull { it.id == meId }
    val hosting get() = room?.host == meId
    val controls get() = me?.let { it.controls || it.host } == true
    /** The listener wants no sound from this phone, only the buttons. That is between them and this phone, so the server is not asked. */
    var quiet by mutableStateOf(false); private set
    private val part: Part get() { val r = room ?: return Part.Rests; return partOf(r.speaker, r.leader == meId, me?.listens == true, quiet) }
    /** This phone's player runs with the room, heard or not. */
    val output: Boolean get() = part != Part.Rests
    val invite get() = code?.let { "${BuildConfig.API_URL}/luvlink/join/$it" }

    private val outside = object : Outside {
        override val now: Now get() { val a = anchor; return Now(a?.song, entries.map { it.song }, a != null && (a.playing || a.pending)) }
        override val name get() = room?.let { r -> if (r.host == meId) "your LuvLink" else people.firstOrNull { it.host }?.let { "${it.name}’s LuvLink" } } ?: "LuvLink"
        override val away get() = part != Part.Heard
        override fun position() = anchor?.position(time.now) ?: 0.0
        override fun send(cue: Cue) = ask(cue)
    }

    /* ---------- coming and going ---------- */

    fun start(owner: String) { if (owner.isNotEmpty() && !on) { left = box.getString("id:$owner", null) } }
    private suspend fun call(name: String, vararg args: Pair<String, Any?>): Any? = app.wire.ask("luvLink:$name", JSONObject().also { o -> id?.let { o.put("roomId", it) }; for ((k, v) in args) o.put(k, v ?: JSONObject.NULL) })
    private suspend fun askTime() { val at = id ?: return; var sent = 0L; var got = 0L; runCatching { app.wire.timed("luvLink:getServerTime", JSONObject().put("roomId", at)) { s, g -> sent = s; got = g } as JSONObject }.onSuccess { if (got > 0) time.heard(sent, it.optDouble("serverAtMs"), got) } }
    private fun command() = "ll-${UUID.randomUUID()}"

    /** Runs one thing the listener asked for, with one place for "busy" and for what went wrong. */
    fun run(what: suspend () -> Unit) { if (busy) return; app.scope.launch { busy = true; problem = null; try { if (withTimeoutOrNull(PATIENCE) { what(); true } == null) problem = "That took too long. Try again." } catch (e: CancellationException) { throw e } catch (e: Refused) { problem = if (e.code == null || e.code == "offline") "That didn’t get through. Try again." else e.message } finally { busy = false } } }

    private val myName get() = app.account.name?.trim()?.ifEmpty { null } ?: "Listener"
    val saved = SavedRooms { app.wire }
    /** A saved room's own name. A room made just for once has none. */
    var title by mutableStateOf<String?>(null); private set

    fun makeRoom(names: List<String>, name: String, icon: Int, colour: Int, done: () -> Unit) = run {
        val id = saved.save(names, name, icon, colour)
        enter(saved.open(id, myName), null, name)
        done()
        app.nav.show(null)
    }

    fun visit(place: SavedRoom) = run { enter(saved.open(place.id, myName), null, place.title) }

    fun create() = run { val o = app.wire.ask("luvLink:createRoom", JSONObject().put("displayName", myName)) as JSONObject; enter(o.optString("roomId"), o.optString("code")) }
    fun join(typed: String) = run { val c = codeIn(typed); val o = app.wire.ask("luvLink:joinRoom", JSONObject().put("code", c).put("displayName", myName)) as JSONObject; enter(o.optString("roomId"), c) }
    fun rejoin() { val r = left ?: return; enter(r, box.getString("code:$meId", null), box.getString("title:$meId", null)) }
    /** Out at once, whatever the network does; the server hears of it as soon as it can. A guest who left by mistake can go back in. */
    fun leave() {
        val r = id ?: return; val end = hosting; val back = code; exit(); busy = false; problem = null
        app.say(if (end) "The LuvLink has ended. Your music carries on." else "You left the LuvLink", if (end || back == null) null else ({ join(back) }))
        app.scope.launch { try { app.wire.ask(if (end) "luvLink:closeRoom" else "luvLink:leaveRoom", JSONObject().put("roomId", r)) } catch (e: Refused) { if (end) app.say("The room may still be open for the others. It closes by itself soon.") } }
    }
    fun forgetLeft() { left?.let { r -> app.scope.launch { runCatching { app.wire.ask("luvLink:leaveRoom", JSONObject().put("roomId", r)) } } }; left = null; box.edit().remove("id:$meId").remove("code:$meId").apply() }

    /** [invite] is the code of this room. Leaving another one clears whatever code was there, so it is set after that. */
    private fun enter(room: String, invite: String?, name: String? = null) {
        exit(); id = room; code = invite; title = name; quiet = false; left = null; box.edit().putString("id:$meId", room).putString("code:$meId", code).putString("title:$meId", name).apply()
        val s = app.scope + SupervisorJob(); scope = s; val at = JSONObject().put("roomId", room); loop = app.player.ownRepeat; app.player.here { changeRepeat(Repeat.Off) }; app.player.outside = outside
        stops = listOf(
            app.wire.watch("luvLink:getRoom", at) { v -> if (v == null) { if (id == room) { exit(); app.say("That LuvLink has ended") } } else { this.room = RoomDecode.room(v as JSONObject); follow() } },
            app.wire.watch("luvLink:getMembers", at) { people = RoomDecode.people(it); follow() },
            app.wire.watch("luvLink:getQueue", at) { v -> (v as? JSONObject)?.let { entries = RoomDecode.entries(it); revision = it.optInt("revision") } },
            app.wire.watch("luvLink:getPlayback", at) { v -> anchor = (v as? JSONObject)?.let(RoomDecode::anchor); known = true; follow() },
            app.wire.watch("luvLink:getPresence", at) { present = (it as? JSONArray).strings().toSet() })
        app.player.onEnd = { if (output && anchor?.leader == meId) next(natural = true) }
        val visit = command()
        s.launch { repeat(5) { askTime(); if (it == 0) follow(again = true); delay(400) } }
        // A phone playing the room in someone's pocket is still a live speaker, so it keeps saying so.
        s.launch { while (true) { if (app.inFront || app.player.sounding) runCatching { token = (call("heartbeat", "sessionId" to visit) as JSONObject).text("sessionToken") }; delay(60_000) } }
        s.launch { while (true) { delay(30_000); val a = anchor; if (app.inFront && a?.playing == true && a.leader == meId && output) runCatching { commit(a.song, a.entry, a.position(time.now), true, intent = "checkpoint") } } }
        s.launch { while (true) { delay(250); if (anchor?.playing == true && app.inFront) app.player.pulse() } }
        s.launch { snapshotFlow { app.player.sounding }.drop(1).collect { heardFromHeadset(it) } }
        s.launch { keepTogether() }
        // The clock is asked again now and then: the quickest answer wins, so it only gets better.
        s.launch { while (true) { delay(60_000); askTime() } }
        s.launch { snapshotFlow { app.inFront }.drop(1).collect { if (it) { askTime(); follow(again = true) } } }
    }

    /** Whatever is playing carries on; it only stops being shared. */
    private fun exit() {
        val room = id ?: return; val bye = token; if (bye != null) app.scope.launch { runCatching { app.wire.ask("luvLink:disconnectPresence", JSONObject().put("roomId", room).put("sessionToken", bye)) } }
        stops.forEach { it() }; stops = emptyList(); scope?.cancel(); scope = null; applying = null; id = null; this.room = null; people = emptyList(); entries = emptyList(); anchor = null; known = false; picks = null; present = emptySet(); token = null; ended = -1; handed = -1; seen = null
        box.edit().remove("id:$meId").remove("code:$meId").remove("title:$meId").apply(); code = null; title = null
        // Without sound until now, it does not break into the silence by itself.
        if (quiet && app.player.sounding) app.player.hush(); quiet = false; app.player.mute(false)
        app.player.nudge(app.player.speed); app.player.outside = null; app.player.onEnd = {}; app.player.here { changeRepeat(loop) }; if (app.player.sounding) app.autoplay.fill()
    }
    /** Signing out: the seat is given up, and this phone forgets the room. */
    suspend fun stop() { if (on) { withTimeoutOrNull(2_000) { runCatching { if (hosting) call("closeRoom") else call("leaveRoom") } }; exit() }; left = null }

    /* ---------- following the room ---------- */

    private val PATIENCE = 20_000L
    private var known = false
    private var seen: List<Any?>? = null
    private fun follow(again: Boolean = false) {
        val r = room ?: return; if (me == null || !known) return; val a = anchor
        app.player.mute(part == Part.Unheard)
        val state = listOf(r.epoch, r.speaker, r.handoffFrom, me?.listens, a?.sequence, a?.pending, quiet); if (state == seen && !again) return; seen = state
        applying?.cancel(); applying = scope?.launch { try { apply() } catch (e: CancellationException) { throw e } catch (_: Refused) { delay(2_000); follow(again = true) } }
    }

    private suspend fun apply() {
        val r = room ?: return; val a = anchor; val p = app.player
        if (r.handoffFrom == meId) {
            // The new speaker waits for this one to be silent.
            if (handed == r.epoch) return; if (!p.silence()) { problem = "This phone hasn’t stopped yet. The new speaker will wait."; delay(1_000); return follow(again = true) }
            call("acknowledgeSpeakerHandoff", "expectedLeaderEpoch" to r.epoch); handed = r.epoch; return
        }
        if (r.handoffFrom != null) return
        if (a == null) { val s = p.ownSong; if (r.leader == meId && controls && s != null && !s.onPhone) commit(s, null, p.ownPosition().toDouble(), p.sounding, true); return }
        // The others wait for everyone who listens. A phone that only wants the buttons says at once that it is no reason to wait.
        if (!output) { hold(); p.hush(); if (quiet && a.pending && !r.speaker) call("reportReady", "trackEpoch" to a.track, "ready" to true); return }
        val song = a.song ?: return p.hush()
        hold(3_000)
        // A song that is here and only paused is not fetched again: going on after a pause has to be as quick as the pause was.
        if (p.ownSong?.ref == song.ref && (p.sounding || p.loaded)) p.here { follow(emptyList()) } else if (!load(song, a)) return
        if (a.pending) { if (!r.speaker || r.leader == meId) call("reportReady", "trackEpoch" to a.track, "ready" to true); return }
        val now = anchor?.takeIf { !it.pending } ?: return; val at = now.position(time.now); hold()
        // Anything smaller is closed without a break, by [keepTogether].
        if (abs(p.heardPosition() - at) >(if (now.playing) .25 else .1)) {
            val target = if (now.playing) minOf(at + lead, maxOf(at, song.duration - 1.0)) else at
            p.here { seek(p.late.mediaAt(target).toFloat()) }
        }
        if (p.sounding != now.playing) p.here { toggle() }
        if (r.speaker && now.applied < now.sequence) { if (withTimeoutOrNull(1_800) { while (p.sounding != now.playing) delay(40); true } == true) call("acknowledgePlaybackIntent", "sequence" to now.sequence, "leaderEpoch" to now.epoch) }
    }

    /** How far ahead a jump aims, learnt from where this phone's jumps land. */
    private var lead = .2

    /** While the room plays, this phone is held to where the room says the song is, not only when something changes. */
    private suspend fun keepTogether() {
        val gaps = ArrayDeque<Double>(); var jumped = false
        while (true) {
            delay(400)
            val a = anchor; val p = app.player
            // A song's last moments are left to end by themselves.
            val ending = a?.song?.let { it.duration > 0 && a.position(time.now) > it.duration - 2 } == true
            if (a == null || !a.playing || a.pending || ending || !time.synced || !output || room?.handoffFrom != null || !p.sounding || !p.loaded || p.ownSong?.ref != a.song?.ref) { p.nudge(a?.rate?.toFloat() ?: 1f); gaps.clear(); jumped = false; continue }
            gaps.addLast(a.position(time.now) - p.heardPosition()); if (gaps.size < 3) continue
            if (gaps.size > 3) gaps.removeFirst()
            // The middle one of the last three, so one odd reading moves nothing.
            val gap = gaps.sorted()[1]
            if (jumped) { lead = Together.lead(lead, gap); jumped = false }
            if (Together.far(gap)) { hold(); p.here { seek(p.late.mediaAt(a.position(time.now) + lead).toFloat()) }; jumped = true; gaps.clear(); delay(1_500) }
            else p.nudge((a.rate * Together.rate(gap)).toFloat())
        }
    }

    private suspend fun load(song: Song, a: Anchor): Boolean {
        for (wait in listOf(0L, 2_000L, 5_000L, 12_000L)) {
            delay(wait); hold(16_000); if (app.player.lay(listOf(song), app.player.late.mediaAt(a.position(time.now)), false, "LuvLink")) { hold(); problem = null; return true }
            problem = "Couldn’t load ${song.name} yet. This phone will try again."
        }
        return false
    }

    /** What the player does because of the room is not the listener speaking. */
    private fun hold(ms: Long = 1_200) { quietUntil = SystemClock.elapsedRealtime() + ms }
    private fun heardFromHeadset(sounding: Boolean) { val a = anchor ?: return; if (!output || a.pending || a.playing == sounding || SystemClock.elapsedRealtime() < quietUntil || ended == a.track) return
        // The song simply ran out here; the speaker moves the room on.
        if (!sounding && a.position(time.now) >= (a.song?.duration ?: 0) - 2)  return
        if (controls) ask(if (sounding) Cue.Play else Cue.Pause) else follow(again = true) }

    /* ---------- asking the room ---------- */

    private suspend fun commit(song: Song?, entry: String?, second: Double, playing: Boolean, fresh: Boolean = false, intent: String = "control") = order.withLock {
        val r = room ?: return@withLock; val a = anchor; val turned = fresh || song?.ref != a?.song?.ref; val track = (a?.track ?: 0) + if (turned) 1 else 0; val at = time.now
        val o = call("publishPlayback", "commandId" to command(), "expectedLeaderEpoch" to (a?.epoch ?: r.epoch), "expectedSequence" to (a?.sequence ?: 0), "trackEpoch" to track, "intent" to intent, "queueEntryId" to entry, "song" to song?.snapshot(),
            "positionSec" to second.coerceAtLeast(0.0), "playing" to playing, "playbackRate" to (a?.rate ?: 1.0), "effectiveAtMs" to at) as JSONObject
        val sequence = o.optInt("sequence"); if ((anchor?.sequence ?: -1) < sequence) { val waits = playing && turned; anchor = Anchor(a?.leader ?: r.leader, a?.epoch ?: r.epoch, sequence, track, entry, a?.applied ?: 0, waits, song, second, playing && !waits, if (playing && !waits) at else o.optDouble("serverAtMs"), a?.rate ?: 1.0); follow() }
    }

    private fun ask(cue: Cue) {
        if (room == null || !known) return; if (!controls) return app.say("The host decides what plays here")
        app.scope.launch { try { answer(cue) } catch (e: CancellationException) { throw e } catch (e: Refused) { app.say(if (e.code == "stale_sequence" || e.uncertain) "The room moved on. Try again." else e.message ?: "That didn’t get through") } }
    }
    private suspend fun answer(cue: Cue) {
        val a = anchor
        when (cue) {
            Cue.Play -> a?.song?.let { commit(it, a.entry, a.position(time.now), true) }
            // Silence here does not wait for the server. When it says no, the room is followed again and the sound comes back.
            Cue.Pause -> a?.song?.let { val at = a.position(time.now); hold(); if (output) app.player.hush(); anchor = a.copy(playing = false, pending = false, second = at)
                try { commit(it, a.entry, at, false) } catch (e: Refused) { if (anchor?.sequence == a.sequence) anchor = a; follow(again = true); throw e } }
            is Cue.Seek -> a?.song?.let { commit(it, a.entry, cue.second, a.playing) }; Cue.Back -> a?.song?.let { commit(it, a.entry, 0.0, a.playing) }; Cue.Next -> next(natural = false)
            is Cue.Start -> {
                if (cue.song.onPhone) return app.say("That song is only on this phone, so the room can’t hear it")
                val i = entries.indexOfFirst { it.song.ref == cue.song.ref }; val row = i >= 0 && entries.drop(i + 1).map { it.song.ref } == cue.queue.map { it.ref }
                commit(cue.song, entries.getOrNull(i)?.id, 0.0, true, true); if (!row) add(cue.queue.filter { !it.onPhone }.take(QUEUE_LIMIT), false)
            }
            is Cue.Add -> { val s = cue.songs.filter { !it.onPhone }; if (s.isEmpty()) app.say("That song is only on this phone, so the room can’t hear it") else add(s.take(QUEUE_LIMIT), cue.next) }
            is Cue.Remove -> entries.getOrNull(cue.index)?.takeIf { it.song.ref == cue.ref }?.let { drop(it) }
            is Cue.Move -> { val e = entries.getOrNull(cue.from) ?: return; val rest = entries - e; entries = rest.toMutableList().apply { add(cue.to.coerceIn(0, size), e) }; move(e, rest.getOrNull(cue.to)) }
            Cue.Clear -> for (e in entries.toList()) drop(e)
            is Cue.Volume -> app.player.here { changeVolume(cue.level.toFloat()) }
            is Cue.Shuffle, is Cue.Repeats, is Cue.TakeOver -> app.say("A LuvLink plays its queue in order")
        }
    }
    private suspend fun add(songs: List<Song>, next: Boolean) { for (s in if (next) songs.reversed() else songs) call("addQueueItem", "commandId" to command(), "song" to s.snapshot(), "next" to next).let { revision = (it as JSONObject).optInt("revision", revision) } }
    private suspend fun drop(e: Entry) { entries = entries - e; revision = (call("removeQueueItem", "commandId" to command(), "entryId" to e.id, "expectedRevision" to revision) as JSONObject).optInt("revision") }
    private suspend fun move(e: Entry, before: Entry?) { revision = (call("moveQueueItem", "commandId" to command(), "entryId" to e.id, "beforeEntryId" to before?.id, "expectedRevision" to revision) as JSONObject).optInt("revision") }

    private fun next(natural: Boolean) {
        val track = anchor?.track ?: return; if (natural) { if (ended == track || anchor?.playing != true) return; ended = track }
        // Only this phone knows the song ended, so a lost message is sent again.
        scope?.launch { for (wait in if (natural) listOf(0L, 1_500L, 4_000L) else listOf(0L)) {
            delay(wait); val a = anchor?.takeIf { it.track == track } ?: return@launch; val e = entries.firstOrNull()
            try { if (e != null) commit(e.song, e.id, 0.0, true, true, if (natural) "natural_end" else "control") else a.song?.let { commit(it, a.entry, it.duration.toDouble(), false) }; return@launch } catch (x: CancellationException) { throw x } catch (x: Refused) { if (!natural) app.say(x.message ?: "That didn’t get through") }
        }; if (natural) ended = -1 }
    }

    /* ---------- the room page ---------- */

    fun play(e: Entry) = ask(Cue.Start(e.song, entries.drop(entries.indexOf(e) + 1).map { it.song }))
    fun speaker(on: Boolean) = run { call("setRoomMode", "mode" to if (on) "speaker" else "listen") }
    fun listenHere(on: Boolean) { if (quiet == on) { quiet = !on; follow() } }
    fun makeSpeaker(p: Person) = run { call("setSpeaker", "commandId" to command(), "targetUserId" to p.id) }
    fun allow(p: Person, on: Boolean) = run { call("setController", "targetUserId" to p.id, "canControl" to on) }
    fun suggest(on: Boolean) = run { call("setSuggestionsConsent", "enabled" to on) }
    fun freshPicks() = run { picks = RoomDecode.picks(call("refreshGroupPicks") as JSONObject, meId) }
    fun newCode() = run { code = (call("regenerateInvite") as JSONObject).optString("code"); box.edit().putString("code:$meId", code).apply() }
    fun closeDoor() = run { call("revokeInvite"); code = null; box.edit().remove("code:$meId").apply() }
    /** The suggestions are only followed while the page shows them. */
    fun watchPicks(): () -> Unit { val r = id ?: return {}; return app.wire.watch("luvLink:getGroupPicks", JSONObject().put("roomId", r)) { v -> (v as? JSONObject)?.let { picks = RoomDecode.picks(it, meId) } } }
}
