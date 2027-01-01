package com.peterish8.luvlyrics.echo

import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Words
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.strings
import com.peterish8.luvlyrics.core.text
import com.peterish8.luvlyrics.data.ApiProblem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * What a room needs from the player. All calls are made on the main thread; positions and lengths are seconds.
 *
 * The room's own commands ([load], [setPlaying], [seek], [next], [back], [playNext]) may come back through [own]; the room
 * ignores them by time, except [EchoOwn.sought], which must be called only for the listener's own scrub or lyric tap.
 */
interface EchoPlayer {
    /** The current song, or null. */
    val song: Song?
    /** Sound is wanted: the listener's intent, not whether a buffer is filling. */
    val playing: Boolean
    /** The current song's audio is prepared and its length is known. It must become true after [load] with play = false. */
    val ready: Boolean
    fun position(): Float
    fun length(): Float
    /** Replaces the queue with [song], at [second], and prepares it. Paused unless [play]. */
    fun load(song: Song, second: Float, play: Boolean)
    fun setPlaying(on: Boolean)
    /** Jumps inside the song without changing whether it plays. */
    fun seek(second: Float)
    fun playNext(song: Song)
    fun next()
    fun back()
    /** The host's volume, 0 to 1. Optional. */
    fun setVolume(level: Float) {}
    /** Set by the room. Call it for the listener's own actions. */
    var own: EchoOwn?
}

/** What the listener did on this phone. */
interface EchoOwn {
    /** Another song became current. */
    fun turned()
    /** Play or pause. */
    fun played()
    fun sought(second: Float)
    /** The media volume moved, 0 to 1. Optional. */
    fun volume(level: Float)
}

enum class Role { None, Host, Guest }

private class Session(val token: String, val code: String, val wasHost: Boolean, val at: Long)
private sealed interface Ask { class Create(val name: String) : Ask; class Join(val code: String, val name: String) : Ask }

/**
 * Listen together on the rooms Echo Music and Metrolist use. Whoever may control the room (the host, or everyone when the
 * room allows it) sends song changes, play and pause, seeks, and a play heartbeat every 10 s so drift heals. Everyone else
 * follows: the song is found here, loaded paused, `buffer_ready` is sent, and when all are ready it starts in step.
 *
 * Call [start] once. Its own file is `echo.json`.
 */
class EchoRoom(private val app: App, private val player: EchoPlayer) {
    private val scope: CoroutineScope = app.scope
    private val disk = Dispatchers.IO.limitedParallelism(1)

    var link by mutableStateOf(Link.Disconnected); private set
    var role by mutableStateOf(Role.None); private set
    var userId by mutableStateOf<String?>(null); private set
    var room by mutableStateOf<RoomState?>(null); private set
    var requests by mutableStateOf<List<JoinRequest>>(emptyList()); private set
    var suggestions by mutableStateOf<List<Suggestion>>(emptyList()); private set
    /** People whose song is still loading. */
    var buffering by mutableStateOf<Set<String>>(emptySet()); private set
    /** Waiting for the host to let us in. */
    var asked by mutableStateOf<String?>(null); private set
    /** A new room has been asked for and has not been made yet. */
    var opening by mutableStateOf(false); private set
    var ping by mutableStateOf<Long?>(null); private set

    var name by mutableStateOf(""); private set
    var autoApprove by mutableStateOf(false); private set
    var blocked by mutableStateOf<List<String>>(emptyList()); private set
    var hostVolume by mutableStateOf(true); private set
    var smartResync by mutableStateOf(true); private set
    /** A chosen server; empty means the one Echo publishes. */
    var server by mutableStateOf(""); private set

    private var session: Session? = null
    private var pending: Ask? = null
    private var pingAt = 0L
    private var started = false
    private var loaded = false

    private val inRoom get() = room != null
    val canControl get() = role == Role.Host || role == Role.Guest && room?.control == true
    private val follows get() = inRoom && role == Role.Guest

