package com.peterish8.luvlyrics.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Velocity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop

/** A page pulled down past its top. It comes along with less and less, and past the mark, [far] times .62, it is [caught]. */
class Pull(private val far: Float, private val run: CoroutineScope, private val asked: () -> Unit) : NestedScrollConnection {
    val by = Animatable(0f)
    val caught by derivedStateOf { by.value > far * .62f }
    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset { val at = by.value; if (available.y >= 0 || at <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero; val back = available.y.coerceAtLeast(-at); run.follow { by.snapTo(at + back) }; return Offset(0f, back) }
    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset { if (source != NestedScrollSource.UserInput || available.y <= 0) return Offset.Zero; val at = by.value; run.follow { by.snapTo(at + available.y * .55f / (1 + at / far)) }; return Offset(0f, available.y) }
    override suspend fun onPreFling(available: Velocity): Velocity { if (by.value <= 0f) return Velocity.Zero; if (caught) asked(); return available }
}

/** The pull of [list]. Whenever no finger draws the page it goes back, so no touch on the way can leave it hanging. */
@Composable fun rememberPull(list: ScrollableState, far: Float, held: () -> Unit = {}, asked: () -> Unit): Pull {
    val more by rememberUpdatedState(held)
    val run = rememberCoroutineScope(); val moves = LocalMoves.current; val view = LocalView.current; val go by rememberUpdatedState(asked); val pull = remember(far) { Pull(far, run) { go() } }
    LaunchedEffect(pull) { snapshotFlow { pull.caught }.drop(1).collect { if (it) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } }
    // Kept past the mark for one second more, there is something else behind the page.
    LaunchedEffect(pull) { snapshotFlow { pull.caught }.collectLatest { if (it) { kotlinx.coroutines.delay(1_000); view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); more() } } }
    // Leaving the page lets go of the pull, so the wait above never runs out somewhere else.
    OnLeave { pull.by.snapTo(0f) }
    LaunchedEffect(pull, list, moves) { snapshotFlow { list.isScrollInProgress }.collectLatest { if (!it && pull.by.value > 0f) pull.by.animateTo(0f, moves.release()) } }
    return pull
}
