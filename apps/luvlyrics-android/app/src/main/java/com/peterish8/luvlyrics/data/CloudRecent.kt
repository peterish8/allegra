package com.peterish8.luvlyrics.data

import com.peterish8.luvlyrics.core.Song

/**
 * Recently played as shown: the account's list, which every device writes to, in its order.
 * [own] is what this phone played. A song the account cannot hold (YouTube Music, a file) keeps its place from there,
 * and [gone] is what the listener removed here. Without an account list (a guest, or no network yet) it is [own].
 */
fun recentShown(cloud: List<Song>?, own: List<Song>, gone: Set<String>): List<Song> {
    if (cloud == null) return own
    val kept = own.filter { it.ref !in gone }
    val here = kept.associateBy { it.ref }
    val out = cloud.filter { it.ref !in gone }.mapTo(ArrayList()) { here[it.ref] ?: it }
    val held = out.mapTo(HashSet()) { it.ref }
    kept.forEachIndexed { i, s -> if (!(s.ref.startsWith("saavn:") || s.ref.startsWith("gaana:")) && held.add(s.ref)) out.add(minOf(i, out.size), s) }
    kept.forEach { if (held.add(it.ref)) out.add(it) }
    return out
}