    private val client = EchoClient(scope, { server }, object : EchoClient.Events {
        override fun link(link: Link) { this@EchoRoom.link = link }
        override fun opened() { val s = session; if (s != null && pending == null) send("reconnect", "session_token" to s.token) else runPending() }
        override fun frame(frame: Frame) = handle(frame.type, frame.payload ?: emptyMap<String, Any?>())
        override fun wanted() = session != null || room != null || pending != null
        override fun gaveUp(reason: String) { opening = false; asked = null; pending = null; app.say(if (app.online) "Couldn’t reach the room server. Try again in a moment." else "You’re offline, so the room is out of reach.") }
        override fun ping() { pingAt = SystemClock.elapsedRealtime(); send("ping") }
        override fun dropped() {
            buffering = emptySet()
            // A request the server already had is forgotten with the socket, and nothing will answer it.
            if (session == null && pending == null && (asked != null || opening)) { asked = null; opening = false; app.say("The connection dropped. Try again.") }
        }
    })

    /* ---------- starting ---------- */

    /** Reads what was saved and takes up a room that is less than ten minutes old. */
    fun start() {
        if (started) return; started = true
        player.own = own
        scope.launch {
            read(); resume()
            launch { snapshotFlow { app.inFront }.drop(1).collect { if (it) resume() } }
            launch { snapshotFlow { app.online }.drop(1).collect { if (it) resume() } }
        }
    }
    private fun resume() {
        val s = session ?: return
        if (System.currentTimeMillis() - s.at > GRACE_MS) { clear(); save(); return }
        if (link == Link.Disconnected || link == Link.Error || link == Link.Reconnecting) client.now()
    }
    private suspend fun read() {
        if (loaded) return
        val o = withContext(disk) { app.files.read(FILE) }
        if (loaded) return; loaded = true; if (o == null) return
        name = o.optString("name"); autoApprove = o.optBoolean("autoApprove"); blocked = o.optJSONArray("blocked").strings()
        hostVolume = o.optBoolean("hostVolume", true); smartResync = o.optBoolean("smartResync", true); server = o.optString("server")
        o.optJSONObject("session")?.let { s -> val token = s.text("token"); if (token != null && session == null) session = Session(token, s.optString("code"), s.optBoolean("wasHost"), s.optLong("at")) }
    }
    private fun save() {
        loaded = true
        val o = JSONObject().put("name", name).put("autoApprove", autoApprove).put("blocked", JSONArray(blocked)).put("hostVolume", hostVolume).put("smartResync", smartResync).put("server", server)
        session?.let { o.put("session", JSONObject().put("token", it.token).put("code", it.code).put("wasHost", it.wasHost).put("at", it.at)) }
        scope.launch(disk) { runCatching { app.files.write(FILE, o.toString()) } }
    }

    fun rename(to: String) { name = to.trim().take(32); save() }
    fun changeAutoApprove(on: Boolean) { autoApprove = on; save() }
    fun changeHostVolume(on: Boolean) { hostVolume = on; save() }
    fun changeSmartResync(on: Boolean) { smartResync = on; save() }
    fun changeServer(url: String) { server = if (isServerUrl(url)) url.trim() else ""; save() }

    /* ---------- the room ---------- */

    fun create(username: String) {
        rename(username); if (name.isEmpty()) return
        clear(); opening = true; ask(Ask.Create(name))
    }
    fun join(code: String, username: String) {
        val c = code.trim().uppercase(); rename(username); if (c.isEmpty() || name.isEmpty()) return
        clear(); asked = c; ask(Ask.Join(c, name))
    }
    private fun ask(a: Ask) { pending = a; client.fresh(); if (client.open) runPending() else client.connect(); save() }
    private fun runPending() {
        when (val a = pending ?: return) {
            is Ask.Create -> send("create_room", "username" to a.name)
            is Ask.Join -> send("join_room", "room_code" to a.code, "username" to a.name)
        }
        pending = null
    }

