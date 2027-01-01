package com.peterish8.luvlyrics.taste

import com.peterish8.luvlyrics.core.Exit
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.artistKey
import kotlin.random.Random

/**
 * A mood made mostly of the listener's own music. The phone can't hear a song, so "does it suit" comes from what can be
 * known: the catalog answers this mood with the song or its artist, the listener stayed with that artist in this mood
 * before, or the song's own name says so.
 */
object MoodMix {
    const val SIZE = 30
    /** With fewer songs of their own than this, all of them come along and new ones close to them make up the rest. */
    private const val FEW = 10
    private const val NEW = .15

    /** Moods where a favourite that doesn't suit is worse than a new song that does. */
    private val strict = setOf(Mood.Devotional, Mood.Sleep, Mood.Focus)
    private val loud = listOf("kuthu", "dance", "party", "remix", "club", "gana", "mass")
    private val heavy = listOf("sad", "lullaby", "lofi", "breakup", "tholvi", "bewafa", "bhajan", "devotional")
    private fun against(m: Mood) = when (m) { Mood.Calm, Mood.Sleep, Mood.Focus, Mood.Devotional -> loud; Mood.Party, Mood.Energy, Mood.Drive -> heavy; else -> emptyList() }

    /** The listener's languages: what they chose, then what they mostly play. */
    fun languages(chosen: List<String>, played: List<Heard>): List<String> =
        (chosen + played.mapNotNull { it.song.language }.groupingBy { it.lowercase() }.eachCount().entries.sortedByDescending { it.value }.map { it.key })
            .map { it.lowercase() }.distinct().take(3)

    /** What to ask the catalog: the mood in each of their languages, then the mood by the artists they play most. */
    fun asks(m: Mood, languages: List<String>, played: List<Heard>, liked: List<Song>): List<String> {
        val artists = (played.filter { it.exit != Exit.Skipped }.map { it.song.leadArtist } + liked.map { it.leadArtist })
            .filter { it.isNotBlank() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(3).map { it.key }
        return (languages.map { "${m.ask} $it songs" } + artists.map { "$it ${m.label.lowercase()}" }).ifEmpty { listOf("${m.ask} songs") }
    }

    /** [found] is what the catalog answered to [asks], one list each. [turn] deals another hand from the same music. */
    fun of(m: Mood, played: List<Heard>, liked: List<Song>, found: List<List<Song>>, memory: MoodMemory, turn: Int, day: Long): List<Song> {
        val love = HashMap<String, Double>(); val songs = LinkedHashMap<String, Song>()
        for (h in played) { songs.putIfAbsent(h.song.ref, h.song)
            love.merge(h.song.ref, if (h.exit == Exit.Ended) 1.0 else if (h.exit == Exit.Skipped) -.7 else .3, Double::plus) }
        for (s in liked) { songs.putIfAbsent(s.ref, s); love.merge(s.ref, 2.0, Double::plus) }
        // Songs mostly skipped are not "their songs".
        val mine = songs.values.filter { (love[it.ref] ?: 0.0) > 0 }
        val answered = found.flatten().distinctBy { it.ref }
        val refs = answered.mapTo(HashSet()) { it.ref }; val voices = answered.mapTo(HashSet()) { artistKey(it.leadArtist) }
        val barred = against(m)
        fun says(s: Song, words: List<String>) = "${s.title} ${s.album.orEmpty()}".lowercase().split(Regex("[^\\p{L}\\p{M}]+")).any { it in words }
        fun fit(s: Song) = (if (s.ref in refs) 4.0 else 0.0) + (if (artistKey(s.leadArtist) in voices) 2.0 else 0.0) +
            (if (says(s, m.words.toList())) 2.0 else 0.0) + memory.worth(m, s.leadArtist) * .5
        val dice = Random(day * 31 + turn)
        // A little chance in the order, so the same favourites don't always lead.
        val own = mine.filterNot { says(it, barred) }.map { Triple(it, fit(it), dice.nextDouble() * (2 + turn.coerceAtMost(3))) }
            .filter { mine.size < FEW || m !in strict || it.second > 0 }
            .sortedByDescending { (s, f, chance) -> f * 2 + minOf(love[s.ref] ?: 0.0, 6.0) + chance }.map { it.first }
        val known = songs.keys
        // New songs: in their languages first, taken a few from each question in turn.
        val fresh = ArrayList<Song>(); val rows = found.map { list -> list.filter { it.ref !in known && !says(it, barred) }.let { if (turn == 0) it else it.shuffled(dice) } }
        for (i in 0 until (rows.maxOfOrNull { it.size } ?: 0)) for (r in rows) r.getOrNull(i)?.let { fresh.add(it) }
        // From that pool, the artists they already love come first.
        val adored = HashMap<String, Double>(); for (s in mine) adored.merge(artistKey(s.leadArtist), love[s.ref] ?: 0.0, Double::plus)
        fresh.sortByDescending { minOf(adored[artistKey(it.leadArtist)] ?: 0.0, 6.0) }
        val keep = own.take(if (mine.size < FEW) SIZE else (SIZE * (1 - NEW)).toInt())
        val add = fresh.distinctBy { it.ref }.take(if (keep.size < FEW) SIZE - keep.size else maxOf((keep.size * NEW / (1 - NEW)).toInt() + 1, 0))
        // One new song after every few of theirs.
        val gap = if (add.isEmpty()) Int.MAX_VALUE else maxOf(1, keep.size / add.size)
        val out = ArrayList<Song>(keep.size + add.size); var next = 0
        keep.forEachIndexed { i, s -> out.add(s); if ((i + 1) % gap == 0 && next < add.size) out.add(add[next++]) }
        out.addAll(add.drop(next))
        return spread(out.distinctBy { it.ref })
    }

    /** The same artist doesn't play twice in a row while somebody else is waiting. */
    private fun spread(all: List<Song>): List<Song> {
        val left = all.toMutableList(); val out = ArrayList<Song>(all.size); var last = ""
        while (left.isNotEmpty()) { val i = left.indexOfFirst { artistKey(it.leadArtist) != last }.coerceAtLeast(0); val s = left.removeAt(i); out.add(s); last = artistKey(s.leadArtist) }
        return out
    }
}
