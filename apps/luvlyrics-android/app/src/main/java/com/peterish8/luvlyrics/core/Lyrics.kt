package com.peterish8.luvlyrics.core

import org.json.JSONArray
import org.json.JSONObject

/** One sung piece: where its letters end in the line, and when it starts and ends. */
class Sung(val end: Int, val from: Float, val to: Float)
class Lyric(val at: Float, val text: String, val sung: List<Sung> = emptyList()) {
    val rest get() = text == "♪"
    /** How many letters are sung at [t], the current piece partly. The whole line when nobody timed its words. */
    fun letters(t: Float): Float {
        if (sung.isEmpty()) return if (t >= at) text.length.toFloat() else 0f
        var start = 0
        for (w in sung) { if (t < w.from) return start.toFloat(); if (t < w.to) return start + (w.end - start) * ((t - w.from) / (w.to - w.from).coerceAtLeast(.01f)); start = w.end }
        return text.length.toFloat()
    }
}

/** Words for a song, in seconds. [source] is who wrote them down. */
class Lyrics(val synced: Boolean, val lines: List<Lyric>, val source: String) {
    /** How much of the rest at [i] is over at [t]. A last one runs out over half a minute. */
    fun rested(i: Int, t: Float): Float { val l = lines.getOrNull(i) ?: return 0f; val end = lines.getOrNull(i + 1)?.at ?: (l.at + 30f); return ((t - l.at) / (end - l.at).coerceAtLeast(.1f)).coerceIn(0f, 1f) }
    /** The line being sung at [t], or -1 before the first. */
    fun at(t: Float): Int { if (!synced) return -1; var lo = 0; var hi = lines.size; while (lo < hi) { val m = (lo + hi) / 2; if (lines[m].at <= t) lo = m + 1 else hi = m }; return lo - 1 }

    companion object {
        /** The /api/lyrics shape, or a kept copy of it. */
        fun of(o: JSONObject): Lyrics? {
            val lines = o.optJSONArray("lines").objects().map(::line).filter { it.text.isNotBlank() }; if (lines.isEmpty()) return null
            // Every line at zero means nobody timed them, whatever the label says.
            val synced = o.optString("type") == "synced" && lines.any { it.at > 0 }; return Lyrics(synced, if (synced) breathe(lines) else lines, o.optString("source"))
        }
        /** Puts a rest where nobody sings for a while: before the first line, and after a line whose last word is known to have ended. */
        fun breathe(lines: List<Lyric>): List<Lyric> { val out = ArrayList<Lyric>(lines.size + 4); val first = lines.firstOrNull() ?: return lines
            if (!first.rest && first.at >= BREAK) out += Lyric(0f, "♪")
            lines.forEachIndexed { i, l -> out += l; val next = lines.getOrNull(i + 1) ?: return@forEachIndexed; val end = l.sung.lastOrNull()?.to ?: return@forEachIndexed; if (!l.rest && !next.rest && next.at - end >= BREAK) out += Lyric(end + .4f, "♪") }
            return out }
        private const val BREAK = 6f
        private fun line(o: JSONObject): Lyric {
            val text = o.optString("text").trim().let { if (it.equals("[INSTRUMENTAL]", true)) "♪" else it }; var at = 0; val sung = ArrayList<Sung>()
            for (w in o.optJSONArray("words").objects()) { val bit = w.optString("text").trim(); if (bit.isEmpty()) continue; val hit = text.indexOf(bit, at); if (hit < 0) { sung.clear(); break }; at = hit + bit.length; sung += Sung(at, w.optDouble("start", 0.0).toFloat(), w.optDouble("end", 0.0).toFloat()) }
            return Lyric(o.optDouble("timestamp", 0.0).toFloat(), text, sung)
        }

        /** The words as somebody would type them, with a time in front of each line that has one. */
        fun text(o: JSONObject): String { val synced = o.optString("type") == "synced"; return o.optJSONArray("lines").objects().joinToString("\n") { l -> val t = l.optDouble("timestamp", 0.0); val w = l.optString("text").let { if (it == "[INSTRUMENTAL]") "" else it }; if (synced) "[%02d:%05.2f] ".format(java.util.Locale.US, t.toInt() / 60, t % 60) + w else w } }

        private val STAMP = Regex("""\[(\d+):(\d{1,2})(?:[.:](\d{1,3}))?]""")
        /** An .lrc file or plain words, as the same shape the server sends. */
        fun parse(text: String, source: String): JSONObject {
            val timed = ArrayList<Pair<Double, String>>()
            for (row in text.lines()) { val marks = STAMP.findAll(row).toList(); if (marks.isEmpty()) continue; val words = row.substring(marks.last().range.last + 1).trim()
                for (m in marks) { val (min, sec, part) = m.destructured; timed += min.toInt() * 60 + sec.toInt() + (if (part.isEmpty()) 0.0 else "0.$part".toDouble()) to words.ifEmpty { "[INSTRUMENTAL]" } } }
            val rows = if (timed.isNotEmpty()) timed.sortedBy { it.first } else text.lines().map { it.trim() }.filter { it.isNotEmpty() }.map { 0.0 to it }
            return JSONObject().put("source", source).put("type", if (timed.isNotEmpty()) "synced" else "plain").put("lines", JSONArray().also { a -> rows.forEachIndexed { i, (t, w) -> a.put(JSONObject().put("timestamp", t).put("text", w).put("lineOrder", i)) } })
        }
    }
}
