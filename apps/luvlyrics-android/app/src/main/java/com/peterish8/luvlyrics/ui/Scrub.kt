package com.peterish8.luvlyrics.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.clock
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A finger on the song's time. [at] is the part of the song it is over, below 0 when nobody touches it. The sound follows when it lifts. */
@Stable class Scrub { var at by mutableFloatStateOf(-1f); internal set
    /** How much of the magnifying is there, for everything that makes room for it. */
    val up = Animatable(0f)
    /** One finger's width of movement is this much slower than the bar itself. */
    internal var pace by mutableIntStateOf(1); val on get() = at >= 0f }

object ScrubMath {
    /** Away from the bar the finger moves the time more slowly, for one exact second in a long song. [away] is in dp. */
    fun pace(away: Float) = if (away < 56f) 1 else if (away < 130f) 2 else 4
    /** How thick the bar is at [x], when it is [base] at rest, swells by [bulge] at [on] and is [wide] long. Its ends are round. */
    fun half(x: Float, on: Float, wide: Float, base: Float, bulge: Float, spread: Float): Float { val d = (x - on) / spread; val h = base / 2 + bulge * exp(-d * d); val r = base / 2; val end = minOf(x, wide - x); return if (end >= r) h else h * sqrt((1 - ((r - end) / r).let { it * it }).coerceAtLeast(0f)) }
}
private enum class Began { Tap, Drag, Still, Not }
/** What a finger that landed on a bar turns out to want. Up and down belongs to whatever the bar lies on. */
private suspend fun AwaitPointerEventScope.begins(id: PointerId, from: Offset, still: Boolean): Began { val slop = viewConfiguration.touchSlop
    suspend fun AwaitPointerEventScope.look(): Began { while (true) { val c = awaitPointerEvent().changes.firstOrNull { it.id == id } ?: return Began.Not; if (c.isConsumed) return Began.Not; if (!c.pressed) return Began.Tap
        val d = c.position - from; if (abs(d.x) > slop && abs(d.x) > abs(d.y)) { c.consume(); return Began.Drag }; if (abs(d.y) > slop) return Began.Not } }
    return if (still) withTimeoutOrNull(170) { look() } ?: Began.Still else look() }

/** Follows the finger along the bar. [starts] says whether a touch there is meant for the bar at all, [still] whether resting on it is enough, [tap] whether a tap jumps. */
fun Modifier.scrubs(s: Scrub, key: Any?, inset: Float = 0f, still: Boolean = true, tap: Boolean = true, starts: AwaitPointerEventScope.(Offset) -> Boolean = { true }, seek: (Float) -> Unit) = pointerInput(s, key) {
    try { awaitEachGesture { val first = awaitFirstDown(requireUnconsumed = false); if (!starts(first.position)) return@awaitEachGesture; val wide = (size.width - 2 * inset).coerceAtLeast(1f); fun part(x: Float) = ((x - inset) / wide).coerceIn(0f, 1f)
        when (begins(first.id, first.position, still)) { Began.Not -> return@awaitEachGesture; Began.Tap -> { if (tap) seek(part(first.position.x)); return@awaitEachGesture }; else -> Unit }
        s.at = part(first.position.x); s.pace = 1; var x = first.position.x; var kept = false
        while (true) { val c = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break; if (c.isConsumed) break
            s.pace = ScrubMath.pace(abs(c.position.y - first.position.y) / density); s.at = (s.at + (c.position.x - x) / wide / s.pace).coerceIn(0f, 1f); x = c.position.x; c.consume(); if (!c.pressed) { kept = true; break } }
        if (kept) seek(s.at); s.at = -1f } } finally { s.at = -1f } }

