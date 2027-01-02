package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import kotlin.math.PI
import kotlin.math.sin

/** The sheet covers the window, wherever its button is. */
private object Whole : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset.Zero
}

/**
 * A small "i" that opens a half-height sheet from the bottom: a moving picture of the idea, then the words. Touching outside,
 * Back, pulling it down, "Got it" or a page that starts to scroll all close it.
 */
@Composable fun InfoButton(name: String, title: String, text: String, facts: List<String>, scrolling: () -> Boolean, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }; val k = remember { Animatable(0f) }; val moves = LocalMoves.current
    LaunchedEffect(open) { k.animateTo(if (open) 1f else 0f, if (moves.calm) moves.fade() else moves.open()) }
    LaunchedEffect(open) { if (open) snapshotFlow(scrolling).collect { if (it) open = false } }
    Box(modifier.size(Gap.touch).semantics { contentDescription = name; stateDescription = if (open) "Open" else "Closed" }.press(name, CircleShape, give = .86f) { open = !open }, Alignment.Center) {
        Box(Modifier.size(30.dp).drawBehind { drawCircle(Color.White.copy(alpha = if (open) .20f else .10f)) }, Alignment.Center) { Solid(Ion.info, 18.dp) }
        // It stays until it has slid away.
        if (open || k.value > .01f) Popup(Whole, { open = false }, PopupProperties(focusable = true)) {
            InfoSheet(title, text, facts, { k.value }) { open = false }
        }
    }
}

@Composable private fun InfoSheet(title: String, text: String, facts: List<String>, shown: () -> Float, close: () -> Unit) {
    val screen = LocalConfiguration.current; val calm = LocalMoves.current.calm
    var pulled by remember { mutableFloatStateOf(0f) }; var tall by remember { mutableFloatStateOf(0f) }
    val drag = rememberDraggableState { by -> pulled = (pulled + by).coerceAtLeast(0f) }
    Box(Modifier.size(screen.screenWidthDp.dp, screen.screenHeightDp.dp), Alignment.BottomCenter) {
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = .6f * shown().coerceIn(0f, 1f)) }.semantics { contentDescription = "Close" }.pointerInput(Unit) { detectTapGestures { close() } })
        Column(
            Modifier.widthIn(max = 560.dp).fillMaxWidth().heightIn(min = (screen.screenHeightDp * .5f).dp, max = (screen.screenHeightDp * .85f).dp)
                .graphicsLayer { val v = shown(); if (calm) alpha = v.coerceIn(0f, 1f) else translationY = (1 - v) * size.height + pulled }
                .onSizeChanged { tall = it.height.toFloat() }
                .clip(RoundedCornerShape(topStart = Bend.sheet, topEnd = Bend.sheet)).background(Ink.raised).rim(Bend.sheet)
                // A tap on the glass itself stays on it.
                .pointerInput(Unit) { detectTapGestures { } }
                .draggable(drag, Orientation.Vertical, onDragStopped = { v -> if (pulled > tall * .2f || v > Rise.FLICK) close() else pulled = 0f })
                .semantics { paneTitle = "About $title" }.navigationBarsPadding().padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(Modifier.padding(top = 10.dp).size(36.dp, 5.dp).clip(CircleShape).background(Color.White.copy(alpha = .35f)))
            Picture(sceneOf(title, text), calm)
            Column(Modifier.weight(1f, false).verticalScroll(rememberScrollState()).padding(horizontal = 28.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                Say(title, Type.section.copy(textAlign = TextAlign.Center), lines = 3)
                Say(text, type(15, line = 22f).copy(textAlign = TextAlign.Center), lines = 40)
                for (f in facts) Say(f, Type.meta.copy(textAlign = TextAlign.Center), lines = 3)
            }
            Pill("Got it", Modifier.fillMaxWidth().padding(horizontal = 28.dp), main = true, onClick = close)
        }
    }
}

/** What the moving picture shows. */
internal enum class Scene { Taste, Queue, Sound, Glow }
internal fun sceneOf(title: String, text: String): Scene {
    val all = "$title $text".lowercase()
    return when {
        "caught up" in all || "queue" in all || "playlist" in all -> Scene.Queue
        "taste" in all || "suggest" in all || "picks" in all -> Scene.Taste
        "speaker" in all || "phone" in all || "sound" in all -> Scene.Sound
        else -> Scene.Glow
    }
}