    /** Leaves, or ends the room for its host, or cancels a request to join. */
    fun leave() { send("leave_room"); clear(); left(); client.disconnect(); save() }
    fun approve(userId: String) { send("approve_join", "user_id" to userId); requests = requests.filter { it.userId != userId } }
    fun decline(userId: String, reason: String? = null) { send("reject_join", "user_id" to userId, "reason" to reason); requests = requests.filter { it.userId != userId } }
    /** Their request is turned away now and every time after, and their suggestions stop showing. */
    fun block(username: String) {
        requests.filter { it.name == username }.forEach { decline(it.userId, "You are blocked") }
        if (username !in blocked) blocked = blocked + username
        suggestions = suggestions.filter { it.from != username }; save(); app.say("$username is blocked")
    }
    fun unblock(username: String) { blocked = blocked - username; save() }
    fun remove(userId: String) { send("kick_user", "user_id" to userId) }
    fun makeHost(userId: String) { send("transfer_host", "new_host_id" to userId) }
    /** Asks for where the room is now, connecting first when the line is down. */
    fun resync() { if (!client.open) client.now() else send("request_sync") }

    /** Takes a guest's song: it is found here and played next. */
    fun take(suggestionId: String) {
        val s = suggestions.firstOrNull { it.id == suggestionId } ?: return
        send("approve_suggestion", "suggestion_id" to suggestionId); suggestions = suggestions - s
        scope.launch { val song = find(s.track); if (song != null) player.playNext(song) else app.say("Couldn’t find “${s.track.title}”") }
    }
    fun skip(suggestionId: String) { send("reject_suggestion", "suggestion_id" to suggestionId, "reason" to null); suggestions = suggestions.filter { it.id != suggestionId } }

    private fun send(type: String, vararg fields: Pair<String, Any?>) { client.send(type, if (fields.isEmpty()) null else mapOf(*fields)) }
    private fun clear() { session = null; room = null; role = Role.None; userId = null; requests = emptyList(); suggestions = emptyList(); buffering = emptySet(); asked = null; opening = false; pending = null }

    /* ---------- what the server says ---------- */

