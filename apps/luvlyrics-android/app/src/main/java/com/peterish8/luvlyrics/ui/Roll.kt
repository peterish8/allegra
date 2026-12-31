package com.peterish8.luvlyrics.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/*
 * Words that change and words that do not fit. A name too long for its place fades out at the edge and passes by once, slowly;
 * another song's name rolls into the place of the last one; a time keeps its figures in columns and turns only those that change.
 */

/** One line of any length. With less motion it only fades at the edge. [move] is false while it is out of sight. */
@Composable fun Passing(text: String, style: TextStyle, modifier: Modifier = Modifier, move: Boolean = true) {
    val calm = LocalMoves.current.calm; val gone = remember(text) { Animatable(0f) }; var over by remember { mutableFloatStateOf(0f) }; val speed = with(LocalDensity.current) { 30.dp.toPx() } / 1000f
    LaunchedEffect(text, move, calm, over) { if (!move || calm || over < 2f) { gone.snapTo(0f); return@LaunchedEffect }
        // Its place changed while it was passing by: it goes back to its first letter first.
        if (gone.value > 0f) gone.animateTo(0f, tween(420, easing = Standard)); delay(1_800); gone.animateTo(over, tween((over / speed).roundToInt().coerceAtLeast(900), easing = Standard)); delay(1_300); gone.animateTo(0f, tween(900, easing = Morph)) }
    Box(modifier.graphicsLayer { compositingStrategy = if (over > 0f) CompositingStrategy.Offscreen else CompositingStrategy.Auto }.drawWithContent { drawContent(); if (over <= 0f) return@drawWithContent
        // Each edge fades by as much as there is behind it, so the first and the last letter are whole.
        val soft = 28.dp.toPx().coerceAtMost(size.width / 3); val at = gone.value.coerceIn(0f, over); val left = (at / soft).coerceIn(0f, 1f); val right = ((over - at) / soft).coerceIn(0f, 1f)
        drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = 1 - left), Color.Black), endX = soft), size = Size(soft, size.height), blendMode = BlendMode.DstIn)
        drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Black.copy(alpha = 1 - right)), size.width - soft, size.width), Offset(size.width - soft, 0f), Size(soft, size.height), blendMode = BlendMode.DstIn) }) {
        BasicText(text, Modifier.layout { m, c -> val x = m.measure(c.copy(minWidth = 0, maxWidth = androidx.compose.ui.unit.Constraints.Infinity)); val w = x.width.coerceAtMost(c.maxWidth); over = (x.width - w).toFloat(); layout(w, x.height) { x.placeWithLayer(0, 0) { translationX = -gone.value.coerceIn(0f, over) } } }, style, maxLines = 1, softWrap = false)
    }
}

/** What stands here belongs to [of]. Another one rolls up into its place while the last one leaves over it. */
@Composable fun <T> Rolls(of: T, modifier: Modifier = Modifier, at: Alignment = Alignment.CenterStart, content: @Composable (T) -> Unit) { val moves = LocalMoves.current
    AnimatedContent(of, modifier, { val inn = fadeIn(moves.arrive()); val out = fadeOut(moves.leave()); (if (moves.calm) inn togetherWith out else (inn + slideInVertically(moves.settle()) { it / 2 }) togetherWith (out + slideOutVertically(moves.settle()) { -it / 2 })).using(SizeTransform(false) { _, _ -> androidx.compose.animation.core.snap() }) }, at, "rolls") { content(it) } }

/** A time. Every figure has a column as wide as the widest one, so nothing beside it moves, and only a figure that changes turns. */
@Composable fun Digits(text: String, style: TextStyle, modifier: Modifier = Modifier) {
    val measure = rememberTextMeasurer(24); val moves = LocalMoves.current; val d = LocalDensity.current; val cut = remember(style.copy(color = Color.Unspecified), d) { HashMap<Char, TextLayoutResult>() }
    fun of(c: Char) = cut.getOrPut(c) { measure.measure("$c", style, density = d) }
    val column = remember(cut) { ('0'..'9').maxOf { of(it).size.width } }; fun wide(c: Char) = if (c.isDigit()) column else of(c).size.width
    var was by remember { mutableStateOf(text) }; var now by remember { mutableStateOf(text) }; val turn = remember { Animatable(1f) }; val last = remember { longArrayOf(0L) }
    LaunchedEffect(text) { if (text == now) return@LaunchedEffect; val t = android.os.SystemClock.uptimeMillis(); val quick = t - last[0] < 400; last[0] = t; was = now; now = text
        // Under a moving finger the time runs; it does not roll.
        if (quick || moves.calm) turn.snapTo(1f) else { turn.snapTo(0f); turn.animateTo(1f, moves.settle()) } }
    Box(modifier.semantics { contentDescription = text }.layout { m, c -> val x = m.measure(c.copy(minWidth = 0, minHeight = 0)); val w = now.sumOf(::wide); layout(w, of('0').size.height) { x.place(0, 0) } }.drawBehind { val k = turn.value; var x = 0f; val same = was.length == now.length
        for ((i, c) in now.withIndex()) { val g = of(c); val room = wide(c); val old = if (same) was[i] else null
            fun put(l: TextLayoutResult, a: Float, by: Float) { if (a > 0f) drawText(l, style.color, Offset(x + (room - l.size.width) / 2f, by), a * style.color.alpha) }
            if (old == null || old == c || k >= 1f) put(g, 1f, 0f) else { val r = size.height * .45f; put(of(old), (1 - k * 1.6f).coerceIn(0f, 1f), -r * k); put(g, ((k - .2f) / .8f).coerceIn(0f, 1f), r * (1 - k)) }
            x += room } })
}
