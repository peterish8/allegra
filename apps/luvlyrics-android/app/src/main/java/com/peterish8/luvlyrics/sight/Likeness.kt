package com.peterish8.luvlyrics.sight

import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A picture as plain numbers, so that comparing needs nothing of Android. */
class Pixels(val w: Int, val h: Int, val px: IntArray)

/** Where something is in a photo, in parts of its width and height. */
data class Frame(val left: Float, val top: Float, val right: Float, val bottom: Float) { val width get() = right - left; val height get() = bottom - top; val midX get() = (left + right) / 2; val midY get() = (top + bottom) / 2 }
class Hit(val score: Float, val at: Frame)

/** A picture laid out in squares: brightness and two colours of each, without its own average and of one length. Two of them multiplied say how alike they are. */
private fun even(v: FloatArray, cells: Int): FloatArray { for (c in 0..2) { var sum = 0f; for (i in 0 until cells) sum += v[i * 3 + c]; val mean = sum / cells; for (i in 0 until cells) v[i * 3 + c] -= mean }
    var all = 0f; for (x in v) all += x * x; val long = sqrt(all); if (long > 1e-4f) for (i in v.indices) v[i] /= long; return v }
private fun dot(a: FloatArray, b: FloatArray): Float { var s = 0f; for (i in a.indices) s += a[i] * b[i]; return s }
/** Only what is drawn in [v], [n] squares wide: each square against the ones around it. Soft light and dark, which any two dark pictures share, is gone. */
private fun drawn(v: FloatArray, n: Int): FloatArray { val out = FloatArray(v.size)
    for (j in 0 until n) for (i in 0 until n) for (k in 0..2) { var sum = 0f; var of = 0; for (y in maxOf(0, j - 1)..minOf(n - 1, j + 1)) for (x in maxOf(0, i - 1)..minOf(n - 1, i + 1)) { sum += v[(y * n + x) * 3 + k]; of++ }; out[(j * n + i) * 3 + k] = v[(j * n + i) * 3 + k] - sum / of }
    return even(out, n * n) }

/** Sums from the corner, so the average of any square of the picture costs four look-ups. */
private class Sums(p: Pixels) { val w = p.w; val h = p.h; private val s = Array(3) { FloatArray((w + 1) * (h + 1)) }
    init { val row = FloatArray(3); for (y in 0 until h) { row.fill(0f); for (x in 0 until w) { val c = p.px[y * w + x]; val r = (c shr 16 and 255) / 255f; val g = (c shr 8 and 255) / 255f; val b = (c and 255) / 255f; val l = .299f * r + .587f * g + .114f * b
        // The two colours count a little more than they differ: a cover is often known by them.
        row[0] += l; row[1] += (b - l) * .8f; row[2] += (r - l) * .9f; for (k in 0..2) s[k][(y + 1) * (w + 1) + x + 1] = s[k][y * (w + 1) + x + 1] + row[k] } } }
    fun look(left: Float, top: Float, side: Float, n: Int): FloatArray { val out = FloatArray(n * n * 3); val cell = side / n
        for (j in 0 until n) { val y0 = (top + j * cell).roundToInt().coerceIn(0, h - 1); val y1 = (top + (j + 1) * cell).roundToInt().coerceIn(y0 + 1, h)
            for (i in 0 until n) { val x0 = (left + i * cell).roundToInt().coerceIn(0, w - 1); val x1 = (left + (i + 1) * cell).roundToInt().coerceIn(x0 + 1, w); val area = ((x1 - x0) * (y1 - y0)).toFloat()
                for (k in 0..2) { val t = s[k]; out[(j * n + i) * 3 + k] = (t[y1 * (w + 1) + x1] - t[y0 * (w + 1) + x1] - t[y1 * (w + 1) + x0] + t[y0 * (w + 1) + x0]) / area } } }
        return even(out, n * n) } }

/** What is kept of a cover to know it again: the whole of it seen coarsely, and once more finely. */
class Trace(p: Pixels) { internal val coarse: FloatArray; internal val fine: FloatArray; internal val drawn: FloatArray
    init { val s = Sums(p); val side = minOf(p.w, p.h).toFloat(); val x = (p.w - side) / 2; val y = (p.h - side) / 2; coarse = s.look(x, y, side, ROUGH); fine = s.look(x, y, side, SHARP); drawn = drawn(fine, SHARP) }
    companion object { internal const val ROUGH = 8; internal const val SHARP = 16 } }

/**
 * A photo to look for covers in. It is cut into squares of many sizes and places once, and then every cover is held against all of
 * them. So a cover is found on a phone's screen, on a poster or in a hand, wherever it is in the photo. [p] is best about 200 wide.
 */
class Eye(p: Pixels) {
    private class Pane(val x: Float, val y: Float, val side: Float, val look: FloatArray)
    private val sums = Sums(p); private val w = p.w.toFloat(); private val h = p.h.toFloat(); private val panes = ArrayList<Pane>()
    init { val most = minOf(w, h); var side = most; while (side >= most * .16f && side >= 14) { val step = maxOf(2f, side * .11f); var y = 0f; while (y <= h - side + .5f) { var x = 0f; while (x <= w - side + .5f) { panes.add(Pane(x, y, side, sums.look(x, y, side, Trace.ROUGH))); x += step }; y += step }; side *= .86f } }

    /** The place that is most like [t], and how alike they are: 1 is the same picture, and about .75 is the same one in a poor photo. */
    fun find(t: Trace): Hit { val best = arrayOfNulls<Pane>(KEEP); val how = FloatArray(KEEP) { -2f }
        for (p in panes) { val s = dot(p.look, t.coarse); if (s > how[KEEP - 1]) { var i = KEEP - 1; while (i > 0 && how[i - 1] < s) { how[i] = how[i - 1]; best[i] = best[i - 1]; i-- }; how[i] = s; best[i] = p } }
        var top = -1f; var x = 0f; var y = 0f; var side = minOf(w, h)
        // Nobody holds a phone exactly right, so the best places are tried again a little to every side, a little larger and a little smaller.
        for (p in best) { if (p == null) continue; var cx = p.x; var cy = p.y; var cs = p.side; var c = dot(sums.look(cx, cy, cs, Trace.SHARP), t.fine); var step = p.side * .06f
            while (step >= .8f) { var better = false; for ((dx, dy, ds) in TRIES) { val s = cs + ds * step * 1.4f; val a = cx + dx * step - (s - cs) / 2; val b = cy + dy * step - (s - cs) / 2; if (s < 10 || a < -s * .06f || b < -s * .06f || a + s > w + s * .06f || b + s > h + s * .06f) continue
                val v = dot(sums.look(a, b, s, Trace.SHARP), t.fine); if (v > c + 1e-4f) { c = v; cx = a; cy = b; cs = s; better = true } }; if (!better) step /= 2 }
            if (c > top) { top = c; x = cx; y = cy; side = cs } }
        // Light and dark alone would take any dark cover for any dark phone, so what is drawn on it counts as much.
        val both = (top + dot(drawn(sums.look(x, y, side, Trace.SHARP), Trace.SHARP), t.drawn)) / 2
        return Hit(both.coerceIn(0f, 1f), Frame((x / w).coerceIn(0f, 1f), (y / h).coerceIn(0f, 1f), ((x + side) / w).coerceIn(0f, 1f), ((y + side) / h).coerceIn(0f, 1f))) }

    private companion object { const val KEEP = 5; val TRIES = listOf(Triple(1, 0, 0), Triple(-1, 0, 0), Triple(0, 1, 0), Triple(0, -1, 0), Triple(0, 0, 1), Triple(0, 0, -1)) }
}
