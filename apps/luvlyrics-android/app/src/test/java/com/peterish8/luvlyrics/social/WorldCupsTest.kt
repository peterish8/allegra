package com.peterish8.luvlyrics.social

import com.peterish8.luvlyrics.data.ApiProblem
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class WorldCupsTest {
    @Test fun `a Cup is read with its songs playable`() {
        val c = WorldCups.cup(JSONObject("""{"id":"c","name":"Mine","mode":"quick","status":"voting","revision":4,"totalBattles":7,"rounds":3,"current":{"id":"b","roundName":"Quarter-finals","number":1,"count":4,"songs":[{"id":"1","source":"Saavn","title":"Hukum","artist":"Anirudh","duration":200},{"id":"gaana:2","source":"Gaana","title":"Leo","artist":"Anirudh"}]}}"""))
        assertEquals(listOf("saavn:1", "gaana:2"), c.current!!.sides.map { it.song.ref }); assertEquals(listOf("/api/stream/1", "/api/stream/gaana:2"), c.current!!.sides.map { it.song.stream }); assertNull(c.current!!.winner); assertEquals(4, c.revision)
    }
    @Test fun `an answer that is not a Cup is an error to show`() { assertThrows(ApiProblem::class.java) { WorldCups.cup(null) } }
}