    private fun handle(type: String, p: Map<*, *>) {
        val now = System.currentTimeMillis()
        when (type) {
            "room_created" -> {
                val id = p.str("user_id"); val code = p.str("room_code")
                userId = id; role = Role.Host; opening = false; session = Session(p.str("session_token"), code, true, now)
                room = RoomState(code, id, listOf(EchoUser(id, name, true)), null, false, 0, now, 1f, false)
                save(); app.say("Room $code is open")
                lastRef = player.song?.ref; lastPlaying = player.playing; announce(); beat()
            }
            "join_request" -> {
                if (role != Role.Host) return
                val r = JoinRequest(p.str("user_id"), p.str("username"))
                if (r.name in blocked) decline(r.userId, "You are blocked") else if (autoApprove) approve(r.userId) else requests = requests.filter { it.userId != r.userId } + r
            }
            "join_approved" -> {
                val state = stateOf(p.sub("state")) ?: return; val code = p.str("room_code")
                userId = p.str("user_id"); role = Role.Guest; asked = null; room = state; session = Session(p.str("session_token"), code, false, now)
                save(); app.say("You’re in room $code")
                applyVolume(state.volume); state.track?.let { t -> anchor(state.playing, state.positionMs, state.lastUpdate)?.let { apply(t, state.playing, it, false) } }
            }
            "join_rejected" -> { asked = null; app.say(p.str("reason").let { if (it.isEmpty()) "The host declined" else "Join declined: $it" }) }
            // Joining carries the room's state. Sending the song again here would reload it for everyone.
            "user_joined" -> {
                val id = p.str("user_id"); val who = p.str("username")
                room = room?.let { r -> r.copy(users = r.users.filter { it.id != id } + EchoUser(id, who)) }; requests = requests.filter { it.userId != id }
                app.say("$who joined")
            }
            "user_left" -> { val id = p.str("user_id"); room = room?.let { r -> r.copy(users = r.users.filter { it.id != id }) }; app.say("${p.str("username")} left") }
            "user_disconnected", "user_reconnected" -> {
                val id = p.str("user_id"); val here = type == "user_reconnected"
                room = room?.let { r -> r.copy(users = r.users.map { if (it.id == id) it.copy(connected = here) else it }) }
            }
            "host_changed" -> {
                val host = p.str("new_host_id"); val mine = host == userId
                room = room?.let { r -> r.copy(hostId = host, users = r.users.map { it.copy(host = it.id == host) }) }
                role = if (mine) Role.Host else if (role == Role.Host) Role.Guest else role
                app.say(if (mine) "You are the host now" else "${p.str("new_host_name")} is the host now")
                if (role == Role.Host) {
                    val t = room?.track
                    if (t != null && !onTrack(t.id)) announce() else if (player.playing) action("play", "position" to positionMs())
                    beat()
                }
            }
            "kicked" -> { clear(); save(); left(); app.say(p.str("reason").let { if (it.isEmpty()) "You were removed from the room" else "Removed from the room: $it" }) }
            "sync_playback" -> {
                room = room?.let { r ->
                    val at = p.num("position") ?: r.positionMs
                    when (p.str("action")) {
                        "play" -> r.copy(playing = true, positionMs = at); "pause" -> r.copy(playing = false, positionMs = at); "seek" -> r.copy(positionMs = at)
                        "change_track" -> r.copy(track = trackOf(p.sub("track_info")) ?: r.track, playing = false, positionMs = 0); else -> r
                    }
                }
                // Our own action, echoed back.
                if (SystemClock.elapsedRealtime() >= ignoreUntil) playback(p)
            }
            "buffer_wait" -> buffering = (p["waiting_for"] as? List<*>).orEmpty().filterIsInstance<String>().toSet()
            "buffer_complete" -> { buffering = emptySet(); val id = p.str("track_id"); if (loading == id) { completeFor = id; scope.launch { applyWaiting() } } }
            "sync_state" -> {
                if (!follows) return
                val t = trackOf(p.sub("current_track")) ?: return; val playing = p.flag("is_playing")
                anchor(playing, p.num("position") ?: 0, p.num("last_update") ?: 0)?.let { apply(t, playing, it, true) }
            }
            "reconnected" -> {
                val state = stateOf(p.sub("state")) ?: return; val host = p.flag("is_host"); client.fresh()
                userId = p.str("user_id"); role = if (host) Role.Host else Role.Guest; room = state
                session = Session(session?.token.orEmpty(), p.str("room_code"), host, now); save()
                if (host) {
                    beat(); val mine = player.song?.ref
                    if (mine != null && (trackByRef[mine] ?: mine) != state.track?.id) announce()
                    else if (player.playing) scope.launch { delay(500); action("play", "position" to positionMs()) }
                } else {
                    applyVolume(state.volume); state.track?.let { t -> anchor(state.playing, state.positionMs, state.lastUpdate)?.let { apply(t, state.playing, it, true) } }
                    // The state that came with the reconnect can be a moment old.
                    if (smartResync) scope.launch { delay(1_000); if (follows) send("request_sync") }
                }
            }
            "suggestion_received" -> {
                val from = p.str("from_username"); val track = trackOf(p.sub("track_info")) ?: return
                if (role != Role.Host || from in blocked) return
                suggestions = suggestions + Suggestion(p.str("suggestion_id"), from, track); app.say("$from suggested ${track.title}")
            }
            "room_settings_changed" -> room = room?.copy(control = p.flag("allow_participant_control"))
            "pong" -> {
                if (pingAt > 0) ping = SystemClock.elapsedRealtime() - pingAt; pingAt = 0
                // Keeps the saved session's clock fresh, so the next launch knows it can be taken up.
                session?.let { session = Session(it.token, it.code, it.wasHost, now); save() }
            }
            "error" -> {
                val code = p.str("code"); val message = p.str("message"); val s = session
                if (code == "session_not_found") {
                    // The server forgot us. A guest asks to join again; a host's room is gone.
                    clear(); save()
                    if (s != null && !s.wasHost && name.isNotEmpty()) scope.launch { delay(500); join(s.code, name) } else { left(); client.disconnect() }
                } else {
                    if (code == "room_not_found" || Regex("not found|invalid", RegexOption.IGNORE_CASE).containsMatchIn(message)) asked = null
                    opening = false
                }
                app.say(message.ifEmpty { "Something went wrong in the room" })
            }
        }
    }

