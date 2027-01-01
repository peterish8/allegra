package com.peterish8.luvlyrics.core

import kotlin.math.abs

/**
 * Keeping a phone in step with a shared song. A small gap is closed by playing a touch faster or slower, which is not
 * heard; only a large one is worth the break that jumping makes. [drift] is where the song should be less where it is.
 */
object Together {
    /** Closer than this and nothing is done. */
    const val CLOSE = .03
    /** Further than this and the phone jumps. */
    const val FAR = .6
    private const val MOST = .06

    fun far(drift: Double) = abs(drift) > FAR

    /** What to multiply the room's speed by. */
    fun rate(drift: Double): Float = if (abs(drift) < CLOSE || far(drift)) 1f else (1 + (drift * .5).coerceIn(-MOST, MOST)).toFloat()

    /** A jump lands late by however long the phone takes to start again. [left] is what was still missing after one. */
    fun lead(before: Double, left: Double) = (before + left * .6).coerceIn(0.0, 1.0)
}
