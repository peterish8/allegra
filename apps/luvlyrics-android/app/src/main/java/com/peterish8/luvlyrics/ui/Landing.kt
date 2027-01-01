package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * A song that was chosen from a row of covers comes in. Its cover jumps out of the row, takes the place of the big one with a
 * bounce and lights up all round, while the song before it falls back. So it is plain which song plays now, and what it replaced.
 */
@Stable class Landing {
    /** The cover on its way, null when nothing lands. The one it replaces stays [old] until it is out of sight. */
    var art by mutableStateOf<Art?>(null); private set
    var old: Art? = null; private set
    private var from = Rect.Zero; private var calm = false; private var job: Job? = null
    private val way = Animatable(1f); private val lit = Animatable(1f)

    /** [there] says that the player itself shows the new cover, which then takes over. [touch] is felt when it lands. */
    fun start(run: CoroutineScope, new: Art, before: Art?, at: Rect, calm: Boolean, there: () -> Boolean, touch: () -> Unit) { job?.cancel(); art = new; old = before; from = at; this.calm = calm
        job = run.launch { way.snapTo(0f); lit.snapTo(0f)
            try { coroutineScope { launch { way.animateTo(1f, if (calm) tween(220) else spring(.58f, 230f)) }
                snapshotFlow { way.value > LANDS }.first { it }; touch(); lit.animateTo(1f, tween(if (calm) 700 else 1_150, easing = LinearEasing)) }
                withTimeoutOrNull(6_000) { snapshotFlow { there() }.first { it } } }
            finally { if (art === new) { art = null; old = null } } } }
    fun stop() { job?.cancel(); art = null; old = null }

    /** The cover before, under everything: it steps back, sinks a little and goes. */
    fun DrawScope.leaves(at: Rect, corner: Float, melt: Float, words: Float) { val a = old ?: return; val k = way.value.coerceIn(0f, 1f); if (calm) { cover(a, at, corner, melt, 1 - k, words); return }
        cover(a, scaled(at, 1 - .16f * k).translate(0f, at.height * .05f * k), corner, melt, (1 - k * 1.25f).coerceIn(0f, 1f), words) }
    /** The new cover on its way to [at], and its light once it is there. [now] is the sharper picture as soon as there is one. */
    fun DrawScope.lands(now: Art?, at: Rect, corner: Float, melt: Float, words: Float, lean: Float) { val a = now?.takeIf { it.url == art?.url } ?: art ?: return; val k = way.value; val in01 = k.coerceIn(0f, 1f)
        val r = if (calm) at else place(from, at, k); val c = if (calm) corner else lerp(minOf(18.dp.toPx(), r.width / 2), corner, in01)
        // Its shadow shows that it is above the others while it travels.
        if (!calm && in01 < 1f) { val s = sin(PI.toFloat() * in01); for (n in 1..8) { val g = n * 3.dp.toPx(); drawRoundRect(Color.Black, Offset(r.left - g, r.top - g * .4f), Size(r.width + 2 * g, r.height + 2 * g), CornerRadius(c + g), alpha = .07f * s) } }
        cover(a, r, c, melt * in01 * in01, if (calm) in01 else 1f, words, lerp(1f, lean, in01)); glow(a.tones, r, c, melt) }

    private fun DrawScope.glow(tones: Tones, at: Rect, corner: Float, melt: Float) { val t = lit.value; if (t <= 0f || t >= 1f) return; val on = shine(t); val tint = lerp(Color(tones.light), Color.White, .22f)
        // The first breath of it runs over the whole picture.
        if (t < .3f) drawRoundRect(Color.White, at.topLeft, at.size, CornerRadius(corner), alpha = .20f * (1 - t / .3f).pow(2) * (1 - melt * .5f))
        val head = if (calm) null else Standard.transform((t * 1.35f).coerceAtMost(1f)) * 460f; val around = Brush.sweepGradient(List(37) { tint.copy(alpha = bright(it * 10f, head)) }, at.center)
        // A cover that melts into the room has no lower edge, so its light melts with it.
        if (melt > 0f) drawIntoCanvas { it.saveLayer(at.inflate(40.dp.toPx()), Paint()) }
        val out = (1 - melt) * t * 12.dp.toPx(); for (i in 9 downTo 0) { val far = i / 9f; val near = (1 - far) * (1 - far); drawRoundRect(around, Offset(at.left - out, at.top - out), Size(at.width + 2 * out, at.height + 2 * out), CornerRadius(corner + out), style = Stroke((2.5f + far * far * 44).dp.toPx()), alpha = (.06f + .62f * near) * on, blendMode = BlendMode.Plus) }
        if (melt > 0f) { drawRect(melting(at.top, at.bottom, melt), blendMode = BlendMode.DstIn); drawIntoCanvas { it.restore() } } }

    companion object {
        /** So far on its way, it has arrived: from here on it only bounces. */
        const val LANDS = .9f
        private fun scaled(r: Rect, k: Float) = Rect(r.center - Offset(r.width * k / 2, r.height * k / 2), Size(r.width * k, r.height * k))
        /** Where the cover is at [k], which runs past 1 while it bounces. It leaps up on its way. Swinging back it stops at its place, so one that fills the player never shows a strip beside it. */
        fun place(from: Rect, to: Rect, k: Float): Rect { if (k > .98f) return scaled(to, 1 + (k - 1).coerceAtLeast(0f) * .55f); val x = k.coerceAtLeast(0f); return StageMath.mix(from, to, x).translate(0f, -sin(PI.toFloat() * x) * to.height * .10f) }
        /** The light comes at once and leaves slowly. */
        fun shine(t: Float) = if (t <= 0f || t >= 1f) 0f else if (t < .1f) t / .1f else (1 - (t - .1f) / .9f).pow(1.6f)
        /** How bright the edge is at [angle] when the light that runs round has come to [head] degrees. It drags a tail and leaves the edge glowing. */
        fun bright(angle: Float, head: Float?): Float { if (head == null) return .8f; val behind = head - angle; val turn = if (behind < 0) return 0f else behind % 360; return (.42f + .58f * exp(-abs(turn) / 60f)).coerceIn(0f, 1f) }
    }
}
