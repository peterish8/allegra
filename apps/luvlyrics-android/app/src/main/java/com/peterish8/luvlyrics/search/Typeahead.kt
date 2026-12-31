package com.peterish8.luvlyrics.search

import com.peterish8.luvlyrics.core.Words

/**
 * Answers already seen, by what was typed. An exact answer comes back in the same frame, so a backspace undoes itself with no
 * network; otherwise the longest shorter query is narrowed to the rows that still match.
 * One cache belongs to one listener and one kind of result. Used from the main thread only.
 */
class Typeahead<T>(private val capacity: Int = 200, private val text: (T) -> String) {
    class Answer<T>(val items: List<T>, val exact: Boolean, val at: Long)
    private class Kept<T>(val items: List<T>, val words: List<List<String>>, val at: Long)
    private val kept = LinkedHashMap<String, Kept<T>>()

    val size get() = kept.size

    fun put(query: String, items: List<T>, at: Long) {
        val key = Words.key(query); if (key.isEmpty()) return
        kept.remove(key); kept[key] = Kept(items, items.map { Words.of(text(it)) }, at)
        while (kept.size > capacity) kept.remove(kept.keys.first())
    }

    /** Asking for an answer again makes it the last to be dropped. */
    fun exact(query: String): Answer<T>? { val key = Words.key(query); val k = kept.remove(key) ?: return null; kept[key] = k; return Answer(k.items, true, k.at) }

    /** The best thing to show right now, or null when nothing useful is known. An empty narrowing is not useful: a shorter query may still hold a match. */
    fun instant(query: String): Answer<T>? {
        exact(query)?.let { return it }
        val key = Words.key(query); val wanted = Words.of(query); if (wanted.isEmpty()) return null
        for (length in key.length - 1 downTo 1) {
            val shorter = kept[key.substring(0, length).trimEnd()] ?: continue
            val left = shorter.items.filterIndexed { i, _ -> Words.match(shorter.words[i], wanted) }
            if (left.isNotEmpty()) return Answer(left, false, shorter.at)
        }
        return null
    }

    /** The newest answers, for keeping between launches. */
    fun newest(n: Int): List<Triple<String, List<T>, Long>> = kept.entries.toList().takeLast(n).map { Triple(it.key, it.value.items, it.value.at) }
    fun clear() = kept.clear()
}

/**
 * The one query worth offering before the listener finishes typing it, or null. Shown only when it continues exactly what is in
 * the field and there is a real reason: they searched it before, or most of the answers agree on one name.
 */
object Prediction {
    fun of(query: String, searched: List<String>, names: List<String>): String? {
        val key = Words.key(query); if (Words.letters(key) < 2) return null
        fun continues(t: String) = Words.key(t).let { it.length > key.length && it.startsWith(key) }
        searched.firstOrNull(::continues)?.let { return it }
        val near = names.filter(::continues); if (near.isEmpty()) return null
        val (best, votes) = near.groupingBy { Words.key(it) }.eachCount().maxBy { it.value }
        // One matching title among many answers is a guess; the same name three times, or half of a short list, is not.
        return if (votes >= 3 || votes * 2 > names.size) near.first { Words.key(it) == best } else null
    }
}
