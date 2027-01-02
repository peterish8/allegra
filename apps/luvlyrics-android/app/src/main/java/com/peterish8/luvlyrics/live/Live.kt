package com.peterish8.luvlyrics.live

import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.data.http
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64
import java.util.UUID
import kotlin.random.Random

/** The server said no. [code] is null when nobody knows whether it did: the line dropped, or the failure had no reason. */
class Refused(val code: String?, message: String, val more: JSONObject? = null) : Exception(message) {
    /** The same request may be sent again. */
    val uncertain get() = code == null || code == "offline"
}

/**
 * One open line to Convex, speaking its sync protocol (node_modules/convex/src/browser/sync/protocol.ts): questions whose
 * answers keep arriving as they change, and changes that are sent once and survive a dropped line. It is open only while
 * something is being watched or sent, so an app that shares nothing holds no connection. Everything here runs on the main thread.
 */
class Live(private val scope: CoroutineScope, server: String, private val pass: suspend (fresh: Boolean) -> String?) {
    private class Watch(val path: String, val args: JSONObject, val got: (Any?) -> Unit)
    private class Ask(val path: String, val args: JSONObject, val done: CompletableDeferred<Any?>, val timed: ((Long, Long) -> Unit)?) { var sent = false; var sentAt = 0L; /** Sent a second time, it may be answered with what was said the first time. */ var twice = false; var at: Long? = null; var value: Any? = null }

    private val address = server.replaceFirst("http", "ws").trimEnd('/') + "/api/$VERSION/sync"
    private val session = UUID.randomUUID().toString()
    private val watches = LinkedHashMap<Int, Watch>()
    private val asks = LinkedHashMap<Int, Ask>()
    private var ids = 0
    private var socket: WebSocket? = null
    /** The current socket has said hello, so changes may be sent on it. */
    private var ready = false
    private var turn = 0
    private var count = 0
    private var why = "InitialConnect"
    private var seen = 0L
    private var querySet = 0
    private var identity = 0
    private var held: String? = null
    private var stale = false
    private var misses = 0
    private var heardAt = 0L
    private var opening: Job? = null
    private var tending: Job? = null
    private var resting: Job? = null
    private val parts = HashMap<String, Array<String?>>()

    /** Keeps [got] told of the answer to [path]. The returned function ends it. */
    fun watch(path: String, args: JSONObject = JSONObject(), got: (Any?) -> Unit): () -> Unit {
        val id = ids++; watches[id] = Watch(path, args, got)
        if (ready) change(JSONArray().put(add(id, watches.getValue(id)))) else open()
        return { if (watches.remove(id) != null) { if (ready) change(JSONArray().put(JSONObject().put("type", "Remove").put("queryId", id))); rest() } }
    }

    /**
     * Sends a change and returns its answer once everything being watched reflects it. Throws [Refused]. [timed] is told when the
     * change was sent and when its answer came in, which is earlier than the return: only that says how far away the server is.
     */
    suspend fun ask(path: String, args: JSONObject = JSONObject(), timed: ((sent: Long, got: Long) -> Unit)? = null): Any? {
        val id = ids++; val a = Ask(path, args, CompletableDeferred(), timed); asks[id] = a
        if (ready) send(id, a) else open()
        try { return a.done.await() } finally { asks.remove(id); rest() }
    }

    /** The network came back, or the app did: try now instead of waiting out the pause. */
    fun nudge() { if (socket == null && wanted) { misses = 0; opening?.cancel(); opening = null; open() } }

    /** Someone else signed in, or nobody is. */
    fun close() { turn++; opening?.cancel(); opening = null; drop("signed out"); watches.clear(); asks.values.toList().forEach { it.done.completeExceptionally(Refused("offline", "Signed out")) }; asks.clear(); held = null }

    private val wanted get() = watches.isNotEmpty() || asks.isNotEmpty()

