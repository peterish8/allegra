package com.peterish8.luvlyrics.core

import org.json.JSONArray
import org.json.JSONObject

/** One line somebody writes: its words, and when it starts if it has been timed. An empty one with a time is a break in the singing. */
data class Written(val text: String, val at: Float? = null)

/**
 * The words of a song while they are written. Text and times are kept apart, so nobody has to look at [00:12.30] in front of a line:
 * the text is edited as plain text, and each line keeps its time as long as it is recognisably the same line.
 */
data class Score(val rows: List<Written> = emptyList()) {
    val text get() = rows.joinToString("\n") { it.text }
    val timed get() = rows.count { it.at != null }
    val sung get() = rows.count { it.text.isNotBlank() }

    /** The same song after its text was changed. Lines above and below the change keep their times; lines inside keep them one for one when their number is the same. */
    fun retext(now: String): Score {
        val lines = now.split('\n'); if (lines.any { STAMP.containsMatchIn(it) }) { val pasted = lrc(lines); if (rows.isEmpty() || lines.count { STAMP.containsMatchIn(it) } > 1) return Score(pasted) }
        var top = 0; while (top < rows.size && top < lines.size && rows[top].text == lines[top]) top++
        var end = 0; while (end < rows.size - top && end < lines.size - top && rows[rows.size - 1 - end].text == lines[lines.size - 1 - end]) end++
        val was = rows.subList(top, rows.size - end); val new = lines.subList(top, lines.size - end)
        val mid = new.mapIndexed { i, t -> Written(t, if (was.size == new.size) was[i].at else if (i == 0 && was.isNotEmpty()) was[0].at else null) }
        return Score(rows.subList(0, top) + mid + rows.subList(rows.size - end, rows.size))
    }
    fun time(i: Int, at: Float?): Score = if (i !in rows.indices) this else copy(rows = rows.toMutableList().also { it[i] = it[i].copy(at = at?.coerceAtLeast(0f)) })
    fun untimed(): Score = Score(rows.map { it.copy(at = null) }.filter { it.text.isNotBlank() })
    fun map(change: (String) -> String): Score = Score(rows.map { it.copy(text = change(it.text)) })
    /** Line [i] begins at [at], and the song stays in order: lines after it that would now come first move along by as much as it did, and lines before it that would come later wait for a new time. */
    fun stamp(i: Int, at: Float): Score { val row = rows.getOrNull(i) ?: return this; val by = at - (row.at ?: at); val late = (i + 1 until rows.size).any { (rows[it].at ?: Float.MAX_VALUE) <= at }
        return Score(rows.mapIndexed { k, r -> val t = r.at; if (k == i) r.copy(at = at.coerceAtLeast(0f)) else if (t == null) r else if (k < i) (if (t >= at) r.copy(at = null) else r) else if (late) r.copy(at = if (by > 0) t + by else null) else r }) }
    /** A place before line [i] where nobody sings. */
    fun rest(i: Int, at: Float): Score = copy(rows = rows.toMutableList().also { it.add(i.coerceIn(0, rows.size), Written("", at.coerceAtLeast(0f))) })
    /** The next line with words after [i], or the end. */
    fun after(i: Int): Int = (i + 1 until rows.size).firstOrNull { rows[it].text.isNotBlank() } ?: rows.size
    /** The line that is sung at [t], going by the times there are. */
    fun at(t: Float): Int { var best = -1; var when_ = -1f; rows.forEachIndexed { i, r -> if (r.at != null && r.at <= t && r.at >= when_) { best = i; when_ = r.at } }; return best }

    /** As the server would send it. Lines without a time stand evenly between their neighbours, so one forgotten line never breaks the rest. [was] gives back the single words of lines that did not change. */
    fun json(source: String, was: JSONObject? = null): JSONObject {
        val timed = timed > 1; val keep = rows.filter { it.text.isNotBlank() || (timed && it.at != null) }; val at = if (timed) spread(keep) else FloatArray(keep.size)
        val old = was?.optJSONArray("lines").objects().filter { it.has("words") }.groupBy { it.optString("text").trim() }.mapValues { it.value.toMutableList() }
        val order = keep.indices.sortedBy { at[it] }
        return JSONObject().put("source", source).put("type", if (timed) "synced" else "plain").put("lines", JSONArray().also { a -> order.forEachIndexed { n, i -> val r = keep[i]; val o = JSONObject().put("timestamp", at[i].toDouble()).put("text", r.text.trim().ifEmpty { "[INSTRUMENTAL]" }).put("lineOrder", n)
            val same = old[r.text.trim()]; val from = same?.minByOrNull { kotlin.math.abs(it.optDouble("timestamp") - at[i]) }
            if (timed && from != null) { same.remove(from); val by = at[i] - from.optDouble("timestamp"); o.put("words", JSONArray().also { w -> for (x in from.optJSONArray("words").objects()) w.put(JSONObject().put("text", x.optString("text")).put("start", x.optDouble("start") + by).put("end", x.optDouble("end") + by)) }) }
            a.put(o) } }) }
    private fun spread(l: List<Written>): FloatArray { val out = FloatArray(l.size); var last = -1; for (i in l.indices) { val t = l[i].at ?: continue; out[i] = t; if (last < 0) for (k in 0 until i) out[k] = t * k / i else for (k in last + 1 until i) out[k] = out[last] + (t - out[last]) * (k - last) / (i - last); last = i }
        for (k in last + 1 until l.size) out[k] = out[last] + 3f * (k - last); return out }

    companion object {
        private val STAMP = Regex("""^\s*(\[(\d+):(\d{1,2})(?:[.:](\d{1,3}))?]\s*)+""")
        private fun lrc(lines: List<String>): List<Written> = of(Lyrics.parse(lines.joinToString("\n"), "")).rows
        fun of(o: JSONObject): Score { val timed = o.optString("type") == "synced"; return Score(o.optJSONArray("lines").objects().map { l -> Written(l.optString("text").trim().let { if (it.equals("[INSTRUMENTAL]", true) || it == "♪") "" else it }, if (timed) l.optDouble("timestamp", 0.0).toFloat() else null) }) }
    }
}

/** What was there before each change, so any of them can be taken back. Letters typed in one go are one change. */
class Past<T>(private val most: Int = 100) {
    private val was = ArrayDeque<T>(); private var typing = 0L
    val any get() = was.isNotEmpty()
    fun keep(now: T) { was.addLast(now); if (was.size > most) was.removeFirst(); typing = 0L }
    fun typed(now: T, ms: Long) { if (was.isEmpty() || ms - typing > 900) keep(now); typing = ms }
    fun back(): T? { typing = 0L; return was.removeLastOrNull() }
}
