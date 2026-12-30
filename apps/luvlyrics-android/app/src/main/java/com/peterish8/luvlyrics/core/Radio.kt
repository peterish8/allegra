package com.peterish8.luvlyrics.core

import java.text.Normalizer
import kotlin.math.max
import kotlin.math.min

/*
 * The radio of the website and LuvLyrics, rule for rule: packages/shared/{identity,listenSignal,radio}.ts in Allegra.
 * All three clients must rank the same way, so change it there first. RadioTest checks this against answers from that code.
 */

private val BREAK = Regex("""[^\p{L}\p{M}\p{N}]+""")
private fun flatten(v: String) = Normalizer.normalize(v, Normalizer.Form.NFKC).lowercase().replace(BREAK, " ").trim()
fun artistKey(name: String) = name.trim().lowercase()
private val JOIN = Regex(""",|&| feat\.? | ft\.? | x """, RegexOption.IGNORE_CASE)
fun creditedArtists(artist: String): List<String> = artist.split(JOIN).map { it.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
private val LABEL = Regex("""[(\[]\s*(?:from\s+|official\s+(?:video|audio)|lyrics?\b)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
fun identityKey(title: String, artist: String) = flatten(title.replace(LABEL, " ")) + "|" + creditedArtists(artist).map(::flatten).sorted().joinToString(",")
private val TAIL = Regex("""\s*[(\[].*$"""); private val DASH = Regex("""\s+[-–—|]\s+""")
fun baseTitle(title: String) = flatten(title.replace(TAIL, "").split(DASH)[0])

enum class Exit(val word: String) { Ended("ended"), Skipped("skipped"), Paused("paused"), Switched("switched"),
    /** It failed. Says nothing about taste. */
    Lost("lost") }
enum class Verdict(val session: Double) { Finished(1.0), Heard(-.3), EarlySkip(-1.0), InstantSkip(-1.5), Paused(0.0) }

fun verdict(heard: Double, exit: Exit, position: Double, duration: Double): Verdict {
    val nearEnd = duration > 0 && !(position < duration - 15 && position < duration * .9) && heard >= min(30.0, duration * .5)
    return when { exit == Exit.Ended || nearEnd -> Verdict.Finished; exit == Exit.Paused || exit == Exit.Lost -> Verdict.Paused; heard < 10 -> Verdict.InstantSkip; heard < 30 -> Verdict.EarlySkip; else -> Verdict.Heard }
}

data class Taste(val artists: List<Pair<String, Double>>, val languages: List<String>)
data class Pick(val song: Song, val why: String)

/** Not for two threads at once. */
class Radio(val seed: Song) {
    /** What a song's words come down to. Working it out is slow and every ranking needs it for every song, so it is done once. */
    private class Facts(s: Song) { val key = identityKey(s.title, s.artist); val base = baseTitle(s.title); val artists = creditedArtists(s.artist); val keys = artists.map(::artistKey); val lead = keys.firstOrNull() ?: artistKey(s.artist) }
    private val facts = HashMap<Song, Facts>()
    private val Song.facts get() = this@Radio.facts.getOrPut(this) { Facts(this) }
    private class Candidate(val song: Song, val order: Int) { val bySeed = LinkedHashMap<String, Double>(); val sources = HashSet<String>() }
    private val candidates = LinkedHashMap<String, Candidate>()
    private val played = HashSet<String>(); private val playedTitles = HashSet<String>(); private val playedIds = HashSet<String>(); private val playedSongs = ArrayList<Song>()
    private val feedback = LinkedHashMap<String, Double>()
    private val positives = ArrayList<Song>()
    private var favourites = mapOf<String, Double>(); private var names = mapOf<String, String>(); private var languages = setOf<String>()
    private var skips = 0; private var added = 0; private var lean = 1.0

    init { taste(null); markPlayed(seed) }

    fun taste(t: Taste?) {
        val a = t?.artists.orEmpty(); val top = max(1.0, a.maxOfOrNull { it.second } ?: 1.0)
        favourites = a.filter { it.second > 0 }.associate { artistKey(it.first) to it.second / top }; names = a.associate { artistKey(it.first) to it.first }
        languages = (t?.languages.orEmpty() + listOfNotNull(seed.language)).map { it.lowercase() }.toSet()
    }
    val refillSeed get() = positives.lastOrNull() ?: seed

    fun add(songs: List<Song>, source: String, from: Song? = seed): Int {
        val spec = SOURCE[source] ?: return 0; val key = if (source == "taste" || from == null) ANY else from.key; var fresh = 0
        songs.forEachIndexed { rank, song ->
            if (song.ref.isEmpty() || song.title.isEmpty()) return@forEachIndexed
            val close = max(spec.third, spec.first - rank * spec.second)
            val c = candidates.getOrPut(song.key) { fresh++; Candidate(song, added++) }; val before = c.bySeed[key] ?: 0.0
            c.bySeed[key] = if (source in c.sources) max(before, close) else before + close; c.sources += source
        }
        return fresh
    }
    fun markPlayed(s: Song) { if (playedIds.add(s.ref)) playedSongs += s; played += s.key; playedTitles += s.facts.base }
    fun record(s: Song, v: Verdict) {
        markPlayed(s); if (v == Verdict.Paused) return
        for (e in feedback) e.setValue(e.value * .85)
        s.facts.keys.forEachIndexed { i, n -> feedback.merge(n,if (i == 0) v.session else v.session * .5, Double::plus) }
        if (v == Verdict.Finished) { skips = 0; positives.removeAll { it.key == s.key }; positives += s } else if (v == Verdict.EarlySkip || v == Verdict.InstantSkip) skips++
    }
    val needsMore get() = candidates.values.count { eligible(it, emptySet()) } < 12

    /** [adventure] of .3 is the shared radio exactly; less keeps to favourites, more looks further. */
    fun next(limit: Int, exclude: Set<String> = emptySet(), after: Song? = null, adventure: Float = .3f): List<Pick> {
        lean = 1.3 - adventure; val every = when { adventure < .1f -> Int.MAX_VALUE; adventure < .45f -> 5; adventure < .75f -> 3; else -> 2 }
        class Entry(val c: Candidate, val score: Double, val why: String, val enjoyed: Boolean)
        val centre = centre(); val pool = candidates.values.filter { eligible(it, exclude) }.mapTo(ArrayList()) { c -> score(c, centre).let { Entry(c, it.first, it.second, it.third) } }
        val picks = ArrayList<Pick>(); val per = HashMap<String, Int>(); var last = after?.lead
        while (picks.size < limit && pool.isNotEmpty()) {
            val slot = picks.size; var best = -1; var top = Double.NEGATIVE_INFINITY
            val adjusted = pool.map { e -> val lead = e.c.song.lead; e.score - (if (lead == last) 1.5 else 0.0) - (if ((per[lead] ?: 0) >= 2) 100.0 else 0.0) }
            adjusted.forEachIndexed { i, v -> if (v > top || (v == top && best >= 0 && pool[i].c.order < pool[best].c.order)) { best = i; top = v } }
            val discover = slot % every == every - 1
            if (discover) { var d = -1; adjusted.forEachIndexed { i, v -> if (unfamiliar(pool[i].c.song) && v >= top - 1.2 && (d < 0 || v > adjusted[d])) d = i }; if (d >= 0) best = d }
            if (best < 0 || top < -50) break
            val e = pool.removeAt(best); val song = e.c.song; val title = song.facts.base
            pool.removeAll { it.c.song.facts.base == title ||versionOf(it.c.song, song) }
            per.merge(song.lead, 1, Int::plus); last = song.lead
            picks += Pick(song, if (discover && unfamiliar(song) && !e.enjoyed) "Something new" else e.why)
        }
        return picks
    }

    private fun centre(): Map<String, Double> {
        val s = seed.key; val l = positives.lastOrNull()?.key; val w = HashMap<String, Double>()
        for (p in positives.dropLast(1)) w[p.key] = .15
        if (skips >= 3) { w[s] = if (l != null) .15 else .5; if (l != null) w[l] = 1.0 } else if (l != null && l != s) { w[s] = .6; w[l] = 1 - .6 } else w[s] = 1.0
        w[ANY] = 1.0; return w
    }
    private fun eligible(c: Candidate, exclude: Set<String>): Boolean { val s = c.song
        return !(s.ref in exclude || s.ref in playedIds || s.key in played || s.facts.base in playedTitles || playedSongs.any { versionOf(it, s) }) && (feedback[s.lead] ?: 0.0) > -1.75 }
    private fun unfamiliar(s: Song): Boolean { val own = seed.facts.keys; return s.facts.keys.all { it !in favourites && it !in own && (feedback[it] ?: 0.0) <= 0 } }
    private fun score(c: Candidate, centre: Map<String, Double>): Triple<Double, String, Boolean> {
        val s = c.song; var close = 0.0; var fromSeed = 0.0; var fromLatest = 0.0; val latest = positives.lastOrNull()
        for ((k, v) in c.bySeed) { val w = v * (centre[k] ?: .1); close += w; if (k == seed.key) fromSeed += w else if (k == latest?.key) fromLatest += w }
        val artists = s.facts.artists; var affinity = 0.0; var loved = ""
        for (n in artists) { val v = favourites[artistKey(n)] ?: 0.0; if (v > affinity) { affinity = v; loved = names[artistKey(n)] ?: n } }
        val taste = affinity * 1.2 * lean * if (skips >= 3) 2 else 1
        val values = artists.map { feedback[artistKey(it)] ?: 0.0 }; val worst = min(0.0, values.minOrNull() ?: 0.0); val good = max(0.0, values.maxOrNull() ?: 0.0)
        val session = (if (worst <= -.5) worst else good) * 1.2
        val foreign = if (s.language != null && languages.isNotEmpty() && s.language.lowercase() !in languages) 1.0 else 0.0
        fun short(t: String) = t.replace(TAIL, "").ifEmpty { t }
        val enjoyed = good >= .6 && worst > -.5
        val why = when {
            enjoyed -> "More ${artists.firstOrNull { (feedback[artistKey(it)] ?: 0.0) == good } ?: s.artist}"
            latest != null && fromLatest > fromSeed -> "Because you finished ${short(latest.title)}"
            taste > close && loved.isNotEmpty() -> "You play $loved a lot"
            else -> "Like ${short(seed.title)}"
        }
        return Triple(close + taste + session - foreign - c.order * .0001, why, enjoyed)
    }
    private val Song.key get() = facts.key
    private val Song.lead get() = facts.lead
    private fun versionOf(a: Song, b: Song): Boolean {
        val x = a.facts.base; val y = b.facts.base; if (x.isEmpty() || y.isEmpty()) return false
        val short = if (x.length <= y.length) x else y; val long = if (short == x) y else x
        if (long != short && !(long.startsWith(short) && long[short.length] == ' ')) return false
        val own = a.facts.keys; return b.facts.keys.any { it in own }
    }
    private companion object { const val ANY = "*"; val SOURCE = mapOf("similar" to Triple(3.0, .08, .8), "mix" to Triple(3.0, .08, .8), "artist" to Triple(1.6, .1, .4), "taste" to Triple(1.2, .1, .3)) }
}
