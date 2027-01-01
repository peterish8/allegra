package com.peterish8.luvlyrics.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * One row in the hand. It lies exactly under the finger; the others make room as it passes the middle of each. Near the top or the
 * bottom the list runs on by itself, so a song can travel the whole way in one go.
 */
class Carry(val list: LazyListState) {
    /** The row that is held, or still on its way down into its place. */
    var key by mutableStateOf<String?>(null); internal set
    /** How far it is from its place now. */
    var pull by mutableFloatStateOf(0f); internal set
    internal var held by mutableStateOf(false); internal var landing: Job? = null

    private fun tall() = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.size?.toFloat() ?: 0f
    /** The finger moved by [dy]. [step] moves the row one place and says whether there was one. */
    fun by(dy: Float, step: (Int) -> Boolean) { val t = tall(); if (t <= 0f) return
        pull = slide(pull + dy, t) { n -> // The list holds on to its first row, and would jump after it if that one is moved.
            val at = list.firstVisibleItemIndex; val off = list.firstVisibleItemScrollOffset; step(n).also { if (it) list.requestScrollToItem(at, off) } } }
    companion object {
        /** What is left of [pull] once every place it reaches over is taken. Past the last place it gives only a little. */
        fun slide(pull: Float, tall: Float, step: (Int) -> Boolean): Float { var p = pull
            while (p > tall / 2) { if (!step(1)) return minOf(p, tall / 2 + (p - tall / 2) * .2f, tall * .7f); p -= tall }
            while (p < -tall / 2) { if (!step(-1)) return maxOf(p, -tall / 2 + (p + tall / 2) * .2f, -tall * .7f); p += tall }
            return p }
    }
}
@Composable fun rememberCarry(list: LazyListState): Carry = remember(list) { Carry(list) }

/** The handle. It takes the row after a short hold, so a scroll that starts on it stays a scroll. A screen reader gets "Move up" and "Move down". */
fun Modifier.handle(c: Carry, key: String, name: String, step: (Int) -> Boolean, drop: () -> Unit): Modifier = composed {
    val go by rememberUpdatedState(step); val end by rememberUpdatedState(drop); val view = LocalView.current; val run = rememberCoroutineScope(); val moves = LocalMoves.current
    fun tick(n: Int) = go(n).also { if (it) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    fun let() { c.held = false; end(); c.landing = run.launch { animate(c.pull, 0f, animationSpec = moves.release()) { v, _ -> c.pull = v }; c.key = null } }
    if (c.key == key) LaunchedEffect(c.held) { while (c.held) { withFrameNanos { }; val info = c.list.layoutInfo; val it = info.visibleItemsInfo.firstOrNull { it.key == key } ?: continue; val y = it.offset + it.size / 2 + c.pull; val zone = 110.dp.toPx(view); val low = info.viewportEndOffset - info.afterContentPadding - zone * .6f; val high = zone * 1.2f
        // Faster the nearer the edge.
        val v = if (y < high) (y - high) / zone else if (y > low) (y - low) / zone else 0f; if (v != 0f) { val went = c.list.scrollBy(v.coerceIn(-1.2f, 1.2f) * 14.dp.toPx(view)); if (went != 0f) c.by(went, ::tick) } } }
    semantics { contentDescription = "Move $name"; customActions = listOf(CustomAccessibilityAction("Move up") { go(-1).also { end() } }, CustomAccessibilityAction("Move down") { go(1).also { end() } }) }
        .takes(key).pointerInput(key) { detectDragGesturesAfterLongPress({ c.landing?.cancel(); c.pull = 0f; c.key = key; c.held = true; view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }, { let() }, { let() }) { e, by -> e.consume(); c.by(by.y, ::tick) } }
}
private fun androidx.compose.ui.unit.Dp.toPx(view: android.view.View) = value * view.resources.displayMetrics.density

/** The row itself: in the hand it rises over the others, a little larger, on its own piece of dark glass. */
@Composable fun Modifier.carried(c: Carry, key: String): Modifier { val mine = c.key == key; val k by animateFloatAsState(if (mine && c.held) 1f else 0f, LocalMoves.current.settle(), label = "lift"); if (!mine && k == 0f) return this
    return zIndex(1f).graphicsLayer { if (mine) translationY = c.pull; val s = 1 + .025f * k; scaleX = s; scaleY = s }.drawBehind { val r = CornerRadius(Bend.card.toPx()); val edge = 10.dp.toPx(); val at = Offset(edge, 0f); val room = Size(size.width - 2 * edge, size.height)
        for (n in 1..5) { val g = n * 3.dp.toPx(); drawRoundRect(Color.Black, Offset(edge - g, g * .5f), Size(room.width + 2 * g, room.height + g), CornerRadius(r.x + g), alpha = .14f * k) }
        drawRoundRect(Ink.control, at, room, r, alpha = k.coerceIn(0f, 1f)); drawRoundRect(Color.White, at, room, r, Stroke(1.dp.toPx()), alpha = .12f * k.coerceIn(0f, 1f)) } }
