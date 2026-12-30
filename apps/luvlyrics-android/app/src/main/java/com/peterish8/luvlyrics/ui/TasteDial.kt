package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Song
import kotlin.math.roundToInt

private val HOW = listOf("Only favourites", "Mostly favourites", "Half and half", "Mostly new")
internal fun how(v: Float) = HOW[if (v < .1f) 0 else if (v < .4f) 1 else if (v < .7f) 2 else 3]
/** Where the knob rests for a value: on the mark of the word that names it, however the value was chosen. */
internal fun resting(v: Float) = HOW.indexOf(how(v)) / 3f
/** The nearest of the four marks on the track. Each has a word of its own. */
internal fun notch(v: Float) =(v.coerceIn(0f, 1f) * 3).roundToInt() / 3f

/**
 * How new the suggestions are. Two piles of real covers, the favourites on the left and new songs on the right, share the width as
 * the knob moves: whichever gets more room is what will be heard more. One track, four marks, and the word for it large.
 */
@Composable internal fun Taste(app: App) {
    val s = app.settings; val moves = LocalMoves.current; var held by remember { mutableFloatStateOf(-1f) }; val now = if (held >= 0) notch(held) else s.adventure
    val at = animateFloatAsState(if (held >= 0) held else resting(s.adventure),if (held >= 0) snap() else moves.settle(), label = "at"); val touch = remember { MutableInteractionSource() }; val focused by touch.collectIsFocusedAsState()
    val liked = app.library.liked.orEmpty()
    val old = remember(liked, app.library.recent) { (liked + app.library.recent).distinctBy { it.artwork }.take(4) }
    val fresh = remember(liked, app.discover.forYou, app.discover.trending) { val kept = liked.mapTo(HashSet()) { it.ref }; (app.discover.forYou + app.discover.trending).filter { it.ref !in kept }.distinctBy { it.artwork }.take(4) }
    val shape = RoundedCornerShape(Bend.card)
    fun pick(x: Float, w: Int, pad: Float) = ((x - pad) / (w - 2 * pad)).coerceIn(0f, 1f)
    Column(Modifier.padding(horizontal = Gap.gutter, vertical = 6.dp).fillMaxWidth().clip(shape).background(Ink.card).rim(Bend.card).ring(focused, shape)
        .slides("How new your suggestions are", now, how(now), 3, touch) { s.adventure(notch(it)) }
        .pointerInput(Unit) { detectTapGestures { s.adventure(notch(pick(it.x, size.width, 18.dp.toPx()))) } }
        .pointerInput(Unit) { detectHorizontalDragGestures({ held = pick(it.x, size.width, 18.dp.toPx()) }, { if (held >= 0) s.adventure(notch(held)); held = -1f }, { held = -1f }) { c, _ -> held = pick(c.position.x, size.width, 18.dp.toPx()) } }
        .padding(horizontal = 18.dp, vertical = 16.dp)) {
        Say("How new your suggestions are", Type.meta, lines = 3)
        Roll(how(now), type(24, FontWeight.Bold, line = 30f), Modifier.padding(top = 2.dp))
        BoxWithConstraints(Modifier.padding(top = 14.dp).fillMaxWidth().height(60.dp).clearAndSetSemantics { }) {
            val wide = constraints.maxWidth.toFloat()
            Pile(old, false) { wide * (.8f - .6f * at.value) }
            Box(Modifier.align(Alignment.TopEnd)) { Pile(fresh, true) { wide * (.2f + .6f * at.value) } }
        }
        Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(32.dp).drawBehind { val r = 10.dp.toPx(); val y = size.height / 2; val way = size.width - 2 * r
            drawLine(Color.White.copy(alpha = .16f), Offset(r, y), Offset(size.width - r, y), 2.dp.toPx(), StrokeCap.Round)
            for (i in 0..3) drawCircle(Ink.faint, 3.5.dp.toPx(), Offset(r + way * i / 3, y))
            drawCircle(Ink.text, r, Offset(r + way * at.value.coerceIn(0f, 1f), y)) })
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Say("Favourites", Type.meta, Modifier.weight(1f)); Say("New songs", Type.meta.copy(textAlign = TextAlign.End), Modifier.weight(1f)) }
    }
}

/** Up to four covers leaning on one another, spread over as much of the width as [room] gives them. A crowded pile is dimmer. */
@Composable private fun Pile(songs: List<Song>, fromEnd: Boolean, room: () -> Float) {
    val shown: List<Song?> = songs.ifEmpty { listOf(null, null) }
    Box(contentAlignment = if (fromEnd) Alignment.TopEnd else Alignment.TopStart) {
        for (i in shown.indices.reversed()) Cover(shown[i]?.art(150).orEmpty(), 56.dp, Modifier.graphicsLayer {
            val share = room(); val step = ((share - size.width - 6.dp.toPx()) / 3).coerceIn(5.dp.toPx(), size.width * .72f)
            translationX = (if (fromEnd) -1 else 1) * i * step; alpha = (.4f + share / (size.width * 4)).coerceAtMost(1f) }, 10.dp)
    }
}
