package com.peterish8.luvlyrics.voice

import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Words

/** How near two names are when one of them was only heard: "kavala" is Kaavaalaa, "blinding lites" is Blinding Lights. */
object Near {
    private val SOUNDS = listOf("tion" to "shn", "ght" to "t", "ph" to "f", "bh" to "b", "dh" to "d", "th" to "t", "kh" to "k", "gh" to "g", "jh" to "j", "zh" to "l", "sh" to "s", "ch" to "s", "ck" to "k", "q" to "k", "x" to "ks", "ce" to "se", "ci" to "si", "cy" to "si", "c" to "k", "w" to "v", "z" to "s", "oo" to "u", "ou" to "u", "ee" to "i", "ea" to "i", "ie" to "i", "ai" to "e", "ay" to "e", "y" to "i")
    /** A word as it sounds, whichever way it is spelled with English letters. */
    fun sound(w: String): String { var s = w; for ((a, b) in SOUNDS) s = s.replace(a, b); val out = StringBuilder(); for (c in s) if (out.isEmpty() || out.last() != c) out.append(c); if (out.length > 3 && out.last() in "aeh") out.setLength(out.length - 1)
        // "Lites" sounds like "lights": the e before a last s is only written.
        if (out.length > 4 && out.endsWith("es")) out.deleteCharAt(out.length - 2); return out.toString() }

    /** 1 is the same, 0 has nothing in common. */
    fun alike(a: String, b: String): Float { if (a == b) return 1f; if (a.isEmpty() || b.isEmpty()) return 0f; val x = sound(a); val y = sound(b); return maxOf(ratio(a, b), if (x == y) .95f else ratio(x, y) * .93f) }
    private fun ratio(a: String, b: String): Float { val most = maxOf(a.length, b.length); return if (minOf(a.length, b.length) * 2 < most) 0f else 1f - steps(a, b) / most.toFloat() }
    /** How many letters have to be changed, added or taken away. */
    private fun steps(a: String, b: String): Int { var was = IntArray(b.length + 1) { it }; var now = IntArray(b.length + 1)
        for (i in 1..a.length) { now[0] = i; for (j in 1..b.length) now[j] = minOf(was[j] + 1, now[j - 1] + 1, was[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1); val t = was; was = now; now = t }; return was[b.length] }

    /** How well [s] answers [asked], 0 to 1: every word asked for should be in it, and its title should not say much more than that. */
    fun fit(s: Song, asked: String, latin: (String) -> String = { it }): Float {
        val want = Words.of(latin(asked)); val title = Words.of(latin(s.name)).filter { it !in EXTRA }.ifEmpty { Words.of(latin(s.name)) }; if (want.isEmpty() || title.isEmpty()) return 0f; val by = Words.of(latin(s.artist))
        // Said in one breath or written apart, it is the same name.
        val whole = alike(want.joinToString(""), title.joinToString(""))
        fun best(w: String, l: List<String>) = l.maxOfOrNull { alike(w, it) }?.takeIf { it >= .62f } ?: 0f
        var got = 0f; var all = 0f; var named = false; for (w in want) { val t = best(w, title); val a = best(w, by); if (t > 0f && w.length > 1) named = true; got += maxOf(t, a) * w.length; all += w.length }
        val covered = title.sumOf { (best(it, want) * it.length).toDouble() }.toFloat() / title.sumOf { it.length }
        // An artist's name alone is not a song of theirs.
        val words = (.68f * got / all + .32f * covered) * if (named) 1f else .55f
        return maxOf(words, if (whole >= .7f) whole else 0f)
    }
    private val EXTRA = setOf("official", "video", "audio", "lyrics", "lyric", "lyrical", "song", "full", "hd", "4k", "from", "feat", "ft", "remastered", "version")
}
