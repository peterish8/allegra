package com.peterish8.luvlyrics.restore

import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.search.Scope
import com.peterish8.luvlyrics.ui.Deck
import com.peterish8.luvlyrics.ui.Kind
import com.peterish8.luvlyrics.ui.Place
import com.peterish8.luvlyrics.ui.Tab
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SnapshotTest {
    @get:Rule val folder = TemporaryFolder()
    private val s = Snapshot("u1", Tab.Search, mapOf(Tab.Search to listOf(Place(Kind.Artist, "Anirudh", "Anirudh"))), mapOf("search" to Spot("s:1", 12, -40)), "anirudh", 2, 5, true, Scope.Songs, listOf(Song("saavn:1", "Hukum", "Anirudh", stream = "js:1?q=Hukum+Anirudh")), answeredAt = 9, song = Song("saavn:2", "Leo", "Anirudh", stream = "js:2?q=Leo+Anirudh"), second = 41.5f, deck = Deck.Lyrics)

    @Test fun `the last screen comes back whole`() = assertEquals(s, Snapshot.of(JSONObject(s.json().toString())))
    @Test fun `somebody else's screen, a damaged one and another version are not shown`() {
        val files = SafeFiles(folder.root); val store = SnapshotStore(files); store.save(s); assertEquals(s, store.load("u1")); assertNull(store.load("u2"))
        File(folder.root, "screen.json").writeText("{\"v\":1,\"own"); assertNull(store.load("u1")); files.write("screen.json", s.json().put("v", 99).toString()); assertNull(store.load("u1")); store.drop(); assertNull(store.load("u1"))
    }
    @Test fun `a page this version does not know is left out and the rest stays`() {
        val o = s.json(); o.getJSONObject("stacks").getJSONArray(Tab.Search.name).put(JSONObject().put("kind", "Hologram")); assertEquals(s, Snapshot.of(JSONObject(o.toString())))
    }
}