    /* ---------- keeping in step ---------- */

    /** While a change from the room is applied, what the player reports is not sent back. */
    private var muteUntil = 0L
    private var ignoreUntil = 0L
    private var lastRef: String? = null
    private var lastPlaying: Boolean? = null
    private var lastActionAt = 0L
    /** Moves on with every song applied; older work checks it. */
    private var generation = 0
    private var loading: String? = null
    private var completeFor: String? = null
    private class Waiting(val trackId: String, val playing: Boolean, val positionMs: Long)
    private var waiting: Waiting? = null
    private val trackByRef = HashMap<String, String>()
    private val refByTrack = HashMap<String, String>()
    private var heartbeat: Job? = null
    private var sentVolume: Float? = null

    private val muted get() = SystemClock.elapsedRealtime() < muteUntil
    private fun hold(ms: Long) { muteUntil = maxOf(muteUntil, SystemClock.elapsedRealtime() + ms) }
    private fun positionMs() = (player.position().coerceAtLeast(0f) * 1000f).roundToLong()
    private fun seekMs(ms: Long) = player.seek(ms / 1000f)
    private fun onTrack(id: String) = refByTrack[id].let { it != null && it == player.song?.ref }

    private fun action(action: String, vararg fields: Pair<String, Any?>) {
        if (!canControl) return
        ignoreUntil = SystemClock.elapsedRealtime() + 300
        client.send("playback_action", mapOf("action" to action, *fields))
    }

    private val own = object : EchoOwn {
        override fun turned() { val s = player.song ?: return; if (inRoom && canControl && !muted && s.ref != lastRef) broadcast(s) }
        override fun played() {
            val s = player.song ?: return
            if (!inRoom || !canControl || muted) return
            if (s.ref != lastRef) return broadcast(s)
            if (player.playing) { if (lastPlaying != true) { lastPlaying = true; action("play", "position" to positionMs()) } }
            else if (lastPlaying == true) { lastPlaying = false; action("pause", "position" to positionMs()) }
        }
        override fun sought(second: Float) { if (second.isFinite() && inRoom && canControl && !muted) action("seek", "position" to (second * 1000f).roundToLong().coerceAtLeast(0)) }
        override fun volume(level: Float) {
            if (!inRoom || role != Role.Host || !hostVolume) return
            val v = level.coerceIn(0f, 1f); val last = sentVolume
            if (last != null && abs(last - v) < .01f) return
            sentVolume = v; action("set_volume", "volume" to v)
        }
    }

    private fun broadcast(song: Song) {
        val id = trackByRef.getOrPut(song.ref) { song.ref }; refByTrack[id] = song.ref
        val length = player.length().takeIf { it > 0 } ?: song.duration.toFloat()
        val track = EchoTrack(id, song.name, song.artist, song.album, if (length > 0) (length * 1000f).roundToLong() else 180_000, song.copy(artwork = song.sharedArtwork).art(500).takeIf { it.isNotEmpty() })
        lastRef = song.ref; lastPlaying = false
        action("change_track", "track_info" to track.wire(), "queue_title" to "LuvLink")
        if (player.playing) { lastPlaying = true; action("play", "position" to positionMs()) }
    }
    /** Room opened, or we became host: tell the room where we are. */
    private fun announce() { val s = player.song ?: return; if (canControl) broadcast(s) }

    /** Echo sends wall-clock anchors with no clock exchange, so an old one is never stretched forward: ask again. */
    private fun anchor(playing: Boolean, positionMs: Long, lastUpdate: Long): Long? {
        if (!playing) return positionMs
        val age = System.currentTimeMillis() - lastUpdate
        if (age < -3_000 || age > MAX_ANCHOR_MS) { send("request_sync"); return null }
        return positionMs + age.coerceAtLeast(0)
    }

