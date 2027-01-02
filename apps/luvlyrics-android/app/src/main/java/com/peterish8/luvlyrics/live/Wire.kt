package com.peterish8.luvlyrics.live

import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.strings
import com.peterish8.luvlyrics.core.text
import com.peterish8.luvlyrics.play.Repeat
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs

/*
 * What Allegra's devices say to each other, as convex/connect.ts stores it. The rules here are the ones in packages/connect,
 * which the website and the previous LuvLyrics run: a change to one is a change to all three.
 */

/** The most songs a queue carries between devices. */
const val QUEUE_LIMIT = 50
/** The way of talking this app knows. Below 3, a device cannot remove, move or clear queued songs; below 4, it cannot sound together with another. */
const val PROTOCOL = 4
const val QUEUE_EDITS = 3
const val TOGETHER = 4

data class Device(val id: String, val name: String, val kind: String, val canPlay: Boolean, val online: Boolean, val protocol: Int)

/** A player at one moment. [queue] is what follows [song]. */
data class Now(val song: Song? = null, val queue: List<Song> = emptyList(), val playing: Boolean = false, val second: Double = 0.0, val volume: Double = 1.0, val shuffle: Boolean = false, val repeat: Repeat = Repeat.Off) {
    fun json(): JSONObject = JSONObject().putOpt("song", song?.snapshot()).put("queue", queue.wire()).put("isPlaying", playing).put("positionSec", second).put("volume", volume).put("shuffle", shuffle).put("repeat", repeat.wire)
    companion object {
        fun of(o: JSONObject): Now? {
            val second = o.optDouble("positionSec"); val volume = o.optDouble("volume"); if (!second.isFinite() || !volume.isFinite()) return null
            val song = o.optJSONObject("song"); val current = song?.let { Song.fromSnapshot(it) ?: return null }
            return Now(current, o.optJSONArray("queue").objects().mapNotNull(Song::fromSnapshot), o.optBoolean("isPlaying"), second.coerceAtLeast(0.0), volume.coerceIn(0.0, 1.0), o.optBoolean("shuffle"), repeatOf(o.optString("repeat")))
        }
    }
}

/**
 * The account's player. [at] is the server's time when [Now.second] was true. [epoch] goes up each time playback moves to another
 * device. [together] are the devices that sound at the same time, the active one among them; empty when it plays alone.
 */
data class Shared(val now: Now, val active: String?, val at: Double, val rev: Int, val epoch: Int, val handoff: String? = null, val handoffTo: String? = null, val together: Set<String> = emptySet()) {
    /** How far the song has come at the server's time [server], past its end if nobody has said what came after it. */
    fun reached(server: Double) = now.second + if (now.playing) (server - at).coerceAtLeast(0.0) / 1000 else 0.0
    companion object {
        fun of(o: JSONObject): Shared? { val h = o.optJSONObject("handoff"); val at = o.optDouble("positionAt"); if (!at.isFinite()) return null; return Shared(Now.of(o) ?: return null, o.text("activeDeviceId"), at, o.optInt("rev"), o.optInt("ownershipEpoch"), h?.text("commandId"), h?.text("toDeviceId"), o.optJSONArray("together").strings().toSet()) }
    }
}

/** One thing to ask of the device that plays. */
sealed interface Cue {
    data object Play : Cue
    data object Pause : Cue
    data object Next : Cue
    data object Back : Cue
    data object Clear : Cue
    data class Seek(val second: Double) : Cue
    data class Volume(val level: Double) : Cue
    data class Shuffle(val on: Boolean) : Cue
    data class Repeats(val mode: Repeat) : Cue
    data class Start(val song: Song, val queue: List<Song> = emptyList(), val second: Double = 0.0) : Cue
    data class Add(val songs: List<Song>, val next: Boolean = false) : Cue
    /** [index] is where the sender saw the song; [ref] is what must be there. */
    data class Remove(val index: Int, val ref: String) : Cue
    data class Move(val from: Int, val to: Int, val ref: String) : Cue
    /** Playback moves to this device. Only the server sends it. */
    data class TakeOver(val now: Now, val at: Double) : Cue

    val kind: String get() = when (this) { Play -> "play"; Pause -> "pause"; Next -> "next"; Back -> "prev"; Clear -> "queue_clear"; is Seek -> "seek"; is Volume -> "volume"; is Shuffle -> "shuffle"; is Repeats -> "repeat"; is Start -> "play_song"; is Add -> "queue_add"; is Remove -> "queue_remove"; is Move -> "queue_move"; is TakeOver -> "take_over" }
    val args: JSONObject? get() = when (this) {
        is Seek -> JSONObject().put("sec", second); is Volume -> JSONObject().put("v", level); is Shuffle -> JSONObject().put("on", on); is Repeats -> JSONObject().put("mode", mode.wire)
        is Start -> JSONObject().put("song", song.snapshot()).put("queue", queue.take(QUEUE_LIMIT).wire()).also { if (second > 0) it.put("positionSec", second) }
        is Add -> JSONObject().put("song", songs.first().snapshot()).also { if (songs.size > 1) it.put("more", songs.drop(1).take(QUEUE_LIMIT - 1).wire()); if (next) it.put("next", true) }
        is Remove -> JSONObject().put("index", index).put("ref", ref); is Move -> JSONObject().put("from", from).put("to", to).put("ref", ref); else -> null
    }
    val edits get() = this is Add || this is Remove || this is Move || this == Clear

