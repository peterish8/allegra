package com.peterish8.luvlyrics.sight

import com.peterish8.luvlyrics.core.Album
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Words
import com.peterish8.luvlyrics.voice.Near
import kotlin.math.abs

/** A line of words that was read in a photo, and where it stands. */
data class Line(val text: String, val at: Frame)

/** What the words in a photo may be the name of. A cover, a poster and the player of any app are all read the same way. */
object Print {
    /** Words that stand beside a song and never name it: buttons and labels of players, and what is printed on every cover. */
    private val LABELS = setOf("now playing", "playing from", "playing from playlist", "playing from album", "playing next", "up next", "next up", "lyrics", "related", "follow", "following", "share", "save", "saved", "download", "downloads", "queue", "video", "song", "songs", "audio", "home", "search", "library", "your library", "premium", "explicit", "parental advisory", "parental advisory explicit content", "explicit content", "advisory", "shuffle", "repeat", "play", "pause", "more", "dolby atmos", "lossless", "hi res lossless", "liked songs", "add to playlist", "original motion picture soundtrack", "original soundtrack", "soundtrack", "official video", "official audio", "official music video", "lyric video", "deluxe edition", "stereo", "subscribe", "remix playlist", "sleep timer", "timer", "speed", "devices", "sing", "credits", "about the artist", "listening on", "this phone", "spotify", "youtube music", "apple music", "jiosaavn", "gaana", "wynk", "amazon music", "luvlyrics", "allegra")
    private val CLOCK = Regex("""^[\s\-–−+]*\d{1,2}[:.]\d{2}(\s*[ap]\.?m\.?)?$|^\d+([.,]\d+)?\s*[%kmKMB]*(\s*(views|likes|plays|listeners))?$""", RegexOption.IGNORE_CASE)
    private val TAIL = Regex("""\s*[(\[](official|lyric|lyrical|full|from|audio|video)[^)\]]*[)\]]?\s*$""", RegexOption.IGNORE_CASE)
    private val EDGE = Regex("""^[^\p{L}\p{N}]+|[^\p{L}\p{M}\p{N}!?.')\]]+$""")

    fun clean(t: String): String = t.replace('|', 'I').replace(TAIL, "").replace(EDGE, "").replace(Regex("\\s+"), " ").trim()
    /** Lines that can be part of a name. A label is small: "PLAY" across a whole cover is what it is called. */
    fun useful(lines: List<Line>): List<Line> = lines.map { it.copy(text = clean(it.text)) }.filter { l -> val low = l.text.lowercase(); val plain = Words.of(l.text).joinToString(" "); l.text.count(Char::isLetterOrDigit) >= 2 && (l.at.height > .06f || low !in LABELS && plain !in LABELS) && !CLOCK.matches(l.text) && plain.isNotEmpty() }

    /**
     * What to ask the catalog, the likeliest first. The largest words are most often the title, and the line under or over them the
     * artist. Words of one size that stand under each other belong together: a title that needed two lines.
     */
    fun asks(lines: List<Line>, most: Int = 5): List<String> { val all = joined(useful(lines)).sortedByDescending { it.tall }; if (all.isEmpty()) return emptyList(); val out = LinkedHashSet<String>()
        for (big in all.take(3)) { val near = all.filter { it !== big && beside(big, it) }.sortedBy { abs(it.at.midY - big.at.midY) }; near.take(if (big === all[0]) 2 else 1).forEach { out.add("${big.text} ${it.text}") }; out.add(big.text) }
        // A cover with a few words is best asked for with all of them.
        if (all.size in 2..3) { val whole = all.sortedBy { it.at.top }.joinToString(" ") { it.text }; if (whole.length < 70) { val l = out.toMutableList(); if (whole !in l) l.add(1, whole); return l.distinct().take(most) } }
        return out.filter { it.length in 2..90 }.take(most) }
    /** Fancy letters are read rightly at one size and wrongly at another, so a photo is read at two, [first] and [second], and both are asked. Then come single lines of a name that may be two. */
    fun asks(first: List<Line>, second: List<Line>, most: Int = 9): List<String> { val a = asks(first); val b = asks(second, 3); val ones = (joined(useful(first)) + joined(useful(second))).filter { it.parts.size > 1 }.flatMap { it.parts }.filter { it.length > 3 }
        return (a + b + ones).distinctBy { it.lowercase() }.take(most) }