    private fun playback(a: Map<*, *>) {
        val now = SystemClock.elapsedRealtime(); val at = a.num("position") ?: 0
        when (val what = a.str("action")) {
            "play", "pause" -> {
                val on = what == "play"
                if (loading != null) { waiting?.let { waiting = Waiting(it.trackId, on, at) }; scope.launch { applyWaiting() }; return }
                // We drifted onto another song (a skip on this phone): go back to the room's.
                val current = room?.track
                if (on && current != null && !onTrack(current.id)) return apply(current, true, at, true)
                val diff = abs(positionMs() - at); val playingNow = player.playing
                if (playingNow == on && diff < NEAR_MS && now - lastActionAt < DEBOUNCE_MS) return
                hold(800)
                if (on) {
                    if (diff > if (playingNow) FAR_MS else NEAR_MS) seekMs(at)
                    if (!playingNow) player.setPlaying(true)
                } else {
                    if (playingNow) player.setPlaying(false)
                    if (diff > NEAR_MS) seekMs(at)
                }
                lastActionAt = now
            }
            "seek" -> {
                if (now - lastActionAt < DEBOUNCE_MS || abs(positionMs() - at) <= NEAR_MS) return
                hold(800); val was = player.playing; seekMs(at); player.setPlaying(was); lastActionAt = now
            }
            "change_track" -> { val t = trackOf(a.sub("track_info")) ?: return; lastActionAt = 0; apply(t, false, 0, false) }
            "skip_next" -> { hold(1_500); player.next() }
            "skip_prev" -> { hold(1_500); player.back() }
            "set_volume" -> applyVolume(a.real("volume"))
            // Queue edits: guests follow the host's current song, not a copy of the queue.
        }
    }

    private fun applyVolume(level: Float?) { if (hostVolume && follows && level != null && level.isFinite()) player.setVolume(level.coerceIn(0f, 1f)) }

    /** Loads [track] and holds it at [positionMs]. [now] (joining or resyncing mid-song) applies at once; otherwise it waits for the room. */
    private fun apply(track: EchoTrack, playing: Boolean, positionMs: Long, now: Boolean) {
        val gen = ++generation; loading = track.id; completeFor = null; waiting = null; hold(LOAD_MS)
        scope.launch {
            val ref = begin(track, gen)
            if (gen != generation) return@launch
            if (ref == null) { loading = null; muteUntil = 0; app.say("Couldn’t find “${track.title}” to play"); return@launch }
            val ready = awaitReady(ref, gen)
            if (gen != generation) return@launch
            if (!ready) { loading = null; app.say("Couldn’t load “${track.title}” on this device. It will stay paused."); return@launch }
            // Loaded: the long hold shrinks to a settling one.
            muteUntil = SystemClock.elapsedRealtime() + 1_500
            if (now) { seekMs(positionMs); player.setPlaying(playing); loading = null; return@launch }
            player.setPlaying(false); waiting = Waiting(track.id, playing, positionMs); send("buffer_ready", "track_id" to track.id); applyWaiting()
        }
    }

    private suspend fun begin(track: EchoTrack, gen: Int): String? {
        refByTrack[track.id]?.let { if (player.song?.ref == it) return it }
        val song = find(track) ?: return null
        if (gen != generation) return null
        refByTrack[track.id] = song.ref; trackByRef[song.ref] = track.id
        if (player.song?.ref != song.ref) player.load(song, 0f, false)
        return song.ref
    }
    private suspend fun awaitReady(ref: String, gen: Int): Boolean {
        val until = SystemClock.elapsedRealtime() + LOAD_MS
        while (SystemClock.elapsedRealtime() < until) {
            if (gen != generation) return false
            if (player.song?.ref == ref && player.ready) return true
            delay(100)
        }
        return player.song?.ref == ref && player.ready
    }
    private fun applyWaiting() {
        val w = waiting ?: return; if (completeFor != w.trackId) return
        hold(1_200)
        if (abs(positionMs() - w.positionMs) > if (w.playing && player.playing) FAR_MS else NEAR_MS) seekMs(w.positionMs)
        player.setPlaying(w.playing); waiting = null; loading = null; completeFor = null
    }

