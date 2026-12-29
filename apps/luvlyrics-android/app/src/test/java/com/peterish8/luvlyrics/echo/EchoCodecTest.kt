package com.peterish8.luvlyrics.echo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class EchoCodecTest {
    private fun hex(b: ByteArray) = b.joinToString(" ") { "%02x".format(it.toInt() and 0xFF) }
    private val envelope = listOf(Field(1, "type"), Field(2, "payload", Scalar.Bytes), Field(3, "compressed", Scalar.Bool))

    @Test fun aBareEnvelopeIsWhatProtocWrites() = assertEquals("0a 04 70 69 6e 67", hex(EchoCodec.encodeFrame("ping")))

    @Test fun createRoomCarriesItsPayload() = assertEquals("0a 0b 63 72 65 61 74 65 5f 72 6f 6f 6d 12 05 0a 03 41 6e 6e", hex(EchoCodec.encodeFrame("create_room", mapOf("username" to "Ann"))))

    @Test fun int64IsAVarintAndVolumeAFloat() =
        assertEquals("0a 04 70 6c 61 79 18 c0 9a 0c 45 00 00 80 3f", hex(EchoCodec.encodeMessage(mapOf("action" to "play", "position" to 200_000L, "volume" to 1f), EchoCodec.SCHEMAS.getValue("playback_action"))))

    @Test fun aServerSyncComesBackWithItsTrackAndAMillisecondTime() {
        val track = mapOf("id" to "dQw4w9WgXcQ", "title" to "Café ✨", "artist" to "A, B", "duration" to 213_000L)
        val payload = mapOf("action" to "change_track", "track_info" to track, "server_time" to 1_759_000_000_123L, "queue" to listOf(mapOf("id" to "x", "title" to "t", "artist" to "a", "duration" to 1L)))
        val back = EchoCodec.decodeFrame(EchoCodec.encodeFrame("sync_playback", payload))
        assertEquals("sync_playback", back.type); assertEquals(payload, back.payload!!.filterKeys { it in payload })
    }

    @Test fun gzippedPayloadsAreUnpacked() {
        val body = EchoCodec.encodeMessage(mapOf("room_code" to "ABC123", "user_id" to "u1", "session_token" to "s".repeat(120)), EchoCodec.SCHEMAS.getValue("room_created"))
        val zipped = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(body) } }.toByteArray()
        val frame = EchoCodec.decodeFrame(EchoCodec.encodeMessage(mapOf("type" to "room_created", "payload" to zipped, "compressed" to true), envelope))
        assertEquals("ABC123", frame.payload!!["room_code"]); assertEquals("u1", frame.payload!!["user_id"])
    }

    @Test fun roomStateKeepsEveryUserAndSkipsFieldsItDoesNotKnow() {
        val users = listOf(mapOf("user_id" to "h", "username" to "Host", "is_host" to true), mapOf("user_id" to "g", "username" to "Guest"))
        val state = EchoCodec.encodeMessage(mapOf("room_code" to "R", "host_id" to "h", "users" to users, "is_playing" to true, "position" to 5_000L), EchoCodec.ROOM_STATE)
        // An unknown varint field 15, as a newer server might add.
        val back = EchoCodec.decodeMessage(state + byteArrayOf(0x78, 0x01), EchoCodec.ROOM_STATE)
        assertEquals(2, (back["users"] as List<*>).size); assertEquals("R", back["room_code"]); assertEquals(true, back["is_playing"]); assertEquals(5_000L, back["position"])
    }

    @Test fun anUnknownTypeHasNoPayload() {
        val frame = EchoCodec.decodeFrame(EchoCodec.encodeMessage(mapOf("type" to "server_capabilities", "payload" to "x".toByteArray()), envelope))
        assertEquals("server_capabilities", frame.type); assertNull(frame.payload)
    }

    @Test(expected = IllegalArgumentException::class) fun aCutOffFrameIsRefused() { EchoCodec.decodeFrame(EchoCodec.encodeFrame("create_room", mapOf("username" to "Ann")).copyOf(16)) }
}
