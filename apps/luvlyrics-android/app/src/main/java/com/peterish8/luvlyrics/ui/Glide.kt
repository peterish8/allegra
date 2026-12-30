package com.peterish8.luvlyrics.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import kotlin.math.abs

/**
 * How the words travel to their next place. The list itself jumps there in one step and is at rest again, so a line can always be touched;
 * every row is drawn where it was and follows on its own spring, the sung one first and the ones after it a breath later.
 * A new line half-way through takes over the place and the speed of each row.
 */
@Stable class Glide(rows: Int) {
    private val y = FloatArray(rows); private val v = FloatArray(rows); private val wait = FloatArray(rows); private var last = 0L; private var tick by mutableLongStateOf(0L)
    /** Goes up with every new journey, so that the one loop below starts or goes on. */
    var trips by mutableIntStateOf(0); private set
    val still get() = y.all { it == 0f }
    fun of(i: Int): Float { tick; return y.getOrElse(i) { 0f } }
    /** The list has just moved by [by]; [now] leads and the rows on the side it moves towards follow. */
    fun shift(by: Float, now: Int) { for (i in y.indices) { y[i] += by; wait[i] = (if (by > 0) i - now else now - i).coerceIn(0, 8) * LATER }; tick++; trips++ }
    fun drop() { y.fill(0f); v.fill(0f); tick++ }
    fun step(dt: Float) { var left = dt; while (left > 0f) { val h = minOf(left, .004f); left -= h; for (i in y.indices) { if (y[i] == 0f && v[i] == 0f) continue; if (wait[i] > 0f) { wait[i] -= h; y[i] += v[i] * h; v[i] *= .94f; continue }
        v[i] += (-W * W * y[i] - 2 * SOFT * W * v[i]) * h; y[i] += v[i] * h; if (abs(y[i]) < .25f && abs(v[i]) < 6f) { y[i] = 0f; v[i] = 0f } } }; tick++ }
    suspend fun run() { last = 0L; while (!still) withFrameNanos { if (last != 0L) step(((it - last) / 1e9f).coerceIn(0f, .05f)); last = it } }
    private companion object { const val W = 9.4f; const val SOFT = .94f; const val LATER = .034f }
}