private val Warm = Color(0xFFFF6FA5); private val Cool = Color(0xFF6FC8FF); private val Fresh = Color(0xFF67EEA9)

@Composable private fun Picture(scene: Scene, calm: Boolean) {
    val t = remember { Animatable(.35f) }
    LaunchedEffect(calm) { if (!calm) { t.snapTo(0f); t.animateTo(1f, infiniteRepeatable(tween(3_200, easing = LinearEasing))) } }
    Canvas(Modifier.fillMaxWidth().height(150.dp).padding(horizontal = 28.dp).clip(RoundedCornerShape(Bend.card))
        .background(Brush.linearGradient(listOf(Warm.copy(alpha = .22f), Cool.copy(alpha = .20f))))) {
        val at = t.value
        when (scene) { Scene.Taste -> taste(at); Scene.Queue -> queue(at); Scene.Sound -> sound(at); Scene.Glow -> glow(at) }
    }
}

/** Three listeners, and what each likes flows into the songs in the middle. */
private fun DrawScope.taste(t: Float) {
    val middle = center
    listOf(Warm to Offset(size.width * .14f, size.height * .28f), Cool to Offset(size.width * .86f, size.height * .3f), Fresh to Offset(size.width * .5f, size.height * .86f)).forEachIndexed { i, (colour, from) ->
        drawCircle(colour, 15.dp.toPx(), from)
        for (n in 0..2) { val k = (t + n / 3f + i * .11f) % 1f; drawCircle(colour, 4.dp.toPx() * (1 - .4f * k), from + (middle - from) * k, alpha = sin(k * PI).toFloat()) }
    }
    val beat = 22.dp.toPx() + 3.dp.toPx() * sin(t * 4 * PI).toFloat()
    drawCircle(Color.White, beat, middle); drawCircle(Ink.raised, beat * .42f, middle)
}

/** Songs move up one place as each is played, and new ones come in from below. */
private fun DrawScope.queue(t: Float) {
    val row = 30.dp.toPx(); val wide = size.width * .7f; val left = (size.width - wide) / 2
    for (n in 0..4) {
        val y = 14.dp.toPx() + (n - t) * row
        val seen = (1f - kotlin.math.abs(y - size.height * .4f) / size.height).coerceIn(0f, 1f)
        drawRoundRect(Color.White, Offset(left, y), Size(wide, row * .7f), CornerRadius(row * .35f), alpha = .10f + .22f * seen)
        drawCircle(if (n % 2 == 0) Warm else Cool, row * .22f, Offset(left + row * .4f, y + row * .35f), alpha = .35f + .65f * seen)
        drawRoundRect(Color.White, Offset(left + row * .9f, y + row * .27f), Size(wide * (if (n % 2 == 0) .5f else .36f), row * .16f), CornerRadius(row), alpha = .25f + .6f * seen)
    }
}

/** One phone plays and the others hear it. */
private fun DrawScope.sound(t: Float) {
    val middle = center
    for (n in 0..2) { val k = (t + n / 3f) % 1f; drawCircle(Cool, 16.dp.toPx() + size.width * .34f * k, middle, alpha = .7f * (1 - k), style = Stroke(2.dp.toPx())) }
    fun phone(at: Offset, colour: Color) { val w = 22.dp.toPx(); val h = 38.dp.toPx(); drawRoundRect(colour, at - Offset(w / 2, h / 2), Size(w, h), CornerRadius(6.dp.toPx())) }
    phone(middle, Color.White)
    phone(Offset(size.width * .15f, size.height * .62f), Warm); phone(Offset(size.width * .85f, size.height * .38f), Fresh)
}

private fun DrawScope.glow(t: Float) {
    val swing = sin(t * 2 * PI).toFloat()
    for ((colour, at) in listOf(Warm to Offset(size.width * (.34f + .06f * swing), size.height * .5f), Cool to Offset(size.width * (.66f - .06f * swing), size.height * .46f)))
        drawCircle(Brush.radialGradient(listOf(colour.copy(alpha = .75f), Color.Transparent), at, size.height * .62f), size.height * .62f, at)
    drawCircle(Color.White, 14.dp.toPx() + 2.dp.toPx() * swing, center)
}
