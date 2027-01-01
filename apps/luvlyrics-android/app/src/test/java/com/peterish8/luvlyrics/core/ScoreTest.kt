package com.peterish8.luvlyrics.core

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class) @Config(sdk = [34], application = android.app.Application::class) class ScoreTest {
    private val score = Score(listOf(Written("one", 1f), Written("two", 2f), Written("three", 3f), Written("four", 4f)))
    @Test fun `a corrected word keeps the time of its line`() { val s = score.retext("one\ntwo!\nthree\nfour"); assertEquals(listOf(1f, 2f, 3f, 4f), s.rows.map { it.at }); assertEquals("two!", s.rows[1].text) }
    @Test fun `a new line has no time and moves nobody else's`() { val s = score.retext("one\ntwo\nnew\nthree\nfour"); assertEquals(listOf(1f, 2f, null, 3f, 4f), s.rows.map { it.at }) }
    @Test fun `a line taken out takes its own time with it`() { assertEquals(listOf(1f, 3f, 4f), score.retext("one\nthree\nfour").rows.map { it.at }) }
    @Test fun `a line cut in two keeps the time on its first half`() { val s = score.retext("one\ntw\no\nthree\nfour"); assertEquals(listOf(1f, 2f, null, 3f, 4f), s.rows.map { it.at }) }
    @Test fun `pasted words with times in front become lines with times`() { val s = Score().retext("[00:12.50] hello\n[00:15.00] there"); assertEquals(listOf(Written("hello", 12.5f), Written("there", 15f)), s.rows) }
    @Test fun `a forgotten line stands between its neighbours`() { val l = Score(listOf(Written("a", 10f), Written("b"), Written("c", 20f), Written("d"))).json("You").getJSONArray("lines"); assertEquals(listOf(10.0, 15.0, 20.0, 23.0), (0..3).map { l.getJSONObject(it).getDouble("timestamp") }) }
    @Test fun `words without times stay plain and lose their empty lines`() { val o = Score().retext("a\n\nb").json("You"); assertEquals("plain", o.getString("type")); assertEquals(2, o.getJSONArray("lines").length()) }
    @Test fun `a break that was timed comes back as a break`() { val o = Score(listOf(Written("a", 1f), Written("", 5f), Written("b", 9f))).json("You"); assertTrue(Lyrics.of(o)!!.lines[1].rest); assertEquals("", Score.of(o).rows[1].text) }
    @Test fun `single words come back for a line that only moved`() {
        val was = JSONObject().put("type", "synced").put("lines", JSONArray().put(JSONObject().put("timestamp", 1.0).put("text", "a b").put("words", JSONArray().put(JSONObject().put("text", "a").put("start", 1.0).put("end", 1.5)).put(JSONObject().put("text", "b").put("start", 1.5).put("end", 2.0)))).put(JSONObject().put("timestamp", 5.0).put("text", "c")))
        val o = Score.of(was).time(0, 2f).json("You", was); val l = Lyrics.of(o)!!.lines[0]; assertEquals(2.5f, l.sung[0].to, .001f); assertFalse(Score.of(was).retext("a x\nc").json("You", was).getJSONArray("lines").getJSONObject(0).has("words")) }
    @Test fun `the line at a moment and the one to time next`() { assertEquals(1, score.at(2.5f)); assertEquals(-1, score.at(.5f)); assertEquals(2, Score(listOf(Written("a"), Written(""), Written("b"))).after(0)); assertEquals(3, Score(listOf(Written("a"), Written(""), Written("b"))).after(2)) }
    @Test fun `the first line of another version takes the whole song along`() = assertEquals(listOf(5f, 6f, 7f, 8f), score.stamp(0, 5f).rows.map { it.at })
    @Test fun `a small correction moves only its own line`() = assertEquals(listOf(1f, 2.4f, 3f, 4f), score.stamp(1, 2.4f).rows.map { it.at })
    @Test fun `lines before a line that moved back wait for a new time`() = assertEquals(listOf(1f, null, 1.5f, 4f), score.stamp(2, 1.5f).rows.map { it.at })
    @Test fun `letters typed in one go are one step back`() { val p = Past<String>(); p.typed("", 1_000); p.typed("a", 1_200); p.typed("ab", 1_400); p.typed("abc", 5_000); assertEquals("abc", p.back()); assertEquals("", p.back()); assertNull(p.back()) }

    @Test fun `other letters are written as people type them`() {
        assertEquals("nilavin paadal", Script.latin("நிலவின் பாடல்")); for ((a, b) in listOf("காதல்" to "kaadhal", "வந்தான்" to "vandhaan", "சின்ன" to "sinna", "பாட்டு" to "paattu", "தேன்மொழி" to "thenmozhi", "மீரா" to "meera", "மகன்" to "magan", "பச்சை" to "pachai", "முத்தம்!" to "mutham!", "கண்கள்" to "kangal")) assertEquals(b, Script.latin(a))
        assertEquals("dil", Script.latin("दिल")); for ((a, b) in listOf("प्यार" to "pyaar", "दरवाज़ा" to "darvaaza", "में" to "men", "यादों" to "yaadon", "की" to "ki", "तू" to "tu", "बरसात" to "barsaat", "समझना" to "samajhna", "कमल" to "kamal", "नहीं," to "naheen,")) assertEquals(b, Script.latin(a)); assertEquals("Hello there", Script.latin("Hello there")); assertFalse(Script.foreign("Café, señor!")); assertTrue(Script.foreign("ok நிலா")) }
    @Test fun `sung words keep their times in other letters`() { val l = Script.latin(Lyrics(true, listOf(Lyric(1f, "நிலா பாடல்", listOf(Sung(4, 1f, 2f), Sung(10, 2f, 3f)))), "")).lines[0]; assertEquals("nila paadal", l.text); assertEquals("nila", l.text.substring(0, l.sung[0].end)); assertEquals(l.text.length, l.sung[1].end) }
}