    companion object {
        fun of(kind: String, a: JSONObject): Cue? {
            fun number(k: String) = a.optDouble(k).takeIf { it.isFinite() && it >= 0 }
            return when (kind) {
                "play" -> Play; "pause" -> Pause; "next" -> Next; "prev" -> Back; "queue_clear" -> Clear
                "seek" -> number("sec")?.let(::Seek); "volume" -> number("v")?.let { Volume(it.coerceAtMost(1.0)) }; "shuffle" -> Shuffle(a.optBoolean("on")); "repeat" -> Repeats(repeatOf(a.optString("mode")))
                "play_song" -> a.optJSONObject("song")?.let(Song::fromSnapshot)?.let { Start(it, a.optJSONArray("queue").objects().mapNotNull(Song::fromSnapshot).take(QUEUE_LIMIT), number("positionSec") ?: 0.0) }
                "queue_add" -> a.optJSONObject("song")?.let(Song::fromSnapshot)?.let { Add(listOf(it) + a.optJSONArray("more").objects().mapNotNull(Song::fromSnapshot), a.optBoolean("next")) }
                "queue_remove" -> a.text("ref")?.let { Remove(a.optInt("index"), it) }; "queue_move" -> a.text("ref")?.let { Move(a.optInt("from"), a.optInt("to"), it) }
                "take_over" -> a.optJSONObject("state")?.let { s -> Now.of(s)?.let { TakeOver(it, s.optDouble("positionAt", 0.0)) } }
                else -> null
            }
        }
    }
}

/** A cue addressed to this phone. */
data class Inbox(val id: String, val cue: Cue, val made: Double, val before: Double?, val epoch: Int?, val released: Double?, val resume: Boolean)
/** What became of a cue this phone sent. [began] means the other device has it and is working on it. */
data class Outcome(val id: String, val status: String, val began: Boolean, val code: String?, val error: String?)
/** Everything the account's devices know, at one moment. */
data class Sight(val devices: List<Device>, val state: Shared?, val inbox: List<Inbox>, val outcomes: List<Outcome>)

object Decode {
    fun devices(v: Any?): List<Device>? = (v as? JSONArray)?.objects()?.mapNotNull { o -> o.text("deviceId")?.let { Device(it, o.optString("name"), o.optString("kind"), o.optBoolean("canPlay"), o.optBoolean("isOnline"), o.optInt("protocolVersion", 1)) } }
    fun inbox(v: Any?): List<Inbox>? = (v as? JSONArray)?.objects()?.mapNotNull { o ->
        val r = o.optJSONObject("release"); val id = o.text("commandId") ?: return@mapNotNull null; val cue = Cue.of(o.optString("kind"), o.optJSONObject("args") ?: JSONObject()) ?: return@mapNotNull null
        Inbox(id, cue, o.optDouble("createdAt", 0.0), o.optDouble("executeBefore").takeIf { it.isFinite() }, if (o.has("expectedOwnershipEpoch")) o.optInt("expectedOwnershipEpoch") else null, r?.optDouble("positionSec")?.takeIf { it.isFinite() }, r?.optBoolean("resume") == true)
    }?.sortedWith(compareBy({ it.made }, { it.id }))
    fun outcomes(v: Any?): List<Outcome>? = (v as? JSONArray)?.objects()?.mapNotNull { o -> o.text("commandId")?.let { Outcome(it, o.optString("status"), o.optBoolean("began"), o.text("errorCode"), o.text("error")?.take(240)) } }
}

/** The queue after an edit, or null when the song it names has gone. The ref decides; the index only picks between two copies. */
fun edited(q: List<Song>, cue: Cue): List<Song>? {
    fun find(at: Int, ref: String) = if (q.getOrNull(at)?.ref == ref) at else q.indexOfFirst { it.ref == ref }
    return when (cue) {
        is Cue.Add -> if (cue.next) cue.songs + q else q + cue.songs
        is Cue.Remove -> find(cue.index, cue.ref).let { at -> if (at < 0) null else q.filterIndexed { i, _ -> i != at } }
        is Cue.Move -> find(cue.from, cue.ref).let { at -> if (at < 0) null else q.toMutableList().apply { val s = removeAt(at); add(cue.to.coerceIn(0, size), s) } }
        Cue.Clear -> emptyList()
        else -> q
    }
}

/** What the server is known to hold, so the device that plays sends only what differs. */
data class Known(val ref: String?, val length: Int, val queue: List<String>, val playing: Boolean, val second: Double, val at: Double, val volume: Double, val shuffle: Boolean, val repeat: Repeat) {
    fun expected(server: Double): Double = clamp(second + if (playing) (server - at).coerceAtLeast(0.0) / 1000 else 0.0, length)

