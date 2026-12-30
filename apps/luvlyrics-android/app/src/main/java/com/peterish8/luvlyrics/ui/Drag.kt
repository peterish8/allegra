package com.peterish8.luvlyrics.ui

import kotlinx.coroutines.coroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.Stable
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.animation.core.Animatable
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics

/**
 * Moves a row by whole places. [step] is told how many rows the finger has passed and answers whether anything moved; [drop]
 * runs once at the end. A screen reader gets "Move up" and "Move down" instead of the drag.
 */
fun Modifier.reorder(key: String, step: (Int) -> Boolean, drop: () -> Unit): Modifier = composed {
    val go by rememberUpdatedState(step); val end by rememberUpdatedState(drop); val view = LocalView.current
    semantics { contentDescription = "Move"; customActions = listOf(CustomAccessibilityAction("Move up") { go(-1).also { end() } }, CustomAccessibilityAction("Move down") { go(1).also { end() } }) }
        .takes(key).pointerInput(key) { var past = 0f; val row = Gap.row.toPx()
            detectDragGesturesAfterLongPress({ past = 0f; view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) }, { end() }, { end() }) { c, by -> c.consume(); past += by.y
                while (past > row / 2) { past -= row; if (go(1)) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) else break }
                while (past < -row / 2) { past += row; if (go(-1)) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) else break } } }
}

/** A finger that lands here is this handle's: the row under it must not take the hold for its own and open its menu. */
fun Modifier.takes(key: String) = pointerInput(key) { awaitEachGesture { awaitFirstDown(false).consume() } }

/**
 * Puts a finger's movement into an animation at once and in order. Started a moment later instead, the last movement could land
 * after the finger was lifted and stop the animation that finishes the gesture, half-way.
 */
fun CoroutineScope.follow(move: suspend () -> Unit) { launch(start = CoroutineStart.UNDISPATCHED) { move() } }

/**
 * A row in the listener's hand. The list itself stands still: the row goes with the finger, the ones it passes step aside by its
 * height, and only once it lies in its new place does the list really change, in the same frame, so nothing can be seen of it.
 */
@Stable class Haul(private val list: LazyListState) {
    var held by mutableStateOf<Any?>(null); private set
    /** Grows with every row that was put down. What a row had stepped aside is forgotten then. */
    var laid by mutableIntStateOf(0); private set
    /** The list changes under a row that is being put down, and must not animate it a second time. */
    var still by mutableStateOf(false); private set
    private var landing = false
    val up = Animatable(0f); private var top by mutableFloatStateOf(0f); private var from by mutableIntStateOf(-1); private var to by mutableIntStateOf(-1); internal var tall by mutableIntStateOf(0); private set
    /** The number of a heading among the rows. A row cannot lie right under it: that place and the one above it are the same one in the list. */
    var wall = -1
    private fun slot() = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == held }

    fun take(key: Any): Boolean { if (held != null) return false; held = key; val s = slot() ?: run { held = null; return false }; from = s.index; to = s.index; tall = s.size; top = s.offset.toFloat(); return true }
    /** [may] says which places are allowed, by their number in the list. True when the row passed another one. */
    fun by(dy: Float, may: IntRange): Boolean { if (landing) return false; top += dy; return look(may) }
    private fun look(may: IntRange): Boolean { val was = to; to = HaulMath.place(top, tall, from, to, list.layoutInfo.visibleItemsInfo.map { HaulMath.Slot(it.index, it.offset, it.size) }).coerceIn(may).let { HaulMath.wall(it, from, wall) }; return to != was }
    /** Near an edge the list moves under the row, faster the nearer it is. */
    suspend fun roam(may: IntRange, passed: () -> Unit) { while (held != null && !landing) { withFrameNanos { }; val i = list.layoutInfo; val v = HaulMath.push(top, tall, i.viewportStartOffset, i.viewportEndOffset); if (v != 0f) { list.scroll { scrollBy(v) }; if (look(may)) passed() } } }
    /** How far the row [key], number [i], is drawn from its own place. */
    fun aside(i: Int, key: Any): Float = when { held == null || key == held -> 0f; i in from + 1..to -> -tall.toFloat(); i in to until from -> tall.toFloat(); else -> 0f }
    fun offset(): Float = slot()?.let { top - it.offset } ?: 0f
    /** Glides to its place and tells [put] where that is, as a number in the list. */
    suspend fun drop(moves: Moves, put: (Int) -> Unit) { if (held == null || landing) return; landing = true; withFrameNanos { }
        val vis = list.layoutInfo.visibleItemsInfo; val at = vis.firstOrNull { it.index == to }; val goal = if (at == null) top else if (to > from) at.offset + at.size - tall.toFloat() else at.offset.toFloat()
        coroutineScope { launch { up.animateTo(0f, moves.settle()) }; val glide = Animatable(top); glide.animateTo(goal, moves.settle()) { top = value } }
        // The rows on show stay where they are drawn. Left alone the list would follow the row it had on top, which may be this one.
        still = true; if (to != from) { list.requestScrollToItem(list.firstVisibleItemIndex, list.firstVisibleItemScrollOffset); put(to) }; laid++; held = null; from = -1; to = -1; landing = false; repeat(2) { withFrameNanos { } }; still = false }
    fun cancel() { held = null; from = -1; to = -1; laid++ }
}

object HaulMath {
    class Slot(val index: Int, val top: Int, val size: Int)
    /** Where a row that was number [from] would lie now that its top is at [top]: it takes a neighbour's place once it covers half of it. */
    fun place(top: Float, tall: Int, from: Int, now: Int, rows: List<Slot>): Int { val foot = top + tall; val below = rows.lastOrNull { it.index > from && foot > it.top + it.size / 2f }?.index; val above = rows.firstOrNull { it.index < from && top < it.top + it.size / 2f }?.index; return below ?: above ?: if (rows.any { it.index == from }) from else now }
    /** A heading is only passed together with the row under it. */
    fun wall(to: Int, from: Int, wall: Int) = if (to == wall && from < wall) wall - 1 else to
    /** How fast the list should move, in pixels a frame. */
    fun push(top: Float, tall: Int, start: Int, end: Int): Float { val zone = tall * .8f; val over = top + tall - (end - zone); val under = start + zone - top; return if (over > 0) (over / zone).coerceAtMost(1.6f) * tall * .10f else if (under > 0) -(under / zone).coerceAtMost(1.6f) * tall * .10f else 0f }
}
