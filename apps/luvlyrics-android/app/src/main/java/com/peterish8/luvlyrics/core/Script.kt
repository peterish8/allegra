package com.peterish8.luvlyrics.core

import android.icu.text.Transliterator
import android.os.Build
import java.text.Normalizer

/** Words in other letters, written the way people type them: "நிலவின் பாடல்" as "nilavin paadal". The sound stays, the meaning is not touched. */
object Script {
    /** The phone can do it, from Android 10. */
    val able get() = Build.VERSION.SDK_INT >= 29
    fun foreign(text: String) = text.any { it.isLetter() && Character.UnicodeScript.of(it.code) !in PLAIN }
    fun foreign(l: Lyrics) = l.lines.any { foreign(it.text) }
    fun latin(text: String): String = if (!able || !foreign(text)) text else text.split(' ').joinToString(" ", transform = ::word)
    /** Every line and the place of every sung word in it. */
    fun latin(l: Lyrics): Lyrics = Lyrics(l.synced, l.lines.map(::line), l.source)
    private fun line(l: Lyric): Lyric { if (!foreign(l.text)) return l; val out = StringBuilder(); var from = 0
        val sung = l.sung.map { s -> out.append(latin(l.text.substring(from, s.end))); from = s.end; Sung(out.length, s.from, s.to) }; out.append(latin(l.text.substring(from))); return Lyric(l.at, out.toString(), sung) }

    private val PLAIN = setOf(Character.UnicodeScript.LATIN, Character.UnicodeScript.COMMON, Character.UnicodeScript.INHERITED)
    private val any by lazy { Transliterator.getInstance("Any-Latin") }; private val ascii by lazy { Transliterator.getInstance("Latin-ASCII") }
    private fun indic(c: Char) = c in '\u0900'..'\u0DFF'
    /** The scripts in which a last letter without a sign is written with an "a" that nobody says. */
    private fun silent(c: Char) = c in '\u0915'..'\u0939' || c in '\u0995'..'\u09B9' || c in '\u0A15'..'\u0A39' || c in '\u0A95'..'\u0AB9'
    private fun word(w: String): String { if (!foreign(w)) return w; var s = synchronized(any) { any.transliterate(w) }
        if (w.any(::indic)) { s = Normalizer.normalize(s, Normalizer.Form.NFC); val last = w.trimEnd { !it.isLetter() && !indic(it) }; val tail = w.length - last.length
            if (last.count(Char::isLetter) > 1 && last.isNotEmpty() && silent(last.last()) && s.dropLast(tail).endsWith("a")) s = s.dropLast(tail + 1) + s.takeLast(tail)
            s = if (w.any { it in '\u0B80'..'\u0BFF' }) TAMIL.fold(s) { t, (a, b) -> a.replace(t, b) } else SOUNDS.take(3).fold(s) { t, (a, b) -> t.replace(a, b) }
            s = SOUNDS.drop(3).fold(s) { t, (a, b) -> t.replace(a, b) }; s = LONG_END.replace(s) { it.value.dropLast(1) } }
        return synchronized(ascii) { ascii.transliterate(s) } }
    // The scholars' letters and how they are typed. "ch" goes first, or the h of "c" would be doubled.
    private val SOUNDS = listOf("ch" to "chh", "c" to "ch", "chhh" to "chh", "ś" to "sh", "ṣ" to "sh", "ḻ" to "zh", "ñ" to "n", "ṅ" to "n", "ā" to "aa", "ī" to "ee", "ū" to "oo", "r̥" to "ri")
    /** Tamil writes one letter for a hard and a soft sound. Which one it is follows from its neighbours. */
    private val TAMIL = "aāiīuūeēoō".let { v -> listOf("ñc" to "nj", "(^|(?<=[$v]))c(?!c)" to "s", "cc" to "ch", "ṅk" to "ng", "(?<=[$v])k(?=[$v])" to "g", "mp" to "mb", "(?<=[$v])p(?=[$v])" to "b", "ṇṭ" to "nd", "(?<=[$v])ṭ(?=[$v])" to "d", "ṉṟ" to "ndr", "ṟṟ" to "tr",
        "(?<=n)t" to "dh", "tt" to "th", "(?<=[$v])t(?=[$v])" to "dh", "^t(?!h)" to "th", "ṭṭ" to "tt").map { (a, b) -> Regex(a) to b } }
    private val LONG_END = Regex("aa(?=[^\\p{L}]*$)")
}
