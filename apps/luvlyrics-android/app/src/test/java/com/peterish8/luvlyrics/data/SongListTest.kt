package com.peterish8.luvlyrics.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SongListTest {
    @Test fun readsNumberedDashedAndBareLines() {
        assertEquals(
            listOf(SongList.Entry("Tum Hi Ho", "Arijit Singh"), SongList.Entry("Kesariya", "Arijit Singh"), SongList.Entry("Channa Mereya", "")),
            SongList.parse("Tum Hi Ho - Arijit Singh\n\n1. Kesariya by Arijit Singh\n- Channa Mereya\nchanna mereya"),
        )
    }
    @Test fun stopsAtTheLimit() { assertEquals(SongList.LIMIT, SongList.parse((1..200).joinToString("\n") { "Song $it" }).size) }
}
