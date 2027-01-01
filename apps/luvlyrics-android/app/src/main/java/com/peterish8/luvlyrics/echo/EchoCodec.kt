package com.peterish8.luvlyrics.echo

import java.io.ByteArrayOutputStream
import java.util.zip.GZIPInputStream

/*
 * The room server (Metrolist's metroserver; Echo's listentogether.proto) speaks protobuf, not JSON. This is a small
 * schema-driven proto3 writer and reader for exactly those messages, the same bytes as LuvLyrics' codec.ts.
 * A frame is Envelope { type = 1; payload = 2 (bytes); compressed = 3 }. The server gzips long payloads.
 */

enum class Scalar { Text, Int64, Bool, Real, Bytes }

/** [of] is set for a message inside a message; [type] is read only when it is null. */
class Field(val no: Int, val name: String, val type: Scalar = Scalar.Text, val of: List<Field>? = null, val repeated: Boolean = false)

class Frame(val type: String, val payload: Map<String, Any?>?)

object EchoCodec {
    private fun s(no: Int, name: String) = Field(no, name)
    private fun i(no: Int, name: String) = Field(no, name, Scalar.Int64)
    private fun b(no: Int, name: String) = Field(no, name, Scalar.Bool)
    private fun f(no: Int, name: String) = Field(no, name, Scalar.Real)
    private fun m(no: Int, name: String, of: List<Field>, repeated: Boolean = false) = Field(no, name, of = of, repeated = repeated)

    /* Field numbers from listentogether.proto. */
    private val TRACK = listOf(s(1, "id"), s(2, "title"), s(3, "artist"), s(4, "album"), i(5, "duration"), s(6, "thumbnail"), s(7, "suggested_by"))
    private val USER = listOf(s(1, "user_id"), s(2, "username"), b(3, "is_host"), b(4, "is_connected"))
    val ROOM_STATE = listOf(s(1, "room_code"), s(2, "host_id"), m(3, "users", USER, true), m(4, "current_track", TRACK), b(5, "is_playing"), i(6, "position"), i(7, "last_update"), f(8, "volume"), m(9, "queue", TRACK, true), b(10, "allow_participant_control"))
    private val ACTION = listOf(s(1, "action"), s(2, "track_id"), i(3, "position"), m(4, "track_info", TRACK), b(5, "insert_next"), m(6, "queue", TRACK, true), s(7, "queue_title"), f(8, "volume"), i(9, "server_time"))
    private val PAIR = listOf(s(1, "user_id"), s(2, "username"))
    private val USER_REASON = listOf(s(1, "user_id"), s(2, "reason"))
    private val REASON = listOf(s(1, "reason"))
    private val TRACK_ID = listOf(s(1, "track_id"))
    private val SUGGESTION_REASON = listOf(s(1, "suggestion_id"), s(2, "reason"))
    private val CONTROL = listOf(b(1, "allow_participant_control"))

    val SCHEMAS: Map<String, List<Field>> = mapOf(
        // client to server
        "create_room" to listOf(s(1, "username")), "join_room" to listOf(s(1, "room_code"), s(2, "username")), "approve_join" to listOf(s(1, "user_id")),
        "reject_join" to USER_REASON, "playback_action" to ACTION, "buffer_ready" to TRACK_ID, "kick_user" to USER_REASON, "transfer_host" to listOf(s(1, "new_host_id")),
        "suggest_track" to listOf(m(1, "track_info", TRACK)), "approve_suggestion" to listOf(s(1, "suggestion_id")), "reject_suggestion" to SUGGESTION_REASON,
        "reconnect" to listOf(s(1, "session_token")), "update_room_settings" to CONTROL,
        // server to client
        "room_created" to listOf(s(1, "room_code"), s(2, "user_id"), s(3, "session_token")), "join_request" to PAIR,
        "join_approved" to listOf(s(1, "room_code"), s(2, "user_id"), s(3, "session_token"), m(4, "state", ROOM_STATE)), "join_rejected" to REASON,
        "user_joined" to PAIR, "user_left" to PAIR, "user_reconnected" to PAIR, "user_disconnected" to PAIR, "sync_playback" to ACTION,
        "buffer_wait" to listOf(s(1, "track_id"), Field(2, "waiting_for", repeated = true)), "buffer_complete" to TRACK_ID,
        "error" to listOf(s(1, "code"), s(2, "message")), "host_changed" to listOf(s(1, "new_host_id"), s(2, "new_host_name")), "kicked" to REASON,
        "sync_state" to listOf(m(1, "current_track", TRACK), b(2, "is_playing"), i(3, "position"), i(4, "last_update"), m(5, "queue", TRACK, true), f(6, "volume")),
        "reconnected" to listOf(s(1, "room_code"), s(2, "user_id"), m(3, "state", ROOM_STATE), b(4, "is_host")),
        "suggestion_received" to listOf(s(1, "suggestion_id"), s(2, "from_user_id"), s(3, "from_username"), m(4, "track_info", TRACK)),
        "suggestion_approved" to listOf(s(1, "suggestion_id"), m(2, "track_info", TRACK)), "suggestion_rejected" to SUGGESTION_REASON, "room_settings_changed" to CONTROL,
    )

