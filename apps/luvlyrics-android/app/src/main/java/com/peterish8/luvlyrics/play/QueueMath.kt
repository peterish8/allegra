package com.peterish8.luvlyrics.play

import com.peterish8.luvlyrics.core.Song
import kotlin.random.Random

enum class Repeat { Off, All, One }

/** One place in the queue. [id] belongs to the place, so the same song can be in it twice. [auto] is a radio pick, not the listener's own. */
data class Item(val id: String, val song: Song, val auto: Boolean = false)

/**
 * Queue rules as plain functions. Each returns the new queue and where the playing song now sits, so the caller can make the
 * same change in ExoPlayer's list.
 */
object QueueMath {
    data class Cut(val queue: List<Item>, val index: Int)

    fun move(q: List<Item>, cur: Int, from: Int, to: Int): Cut {
        if (from !in q.indices || to !in q.indices || from == to) return Cut(q, cur)
        val list = q.toMutableList(); list.add(to, list.removeAt(from).copy(auto = false))
        return Cut(list, when { cur == from -> to; from < cur && to >= cur -> cur - 1; from > cur && to <= cur -> cur + 1; else -> cur })
    }

    fun insert(q: List<Item>, cur: Int, at: Int, items: List<Item>): Cut {
        val p = at.coerceIn(0, q.size)
        return Cut(q.take(p) + items + q.drop(p), if (q.isNotEmpty() && p <= cur) cur + items.size else cur)
    }

    /** The playing song is never removed here. */
    fun remove(q: List<Item>, cur: Int, at: Int): Cut = if (at !in q.indices || at == cur) Cut(q, cur) else Cut(q.filterIndexed { i, _ -> i != at }, if (at < cur) cur - 1 else cur)

    /** Right after the playing song. A copy already waiting moves up instead of appearing twice. */
    fun playNext(q: List<Item>, cur: Int, items: List<Item>): Cut { val refs = items.map { it.song.ref }.toSet(); return insert(q.filterIndexed { i, x -> i <= cur || x.song.ref !in refs }, cur, cur + 1, items) }

    /** After what the listener lined up and before any radio pick. A copy already waiting moves there. */
    fun add(q: List<Item>, cur: Int, items: List<Item>): Cut {
        val refs = items.map { it.song.ref }.toSet(); val left = q.filterIndexed { i, x -> i <= cur || x.song.ref !in refs }
        val radio = left.withIndex().firstOrNull { (i, x) -> i > cur && x.auto }?.index ?: left.size
        return insert(left, cur, radio, items)
    }

    fun shuffleUpcoming(q: List<Item>, cur: Int, random: Random = Random.Default): Cut = Cut(q.take(cur + 1) + q.drop(cur + 1).shuffled(random), cur)

    /** Shuffle off: what remains goes back to the order of [original]; anything added since stays at the end. */
    fun restoreOrder(q: List<Item>, cur: Int, original: List<String>): Cut { val rank = original.withIndex().associate { it.value to it.index }; return Cut(q.take(cur + 1) + q.drop(cur + 1).sortedBy { rank[it.id] ?: Int.MAX_VALUE }, cur) }

    /** The first place from [from] onwards, going by [step], that can play. */
    fun firstPlayable(q: List<Item>, from: Int, step: Int, can: (Song) -> Boolean): Int? { var i = from; while (i in q.indices) { if (can(q[i].song)) return i; i += step }; return null }

    /** The last stretch before a sleep timer ends, in which the sound goes away. */
    const val DRIFT = 45_000L
    /** A sleep timer's volume: full until [DRIFT] is left, then down to silence. The ear hears halves, so it falls on a curve and never ends with a step. */
    fun fade(leftMs: Long): Float = (leftMs / DRIFT.toFloat()).coerceIn(0f, 1f).let { it * it }
    /** How far the night has come, 0 to 1, for the light of the room: slowly over the whole time, and the rest of the way with the sound. In steps, so at rest nothing is drawn. */
    fun dusk(leftMs: Long, totalMs: Long): Float { if (totalMs <= 0) return 0f; val gone = (1f - leftMs / totalMs.toFloat()).coerceIn(0f, 1f); val end = 1f - (leftMs / minOf(DRIFT, totalMs).toFloat()).coerceIn(0f, 1f)
        return kotlin.math.round((.7f * gone * kotlin.math.sqrt(gone) + .3f * end) * 64f) / 64f }
}
