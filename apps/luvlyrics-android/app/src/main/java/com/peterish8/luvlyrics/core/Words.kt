package com.peterish8.luvlyrics.core

import java.text.Normalizer

/**
 * How text is compared. What the listener typed is never changed; this is only the form used to look things up.
 *
 * Case, width, spacing, Latin accents, apostrophes and "&" stop mattering. Marks in Tamil, Hindi and other scripts are letters
 * there, so they stay: "கா" and "க" are different. Raise [VERSION] whenever a rule changes, or old cached answers outlive it.
 */
object Words {
    const val VERSION = 1
    private val LATIN_MARKS = Regex("[\\u0300-\\u036F]+")
    private val APOSTROPHES = Regex("[\\u2018\\u2019\\u02BC'`´]")
    private val SPACE = Regex("\\s+")
    private val BREAK = Regex("[^\\p{L}\\p{M}\\p{N}]+")

    fun key(text: String): String {
        val wide = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase()
        // Splitting accents off and joining again leaves every other script exactly as it was.
        val plain = Normalizer.normalize(Normalizer.normalize(wide, Normalizer.Form.NFD).replace(LATIN_MARKS, ""), Normalizer.Form.NFC)
        return plain.replace(APOSTROPHES, "").replace("&", " and ").replace(SPACE, " ").trim()
    }

    fun of(text: String): List<String> = key(text).split(BREAK).filter(String::isNotEmpty)

    /** Every typed word starts some word in [have]: "ari kes" finds "Kesariya · Arijit Singh". */
    fun match(have: List<String>, wanted: List<String>): Boolean = wanted.all { w -> have.any { it.startsWith(w) } }

    /** Letters as people count them: "கா" is one. */
    fun letters(text: String): Int { val t = text.trim(); return t.codePoints().filter { Character.getType(it).let { k -> k != Character.NON_SPACING_MARK.toInt() && k != Character.COMBINING_SPACING_MARK.toInt() } }.count().toInt() }

    /** The same recording listed twice: same words in the title, same lead artist, lengths within three seconds. */
    fun sameRecording(a: Song, b: Song): Boolean = a.ref == b.ref ||
        key(a.name) == key(b.name) && key(a.leadArtist) == key(b.leadArtist) && (a.duration == 0 || b.duration == 0 || kotlin.math.abs(a.duration - b.duration) <= 3)
}
