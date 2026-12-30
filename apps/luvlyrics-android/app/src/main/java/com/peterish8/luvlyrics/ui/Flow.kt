package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.ColorUtils
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The light behind the lyrics: a cover's four colours as one slow liquid. It is worked out very small and drawn very large, so a
 * frame costs a couple of thousand pixels of arithmetic, and only while the music plays.
 */
class Flow {
    val px = IntArray(W * H); private val r = FloatArray(4); private val g = FloatArray(4); private val b = FloatArray(4); private val cx = FloatArray(4); private val cy = FloatArray(4)
    fun fill(t: Float, colors: IntArray) {
        for (i in 0 until 4) { val c = colors[i]; r[i] = (c shr 16 and 255).toFloat(); g[i] = (c shr 8 and 255).toFloat(); b[i] = (c and 255).toFloat()
            // Each colour's home wanders on its own slow path, and no two share a beat.
            cx[i] = X[i] + .22f * sin(t * SX[i] + PH[i]); cy[i] = Y[i] + .16f * sin(t * SY[i] + PH[i] * 1.7f) }
        var k = 0
        for (y in 0 until H) { val v = y / (H - 1f); val bend = .20f * sin(v * 3.1f + t * .47f) + .09f * sin(v * 5.7f - t * .31f + 1.3f)
            for (x in 0 until W) { val u = x / (W - 1f); val wx = u + bend; val wy = v + .18f * sin(u * 2.6f - t * .41f + .6f) + .08f * sin(u * 6.1f + t * .27f)
                var s = 1e-6f; var sr = 0f; var sg = 0f; var sb = 0f
                for (i in 0 until 4) { val dx = wx - cx[i]; val dy = (wy - cy[i]) * 1.15f; val w = exp(-(dx * dx + dy * dy) * 5.5f); s += w; sr += w * r[i]; sg += w * g[i]; sb += w * b[i] }
                val n = (.86f + .14f * sin(wx * 4.2f + t * .52f) * sin(wy * 3.3f - t * .37f)) / s
                px[k++] = (255 shl 24) or ((sr * n).toInt().coerceIn(0, 255) shl 16) or ((sg * n).toInt().coerceIn(0, 255) shl 8) or (sb * n).toInt().coerceIn(0, 255) } }
    }
    companion object { const val W = 40; const val H = 56
        private val X = floatArrayOf(.22f, .80f, .55f, .15f); private val Y = floatArrayOf(.30f, .45f, .85f, .88f); private val SX = floatArrayOf(.23f, .19f, .29f, .17f); private val SY = floatArrayOf(.31f, .27f, .21f, .25f); private val PH = floatArrayOf(0f, 1.9f, 3.7f, 5.1f)
        fun colors(t: Tones) = intArrayOf(ColorUtils.blendARGB(t.main, android.graphics.Color.BLACK, .55f), t.other, t.main, ColorUtils.blendARGB(t.light, t.main, .35f)).also { for (i in it.indices) it[i] = StageMath.calm(it[i]) } }
}

/** [Flow] on the screen. It eases up to its pace, down to a stop on pause, and across to the next song's colours in [turn] seconds. */
@Composable fun FlowLight(tones: Tones, moving: Boolean, alpha: () -> Float, modifier: Modifier, turn: Float = 1.2f) {
    val calm = LocalMoves.current.calm; val flow = remember { Flow() }; val bitmap = remember { android.graphics.Bitmap.createBitmap(Flow.W, Flow.H, android.graphics.Bitmap.Config.ARGB_8888) }; val image = remember { bitmap.asImageBitmap() }
    var drawn by remember { mutableIntStateOf(0) }; val now = remember { IntArray(4) }; val clock = remember { floatArrayOf(0f, 0f) }; val first = remember { booleanArrayOf(true) }
    LaunchedEffect(tones, moving, calm) {
        val from = now.copyOf(); val to = Flow.colors(tones); var mix = if (first[0]) 1f else 0f; first[0] = false; var before = 0L; var painted = 0L
        while (true) {
            val ns = withFrameNanos { it }; val dt = if (before == 0L) 0f else min(.1f, (ns - before) / 1e9f); before = ns
            val goal = if (moving && !calm) 1f else 0f; clock[1] += (goal - clock[1]) * min(1f, dt * 2.5f); if (goal == 0f && clock[1] < .01f) clock[1] = 0f; clock[0] += dt * clock[1] * 2f; mix = min(1f, mix + dt / turn)
            // Fifteen times a second is already smooth for light this soft.
            if (ns - painted < 66_000_000L && painted != 0L) continue
            painted = ns; for (i in 0 until 4) now[i] = ColorUtils.blendARGB(from[i], to[i], mix); flow.fill(clock[0], now); bitmap.setPixels(flow.px, 0, Flow.W, 0, 0, Flow.W, Flow.H); drawn++
            if (goal == 0f && clock[1] == 0f && mix >= 1f) break
        }
    }
    Box(modifier.drawBehind { drawn; val a = alpha(); if (a <= 0f) return@drawBehind
        // A little past the edges: the outermost pixels of a stretched picture are flat.
        val px = size.width / Flow.W; val py = size.height / Flow.H
        drawImage(image, dstOffset = IntOffset(-px.roundToInt(), -py.roundToInt()), dstSize = IntSize((size.width + 2 * px).roundToInt(), (size.height + 2 * py).roundToInt()), alpha = a, filterQuality = FilterQuality.Low)
        drawRect(Brush.verticalGradient(0f to Color(0x96000000), .3f to Color(0x46000000), .6f to Color(0x14000000), .9f to Color.Transparent), alpha = a) })
}
