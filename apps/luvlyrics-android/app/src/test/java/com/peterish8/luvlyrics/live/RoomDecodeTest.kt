package com.peterish8.luvlyrics.live

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RoomDecodeTest {
    @Test fun `everybody works out the same second`() {
        val a = RoomDecode.anchor(JSONObject("""{"leaderUserId":"u","leaderEpoch":2,"sequence":5,"trackEpoch":3,"queueEntryId":"q","outputAppliedSequence":5,"barrierPending":false,"song":{"ref":"saavn:1","title":"Hukum","artist":"A","artwork":"","duration":200},"positionSec":10,"playing":true,"effectiveAtMs":1000,"playbackRate":1}"""))
        assertEquals("saavn:1", a.song!!.ref); assertTrue(a.playing); assertEquals(15.0, a.position(a.at + 5_000), .001); assertEquals("never past the end", 200.0, a.position(a.at + 900_000), .001)
    }
    @Test fun `people and what they may do`() {
        val p = RoomDecode.people(JSONArray("""[{"userId":"u","displayName":"Priya","role":"host","mode":"listen","canControl":true,"canSuggest":true},{"userId":"v","displayName":"Arun","role":"guest","mode":"remote"}]"""))
        assertTrue(p[0].host); assertFalse(p[1].host); assertFalse(p[1].controls); assertEquals(0, RoomDecode.people(null).size)
    }
}