    private val ENVELOPE = listOf(s(1, "type"), Field(2, "payload", Scalar.Bytes), b(3, "compressed"))
    /** A frame that unpacks past this is not one of ours. */
    private const val MOST = 4 * 1024 * 1024

    private class Writer {
        val out = ByteArrayOutputStream()
        fun varint(value: Long) { var v = value.coerceAtLeast(0); while (v >= 0x80) { out.write((v % 0x80).toInt() + 0x80); v /= 0x80 }; out.write(v.toInt()) }
        fun tag(no: Int, wire: Int) = varint(no * 8L + wire)
        fun sized(no: Int, data: ByteArray) { tag(no, 2); varint(data.size.toLong()); out.write(data) }
        fun real(no: Int, value: Float) { tag(no, 5); val bits = value.toRawBits(); for (k in 0..3) out.write(bits ushr (8 * k) and 0xFF) }
    }

    /** Proto3 leaves defaults out: an empty text, a zero, a false. */
    @Suppress("UNCHECKED_CAST")
    fun encodeMessage(obj: Map<String, Any?>?, schema: List<Field>): ByteArray {
        val w = Writer()
        if (obj != null) for (field in schema) {
            val value = obj[field.name] ?: continue
            for (v in if (field.repeated) value as List<Any?> else listOf(value)) {
                if (v == null) continue
                if (field.of != null) { w.sized(field.no, encodeMessage(v as Map<String, Any?>, field.of)); continue }
                when (field.type) {
                    Scalar.Text -> { val text = v.toString(); if (text.isNotEmpty() || field.repeated) w.sized(field.no, text.toByteArray()) }
                    Scalar.Bytes -> w.sized(field.no, v as ByteArray)
                    Scalar.Int64 -> (v as Number).toLong().let { if (it != 0L) { w.tag(field.no, 0); w.varint(it) } }
                    Scalar.Bool -> if (v == true) { w.tag(field.no, 0); w.varint(1) }
                    Scalar.Real -> (v as Number).toFloat().let { if (it != 0f) w.real(field.no, it) }
                }
            }
        }
        return w.out.toByteArray()
    }

    private class Reader(val buf: ByteArray) {
        var pos = 0
        val done get() = pos >= buf.size
        fun varint(): Long {
            var result = 0L
            for (k in 0..9) {
                require(pos < buf.size) { "truncated varint" }
                val x = buf[pos++].toInt() and 0xFF; result = result or ((x and 0x7F).toLong() shl (7 * k)); if (x < 0x80) return result
            }
            throw IllegalArgumentException("varint too long")
        }
        fun take(n: Long): ByteArray { require(n >= 0 && n <= buf.size - pos) { "truncated field" }; val out = buf.copyOfRange(pos, pos + n.toInt()); pos += n.toInt(); return out }
        fun sized() = take(varint())
        fun skip(wire: Int) { when (wire) { 0 -> varint(); 1 -> take(8); 2 -> sized(); 5 -> take(4); else -> throw IllegalArgumentException("unknown wire type $wire") } }
    }

    /** Fields the server left out are absent from the map; repeated ones are always lists. */
    @Suppress("UNCHECKED_CAST")
    fun decodeMessage(data: ByteArray, schema: List<Field>): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>(); for (field in schema) if (field.repeated) out[field.name] = ArrayList<Any?>()
        val byNo = schema.associateBy { it.no.toLong() }; val r = Reader(data)
        while (!r.done) {
            val key = r.varint(); val wire = (key and 7).toInt(); val field = byNo[key ushr 3]
            if (field == null) { r.skip(wire); continue }
            val value: Any = if (field.of != null) decodeMessage(r.sized(), field.of) else when (field.type) {
                Scalar.Text -> String(r.sized()); Scalar.Bytes -> r.sized(); Scalar.Int64 -> r.varint(); Scalar.Bool -> r.varint() != 0L
                Scalar.Real -> { val x = r.take(4); Float.fromBits((0..3).fold(0) { a, k -> a or ((x[k].toInt() and 0xFF) shl (8 * k)) }) }
            }
            if (field.repeated) (out[field.name] as ArrayList<Any?>).add(value) else out[field.name] = value
        }
        return out
    }

    fun encodeFrame(type: String, payload: Map<String, Any?>? = null): ByteArray {
        val schema = SCHEMAS[type]; val body = if (payload != null && schema != null) encodeMessage(payload, schema) else null
        return encodeMessage(mapOf("type" to type, "payload" to body?.takeIf { it.isNotEmpty() }), ENVELOPE)
    }

    /** Throws on a damaged frame. A type this app does not know has a null payload. */
    fun decodeFrame(data: ByteArray): Frame {
        val env = decodeMessage(data, ENVELOPE); val type = env["type"] as? String ?: ""; var body = env["payload"] as? ByteArray
        val schema = SCHEMAS[type] ?: return Frame(type, null)
        if (body != null && env["compressed"] == true) body = inflate(body)
        return Frame(type, decodeMessage(body ?: ByteArray(0), schema))
    }

    private fun inflate(data: ByteArray): ByteArray = GZIPInputStream(data.inputStream()).use { from ->
        val out = ByteArrayOutputStream(); val chunk = ByteArray(8192)
        while (true) { val n = from.read(chunk); if (n < 0) break; require(out.size() + n <= MOST) { "frame too large" }; out.write(chunk, 0, n) }
        out.toByteArray()
    }
}
