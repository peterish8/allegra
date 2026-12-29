package com.peterish8.luvlyrics.taste

import com.peterish8.luvlyrics.core.Exit
import com.peterish8.luvlyrics.core.Pick
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Verdict
import com.peterish8.luvlyrics.core.artistKey
import com.peterish8.luvlyrics.core.creditedArtists
import com.peterish8.luvlyrics.core.identityKey
import com.peterish8.luvlyrics.core.verdict
import kotlin.math.pow

/** One past listen, as much of it as taste needs. */
data class Heard(val song: Song, val at: Long, val heardSec: Double, val positionSec: Double, val exit: Exit)

/**
 * What this listener likes, worked out on the phone from what they did. Nothing is guessed about the person: only songs, artists,
 * languages and the time of day. Old listens fade, so last year's taste does not run today's suggestions.
 */
class Book private constructor(
    /** Artist → how much they are liked, below zero when they are skipped. Keys are [artistKey]. */
    val artists: Map<String, Double>, val names: Map<String, String>, val languages: Map<String, Double>,
    private val songs: Map<String, Double>, private val hours: Map<String, DoubleArray>, private val lately: Map<String, Long>, private val less: Set<String>,
) {
    val empty get() = artists.values.none { it > 0 }
    val topArtists: List<Pair<String, Double>> get() = artists.entries.filter { it.value > 0 && it.key !in less }.sortedByDescending { it.value }.map { (names[it.key] ?: it.key) to it.value }
    private val best = (artists.values.maxOrNull() ?: 0.0).coerceAtLeast(1.0)

    /** They have listened to this song, or to its artist more than once. */
    fun familiar(s: Song) = (songs[s.id] ?: 0.0) > 0 || creditedArtists(s.artist).any { (artists[artistKey(it)] ?: 0.0) >= 1.5 }
    fun unwanted(s: Song) = creditedArtists(s.artist).any { artistKey(it) in less } || (songs[s.id] ?: 0.0) <= -1.5

    /** How well a song fits now. [part] is the time of day, see [partOf]. */
    fun score(s: Song, part: Int): Double {
        val a = creditedArtists(s.artist).map { artists[artistKey(it)] ?: 0.0 }; val artist = (a.maxOrNull() ?: 0.0).coerceAtLeast(a.minOrNull()?.takeIf { it < -1 } ?: -1.0) / best
        val language = s.language?.lowercase()?.let { languages[it] }; val total = languages.values.sum()
        val spoken = if (total <= 0) 0.0 else if (language == null) if (s.language == null) 0.0 else -.5 else language / total
        val time = creditedArtists(s.artist).firstNotNullOfOrNull { hours[artistKey(it)] }?.let { h -> val sum = h.sum(); if (sum < 3) 0.0 else h[part] / sum - .25 } ?: 0.0
        return artist * 1.4 + spoken + (songs[s.id] ?: 0.0).coerceIn(-2.0, 2.0) * .35 + time * .5
    }

    /**
     * Chooses [n] of [from]. [adventure] is the share of songs from artists they do not know yet: 0 is all favourites, 1 is all new.
     * Never two in a row by one artist, never more than two by one in any ten, and nothing played in the last few hours.
     */
    fun pick(from: List<Song>, n: Int, adventure: Float, now: Long, part: Int): List<Pick> {
        val pool = from.distinctBy { it.id }.filter { !unwanted(it) && now - (lately[it.id] ?: 0) > REST_MS }.map { Triple(it, score(it, part), familiar(it)) }.sortedByDescending { it.second }.toMutableList()
        val out = ArrayList<Pick>(); var owed = 0f; val recent = ArrayDeque<String>()
        while (out.size < n && pool.isNotEmpty()) {
            owed += adventure; val wantNew = owed >= 1f
            fun ok(s: Song): Boolean { val k = s.lead; return recent.lastOrNull() != k && recent.count { it == k } < 2 }
            val i = pool.indexOfFirst { it.third != wantNew && ok(it.first) }.takeIf { it >= 0 } ?: pool.indexOfFirst { ok(it.first) }.takeIf { it >= 0 } ?: 0
            val (s, _, known) = pool.removeAt(i); if (!known) owed = (owed - 1f).coerceAtLeast(0f)
            recent.addLast(s.lead); if (recent.size > 9) recent.removeFirst(); out += Pick(s, why(s, known))
        }
        return out
    }
    /** Only reasons that are true. */
    private fun why(s: Song, known: Boolean): String {
        val loved = creditedArtists(s.artist).filter { (artists[artistKey(it)] ?: 0.0) >= 1.5 }.maxByOrNull { artists[artistKey(it)] ?: 0.0 }
        return if (loved != null) "You play $loved a lot" else if (known) "You’ve enjoyed this before" else if (s.language != null && (languages[s.language.lowercase()] ?: 0.0) > 0) "Something new in ${s.language.replaceFirstChar(Char::uppercase)}" else "Something new"
    }

    companion object {
        private const val DAY = 86_400_000.0; private const val HALF_LIFE_DAYS = 30.0; private const val REST_MS = 3 * 3_600_000L
        private val Song.id get() = identityKey(title, artist)
        private val Song.lead get() = artistKey(creditedArtists(artist).firstOrNull() ?: artist)
        /** Morning, day, evening, night. */
        fun partOf(hour: Int) = when (hour) { in 5..10 -> 0; in 11..16 -> 1; in 17..21 -> 2; else -> 3 }

        /** [account] is what the account learned on every device, [less] the artists they asked to hear less of. */
        fun of(heard: List<Heard>, liked: List<Song>, follows: List<String>, account: List<Pair<String, Double>>, accountLanguages: List<Pair<String, Double>>, less: Set<String>, now: Long, hourOf: (Long) -> Int): Book {
            val artists = HashMap<String, Double>(); val names = HashMap<String, String>(); val languages = HashMap<String, Double>(); val songs = HashMap<String, Double>(); val hours = HashMap<String, DoubleArray>(); val lately = HashMap<String, Long>()
            fun like(artist: String, by: Double) { creditedArtists(artist).forEachIndexed { i, n -> val k = artistKey(n); names.putIfAbsent(k, n); artists.merge(k, if (i == 0) by else by * .5, Double::plus) } }
            for (h in heard) {
                val fade = .5.pow(((now - h.at) / DAY / HALF_LIFE_DAYS).coerceAtLeast(0.0)); lately.merge(h.song.id, h.at, ::maxOf)
                val worth = when (verdict(h.heardSec, h.exit, h.positionSec, h.song.duration.toDouble())) { Verdict.Finished -> 1.0; Verdict.Heard -> .25; Verdict.EarlySkip -> -.6; Verdict.InstantSkip -> -1.0; Verdict.Paused -> continue }
                like(h.song.artist, worth * fade); songs.merge(h.song.id, worth * fade, Double::plus)
                if (worth > 0) { h.song.language?.let { languages.merge(it.lowercase(), worth * fade, Double::plus) }; creditedArtists(h.song.artist).firstOrNull()?.let { hours.getOrPut(artistKey(it)) { DoubleArray(4) }[partOf(hourOf(h.at))] += worth * fade } }
            }
            for (s in liked) { like(s.artist, 1.2); songs.merge(s.id, 1.5, Double::plus); s.language?.let { languages.merge(it.lowercase(), .6, Double::plus) } }
            for (f in follows) like(f, 3.0)
            // What other devices know counts for less than what happened here, and fills the gap on a new phone.
            val top = (account.maxOfOrNull { it.second } ?: 0.0).coerceAtLeast(1.0); for ((n, v) in account) if (v > 0) like(n, 3.0 * v / top)
            val most = (accountLanguages.maxOfOrNull { it.second } ?: 0.0).coerceAtLeast(1.0); for ((n, v) in accountLanguages) if (v > 0) languages.merge(n.lowercase(), 2.0 * v / most, Double::plus)
            return Book(artists, names, languages, songs, hours, lately, less.mapTo(HashSet(), ::artistKey))
        }
    }
}
