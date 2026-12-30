package com.peterish8.luvlyrics.ui

import androidx.compose.ui.geometry.Offset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** The shapes of the records room, without anything that draws: where a sleeve is on the shelf, and where the needle is on a record. */
object Crate {
    /** A sleeve lies flat and is looked at from the front, so its far edge is this much smaller than its near one. */
    const val FAR = .78f

    /** The slots that can be seen when [pos] is in the middle, the ones nearest the middle last: they are in front of the others. */
    fun order(pos: Float, reach: Int, count: Int): List<Int> { val mid = pos.roundToInt(); return (mid - reach..mid + reach).filter { loops(count) || it in 0 until count }.sortedByDescending { abs(it - pos) } }
    /** A long shelf goes round. A short one has two ends. */
    fun loops(count: Int) = count >= 14
    fun index(slot: Int, count: Int) = if (count == 0) 0 else Math.floorMod(slot, count)
    fun held(pos: Float, count: Int) = if (loops(count)) pos else pos.coerceIn(0f, (count - 1).coerceAtLeast(0).toFloat())

    /** The four corners of the picture on a sleeve whose front edge is at [y], when the eye is at [eye]: top left, top right, bottom right, bottom left. */
    fun face(y: Float, eye: Float, middle: Float, half: Float): FloatArray { val back = eye + (y - eye) * FAR; val far = half * FAR
        return if (y <= eye) floatArrayOf(middle - half, y, middle + half, y, middle + far, back, middle - far, back) else floatArrayOf(middle - far, back, middle + far, back, middle + half, y, middle - half, y) }
    /** The same sleeve once it is held up: a square round [at], turned by [degrees]. */
    fun square(at: Offset, half: Float, degrees: Float): FloatArray { val a = degrees * PI.toFloat() / 180; val c = cos(a) * half; val s = sin(a) * half
        return floatArrayOf(at.x - c + s, at.y - s - c, at.x + c + s, at.y + s - c, at.x + c - s, at.y + s + c, at.x - c - s, at.y - s + c) }
    fun mix(a: FloatArray, b: FloatArray, k: Float) = FloatArray(8) { a[it] + (b[it] - a[it]) * k }

    /** Which slot was touched at [y]. The spine and the picture behind it both count; the front one wins. */
    fun touched(y: Float, eye: Float, pos: Float, step: Float, thick: Float, count: Int, reach: Int): Int? = order(pos, reach, count).lastOrNull { slot -> val at = eye + (slot - pos) * step; val back = eye + (at - eye) * FAR; y in minOf(at, back) - thick..maxOf(at, back) + thick }
}

/** A record on the table with its arm, for a table [u] wide whose record is centred on [disc]. */
class Deckle(val disc: Offset, val u: Float) {
    val radius = u * .535f; val label = radius * .44f
    val pivot = Offset(disc.x + u * .56f, disc.y - u * .40f); val length = u * .80f
    /** Where the needle is when the arm hangs at [angle] degrees. 0 is straight down, beside the record. */
    fun tip(angle: Float): Offset { val a = angle * PI.toFloat() / 180; return Offset(pivot.x - length * sin(a), pivot.y + length * cos(a)) }
    private fun out(angle: Float) = (tip(angle) - disc).getDistance()
    private fun angleFor(r: Float): Float { var low = 0f; var high = 60f; repeat(24) { val m = (low + high) / 2; if (out(m) > r) low = m else high = m }; return low }
    /** The first groove and the last. */
    val first = angleFor(radius * .93f); val last = angleFor(radius * .55f)
    fun angle(part: Float) = first + (last - first) * part.coerceIn(0f, 1f)
    /** How far into the song the needle is, or null when it is not over the record. */
    fun part(angle: Float): Float? = if (angle < first - 3f) null else ((angle - first) / (last - first)).coerceIn(0f, 1f).let { if (it < .03f) 0f else it }
    fun angleTo(finger: Offset) = (atan2(pivot.x - finger.x, finger.y - pivot.y) * 180 / PI.toFloat()).coerceIn(-8f, last + 2f)
    /** A finger is on the arm, or near enough. */
    fun onArm(p: Offset, angle: Float, slack: Float): Boolean { val b = tip(angle); val dx = b.x - pivot.x; val dy = b.y - pivot.y; val k = (((p.x - pivot.x) * dx + (p.y - pivot.y) * dy) / (dx * dx + dy * dy)).coerceIn(0f, 1.1f); return hypot(p.x - pivot.x - dx * k, p.y - pivot.y - dy * k) < slack }
    fun onDisc(p: Offset) = (p - disc).getDistance() < radius
}
/** Moves towards a value the way a heavy thing does, the same at any frame rate. */
fun toward(from: Float, to: Float, seconds: Float, slow: Float) = to + (from - to) * exp(-seconds / slow)