    /** The server's copy after it took [p] at [server]. Its clock moves only with a position, or when playing changes alone. */
    fun after(p: Change, server: Double): Known {
        val moved = p.second != null; val turned = !moved && p.playing != null && p.playing != playing
        return Known(p.song?.ref ?: ref, p.song?.duration ?: length, p.queue?.map { it.ref } ?: queue, p.playing ?: playing, p.second ?: if (turned) expected(server) else second, if (moved || turned) server else at, p.volume ?: volume, p.shuffle ?: shuffle, p.repeat ?: repeat)
    }
    companion object {
        fun of(s: Shared) = of(s.now, s.at)
        fun of(n: Now, at: Double) = Known(n.song?.ref, n.song?.duration ?: 0, n.queue.map { it.ref }, n.playing, n.second, at, n.volume, n.shuffle, n.repeat)
    }
}

/** The fields to send. Null is "unchanged". */
data class Change(val song: Song? = null, val queue: List<Song>? = null, val playing: Boolean? = null, val second: Double? = null, val volume: Double? = null, val shuffle: Boolean? = null, val repeat: Repeat? = null) {
    val empty get() = this == NONE
    fun json(): JSONObject = JSONObject().putOpt("song", song?.snapshot()).putOpt("queue", queue?.wire()).putOpt("isPlaying", playing).putOpt("positionSec", second).putOpt("volume", volume).putOpt("shuffle", shuffle).putOpt("repeat", repeat?.wire)
    companion object { val NONE = Change() }
}

/** Position this far from where the server expects it is a jump, or drift worth correcting. */
internal const val OFF = 1.5

/**
 * What the playing device must tell the server. An empty player says nothing about song, queue or position, so a phone that has
 * only just opened cannot wipe what the account holds.
 */
fun plan(n: Now, k: Known, server: Double, jumped: Boolean, drift: Boolean, far: Double = OFF): Change {
    val song = n.song; val has = song != null; val turned = has && song!!.ref != k.ref
    val queue = has && n.queue.map { it.ref } != k.queue; val play = n.playing != k.playing && (has || !n.playing); val at = clamp(n.second, song?.duration ?: 0)
    val off = has && !turned && abs(at - k.expected(server)) > far; val place = has && (turned || play || off && (jumped || drift))
    return Change(song.takeIf { turned }, n.queue.takeIf { queue }, n.playing.takeIf { place || play }, at.takeIf { place }, n.volume.takeIf { it != k.volume }, n.shuffle.takeIf { it != k.shuffle }, n.repeat.takeIf { it != k.repeat })
}

/** What a cue changed on this device. */
fun between(was: Now, now: Now): Change {
    val at = clamp(now.second, now.song?.duration ?: 0); val moved = was.playing != now.playing || was.second != at
    return Change(now.song.takeIf { was.song?.ref != now.song?.ref }, now.queue.takeIf { q -> q.map { it.ref } != was.queue.map { it.ref } }, now.playing.takeIf { moved }, at.takeIf { moved }, now.volume.takeIf { it != was.volume }, now.shuffle.takeIf { it != was.shuffle }, now.repeat.takeIf { it != was.repeat })
}

fun clamp(second: Double, length: Int): Double { val s = if (second.isFinite()) second.coerceAtLeast(0.0) else 0.0; return if (length > 0) s.coerceAtMost(length.toDouble()) else s }
val Repeat.wire get() = name.lowercase()
fun repeatOf(s: String) = Repeat.entries.firstOrNull { it.wire == s } ?: Repeat.Off
private fun List<Song>.wire() = JSONArray().also { a -> forEach { a.put(it.snapshot()) } }

/**
 * The server's clock, worked out from request and answer pairs. The quickest round trip wins, and between samples it runs on time
 * that cannot be changed, so a phone with the wrong time still agrees with the others.
 */
class ServerTime(private val wall: () -> Long, private val steady: () -> Long) {
    private var server = 0.0; private var at = 0.0; private var trip = Long.MAX_VALUE; private var taken = 0L; private var offset = 0.0
    fun sent() = steady()
    /** True once the server's clock has answered; until then [now] is only this phone's. */
    val synced: Boolean get() = trip != Long.MAX_VALUE
    /** The server said [serverNow] in an answer that came in at [got] to what was asked at [sent]. */
    fun heard(sent: Long, serverNow: Double, got: Long = steady()) {
        val round = (got - sent).coerceAtLeast(0); if (trip != Long.MAX_VALUE && got - taken < 600_000 && round > trip) return
        server = serverNow; at = got - round / 2.0; trip = round; taken = got; offset = serverNow - (wall() - (steady() - got) - round / 2.0)
    }
    val now: Double get() = if (trip == Long.MAX_VALUE) wall() + offset else server + (steady() - at)
}

/** Songs that came without a cover, with the one found for them since. */
fun Now.dressed(found: Map<String, String>): Now {
    fun dress(s: Song) = if (s.artwork.isEmpty()) found[s.ref]?.let { s.copy(artwork = it) } ?: s else s
    return copy(song = song?.let(::dress), queue = queue.map(::dress))
}