    /** A copy on the phone first (instant, and works offline), then the catalog by id, then by name. */
    private suspend fun find(track: EchoTrack): Song? {
        val title = bare(track.title); val artist = lead(track.artist); val seconds = track.durationMs / 1000f
        if (title.isNotEmpty() && artist.isNotEmpty() && seconds > 0) {
            val files = app.library.files
            (app.library.downloaded + app.library.songs.orEmpty()).firstOrNull { (it.onPhone || it.ref in files) && bare(it.name) == title && lead(it.artist) == artist && it.duration > 0 && abs(it.duration - seconds) <= 2.5f }?.let { return it }
        }
        return try {
            if (track.id.startsWith("saavn:") || track.id.startsWith("gaana:")) app.api.songs(listOf(track.id.removePrefix("saavn:"))).firstOrNull()?.let { return it }
            if (title.isEmpty()) null else app.api.search("${track.title} ${track.artist.substringBefore(',')}".trim(), 10).mapNotNull { s -> score(track, s)?.let { s to it } }.maxByOrNull { it.second }?.first
        } catch (_: ApiProblem) { null }
    }

    private fun beat() {
        if (heartbeat?.isActive == true) return
        heartbeat = scope.launch { while (true) { delay(10_000); if (!inRoom) break; if (role == Role.Host && player.playing && player.ready) action("play", "position" to positionMs()) } }
    }
    private fun left() { heartbeat?.cancel(); heartbeat = null; waiting = null; loading = null; completeFor = null; generation++; muteUntil = 0; sentVolume = null; lastRef = null; lastPlaying = null; trackByRef.clear(); refByTrack.clear() }

    internal companion object {
        private const val FILE = "echo.json"
        /** A saved session older than this is gone on the server. */
        private const val GRACE_MS = 10 * 60_000L
        private const val NEAR_MS = 2_000L
        private const val FAR_MS = 3_000L
        private const val DEBOUNCE_MS = 1_000L
        private const val LOAD_MS = 12_000L
        private const val MAX_ANCHOR_MS = 12_000L

        private val NOISE = Regex("""\s*[(\[](official|lyrics?|audio|video|music video|visuali[sz]er|remaster|from\s|feat\.?|ft\.?)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
        private val VERSIONS = listOf("cover", "karaoke", "instrumental", "lofi", "lo fi", "slowed", "reverb", "sped up", "speed up", "nightcore", "8d", "remix", "reprise", "unplugged", "acoustic", "live", "mashup", "rendition", "tribute", "female version", "male version", "piano version", "flute", "violin", "ringtone", "bgm")
        private fun bare(title: String) = Words.of(title.replace(NOISE, "")).joinToString(" ")
        private fun lead(artist: String) = Words.of(artist.split(Regex(",|&|\\bfeat(uring)?\\b\\.?", RegexOption.IGNORE_CASE))[0]).joinToString(" ")
        private fun versions(title: String) = " ${Words.of(title).joinToString(" ")} ".let { t -> VERSIONS.filter { " $it " in t } }
        /** Higher is better; null means not the same recording. */
        private fun score(t: EchoTrack, s: Song): Int? {
            val wanted = versions(t.title); if (versions(s.title).any { it !in wanted }) return null
            val a = bare(t.title); val b = bare(s.name); if (a.isEmpty() || b.isEmpty() || !(a.contains(b) || b.contains(a))) return null
            val x = Words.of(t.artist).joinToString(" "); val y = Words.of(s.artist).joinToString(" ")
            val who = t.artist.split(",", "&").map { lead(it) }.filter { it.isNotEmpty() }
            if (who.none { it in y } && !(x.isNotEmpty() && y.isNotEmpty() && (x in y || y in x))) return null
            var score = if (a == b) 20 else 10
            val seconds = t.durationMs / 1000
            if (seconds > 0 && s.duration > 0) { val diff = abs(seconds - s.duration); if (diff > 24) return null; if (diff <= 8) score += 10 }
            return score
        }
    }
}
