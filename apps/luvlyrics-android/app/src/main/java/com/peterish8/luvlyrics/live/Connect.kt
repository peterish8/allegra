package com.peterish8.luvlyrics.live

import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.BuildConfig
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.play.Outside
import com.peterish8.luvlyrics.play.Repeat
import com.peterish8.luvlyrics.ui.Sheet
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.util.UUID

/** Connect's questions, asked over [Live]. */
class LiveWire(private val live: Live) : Wire {
    override suspend fun ask(name: String, args: JSONObject, timed: (Long, Long) -> Unit): JSONObject = live.ask("connect:$name", args, timed) as? JSONObject ?: throw Refused("offline", "Connect is offline.")
    override fun watch(device: String, got: (Sight) -> Unit): () -> Unit {
        var devices: List<Device>? = null; var state: Shared? = null; var stated = false; var inbox: List<Inbox>? = null; var outcomes: List<Outcome>? = null
        fun tell() { got(Sight(devices ?: return, if (stated) state else return, inbox ?: return, outcomes ?: return)) }
        val me = JSONObject().put("deviceId", device)
        val stops = listOf(
            live.watch("connect:devices") { devices = Decode.devices(it); tell() }, live.watch("connect:state") { v -> state = (v as? JSONObject)?.let(Shared::of); stated = v == null || state != null; tell() },
            live.watch("connect:inboxFor", me) { inbox = Decode.inbox(it); tell() }, live.watch("connect:outcomesFor", me) { outcomes = Decode.outcomes(it); tell() })
        return { stops.forEach { it() } }
    }
}

/**
 * This phone as one of the listener's devices. It joins when someone is signed in, shows what another device plays through
 * [com.peterish8.luvlyrics.play.Player.outside], and answers the others when they ask this phone to play.
 */
class Connect(private val app: App) : Port {
    private val box = app.getSharedPreferences("connect", Context.MODE_PRIVATE)
    var view by mutableStateOf(View()); private set
    private var session: Session? = null
    private var ticking: Job? = null
    private var noticed = 0L

    val on get() = session != null
    val myName get() = app.settings.deviceName.ifBlank { Build.MODEL ?: "Android phone" }
    private fun id(owner: String): String = box.getString("id:$owner", null) ?: "android-${UUID.randomUUID()}".also { box.edit().putString("id:$owner", it).apply() }
    /** When this phone last looked, was the music somewhere else? A tap before the first news is only held back if it was. */
    private var elsewhere get() = box.getBoolean("elsewhere", false); set(v) { if (v != elsewhere) box.edit().putBoolean("elsewhere", v).apply() }

    private val other = object : Outside {
        override val now get() = view.now
        override val name get() = view.active?.name ?: "another device"
        override val away get() = !view.following
        override fun position() = session?.position() ?: 0.0
        // Where both sound, each keeps a loudness of its own.
        override fun send(cue: Cue) { if (cue is Cue.Volume && view.following) app.player.here { changeVolume(cue.level.toFloat()) } else shareable(cue)?.let { session?.send(it) } ?: app.say("That song is only on this phone") }
    }
    /** Songs only this phone has cannot travel. */
    private fun shareable(c: Cue): Cue? = when (c) { is Cue.Start -> if (c.song.onPhone) null else c.copy(queue = c.queue.filter { !it.onPhone }.take(QUEUE_LIMIT)); is Cue.Add -> c.songs.filter { !it.onPhone }.take(QUEUE_LIMIT).takeIf { it.isNotEmpty() }?.let { c.copy(songs = it) }; else -> c }

    fun start(owner: String) {
        if (session != null) return
        session = Session(app.scope, LiveWire(app.live), this, Me(id(owner), myName.take(80), BuildConfig.VERSION_NAME, true), object : Watch { override val wall get() = System.currentTimeMillis(); override val steady get() = SystemClock.elapsedRealtime() }) { show(it) }.also { it.visible(app.inFront) }
    }
    suspend fun stop() { val s = session ?: return; session = null; s.leave(); show(View()); elsewhere = false }
    fun visible(front: Boolean) { session?.visible(front) }
    fun rename() { session?.rename(myName) }
    fun canPlay(on: Boolean) { session?.canPlay(on); show(view) }

    /** Covers for songs that arrived without one, and the songs already asked about. */
    private val found = HashMap<String, String>()
    private val asked = HashSet<String>()
    /** A sender may have no cover to give (connect-contract.md: look it up). This phone's own copy first, then the catalog. */
    private fun findCovers(songs: List<Song>, then: () -> Unit) {
        val need = songs.filter { it.artwork.isEmpty() && !it.onPhone && it.ref !in found && asked.add(it.ref) }.take(QUEUE_LIMIT); if (need.isEmpty()) return
        app.scope.launch {
            val refs = need.map { it.ref }
            for (row in app.db.songs().some(refs)) row.song().artwork.takeIf { it.isNotEmpty() }?.let { found[row.ref] = it }
            val rest = refs.filter { it !in found && (it.startsWith("saavn:") || it.startsWith("gaana:")) }
            if (rest.isNotEmpty()) try { for (s in app.api.songs(rest)) if (s.artwork.isNotEmpty()) found[s.ref] = s.artwork } catch (e: ApiProblem) { asked.removeAll(rest.toSet()) }
            then()
        }
    }

