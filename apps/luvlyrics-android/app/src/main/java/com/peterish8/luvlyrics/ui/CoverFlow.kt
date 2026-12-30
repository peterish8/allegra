package com.peterish8.luvlyrics.ui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Song
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private const val SEEN = 4
/** The most of the height a front cover takes. */
internal const val TALL = .88f

/** Which cover is in front. A finger, a click wheel or the queue can move it, one at a time. */
@Stable class Leaf(start: Float) { val pos = Animatable(start)
    fun front(count: Int) = Rack.index(pos.value.roundToInt(), count)
    suspend fun by(step: Float, count: Int) = pos.snapTo(Rack.held(pos.value + step, count))
    suspend fun to(slot: Int, moves: Moves, speed: Float = 0f) { pos.animateTo(slot.toFloat(), if (moves.calm) moves.open() else spring(.9f, 210f), speed) }
}

private class Print(val art: Art) { val b: Bitmap = art.image.asAndroidBitmap(); val shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP); /** The dark foot under the words. The front cover carries it in full, so white words read on a white cover too. */ val dark = LinearGradient(0f, b.height * .42f, 0f, b.height.toFloat(), intArrayOf(0, 0x96000000.toInt(), 0xD6000000.toInt()), floatArrayOf(0f, .52f, 1f), Shader.TileMode.CLAMP) }
private val warp = Matrix(); private val pen = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

/** One cover on its four corners, with round corners of its own that turn with it. */
private fun DrawScope.print(p: Print?, q: FloatArray, side: Float, corner: Float, shade: Float, alpha: Float) {
    val w = p?.b?.width?.toFloat() ?: 100f; val h = p?.b?.height?.toFloat() ?: 100f; if (!warp.setPolyToPoly(floatArrayOf(0f, 0f, w, 0f, w, h, 0f, h), 0, q, 0, 4)) return; val r = corner * w / side
    drawIntoCanvas { val c = it.nativeCanvas; c.save(); c.concat(warp); val a = (alpha * 255).roundToInt()
        if (p == null) { pen.shader = null; pen.color = 0xFF161616.toInt(); pen.alpha = a; c.drawRoundRect(0f, 0f, w, h, r, r, pen) }
        else { pen.color = -0x1000000; pen.shader = p.shader; pen.alpha = a; c.drawRoundRect(0f, 0f, w, h, r, r, pen); pen.shader = p.dark; pen.alpha = a; c.drawRoundRect(0f, 0f, w, h, r, r, pen) }
        if (shade > 0f) { pen.shader = null; pen.color = -0x1000000; pen.alpha = (a * shade).roundToInt(); c.drawRoundRect(0f, 0f, w, h, r, r, pen) }
        pen.shader = null; c.restore() }
}

/**
 * Covers you can leaf through. Dragging turns them past, touching one at the side brings it to the front, and touching the
 * front one is [pick]. The front cover is [share] of the width, or as much as the height allows. With [any], touching a cover at
 * the side chooses it at once, by its place in the row. The cover in the place [gone] is not drawn: it is somewhere else.
 */
