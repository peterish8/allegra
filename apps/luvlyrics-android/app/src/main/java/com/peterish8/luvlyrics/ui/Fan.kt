package com.peterish8.luvlyrics.ui

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2

/** Covers standing in a row: the middle one faces you, the others are turned towards it like pages. Shapes only; nothing here draws. */
object Fan {
    /** Where the outer edge of the first turned cover is, how wide it looks, and how far apart they stand. All in front covers. */
    const val OUT = .72f; const val WIDE = .37f; const val STEP = .25f

    /** The corners of the cover [off] places from the middle, when the front one is [side] wide and centred on [at]: top left, top right, bottom right, bottom left. */
    fun quad(off: Float, at: Offset, side: Float): FloatArray {
        val t = abs(off).coerceAtMost(1f); val k = t * t * (3 - 2 * t); val way = if (off < 0) -1f else 1f; val far = (abs(off) - 1).coerceAtLeast(0f) * STEP
        val a = at.x + way * side * (.5f + (OUT - .5f) * k + far); val b = at.x + way * side * (-.5f + (OUT - WIDE + .5f) * k + far)
        // The edge away from the middle is the near one, so it is taller.
        val near = side * (.5f - .045f * k); val back = side * (.5f - .115f * k)
        return if (way < 0) floatArrayOf(a, at.y - near, b, at.y - back, b, at.y + back, a, at.y + near) else floatArrayOf(b, at.y - back, a, at.y - near, a, at.y + near, b, at.y + back)
    }
    /** How dark a cover is: none in the middle, almost gone at the ends. */
    fun shade(off: Float) = (abs(off) * .26f).coerceAtMost(.86f)
    /** The cover under a finger. The one in front wins. */
    fun touched(p: Offset, pos: Float, at: Offset, side: Float, count: Int, reach: Int): Int? = if (abs(p.y - at.y) > side / 2) null else Rack.order(pos, reach, count).lastOrNull { val q = quad(it - pos, at, side); p.x in q[0]..q[2] }
}

/** The click wheel: a ring of [radius] with a round key in the middle. */
class Ring(val centre: Offset, val radius: Float) {
    enum class Key { Up, Next, Down, Back, Middle }
    val hole = radius * .36f
    /** Which key a touch is, or null when it is beside the wheel. */
    fun key(p: Offset): Key? { val d = p - centre; val r = d.getDistance()
        return when { r > radius * 1.06f -> null; r <= hole -> Key.Middle; abs(d.x) > abs(d.y) -> if (d.x > 0) Key.Next else Key.Back; d.y < 0 -> Key.Up; else -> Key.Down } }
    /** Degrees turned between two places, clockwise. Crossing the top is a small step, not a whole turn back. */
    fun turned(from: Offset, to: Offset): Float { var d = angle(to) - angle(from); if (d > 180) d -= 360; if (d < -180) d += 360; return d }
    private fun angle(p: Offset) = atan2(p.y - centre.y, p.x - centre.x) * 180 / PI.toFloat()
    companion object {
        /** A cover for every this many degrees, and how far a finger turns before it is a turn and not a press. */
        const val NOTCH = 26f; const val START = 7f
        /** Slowly, every cover has its notch. A quick finger passes more of them; [speed] is in degrees a second. */
        fun gain(speed: Float) = 1f + 2f * ((abs(speed) - 260f) / 700f).coerceIn(0f, 1f)
        /** How many covers further a wheel rolls when it is let go at [speed]. */
        fun throws(speed: Float) = if (abs(speed) < 200f) 0f else (speed * .16f / NOTCH).coerceIn(-6f, 6f)
    }
}
