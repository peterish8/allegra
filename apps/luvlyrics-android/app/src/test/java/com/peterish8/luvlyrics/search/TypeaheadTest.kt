package com.peterish8.luvlyrics.search

import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Words
import com.peterish8.luvlyrics.core.objects
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The same questions and answers as packages/shared/typeahead.ts, so the phone and the website search alike. */
class TypeaheadTest {
    private fun read(name: String) = javaClass.classLoader!!.getResource(name)!!.readText()

    @Test fun `answers match the shared rules`() {
        val songs = JSONArray(read("library.json")).objects().associate { it.getString("id") to Song(it.getString("id"), it.getString("title"), it.getString("artist"), it.optString("album")) }
        var checked = 0
        for (s in JSONObject(read("typeahead-cases.json")).getJSONArray("scenarios").objects()) {
            // Here the phone differs on purpose: when the longest known start leaves no song, a shorter one may still hold a match,
            // and Latin accents and apostrophes do not matter. The next test holds those rules.
            if (s.getString("name") in setOf("longest-prefix-wins-even-when-empty", "diacritics-are-not-folded", "punctuation")) continue
            // The website compares title and artist. The app adds the album.
            val kept = Typeahead<Song>(s.optInt("capacity", 200)) { "${it.title} ${it.artist}" }
            for ((i, step) in s.getJSONArray("steps").objects().withIndex()) {
                val input = step.getString("input"); val place = "${s.getString("name")}, step $i, “$input”"; assertEquals(place, Words.key(step.getString("key")), Words.key(input))
                if (step.getString("op") == "set") { kept.put(input, step.getJSONArray("ids").let { a -> List(a.length()) { songs.getValue(a.getString(it)) } }, 0); assertEquals(place, step.getInt("sizeAfter"), kept.size); continue }
                val expected = step.optJSONObject("expected"); val got = kept.instant(input); checked++
                val ids = expected?.getJSONArray("ids")?.let { a -> List(a.length()) { a.getString(it) } }.orEmpty()
                assertEquals(place, ids, got?.items.orEmpty().map { it.ref }); if (ids.isNotEmpty()) assertEquals(place, expected!!.getBoolean("exact"), got!!.exact)
            }
        }
        assert(checked > 20)
    }

    @Test fun `accents and apostrophes do not matter, marks in other scripts do`() {
        assertEquals(Words.key("cafe"), Words.key("Café")); assertEquals(Words.key("dont stop"), Words.key("Don’t  Stop")); assertEquals(false, Words.key("கா") == Words.key("க"))
        val kept = Typeahead<Song> { it.title }; kept.put("don", listOf(Song("1", "Don’t Go", "A"), Song("2", "Dont Go", "B"), Song("3", "Donna", "C")), 0); assertEquals(listOf("1", "2"), kept.instant("dont")!!.items.map { it.ref })
    }

    @Test fun `a prediction needs a reason`() {
        assertEquals("Anirudh Ravichander", Prediction.of("anir", listOf("Anirudh Ravichander"), emptyList()))
        assertNull(Prediction.of("a", listOf("Anirudh"), emptyList())); assertNull(Prediction.of("anirudh", listOf("Anirudh"), emptyList()))
        assertNull("one title of many is a guess", Prediction.of("ani", emptyList(), listOf("Animal", "Hukum", "Leo", "Jailer")))
        assertEquals("Anirudh", Prediction.of("ani", emptyList(), listOf("Anirudh", "Hukum", "Anirudh", "Leo", "Anirudh", "Vikram", "Beast")))
    }
}
