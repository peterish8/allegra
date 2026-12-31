package com.peterish8.luvlyrics.brainz

import com.peterish8.luvlyrics.core.Exit
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.play.Listen
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenBrainzTest {
    private val now = 1_700_000_000_000L
    private fun queue(n: Int, attempts: Int = 0) = (1..n).map { Queued(it.toLong(), now / 1000 - 1000 + it, "Song $it", "Artist", null, 200, attempts) }

    @Test fun aListenCountsAfterHalfOrFourMinutes() {
        fun q(duration: Int, heard: Double) = Scrobble.qualifies("Jai Ho", "A. R. Rahman", duration, heard)
        assertTrue(q(200, 100.0)); assertFalse(q(200, 99.0)); assertTrue(q(900, 240.0)); assertFalse(q(900, 239.0))
        assertFalse(q(30, 30.0)); assertTrue(q(31, 16.0)); assertFalse(q(0, 239.0)); assertTrue(q(0, 240.0)); assertFalse(q(200, Double.NaN))
        assertFalse(Scrobble.qualifies(" ", "a", 200, 200.0)); assertFalse(Scrobble.qualifies("t", "", 200, 200.0))
    }

    @Test fun thePayloadIsWhatListenBrainzTakes() {
        val body = Scrobble.body(listOf(Queued(1, 1_700_000_000, "Jai Ho", "A. R. Rahman", "Slumdog", 320)), "2.0.0")
        assertEquals("import", body.getString("listen_type"))
        val one = body.getJSONArray("payload").getJSONObject(0); val about = one.getJSONObject("track_metadata"); val extra = about.getJSONObject("additional_info")
        assertEquals(1_700_000_000L, one.getLong("listened_at")); assertEquals("Jai Ho", about.getString("track_name")); assertEquals("Slumdog", about.getString("release_name"))
        assertEquals(320_000L, extra.getLong("duration_ms")); assertEquals("2.0.0", extra.getString("submission_client_version"))
        val bare = Scrobble.body(listOf(Queued(1, 1, "x".repeat(900), "a", null, 0)), "").getJSONArray("payload").getJSONObject(0).getJSONObject("track_metadata")
        assertFalse(bare.has("release_name")); assertFalse(bare.getJSONObject("additional_info").has("duration_ms")); assertEquals(300, bare.getString("track_name").length)
    }

    @Test fun answersAreRead() {
        assertEquals(Verdict.Sent, Scrobble.verdict(200, null, 0)); assertEquals(Verdict.BadToken, Scrobble.verdict(401, null, 0))
        assertEquals(Verdict.Retry(90), Scrobble.verdict(429, 90, 0)); assertEquals(Verdict.Retry(30), Scrobble.verdict(429, 1, 0)); assertEquals(Verdict.Retry(21_600), Scrobble.verdict(429, 999_999, 0))
        assertEquals(Verdict.Retry(60), Scrobble.verdict(0, null, 0)); assertEquals(Verdict.Retry(1_800), Scrobble.verdict(503, null, 2)); assertEquals(Verdict.Retry(21_600), Scrobble.verdict(408, null, 9))
        assertEquals(Verdict.Drop, Scrobble.verdict(400, null, 0)); assertEquals(Verdict.Drop, Scrobble.verdict(422, null, 0))
    }

    @Test fun tokensAreOnePlainLine() {
        assertEquals("3f8a2c1e-9b7d-4e6a-8c55-0a1b2c3d4e5f", Scrobble.token("  3f8a2c1e-9b7d-4e6a-8c55-0a1b2c3d4e5f \n"))
        assertNull(Scrobble.token("short")); assertNull(Scrobble.token("has spaces inside the token value ok")); assertNull(Scrobble.token("Token 3f8a2c1e-9b7d-4e6a-8c55-0a1b2c3d4e5f"))
    }

    @Test fun aPassSendsBatchesOldestFirstAndStopsAtSix() = runTest {
        val sizes = mutableListOf<Int>(); val all = Scrobble.pass(queue(120), { now }) { sizes += it.size; 200 to null }
        assertEquals(listOf(50, 50, 20), sizes); assertTrue(all.queue.isEmpty()); assertFalse(all.badToken)
        assertEquals(200, Scrobble.pass(queue(500), { now }) { 200 to null }.queue.size)
    }

    @Test fun aFailedBatchWaitsAndTheRestIsNotTried() = runTest {
        var calls = 0; val p = Scrobble.pass(queue(120), { now }) { calls++; 503 to null }
        assertEquals(1, calls); assertEquals(120, p.queue.size); assertEquals(now + 60_000, p.queue[0].nextAt); assertEquals(1, p.queue[0].attempts); assertEquals(0, p.queue[50].attempts)
        assertEquals(now + 1_800_000, Scrobble.pass(queue(3, 2), { now }) { 0 to null }.queue[0].nextAt)
    }

    @Test fun aRefusedTokenKeepsTheQueueAndARefusedBatchIsDropped() = runTest {
        val refused = Scrobble.pass(queue(10), { now }) { 401 to null }; assertTrue(refused.badToken); assertEquals(queue(10), refused.queue)
        var calls = 0; assertTrue(Scrobble.pass(queue(70), { now }) { (if (++calls == 1) 400 else 200) to null }.queue.isEmpty()); assertEquals(2, calls)
    }

    @Test fun oldListensAreNeverSent() = runTest {
        var calls = 0; assertTrue(Scrobble.pass(queue(2), { now + Scrobble.MAX_AGE_MS + 2_000_000 }) { calls++; 200 to null }.queue.isEmpty()); assertEquals(0, calls)
    }

    @Test fun aPausedSongIsCountedOnceFromItsFirstStart() {
        val song = Song("saavn:1", "Song", "Artist", duration = 200); val tally = Scrobble.Tally()
        fun piece(at: Long, sec: Double, exit: Exit) = tally.add(Listen(song, at, sec, sec, exit, ""))
        assertNull(piece(1_000, 60.0, Exit.Paused))
        val count = piece(9_000, 60.0, Exit.Paused); assertNotNull(count); assertEquals(1_000L, count!!.startedAt)
        assertNull(piece(20_000, 80.0, Exit.Ended))
        assertNotNull(piece(30_000, 120.0, Exit.Ended))
    }
}
