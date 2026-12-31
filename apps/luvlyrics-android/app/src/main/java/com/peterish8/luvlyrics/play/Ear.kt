package com.peterish8.luvlyrics.play

import com.peterish8.luvlyrics.core.Exit
import com.peterish8.luvlyrics.core.Song
import kotlin.math.min

/** One listen, as it really happened. */
data class Listen(val song: Song, val startedAt: Long, val heardSec: Double, val positionSec: Double, val exit: Exit, val from: String)

/** Counts only sound that went by: a seek, a pause or a wait for the network does not. */
class Ear(private val five: (Song, Long) -> Unit, private val done: (Listen) -> Unit) {
    private class Now(val song: Song, val item: String, val from: String, var last: Double, var at: Long, val startedAt: Long) { var sec = 0.0; var told = false }
    private var now: Now? = null

    /** Called a few times a second while there is sound. [clockMs] never jumps; [wallMs] is the date. */
    fun hear(item: String, song: Song, from: String, position: Double, clockMs: Long, wallMs: Long) {
        val n = now
        if (n == null || n.item != item) { leave(Exit.Switched); now = Now(song, item, from, position, clockMs, wallMs); return }
        val passed = (clockMs - n.at) / 1000.0; val moved = position - n.last
        if (passed in .01..2.5 && moved > 0 && moved <= min(3.0, passed * 2.2 + .25)) n.sec += min(moved, passed * 2.2)
        n.last = position; n.at = clockMs
        if (!n.told && n.sec >= 5) { n.told = true; five(n.song, n.startedAt) }
    }
    fun leave(how: Exit) {
        val n = now ?: return; now = null; val length = n.song.duration.toDouble()
        val exit = if (how != Exit.Paused && length > 0 && n.last >= length - 2) Exit.Ended else if (how == Exit.Ended) Exit.Skipped else how
        done(Listen(n.song, n.startedAt, n.sec, n.last, exit, n.from))
    }
    fun forget() { now = null }
}