    private fun open() {
        resting?.cancel(); if (socket != null || opening?.isActive == true) return
        opening = scope.launch {
            if (misses > 0) delay((PAUSE shl (misses - 1).coerceAtMost(5)).coerceAtMost(16_000L).let { it / 2 + Random.nextLong(it / 2 + 1) })
            val token = try { pass(stale) } catch (e: Exception) { if (!isActive) throw e; misses++; opening = null; open(); return@launch }
            stale = false; held = token; val mine = ++turn
            socket = http.newWebSocket(Request.Builder().url(address).build(), object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) { scope.launch { if (mine == turn) hello() } }
                override fun onMessage(webSocket: WebSocket, text: String) { val at = now(); scope.launch { if (mine == turn) { heardAt = at; read(text, at) } } }
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); scope.launch { if (mine == turn) again(reason.ifEmpty { "closed" }) } }
                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) { scope.launch { if (mine == turn) again("failed") } }
            })
            heardAt = now(); tend(mine); opening = null
        }
    }

    private fun hello() {
        say(JSONObject().put("type", "Connect").put("sessionId", session).put("connectionCount", count++).put("lastCloseReason", why).put("clientTs", System.currentTimeMillis()).also { if (seen != 0L) it.put("maxObservedTimestamp", pack(seen)) })
        querySet = 0; identity = 0; ready = true; vouch(held)
        if (watches.isNotEmpty()) change(JSONArray().also { a -> watches.forEach { (id, w) -> a.put(add(id, w)) } })
        asks.forEach { (id, a) -> if (a.at == null) send(id, a) }
    }

    /** Quiet for a minute means the line is dead. A pass that was renewed elsewhere is handed on before the old one runs out. */
    private fun tend(mine: Int) {
        tending?.cancel(); tending = scope.launch {
            while (mine == turn) {
                delay(20_000)
                if (now() - heardAt > 60_000) { again("InactiveServer"); return@launch }
                val token = runCatching { pass(false) }.getOrNull(); if (ready && mine == turn && token != null && token != held) vouch(token)
            }
        }
    }

    private fun read(text: String, came: Long) {
        val o = runCatching { JSONObject(text) }.getOrNull() ?: return
        when (o.optString("type")) {
            "Transition" -> {
                misses = 0; val at = o.optJSONObject("endVersion")?.optString("ts")?.let(::unpack) ?: 0L; if (java.lang.Long.compareUnsigned(at, seen) > 0) seen = at
                for (m in o.optJSONArray("modifications").objects()) if (m.optString("type") == "QueryUpdated") watches[m.optInt("queryId")]?.got?.invoke(m.opt("value").takeIf { it != JSONObject.NULL })
                asks.values.toList().forEach { a -> a.at?.let { if (java.lang.Long.compareUnsigned(seen, it) >= 0) a.done.complete(a.value) } }
            }
            "TransitionChunk" -> {
                val id = o.optString("transitionId"); val all = parts.getOrPut(id) { arrayOfNulls(o.optInt("totalParts").coerceIn(1, 10_000)) }
                o.optInt("partNumber").let { if (it in all.indices) all[it] = o.optString("chunk") }
                if (all.all { it != null }) { parts.remove(id); read(all.joinToString(""), came) }
            }
            "MutationResponse" -> asks[o.optInt("requestId")]?.let { a ->
                if (!a.twice) a.timed?.invoke(a.sentAt, came)
                if (o.optBoolean("success")) {
                    a.value = o.opt("result").takeIf { it != JSONObject.NULL }; a.at = unpack(o.optString("ts"))
                    // Nothing being watched, or it is already reflected: there is no later message to wait for.
                    if (watches.isEmpty() || java.lang.Long.compareUnsigned(seen, a.at!!) >= 0) a.done.complete(a.value)
                } else o.optJSONObject("errorData").let { d -> a.done.completeExceptionally(Refused(d?.optString("code")?.ifEmpty { null }, d?.optString("message")?.ifEmpty { null } ?: "Something went wrong. Try again.", d)) }
            }
            "AuthError" -> { stale = true; misses = misses.coerceAtLeast(1); again("AuthError") }
            "FatalError" -> again("FatalError")
        }
    }

    private fun again(reason: String) { drop(reason); misses++; if (wanted) open() }
    private fun drop(reason: String) { why = reason; turn++; ready = false; parts.clear(); tending?.cancel(); socket?.cancel(); socket = null; asks.values.forEach { it.sent = false } }
    /** Nothing left to say: the line closes after a short while. */
    private fun rest() { if (wanted) return; resting?.cancel(); resting = scope.launch { delay(8_000); if (!wanted) { opening?.cancel(); opening = null; socket?.close(1000, "idle"); drop("idle"); misses = 0 } } }

    private fun add(id: Int, w: Watch) = JSONObject().put("type", "Add").put("queryId", id).put("udfPath", w.path).put("args", JSONArray().put(w.args))
    private fun change(list: JSONArray) { say(JSONObject().put("type", "ModifyQuerySet").put("baseVersion", querySet).put("newVersion", ++querySet).put("modifications", list)) }
    private fun send(id: Int, a: Ask) { if (a.sent) return; a.sent = true; a.twice = a.sentAt != 0L; a.sentAt = now(); say(JSONObject().put("type", "Mutation").put("requestId", id).put("udfPath", a.path).put("args", JSONArray().put(a.args))) }
    private fun vouch(token: String?) { held = token; say(JSONObject().put("type", "Authenticate").put("baseVersion", identity++).also { if (token == null) it.put("tokenType", "None") else it.put("tokenType", "User").put("value", token) }) }
    private fun say(o: JSONObject) { socket?.send(o.toString()) }
    private fun now() = android.os.SystemClock.elapsedRealtime()

    companion object {
        /** The convex package version this protocol was read from. */
        const val VERSION = "1.46.0"
        private const val PAUSE = 600L
        /** Convex sends its clock as eight little-endian bytes in base64. */
        fun unpack(s: String): Long = runCatching { ByteBuffer.wrap(Base64.getDecoder().decode(s)).order(ByteOrder.LITTLE_ENDIAN).long }.getOrDefault(0L)
        fun pack(v: Long): String = Base64.getEncoder().encodeToString(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array())
    }
}
