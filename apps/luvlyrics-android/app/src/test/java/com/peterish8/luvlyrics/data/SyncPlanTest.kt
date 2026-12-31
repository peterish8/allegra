package com.peterish8.luvlyrics.data

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncPlanTest {
    @Test fun `joining an account only adds, in order`() {
        val ops = SyncPlan.mergeOps(listOf("a" to JSONObject()), listOf(SyncPlan.MergeList("p", "Drive", null, listOf("b" to JSONObject(), "c" to JSONObject()))), 100)
        assertEquals(listOf("like", "playlist_upsert", "playlist_add", "playlist_add"), ops.map { it.getString("op") }); assertEquals(listOf(100L, 101L, 102L, 103L), ops.map { it.getLong("at") })
    }
    @Test fun `keeping the phone's music removes only what the phone does not have`() {
        val ops = SyncPlan.removeOps(listOf("a", "b"), listOf("p", "q"), setOf("a"), setOf("q"), 1); assertEquals(listOf("like:b", "list:p"), ops.map(SyncPlan::targetOf))
        assertTrue(SyncPlan.removeOps(listOf("a"), emptyList(), setOf("a"), emptySet(), 1).isEmpty())
    }
    @Test fun `an unsent edit is not overwritten by an older row`() {
        val pending = SyncPlan.pendingTargets(listOf(SyncPlan.unlikeOp("a", 1), SyncPlan.playlistDeleteOp("p", 2)))
        fun row(s: String) = SyncPlan.blockedByPending(JSONObject(s), pending)
        assertTrue(row("""{"kind":"like","ref":"a","liked":true}""")); assertFalse(row("""{"kind":"like","ref":"b","liked":true}""")); assertTrue(row("""{"kind":"playlist_item","playlistId":"p","ref":"x"}""")); assertFalse(row("""{"kind":"playlist","playlistId":"q"}"""))
    }
    @Test fun `only a refusal for good is dropped`() {
        assertEquals(SyncPlan.Push.Drop, SyncPlan.pushVerdict(400)); for (c in listOf(0, 401, 404, 408, 429, 500, 503)) assertEquals(SyncPlan.Push.Retry, SyncPlan.pushVerdict(c)); assertEquals(SyncPlan.Push.Sent, SyncPlan.pushVerdict(200))
    }
}
