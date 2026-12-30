package com.peterish8.luvlyrics.ui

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