@Composable fun Flow(songs: List<Song>, leaf: Leaf, modifier: Modifier = Modifier, share: Float = .5f, name: String, hold: (Song) -> Unit = {}, spot: Spot? = null, gone: () -> Int? = { null }, any: ((Int) -> Unit)? = null, act: String = "Play", pick: (Int) -> Unit) {
    if (songs.isEmpty()) return; val context = LocalContext.current; val moves = LocalMoves.current; val view = LocalView.current; val run = rememberCoroutineScope(); val d = LocalDensity.current; val n = songs.size
    val prints = remember(songs) { mutableStateMapOf<Int, Print>() }; val front by remember(songs, leaf) { derivedStateOf { leaf.front(n) } }
    LaunchedEffect(songs, leaf) { snapshotFlow { leaf.pos.value.roundToInt() }.collectLatest { at -> val near = Rack.order(at.toFloat(), SEEN + 1, n).reversed().map { Rack.index(it, n) }.distinct()
        prints.keys.filter { it !in near }.forEach(prints::remove); for (i in near) if (i !in prints) Arts.small(context, songs[i].art(500))?.let { prints[i] = Print(it) } } }
    LaunchedEffect(songs, leaf) { var was = leaf.pos.value.roundToInt(); snapshotFlow { leaf.pos.value.roundToInt() }.collect { if (it != was) { was = it; view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } } }
    BoxWithConstraints(modifier) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat(); val side = minOf(w * share, h * TALL); val at = Offset(w / 2, h / 2); val corner = with(d) { (if (side > 200.dp.toPx()) 18 else 14).dp.toPx() }; val step = side * .42f
        val pull = rememberDraggableState { by -> run.follow { leaf.by(-by / step, n) } }
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = "$name: ${songs[front].name}, ${songs[front].by}. ${front + 1} of $n"; onClick(act) { pick(front); true }
            customActions = listOf(CustomAccessibilityAction("Next cover") { run.launch { leaf.to(Rack.held(leaf.pos.value.roundToInt() + 1f, n).roundToInt(), moves) }; true }, CustomAccessibilityAction("Previous cover") { run.launch { leaf.to(Rack.held(leaf.pos.value.roundToInt() - 1f, n).roundToInt(), moves) }; true }) }
            .draggable(pull, Orientation.Horizontal, onDragStopped = { v -> val to = Rack.held(exponentialDecay<Float>(1.5f).calculateTargetValue(leaf.pos.value, -v / step), n).roundToInt(); launch { leaf.to(to, moves, -v / step) } })
            .pointerInput(songs, leaf, side) { detectTapGestures(onLongPress = { hold(songs[leaf.front(n)]) }) { p -> Fan.touched(p, leaf.pos.value, at, side, n, SEEN)?.let { s -> if (any != null) any(s) else if (s == leaf.pos.value.roundToInt()) pick(Rack.index(s, n)) else run.launch { leaf.to(s, moves) } } } }) {
            val pos = leaf.pos.value; val without = gone()
            val row = Rack.order(pos, SEEN, n); for (s in row) { if (s == without) continue; val off = s - pos; val q = Fan.quad(off, at, side); if (q[2] < 0 || q[0] > w) continue; val lift = 1 - abs(off).coerceAtMost(1f)
                // The front cover throws its shadow on the ones it stands before, and on nothing where there are none.
                if (lift > 0f) { val r = side * .16f; if (s - 1 in row) drawRect(Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = q[0] - r, endX = q[0]), Offset(q[0] - r, at.y - side / 2), Size(r, side), alpha = .6f * lift); if (s + 1 in row) drawRect(Brush.horizontalGradient(0f to Color.Black, 1f to Color.Transparent, startX = q[2], endX = q[2] + r), Offset(q[2], at.y - side / 2), Size(r, side), alpha = .6f * lift) }
                print(prints[Rack.index(s, n)], q, side, corner, Fan.shade(off), ((SEEN + .5f - abs(off)) * 1.4f).coerceIn(0f, 1f)) }
        }
        val dp = with(d) { side.toDp() }
        if (spot != null) Box(Modifier.align(Alignment.Center).size(dp).spot(spot))
        // The words belong to the front cover, so they are gone while it is on its way.
        Column(Modifier.align(Alignment.Center).offset(y = dp / 2).width(dp).graphicsLayer { translationY = -size.height - 12.dp.toPx(); alpha = if (gone() != null) 0f else (1 - abs(leaf.pos.value - leaf.pos.value.roundToInt()) * 3.4f).coerceIn(0f, 1f) }.padding(horizontal = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Say(songs[front].name, type(17, FontWeight.Bold, align = TextAlign.Center), lines = roomy()); Say(songs[front].by, type(13, color = Color.White.copy(alpha = .78f), align = TextAlign.Center)) }
    }
}

/** A dark window of covers for a page. Touching the front one plays it and sends its cover to the player. */
@Composable fun FlowCard(songs: List<Song>, from: String, modifier: Modifier = Modifier) {
    val app = LocalApp.current; var kept by rememberSaveable(from) { mutableFloatStateOf(minOf(2, songs.size / 2).toFloat()) }; val leaf = remember(songs) { Leaf(Rack.held(kept, songs.size)) }; val spot = remember { Spot() }
    LaunchedEffect(leaf) { snapshotFlow { leaf.pos.value.roundToInt() }.collect { kept = it.toFloat() } }
    val front by remember(songs, leaf) { derivedStateOf { leaf.front(songs.size) } }; val light = Glow.light(songs.getOrNull(front)?.art(150)); val glow by animateColorAsState(light?.main ?: Color.Transparent, tween(420), label = "glow")
    Box(modifier.fillMaxWidth().aspectRatio(1.72f).clip(RoundedCornerShape(34.dp)).background(Color.Black).drawBehind { val c = glow; drawRect(Brush.radialGradient(0f to c.copy(alpha = c.alpha * .34f), 1f to Color.Transparent, center = Offset(size.width / 2, 0f), radius = size.width * .55f)) }) {
        Flow(songs, leaf, Modifier.fillMaxSize(), name = from, hold = { app.nav.show(Sheet.SongMenu(it)) }, spot = spot) { i -> val s = songs[i]; if (app.player.song?.ref == s.ref) app.player.toggle() else { Flight.go(s.art(500), spot); app.player.play(songs, i, from) } }
        val end = 44.dp; Box(Modifier.fillMaxSize().drawBehind { val e = end.toPx(); drawRect(Brush.horizontalGradient(0f to Color.Black, 1f to Color.Transparent, endX = e), size = Size(e, size.height)); drawRect(Brush.horizontalGradient(0f to Color.Transparent, 1f to Color.Black, startX = size.width - e, endX = size.width), Offset(size.width - e, 0f), Size(e, size.height)) })
    }
}
