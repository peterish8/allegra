package com.peterish8.luvlyrics.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** What the button behind a row does. [says] is its whole name, for TalkBack. */
class Away(val says: String, val run: () -> Unit)

/** How a row follows the finger, and what letting go means. In dp: left is less than nothing. */
internal object Sweep {
    const val BUTTON = 92f; const val QUEUE = 72f
    /** Past what a side needs, the row comes along with less and less. A side with nothing behind it hardly gives. */
    fun follow(at: Float, by: Float, away: Boolean): Float { val to = at + by; val far = if (to < 0) QUEUE else if (away) BUTTON else 0f; return if (kotlin.math.abs(to) <= far) to else at + by * .3f }
    fun queues(at: Float) = at <= -QUEUE
    /** Half of the button in sight, or a flick that way, leaves it open. A flick back always closes it. */
    fun opens(at: Float, speed: Float, away: Boolean) = away && at > 0 && speed > -300 && (at > BUTTON / 2 || speed > 700)
}

/**
 * A row that can be drawn aside. To the left it goes into the queue; to the right it uncovers the button that takes it out of this
 * list, which still has to be touched, so no song goes by a slip of the finger. [open] is the one row of the page that shows its
 * button. Everything here can also be done from the row's own menu.
 */
@Composable fun Swept(id: String, open: MutableState<String?>, modifier: Modifier, away: Away?, queue: (() -> Unit)?, row: @Composable () -> Unit) {
    val run = rememberCoroutineScope(); val moves = LocalMoves.current; val d = LocalDensity.current; val view = LocalView.current; val x = remember { Animatable(0f) }
    val out by rememberUpdatedState(away); val add by rememberUpdatedState(queue); val aside by remember { derivedStateOf { x.value != 0f } }; val caught by remember { derivedStateOf { Sweep.queues(x.value) } }; val shown = open.value == id
    LaunchedEffect(shown) { if (!shown && x.value > 0f) x.animateTo(0f, moves.settle()) }
    LaunchedEffect(caught) { if (caught) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
    val drag = rememberDraggableState { px -> val by = px / d.density; run.follow { val to = Sweep.follow(x.value, by, out != null); x.snapTo(if (add == null) to.coerceAtLeast(0f) else to) } }
    Box(modifier.fillMaxWidth().draggable(drag, Orientation.Horizontal, onDragStarted = { if (open.value != id) open.value = null }, onDragStopped = { v ->
        val at = x.value; val stays = Sweep.opens(at, v / d.density, out != null); if (Sweep.queues(at)) add?.invoke()
        open.value = if (stays) id else if (open.value == id) null else open.value
        launch { x.animateTo(if (stays) Sweep.BUTTON else 0f, moves.settle(), v / d.density) } })) {
        // Nothing of this is built for a row that lies still.
        if (aside) Box(Modifier.matchParentSize()) {
            if (away != null) Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(Sweep.BUTTON.dp).padding(start = 12.dp, end = 4.dp, top = 5.dp, bottom = 5.dp).graphicsLayer { val k = (x.value / Sweep.BUTTON).coerceIn(0f, 1f); alpha = k; scaleX = .8f + .2f * k; scaleY = scaleX }
                .press(away.says, RoundedCornerShape(Bend.small), give = .94f) { open.value = null; away.run() }.background(Ink.danger.copy(alpha = .20f)), Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) { Icon(Glyph.trash, 20.dp, Ink.danger); Say("Remove", type(12, androidx.compose.ui.text.font.FontWeight.SemiBold, Ink.danger)) } }
            Column(Modifier.align(Alignment.CenterEnd).width(Sweep.QUEUE.dp).clearAndSetSemantics { }.graphicsLayer { val k = (-x.value / Sweep.QUEUE).coerceIn(0f, 1f); alpha = k; scaleX = .8f + .2f * k; scaleY = scaleX }, Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
                Icon(Glyph.queue, 20.dp, if (caught) Ink.text else Ink.soft); Say("Queue", type(12, androidx.compose.ui.text.font.FontWeight.SemiBold, if (caught) Ink.text else Ink.soft)) }
        }
        Box(Modifier.graphicsLayer { translationX = x.value * density }) { row()
            // While its button shows, a touch on the row puts it back and does not play it.
            if (shown) Box(Modifier.matchParentSize().pointerInput(Unit) { detectTapGestures { open.value = null } }) }
    }
}
