package com.peterish8.luvlyrics.core

import com.peterish8.luvlyrics.taste.Heard
import java.util.Calendar
import java.util.TimeZone

/**
 * One sentence about the last seven days, made only from what was really played: the most telling thing that is true, or nothing.
 * [name] is the song or the artist in it, [song] is what a tap plays or shows.
 */
data class Week(val before: String, val name: String, val after: String, val song: Song?, val artist: String? = null) { val text get() = before + name + after
    companion object {
        private const val PLAY = 30.0
        private val Song.id get() = identityKey(title, artist)
        private val DAYS = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")
        private fun part(hour: Int) = when (hour) { in 5..11 -> "morning"; in 12..16 -> "afternoon"; in 17..21 -> "evening"; else -> "night" }

        fun of(raw: List<Heard>, now: Long, zone: TimeZone = TimeZone.getDefault()): Week? {
            val cal = Calendar.getInstance(zone)
            /** A night belongs to the day it began on, so 1 am is still last night. */
            fun day(ms: Long): Long { cal.timeInMillis = ms - 5 * 3_600_000L; cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0); cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0); return cal.timeInMillis }
            fun hour(ms: Long): Int { cal.timeInMillis = ms; return cal.get(Calendar.HOUR_OF_DAY) }
            fun weekday(d: Long): String { cal.timeInMillis = d; return DAYS[(cal.get(Calendar.DAY_OF_WEEK) + 5) % 7] }
            val all = Stats.joined(raw).filter { it.heardSec > 0 && it.at <= now }; val today = day(now); cal.timeInMillis = today; cal.add(Calendar.DAY_OF_YEAR, -6); val from = cal.timeInMillis
            val here = all.filter { day(it.at) >= from }; val plays = here.filter { it.heardSec >= PLAY }; val seconds = here.sumOf { it.heardSec }; if (seconds < 300 || plays.isEmpty()) return null
            val songs = plays.groupBy { it.song.id }

            // The same song at the same time of day, day after day.
            val habit = songs.values.map { l -> l.groupBy { part(hour(it.at)) }.maxBy { (_, x) -> x.distinctBy { day(it.at) }.size }.let { (p, x) -> Triple(l.last().song, p, x.distinctBy { day(it.at) }.size) } }.maxByOrNull { it.third }
            if (habit != null && habit.third >= 4) return Week("You came back to ", habit.first.name, if (habit.third >= 7) " every ${habit.second}." else " on ${habit.third} ${habit.second}s this week.", habit.first)
            // One song over and over on one day.
            val again = songs.values.flatMap { l -> l.groupBy { day(it.at) }.map { (d, x) -> Triple(x.last().song, d, x.size) } }.maxByOrNull { it.third }
            if (again != null && again.third >= 5) return Week(if (again.second == today) "Today you played " else "On ${weekday(again.second)} you played ", again.first.name, " ${again.third} times.", again.first)
            // Somebody they had never played before.
            val known = all.filter { day(it.at) < from }.flatMapTo(HashSet()) { creditedArtists(it.song.artist).map(::artistKey) }
            if (known.isNotEmpty()) plays.groupBy { creditedArtists(it.song.artist).firstOrNull().orEmpty() }.filterKeys { it.isNotEmpty() && artistKey(it) !in known }.maxByOrNull { it.value.size }?.takeIf { it.value.size >= 3 }?.let { (who, l) -> val n = l.distinctBy { it.song.id }.size; return Week("You found ", who, if (n > 1) " this week, and played $n of their songs." else " this week, and played them ${l.size} times.", l.last().song, who) }
            // One day that was all music.
            val days = here.groupBy { day(it.at) }.mapValues { (_, l) -> l.sumOf { it.heardSec } }; val best = days.maxBy { it.value }
            if (days.size >= 3 && best.value >= 5_400 && best.value >= seconds * .4) return Week("${if (best.key == today) "Today" else weekday(best.key)} was your day for music: ", lengthWords(best.value), ".", null)
            val top = plays.flatMap { e -> creditedArtists(e.song.artist).map { it to e } }.groupBy({ artistKey(it.first) }, { it }).maxBy { (_, l) -> l.sumOf { it.second.heardSec } }.value
            return Week("This week sounded most like ", top[0].first, ".", top.maxBy { it.second.heardSec }.second.song, top[0].first)
        }
    }
}
