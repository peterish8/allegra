package com.peterish8.luvlyrics.core

/** Other names to ask for a song's words by, when the name it is listed under finds nothing. */
object LyricSearch {
    /** One name to try. [altered]: the recording was remade, so another recording's timing would run wrong against it. */
    data class Ask(val title: String, val artist: String, val altered: Boolean)

    private const val TRIES = 3
    /** What a listing says about a recording and no lyrics page has in the song's name. */
    private const val NOISE = "official|video|audio|lyrics?|lyrical|full song|title track|title song|video song|hd|4k|from|soundtrack|remaster(?:ed)?|version|edit|status|ringtone|jukebox|visuali[sz]er|mashup|remix|lo-?fi|slowed|reverb(?:ed)?|sped[ -]?up|8d|bass ?boost(?:ed)?|nightcore|dj mix|cover|feat|ft"
    private val ASIDE = Regex("""[(\[{][^()\[\]{}]*(?<![\p{L}\p{N}])(?:$NOISE)(?![\p{L}\p{N}])[^()\[\]{}]*[)\]}]""", RegexOption.IGNORE_CASE)
    private val TAIL = Regex("""(?:^|[\s\-_+:]+)(?:official (?:music )?(?:video|audio)|lyric(?:al)? video|video song|full song|title song|title track|lyrics|lyrical|mashup|remix|lo-?fi|slowed|reverb(?:ed)?|sped[ -]?up|8d audio|bass boosted|nightcore)\s*$""", RegexOption.IGNORE_CASE)
    private val WORD = Regex("""(?<![\p{L}\p{N}])(?:$NOISE)(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE)
    private val ALTERED = Regex("""(?<![\p{L}\p{N}])(?:mashup|remix|slowed|sped[ -]?up|nightcore|dj mix)(?![\p{L}\p{N}])""", RegexOption.IGNORE_CASE)
    private val JOINED = Regex("""\s+(?:x|×|vs\.?|\+)\s+""", RegexOption.IGNORE_CASE)
    private val DASH = Regex("""\s+[-–—]\s+""")
    private val ARTISTS = Regex("""\s*(?:,|&|/|;|\||\sfeat\.?\s|\sft\.?\s|\sx\s)\s*""", RegexOption.IGNORE_CASE)

    fun altered(title: String) = ALTERED.containsMatchIn(title)

    /** The song's own name, without what this listing added to it. A mashup is looked for as its first song. */
    fun clean(title: String): String {
        var t = ASIDE.replace(title, " ").substringBefore('|').trim()
        val parts = t.split(DASH)
        if (parts.size > 1) t = (listOf(parts[0]) + parts.drop(1).filterNot { WORD.containsMatchIn(it) }).joinToString(" - ")
        while (true) { val less = TAIL.replace(t, "").trim(); if (less == t || less.isEmpty()) break; t = less }
        if (altered(title)) t = t.split(JOINED).first()
        return t.replace(Regex("""\s{2,}"""), " ").trim(' ', '-', '_', ':').ifEmpty { title.trim() }
    }

    /** The names to try after [title] and [artist] as listed, best first: the first artist alone, then the parts of the name, its Latin letters and the second artist. */
    fun retries(title: String, artist: String, latin: (String) -> String = Script::latin): List<Ask> {
        val names = artist.split(ARTISTS).map(String::trim).filter(String::isNotEmpty)
        val lead = names.firstOrNull() ?: return emptyList()
        val bare = clean(title); val halves = bare.split(DASH); val remade = altered(title)
        val all = buildList {
            add(bare to lead)
            if (halves.size > 1) { add(halves[0] to lead); add(halves[1] to lead) }
            add(latin(bare) to latin(lead))
            names.getOrNull(1)?.let { add(bare to it) }
        }
        val seen = hashSetOf(title.trim().lowercase() to artist.trim().lowercase())
        return all.filter { (t, a) -> t.isNotBlank() && seen.add(t.lowercase() to a.lowercase()) }.take(TRIES).map { (t, a) -> Ask(t, a, remade) }
    }
}