    /** One under the other, close, and starting or centred at the same place. */
    private fun beside(a: Name, b: Name): Boolean { val gap = if (b.at.top >= a.at.midY) b.at.top - a.at.bottom else a.at.top - b.at.bottom; val tall = maxOf(a.tall, b.tall); return gap < tall * 2.4f && gap > -tall * .6f && (abs(a.at.left - b.at.left) < .12f || abs(a.at.midX - b.at.midX) < .12f) }
    private fun joined(lines: List<Line>): List<Name> { val left = lines.sortedBy { it.at.top }.map { Name(it.text, it.at, it.at.height) }.toMutableList(); val out = ArrayList<Name>()
        while (left.isNotEmpty()) { var one = left.removeAt(0); while (true) { val next = left.firstOrNull { it.tall / one.tall in .78f..1.28f && it.at.top - one.at.bottom in -one.tall * .5f..one.tall * .7f && (abs(it.at.left - one.at.left) < .06f || abs(it.at.midX - one.at.midX) < .06f) && one.text.length + it.text.length < 48 } ?: break
            left.remove(next); one = Name("${one.text} ${next.text}", Frame(minOf(one.at.left, next.at.left), one.at.top, maxOf(one.at.right, next.at.right), next.at.bottom), one.tall, one.parts + next.parts) }; out.add(one) }
        return out }
    /** One or more lines that are one name. [tall] is the size of its letters, however many lines it takes. */
    private class Name(val text: String, val at: Frame, val tall: Float, val parts: List<String> = listOf(text))
}

/**
 * A song that may be the one in the photo. [text] is how well its name was read and [cover] how alike its cover is, both 0 to 1.
 * [by] says that its artist was read too. The sleeve of a record is an [album] and not a song: then [song] only lends its name and cover.
 */
class Guess(val song: Song, val text: Float, val hit: Hit?, val by: Boolean = false, val album: Album? = null) { val cover get() = hit?.score ?: 0f }

/** Weighs what was read against what was seen. */
object Verdict {
    /** From here on it is the same cover, and here it surely is. */
    const val SAME = .69f; const val CERTAIN = .77f
    class Answer(val songs: List<Guess>, val sure: Boolean)

    /** Whether one of the people of [s] is named in the photo. */
    fun credited(s: Song, asks: List<String>, latin: (String) -> String = { it }): Boolean { val read = asks.flatMap { Words.of(latin(it)) }.toSet()
        return s.artist.split(", ", " & ").map { Words.of(latin(it)) }.any { name -> name.isNotEmpty() && name.all { w -> read.any { Near.alike(w, it) >= .82f } } } }
    /** What to ask once more, when only a title was read: a cover that was seen says whose it is. Nothing when a song is found already. */
    fun again(all: List<Guess>, asks: List<String>, latin: (String) -> String = { it }): List<String> { val now = of(all); if (now.sure && now.songs[0].album == null) return emptyList()
        return all.filter { it.cover >= SAME }.sortedByDescending { it.cover }.distinctBy { it.song.leadArtist }.take(2).flatMap { g -> asks.take(4).filter { !credited(g.song, listOf(it), latin) }.take(2).map { "$it ${g.song.leadArtist}" } } }
    /** How well [s] fits any of the [asks]. Many songs share a title, so without its artist it is never quite the one. */
    fun text(s: Song, asks: List<String>, latin: (String) -> String = { it }) = (asks.maxOfOrNull { Near.fit(s, it, latin) } ?: 0f) * if (credited(s, asks, latin)) 1f else .8f
    /** Its title and its artist were both read. That is worth more than any likeness: catalogs often show another cover than the one in the photo. */
    private fun told(g: Guess) = g.by && g.text >= .9f
    fun worth(g: Guess) = g.text * .5f + (if (told(g)) .35f else 0f) +(if (g.cover >= SAME) .3f + g.cover * .4f else g.cover * .22f) - if (g.album != null) .1f else 0f
    fun of(all: List<Guess>): Answer { val l = all.sortedByDescending(::worth); val a = l.firstOrNull() ?: return Answer(emptyList(), false); val next = l.getOrNull(1)
        val named = a.text >= .62f && a.cover >= SAME; val seen = a.cover >= CERTAIN && a.text >= .45f; val read = told(a)
        // Every song of an album has its cover. If no title was read, it is the album that was found and not one song of it.
        val album = a.album == null && next != null && a.cover >= SAME && abs(a.cover - next.cover) < .01f && a.text - next.text < .12f && a.song.name != next.song.name
        return Answer((listOf(dressed(a, l)) + l.drop(1)).filter { g -> g.cover >= SAME || g.text >= .7f }, (named || seen || read) && !album) }
    /** Catalogs show some songs with the picture of a compilation. When the cover in the photo was found on the same artist's album, the song wears that one. */
    private fun dressed(a: Guess, all: List<Guess>): Guess { if (!told(a) || a.album != null || a.cover >= SAME) return a
        val real = all.filter { it.cover >= SAME && it.song.leadArtist.equals(a.song.leadArtist, true) }.maxByOrNull { it.cover } ?: return a
        return Guess(a.song.copy(artwork = real.song.artwork), a.text, real.hit, a.by) }
}
