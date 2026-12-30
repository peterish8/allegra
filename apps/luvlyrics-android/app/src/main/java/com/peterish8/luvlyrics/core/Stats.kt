package com.peterish8.luvlyrics.core

import com.peterish8.luvlyrics.taste.Heard
import java.util.Calendar
import java.util.TimeZone

enum class Span(val label: String, val days: Int?) { Week("This week", 7), Month("4 weeks", 28), Half("6 months", 182), Year("This year", null), All("All time", null) }

/** One line of a list: who or what, how long, how often, and its place in the period before (null when it was not heard then). */
data class Ranked(val name: String, val song: Song, val seconds: Double, val plays: Int, val before: Int?)

/**
 * The listener's own numbers, with the rules of `listeningStats.ts` in the React Native app: minutes are sound that was really
 * heard, a play is thirty seconds, a skip is leaving before thirty, and every credited artist gets the whole time.
 */
class Stats(val span: Span, val from: Long, val to: Long, val seconds: Double, val plays: Int, val songs: List<Ranked>, val artists: List<Ranked>, val songCount: Int, val artistCount: Int, val change: Double?, val ranked: Boolean,
    val daily: List<Pair<Long, Double>>, val average: Double, val clock: DoubleArray, val weekdays: DoubleArray, val streak: Int, val longest: Int, val finished: Double, val skipped: Double, val newSongs: Int, val newArtists: Int, val best: Pair<Long, Double>?, val highlight: Pair<Ranked, Boolean>?, val weeks: List<Pair<Long, Double>>) {
    val empty get() = seconds < 1
    /** Which part of the day they are, and the loudest hour of it. Per hour of its window, or the longest window would always win. */
    private val kind: Pair<String, Int>? get() = if (clock.sum() <= 0) null else listOf("Early bird" to (5..9).toList(), "Daytime listener" to (10..16).toList(), "Evening listener" to (17..21).toList(), "Night owl" to listOf(22, 23, 0, 1, 2, 3, 4)).maxBy { (_, h) -> h.sumOf { clock[it] } / h.size }.let { (n, h) -> n to h.maxBy { clock[it] } }
    val persona: String? get() = kind?.first
    val peak: Int? get() = kind?.second

    companion object {
        private const val DAY = 86_400_000L; private const val PLAY = 30.0
        private val Song.id get() = identityKey(title, artist)

        /** A song paused and picked up again soon after is one listen, not two short ones. */
        fun joined(all: List<Heard>): List<Heard> { val out = ArrayList<Heard>()
            for (e in all.sortedBy { it.at }) { val p = out.lastOrNull()
                if (p != null && p.exit == Exit.Paused && p.song.id == e.song.id && e.at - p.at <= p.heardSec * 1000 + 30 * 60_000) out[out.lastIndex] = p.copy(heardSec = p.heardSec + e.heardSec, positionSec = e.positionSec, exit = e.exit) else out += e }
            return out }

        fun of(raw: List<Heard>, span: Span, now: Long, zone: TimeZone = TimeZone.getDefault()): Stats {
            val cal = Calendar.getInstance(zone)
            fun day(ms: Long): Long { cal.timeInMillis = ms; cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0); return cal.timeInMillis }
            /** Days are counted on the calendar: one of them has 23 or 25 hours when clocks change. */
            fun back(start: Long, days: Int): Long { cal.timeInMillis = start; cal.add(Calendar.DAY_OF_YEAR, -days); return cal.timeInMillis }
            val all = joined(raw); val today = day(now); val first = all.firstOrNull()?.at ?: now
            val from = when (span) { Span.Year -> { cal.timeInMillis = today; cal.set(Calendar.DAY_OF_YEAR, 1); cal.timeInMillis }; Span.All -> day(first); else -> back(today, span.days!! - 1) }
            val before = when (span) { Span.All -> null; Span.Year -> { cal.timeInMillis = from; cal.add(Calendar.YEAR, -1); cal.timeInMillis }; else -> back(from, span.days!!) }
            val here = all.filter { it.at in from..now && it.heardSec > 0 }; val past = if (before == null) emptyList() else all.filter { it.at in before until from && it.heardSec > 0 }
            val pastSeconds = past.sumOf { it.heardSec }; val seconds = here.sumOf { it.heardSec }

            class Sum(var song: Song, var top: Double = 0.0, var seconds: Double = 0.0, var plays: Int = 0)
            fun songs(l: List<Heard>) = LinkedHashMap<String, Sum>().also { m -> for (e in l) m.getOrPut(e.song.id) { Sum(e.song) }.apply { this.seconds += e.heardSec; if (e.heardSec >= PLAY) plays++; if (e.song.artwork.isNotEmpty()) song = e.song } }
            fun artists(l: Map<String, Sum>) = LinkedHashMap<String, Pair<String, Sum>>().also { m -> for (s in l.values) for (n in creditedArtists(s.song.artist)) m.getOrPut(artistKey(n)) { n to Sum(s.song) }.second.apply { this.seconds += s.seconds; plays += s.plays; if (s.seconds > top) { top = s.seconds; song = s.song } } }
            fun places(m: Map<String, Double>) = m.entries.sortedWith(compareBy({ -it.value }, { it.key })).withIndex().associate { (i, e) -> e.key to i + 1 }
            val bySong = songs(here); val byArtist = artists(bySong); val was = songs(past); val songWas = places(was.mapValues { it.value.seconds }); val artistWas = places(artists(was).mapValues { it.value.second.seconds })
            val order = compareBy<Ranked>({ -it.seconds }, { -it.plays }, { it.name })
            val topSongs = bySong.map { (k, s) -> Ranked(s.song.name, s.song, s.seconds, s.plays, songWas[k]) }.sortedWith(order); val topArtists = byArtist.map { (k, p) -> Ranked(p.first, p.second.song, p.second.seconds, p.second.plays, artistWas[k]) }.sortedWith(order)

            val perDay = HashMap<Long, Double>(); for (e in here) perDay.merge(day(e.at), e.heardSec, Double::plus)
            val everyDay = HashMap<Long, Double>(); for (e in all) everyDay.merge(day(e.at), e.heardSec, Double::plus)
            // A streak looks at every day there is: changing the range must not break it.
            val days = everyDay.filterValues { it >= 60 }.keys.sorted(); var run = 0; var longest = 0; var last: Long? = null
            for (d in days) { run = if (last != null && back(d, 1) == last) run + 1 else 1; longest = maxOf(longest, run); last = d }
            val clock = DoubleArray(24); val week = DoubleArray(7); for (e in here) { cal.timeInMillis = e.at; clock[cal.get(Calendar.HOUR_OF_DAY)] += e.heardSec; week[(cal.get(Calendar.DAY_OF_WEEK) + 5) % 7] += e.heardSec }
            val firstSong = HashMap<String, Long>(); val firstArtist = HashMap<String, Long>(); for (e in all) { firstSong.putIfAbsent(e.song.id, e.at); creditedArtists(e.song.artist).forEach { firstArtist.putIfAbsent(artistKey(it), e.at) } }
            val length = ((today - from) / DAY.toDouble()).let { Math.round(it).toInt() } + 1; val shown = length.coerceIn(1, 31)
            val fresh = span != Span.All
            // The top song has a tile already, so the highlight is another one: a new find, or one they kept coming back to.
            val others = topSongs.drop(1); val found = if (fresh) others.firstOrNull { it.plays >= 2 && (firstSong[it.song.id] ?: 0) >= from } else null; val again = others.filter { it.plays >= 3 }.maxWithOrNull(compareBy({ it.plays }, { it.seconds }))
            return Stats(span, from, now, seconds, here.count { it.heardSec >= PLAY }, topSongs.take(50), topArtists.take(50), bySong.size, byArtist.size, if (before == null || pastSeconds < 60) null else (seconds - pastSeconds) / pastSeconds, before != null && pastSeconds >= 60,
                (shown - 1 downTo 0).map { back(today, it).let { d -> d to (perDay[d] ?: 0.0) } }, seconds / length.coerceAtLeast(1), clock, week, if (last != null && (last == today || last == back(today, 1))) run else 0, longest,
                if (here.isEmpty()) 0.0 else here.count { it.exit == Exit.Ended }.toDouble() / here.size, if (here.isEmpty()) 0.0 else here.count { it.exit == Exit.Skipped && it.heardSec < 30 }.toDouble() / here.size,
                if (fresh) bySong.keys.count { (firstSong[it] ?: 0) >= from } else bySong.size, if (fresh) byArtist.keys.count { (firstArtist[it] ?: 0) >= from } else byArtist.size, perDay.maxByOrNull { it.value }?.toPair(),
                (found?.let { it to true } ?: again?.let { it to false }), (0..7).map { w -> val s = back(today, 6 + 7 * w); val e = if (w == 0) now + 1 else back(today, 7 * w - 1); s to all.filter { it.at in s until e }.sumOf { it.heardSec } }.filter { it.first + 7 * DAY > first })
        }
    }
}
/** "48 min", "3 h", "2 h 34 min". After a hundred hours minutes stop mattering. */
fun lengthWords(seconds: Double): String { val m = (seconds / 60).toInt(); return if (m < 60) "$m min" else if (m % 60 == 0 || m >= 6_000) "%,d h".format(m / 60) else "${m / 60} h ${m % 60} min" }