/** The song's time. Under a finger the bar swells, and over it stand the second and the words sung there. */
@Composable fun Seek(s: Song, scrub: Scrub, modifier: Modifier, aside: () -> Float = { 0f }) {
    val app = LocalApp.current; val p = app.player; val moves = LocalMoves.current; val view = LocalView.current; val length = p.length().coerceAtLeast(1f); val path = remember { Path() }
    // Until the player has jumped, the place that was chosen stands; the old one would flash up.
    var sent by remember(s.ref) { mutableFloatStateOf(-1f) }; LaunchedEffect(sent) { if (sent >= 0f) { withTimeoutOrNull(700) { snapshotFlow { p.beat; p.position() }.first { abs(it - sent) < 1.5f } }; sent = -1f } }
    fun now(): Float { p.beat; return if (scrub.on) scrub.at * length else if (sent >= 0f) sent else p.position() }
    fun go(to: Float) { sent = to; p.seek(to) }
    LaunchedEffect(scrub.on) { if (scrub.on) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); scrub.up.animateTo(if (scrub.on) 1f else 0f, if (scrub.on) moves.settle() else moves.release()) }
    val words = app.words.lyrics?.takeIf { app.words.of == s.ref && it.synced }; val shift = app.words.shift + app.settings.lyricsDelay
    Box(modifier) {
        Column(Modifier.fillMaxWidth().scrubs(scrub, s.ref) { go(it * length) }) {
            Box(Modifier.fillMaxWidth().height(28.dp).semantics { contentDescription = "Position"; val at = now(); stateDescription = "${clock(at.roundToInt())} of ${clock(length.roundToInt())}"; progressBarRangeInfo = ProgressBarRangeInfo(at.coerceIn(0f, length), 0f..length); customActions = listOf(CustomAccessibilityAction("Forward 10 seconds") { p.seek((now() + 10).coerceAtMost(length)); true }, CustomAccessibilityAction("Back 10 seconds") { p.seek((now() - 10).coerceAtLeast(0f)); true }); setProgress { p.seek(it.coerceIn(0f, length)); true } }
                .drawBehind { bar(path, (now() / length).coerceIn(0f, 1f), (p.buffered() / length).coerceIn(0f, 1f), 10.dp.toPx(), scrub.up.value, scrub.at) })
            Row(Modifier.fillMaxWidth().height(20.dp).padding(start = 4.dp, end = 4.dp, top = 2.dp).clearAndSetSemantics { }, Arrangement.SpaceBetween) { val t = type(13, FontWeight.SemiBold, Color.White.copy(alpha = .86f))
                Digits(clock(now().roundToInt()), t); Digits(clock(length.roundToInt()), t) }
        }
        val seen by remember { derivedStateOf { scrub.up.value > .001f } }
        // It stands over the bar without taking room, where the title was.
        if (seen) Box(Modifier.fillMaxWidth().layout { m, c -> val x = m.measure(c.copy(minHeight = 0)); layout(x.width, 0) { x.place(0, -x.height - 2.dp.roundToPx()) } }.graphicsLayer { alpha = scrub.up.value.coerceIn(0f, 1f); translationY = (1 - scrub.up.value) * 10.dp.toPx() }.clearAndSetSemantics { }) { val held = remember { mutableFloatStateOf(0f) }; if (scrub.on) held.floatValue = scrub.at
            val line = words?.let { w -> w.lines.getOrNull(w.at(held.floatValue * length + shift)) }; var last by remember { mutableIntStateOf(-2) }
            LaunchedEffect(line) { val i = words?.lines?.indexOf(line) ?: -1; if (last != -2 && scrub.on) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); last = i }
            Column { if (line != null) Passing(if (line.rest) "Music" else line.text, type(17, FontWeight.SemiBold, Color.White.copy(alpha = .92f), 24f), Modifier.fillMaxWidth().graphicsLayer { translationX = aside() }, false)
                Row(Modifier.layout { m, c -> val x = m.measure(c.copy(minWidth = 0)); layout(c.maxWidth, x.height) { x.place((held.floatValue * c.maxWidth - x.width / 2f).roundToInt().coerceIn(aside().roundToInt().coerceAtMost((c.maxWidth - x.width).coerceAtLeast(0)), (c.maxWidth - x.width).coerceAtLeast(0)), 0) } }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Digits(clock((held.floatValue * length).roundToInt()), type(30, FontWeight.Bold, Color.White, 36f)); if (scrub.pace > 1) Say(if (scrub.pace == 2) "Half speed" else "Fine", type(13, FontWeight.SemiBold, Color.White.copy(alpha = .86f))) } } }
    }
}

/** The bar: how much is played, how much has arrived, and [swell] of a lens at [on]. */
fun DrawScope.bar(path: Path, played: Float, arrived: Float, base: Float, swell: Float, on: Float) { val mid = size.height / 2; val thick = base * (1 + .35f * swell); path.rewind()
    val at = (if (on >= 0f) on else played) * size.width; val bulge = 7.dp.toPx() * swell; val spread = 40.dp.toPx(); fun half(x: Float) = ScrubMath.half(x, at, size.width, thick, bulge, spread)
    // At rest four corners are enough; a lens needs a point every few dots.
    if (swell < .004f) path.addRoundRect(androidx.compose.ui.geometry.RoundRect(androidx.compose.ui.geometry.Rect(Offset(0f, mid - thick / 2), Size(size.width, thick)), androidx.compose.ui.geometry.CornerRadius(thick / 2)))
    else { val r = thick / 2; val xs = FloatArray(77) { i -> if (i < 8) r * i / 8f else if (i > 68) size.width - r * (76 - i) / 8f else r + (size.width - thick) * (i - 8) / 60f }
        path.moveTo(0f, mid); for (x in xs) path.lineTo(x, mid - half(x)); for (i in xs.indices.reversed()) path.lineTo(xs[i], mid + half(xs[i])); path.close() }
    drawPath(path, Color.White.copy(alpha = .24f)); drawContext.canvas.save(); drawContext.canvas.clipPath(path); val top = 0f
    drawRect(Color.White.copy(alpha = .12f), Offset(0f, top), Size(size.width * arrived, size.height)); drawRect(Color.White.copy(alpha = .80f + .2f * swell.coerceIn(0f, 1f)), Offset(0f, top), Size(size.width * played, size.height)); drawContext.canvas.restore() }
