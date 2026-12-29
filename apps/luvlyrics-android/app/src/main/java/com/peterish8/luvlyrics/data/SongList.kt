package com.peterish8.luvlyrics.data

/**
 * A pasted list of songs: a playlist copied from a chat, a note, a numbered top ten.
 * "Tum Hi Ho - Arijit Singh", "1. Kesariya by Arijit Singh", or a title alone.
 */
object SongList {
    data class Entry(val title: String, val artist: String) { val query get() = "$title $artist".trim() }
    /** More than this is a whole document pasted by mistake, and each line is a search. */
    const val LIMIT = 60
    private val LEADING = Regex("""^\s*(?:\d{1,3}\s*[.)\]:-]\s*|[-*•·]\s+)""")
    private val SPACES = Regex("""\s+""")
    private val SPLITS = listOf(Regex("""\s+[-–—]\s+"""), Regex("""\s+by\s+""", RegexOption.IGNORE_CASE), Regex("""\s*\|\s*"""))

    private fun line(raw: String): Entry? {
        val line = raw.replace(LEADING, "").replace(SPACES, " ").trim(); if (line.length < 2) return null
        for (split in SPLITS) { val parts = line.split(split).map(String::trim).filter(String::isNotEmpty); if (parts.size >= 2) return Entry(parts[0], parts.drop(1).joinToString(" ")) }
        return Entry(line, "")
    }
    /** The songs in [text], in order, without repeats. */
    fun parse(text: String): List<Entry> = text.lineSequence().mapNotNull(::line).distinctBy { "${it.title}|${it.artist}".lowercase() }.take(LIMIT).toList()
}
