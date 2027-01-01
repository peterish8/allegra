package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.sin

/**
 * The one light of the app: the colours of the song that is on. The top of a page, the chosen filter and the mini player all
 * read this one, so when the song changes they change together, as one breath: the light sinks, turns and comes up a little
 * brighter before it rests. Paused music turns it down. Read it while drawing, never in composition; at rest it costs nothing.
 */
@Stable class RoomLight(kept: Glow.Light?) {
    private var from by mutableStateOf<Glow.Light?>(null); private var to by mutableStateOf(kept); private val k = Animatable(1f); private val level = Animatable(0f)
    /** The colours at this moment, or null when nothing has lit the room yet. */
    val now: Glow.Light? get() { val a = from ?: to ?: return null; val b = to ?: a; val x = LightMath.turned(k.value); return if (x >= 1f) b else if (x <= 0f) a else Glow.Light(lerp(a.main, b.main, x), lerp(a.other, b.other, x)) }
    /** The colour alone, a quiet grey when there is none. */
    val main: Color get() = now?.main ?: Color(0xFF9A9A9A)
    /** How strong it is: about 1 with music on, less when paused, 0 before the first song. */
    val power: Float get() { val x = k.value; val there = LightMath.mix(if (from == null && x < 1f) 0f else 1f, if (to == null) 0f else 1f, x); return there * LightMath.breath(x) * level.value }
    /** The breath without the level: for small things that stay lit while the music rests. */
    val breath: Float get() = LightMath.breath(k.value)

    /** Turns to the colours of the next song. It starts from whatever is lit now, so quick skips never jump. */
    suspend fun turn(l: Glow.Light?, calm: Boolean, ms: Int = TURN) { if (l == to) return; from = if (power > .02f) now else null; to = l; k.snapTo(0f); if (calm) k.snapTo(1f) else k.animateTo(1f, tween(ms, easing = Standard)); from = null }
    /** The music plays or rests, and a sleep timer takes the light down with it. */
    suspend fun rest(playing: Boolean, calm: Boolean, night: Float = 0f) { level.animateTo((if (playing) 1f else .66f) * (1 - .8f * night), if (calm) spring(1f, 900f) else spring(1f, 34f)) }
    companion object { const val TURN = 1200
        /** The light of a song without a picture: a quiet white, so nothing that is drawn with light goes missing. */
        val Plain = Glow.Light(Color(0xFFA0A0A0), Color(0xFF6A6A6A)) }
}
val LocalLight = staticCompositionLocalOf { RoomLight(null) }

object LightMath {
    fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k
    private fun hump(x: Float, a: Float, b: Float): Float = if (x <= a || x >= b) 0f else sin(PI.toFloat() * (x - a) / (b - a)).let { it * it }
    /** 1 at both ends: down to just under half, then a little over 1. */
    fun breath(x: Float) = 1f - .55f * hump(x, 0f, .72f) + .14f * hump(x, .6f, 1f)
    /** The colour turns while the light is low, so two bright colours never mix into mud. */
    fun turned(x: Float): Float { val t = ((x - .16f) / .44f).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }
}
