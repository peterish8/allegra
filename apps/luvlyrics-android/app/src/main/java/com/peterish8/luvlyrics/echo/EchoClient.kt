package com.peterish8.luvlyrics.echo

import com.peterish8.luvlyrics.core.text
import com.peterish8.luvlyrics.data.answer
import com.peterish8.luvlyrics.data.http
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/* The shapes on the wire, decoded. Times are milliseconds there; the rest of the app counts seconds. */

/** A song in a room. [id] is a YouTube Music video id in Echo's rooms, and our ref when a LuvLyrics host chose it. */
data class EchoTrack(val id: String, val title: String, val artist: String, val album: String? = null, val durationMs: Long = 0, val thumbnail: String? = null) {
    fun wire(): Map<String, Any?> = mapOf("id" to id, "title" to title, "artist" to artist, "album" to album, "duration" to durationMs, "thumbnail" to thumbnail)
}
data class EchoUser(val id: String, val name: String, val host: Boolean = false, val connected: Boolean = true)
data class RoomState(val code: String, val hostId: String, val users: List<EchoUser>, val track: EchoTrack?, val playing: Boolean, val positionMs: Long, val lastUpdate: Long, val volume: Float?, val control: Boolean)
data class JoinRequest(val userId: String, val name: String)
data class Suggestion(val id: String, val from: String, val track: EchoTrack)

fun Map<*, *>.str(key: String): String = this[key] as? String ?: ""
fun Map<*, *>.num(key: String): Long? = (this[key] as? Number)?.toLong()
fun Map<*, *>.real(key: String): Float? = (this[key] as? Number)?.toFloat()
fun Map<*, *>.flag(key: String): Boolean = this[key] == true
fun Map<*, *>.sub(key: String): Map<*, *>? = this[key] as? Map<*, *>
fun Map<*, *>.subs(key: String): List<Map<*, *>> = (this[key] as? List<*>).orEmpty().filterIsInstance<Map<*, *>>()

fun trackOf(m: Map<*, *>?): EchoTrack? = m?.let { EchoTrack(it.str("id"), it.str("title"), it.str("artist"), it.str("album").ifEmpty { null }, it.num("duration") ?: 0, it.str("thumbnail").ifEmpty { null }) }
fun stateOf(m: Map<*, *>?): RoomState? = m?.let { s ->
    RoomState(s.str("room_code"), s.str("host_id"), s.subs("users").map { EchoUser(it.str("user_id"), it.str("username"), it.flag("is_host"), it["is_connected"] != false) },
        trackOf(s.sub("current_track")), s.flag("is_playing"), s.num("position") ?: 0, s.num("last_update") ?: 0, s.real("volume"), s.flag("allow_participant_control"))
}

enum class Link { Disconnected, Connecting, Connected, Reconnecting, Error }

fun isServerUrl(url: String) = Regex("^wss?://[^\\s/]+.*", RegexOption.IGNORE_CASE).matches(url.trim())

/**
 * One WebSocket to the room server: a 25 s ping and, while a room is wanted, reconnecting with a growing wait
 * (1 s to 2 min, 15 tries). It knows nothing about rooms; [EchoRoom] does. Call it on the main thread only.
 */
class EchoClient(private val scope: CoroutineScope, private val chosen: () -> String, private val on: Events) {
    interface Events {
        fun link(link: Link)
        fun opened()
        fun frame(frame: Frame)
        /** Whether a lost connection is worth making again. */
        fun wanted(): Boolean
        fun gaveUp(reason: String)
        fun ping()
        fun dropped()
    }

    private var socket: WebSocket? = null
    var open = false; private set
    private var dialling: Job? = null; private var pinging: Job? = null; private var waiting: Job? = null
    private var attempts = 0; private var closing = false; private var published: String? = null
    private val line by lazy { http.newBuilder().callTimeout(15, TimeUnit.SECONDS).pingInterval(30, TimeUnit.SECONDS).build() }

    /** Does nothing while a connection is open or on its way. */
    fun connect() {
        closing = false; if (socket != null || dialling?.isActive == true) return
        waiting?.cancel(); on.link(Link.Connecting)
        dialling = scope.launch {
            try { val url = server(); socket = line.newWebSocket(Request.Builder().url(url).build(), Ears()) }
            catch (e: CancellationException) { throw e }
            catch (_: IllegalArgumentException) { on.link(Link.Disconnected); again("that server address can’t be used") }
        }
    }
    /** The app came back, or the network did: try at once, with all tries back. */
    fun now() { attempts = 0; connect() }
    fun fresh() { attempts = 0 }

    /** Closes the socket. The saved session stays, so the room can be taken up again. */
    fun disconnect() {
        closing = true; dialling?.cancel(); waiting?.cancel(); pinging?.cancel()
        socket?.close(1000, "User disconnected"); socket = null; open = false; on.link(Link.Disconnected)
    }

    fun send(type: String, payload: Map<String, Any?>? = null): Boolean {
        val s = socket ?: return false
        return open && s.send(EchoCodec.encodeFrame(type, payload).toByteString())
    }

    /** The one the listener chose, or the one Echo publishes, or Metrolist's. */
    private suspend fun server(): String {
        chosen().trim().takeIf(::isServerUrl)?.let { return it }
        published?.let { return it }
        val url = withTimeoutOrNull(5_000) {
            try { http.answer(Request.Builder().url(SERVER_JSON).build()).let { (code, text) -> if (code in 200..299) JSONObject(text).text("serverUrl") else null } }
            catch (e: CancellationException) { throw e } catch (_: Exception) { null }
        }
        return (url?.takeIf(::isServerUrl) ?: FALLBACK).also { published = it }
    }

    private fun lost(ws: WebSocket, reason: String) {
        if (ws !== socket) return
        socket = null; open = false; pinging?.cancel(); on.link(Link.Disconnected); on.dropped()
        if (!closing) again(reason)
    }
    private fun again(reason: String) {
        if (closing || !on.wanted()) return
        if (attempts >= TRIES) { on.link(Link.Error); on.gaveUp(reason); return }
        attempts++; on.link(Link.Reconnecting); waiting?.cancel()
        val wait = minOf(120_000L, 1_000L shl (attempts - 1))
        // Spread out, so a room full of phones doesn't come back in step.
        waiting = scope.launch { delay((wait * (.8 + Math.random() * .4)).toLong()); connect() }
    }

    private inner class Ears : WebSocketListener() {
        private fun main(ws: WebSocket, run: () -> Unit) { scope.launch { if (ws === socket) run() } }
        override fun onOpen(webSocket: WebSocket, response: Response) = main(webSocket) {
            open = true; attempts = 0; on.link(Link.Connected)
            pinging?.cancel(); pinging = scope.launch { while (true) { delay(PING_MS); on.ping() } }
            on.opened()
        }
        override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
            val frame = runCatching { EchoCodec.decodeFrame(bytes.toByteArray()) }.getOrNull() ?: return
            main(webSocket) { on.frame(frame) }
        }
        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); main(webSocket) { lost(webSocket, reason.ifEmpty { "code $code" }) } }
        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = main(webSocket) { lost(webSocket, "no connection") }
    }

    private companion object {
        const val SERVER_JSON = "https://raw.githubusercontent.com/EchoMusicApp/Echo-Music/refs/heads/main/app/server.json"
        const val FALLBACK = "wss://metroserverx.meowery.eu/ws"
        const val TRIES = 15
        const val PING_MS = 25_000L
    }
}
