package com.peterish8.luvlyrics.data

import com.peterish8.luvlyrics.core.Song
import org.junit.Assert.assertEquals
import org.junit.Test

class CloudRecentTest {
    private fun songs(vararg refs: String) = refs.map { Song(it, it, "A") }
    private fun shown(cloud: List<Song>?, own: List<Song>, gone: Set<String> = emptySet()) = recentShown(cloud, own, gone).map { it.ref }

    @Test fun aFreshInstallShowsTheAccountsList() = assertEquals(listOf("saavn:1", "saavn:2"), shown(songs("saavn:1", "saavn:2"), emptyList()))
    @Test fun anotherDevicesOrderWins() = assertEquals(listOf("saavn:2", "saavn:1"), shown(songs("saavn:2", "saavn:1"), songs("saavn:1")))
    @Test fun aYouTubeSongKeepsItsPlace() = assertEquals(listOf("yt:x", "saavn:1"), shown(songs("saavn:1"), songs("yt:x")))
    @Test fun aRemovedSongStaysRemoved() = assertEquals(listOf("saavn:2"), shown(songs("saavn:1", "saavn:2"), emptyList(), setOf("saavn:1")))
    @Test fun aRemovedSongDoesNotComeBackFromThisPhone() = assertEquals(emptyList<String>(), shown(songs("saavn:1"), songs("saavn:1", "yt:x"), setOf("saavn:1", "yt:x")))
    @Test fun aGuestSeesThisPhone() = assertEquals(listOf("saavn:1"), shown(null, songs("saavn:1")))
}
