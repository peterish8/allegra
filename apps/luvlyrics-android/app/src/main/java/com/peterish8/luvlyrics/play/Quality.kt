package com.peterish8.luvlyrics.play

/** The listener's choice. [Auto] picks for them. */
enum class QualityChoice(val label: String, val kbps: Int?) { Auto("Automatic", null), Low("Data saver", 64), Medium("Normal", 128), High("High", 320) }

/**
 * Which version of a song to open. It is decided once, when the song starts loading, and kept for all of it: the versions are
 * separate files that do not line up, so changing one mid-song could be heard. A better or lighter version comes with the next song.
 */
object Quality {
    private val STEPS = listOf(64, 128, 160, 320)
    /** Room to spare: a link must carry this much more than the song needs. */
    private const val HEADROOM = 2.0
    const val UNKNOWN = 128
    const val EMERGENCY = 64

    /** [measuredKbps] is null until real bytes have been timed; nobody waits for a speed test. [stalls] counts recent waits for the network. */
    fun pick(choice: QualityChoice, measuredKbps: Int?, stalls: Int, metered: Boolean, last: Int?): Int {
        choice.kbps?.let { return it }
        if (stalls >= 2) return EMERGENCY
        val known = measuredKbps ?: return if (stalls > 0) EMERGENCY else UNKNOWN
        val roof = if (metered) 160 else 320
        val best = STEPS.lastOrNull { it <= roof && it * HEADROOM <= known } ?: EMERGENCY
        // One step up at a time, so a single lucky reading does not cause the next stall. Down is immediate.
        val from = last ?: UNKNOWN
        return if (best <= from) best else STEPS.first { it > from }.coerceAtMost(best)
    }
}