    private fun show(told: View) {
        val v = told.copy(now = told.now.dressed(found))
        if (v.far) findCovers(listOfNotNull(v.now.song) + v.now.queue) { view = view.copy(now = view.now.dressed(found)); app.player.pulse() }
        view = v; if (v.ready) elsewhere = v.far
        if (!app.room.on) app.player.outside = other.takeIf { v.far }
        if (v.notice != null && v.noticeAt != noticed) { noticed = v.noticeAt; app.say(v.notice) }
        if (v.far && v.now.playing && ticking?.isActive != true) ticking = app.scope.launch { while (view.far && view.now.playing) { app.player.pulse(); delay(250) } } else if (v.far) app.player.pulse()
    }

    /** Where a new pick plays: where the music is. True when it did not start here. */
    fun route(cue: Cue.Start, from: String): Boolean {
        val s = session ?: return false; if (app.together) return false
        fun begin() = app.player.here { play(listOf(cue.song) + cue.queue, 0, from) }
        if (!view.ready && elsewhere && app.online) {
            // Only just opened, and the music was elsewhere: a moment to ask, so two devices never play at once.
            app.scope.launch { withTimeoutOrNull(1_500) { snapshotFlow { view.ready }.first { it } }; if (view.far) send(cue, ::begin) else begin() }; return true
        }
        if (view.far) { send(cue, ::begin); return true }
        if (view.activeId != null && !view.here && !view.online && !view.idle && view.now.playing) s.tookOver()
        return false
    }
    private fun send(cue: Cue.Start, here: () -> Unit) {
        if (!cue.song.onPhone) return other.send(cue)
        app.nav.show(Sheet.Ask("Play on this phone?", "${cue.song.name} is only on this phone, and your music is on ${other.name}.", "Play here", here))
    }

    /** Moves the music to [id], this phone included. Returns what to tell the listener when it did not work. */
    suspend fun move(id: String): String? = session?.move(id)?.problem
    /** Lets [ids] sound at once with the one that plays; empty leaves the music on that one alone. Returns what to tell the listener when it did not work. */
    suspend fun together(ids: Set<String>): String? { val s = session ?: return "Connect is offline."; return s.together(ids).problem }
    /** This phone's own id in the list of devices. */
    val myId get() = box.getString("id:${app.account.owner}", null)
    fun isMe(d: Device) = d.id == myId
    fun volume(level: Float) { if (view.far) session?.send(Cue.Volume(level.toDouble())) else app.player.here { changeVolume(level) } }

    /* ---------- this phone's player ---------- */

    override fun now() = app.player.own()
    override fun watch(on: (Now) -> Unit): () -> Unit { val job = app.scope.launch { snapshotFlow { app.player.beat; app.player.own() }.collect { on(it) } }; return { job.cancel() } }
    override suspend fun play() { app.player.here { if (!sounding) toggle() } }
    override suspend fun pause() { app.player.silence() }
    override suspend fun seek(second: Double) { app.player.here { seek(second.toFloat()) } }
    override suspend fun volume(level: Double) { app.player.here { changeVolume(level.toFloat()) } }
    override suspend fun load(song: Song, queue: List<Song>, second: Double, play: Boolean): Boolean {
        val songs = listOf(song) + queue
        return app.player.lay(songs, second, play).also { ok -> if (ok) dressPlayer(songs) }
    }
    /** The music starts at once; a missing cover is put on when it is found. */
    private fun dressPlayer(songs: List<Song>) = findCovers(songs) { songs.forEach { s -> if (s.artwork.isEmpty()) found[s.ref]?.let { app.player.renew(s.copy(artwork = it)) } } }
    override suspend fun next() { app.player.here { next() } }
    override suspend fun back() { app.player.here { back() } }
    override suspend fun shuffle(on: Boolean) { app.player.here { changeShuffle(on) } }
    override suspend fun repeat(mode: Repeat) { app.player.here { changeRepeat(mode) } }
    override suspend fun queue(songs: List<Song>) { app.player.here { follow(songs) }; dressPlayer(songs) }
    override val ready get() = app.player.loaded
    override fun second() = app.player.heardPosition()
    override fun nudge(rate: Float?) { if (!app.room.on) app.player.nudge(rate ?: app.player.speed) }
}
