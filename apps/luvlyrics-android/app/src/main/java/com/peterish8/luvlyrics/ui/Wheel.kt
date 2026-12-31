package com.peterish8.luvlyrics.ui

import android.Manifest
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Song
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Choosing the next song with the wheel: the covers of the queue come up while it turns, and go again when nothing is chosen. */
@Stable class Leafing { val leaf = Leaf(0f); val up = Animatable(0f); var on by mutableStateOf(false); internal set; internal var moved by mutableIntStateOf(0)
    fun touch() { on = true; moved++ } ; fun end() { on = false } }

val WheelTall = 292.dp

/**
 * The click wheel. Its four sides are what plays next, forwards, the words and back; the middle plays and pauses. A finger that
 * goes round it leafs through the queue, and then the middle plays the cover in front.
 */
@Composable fun Wheel(l: Leafing, songs: List<Song>, at: Int, modifier: Modifier = Modifier) {
    val app = LocalApp.current; val p = app.player; val nav = app.nav; val moves = LocalMoves.current; val permit = LocalPermit.current; val run = rememberCoroutineScope(); val view = LocalView.current; val d = LocalDensity.current
    var down by remember { mutableStateOf<Ring.Key?>(null) }; var finger by remember { mutableStateOf<Offset?>(null) }; val n = songs.size
    LaunchedEffect(l.on) { l.up.animateTo(if (l.on) 1f else 0f, moves.open()) }
    // At rest the front cover is the song that plays. Left alone for a moment, the covers go back to it.
    LaunchedEffect(at, l.on, n) { if (!l.on && n > 0) l.leaf.pos.snapTo(at.toFloat()) }
    LaunchedEffect(l.moved, finger == null) { if (l.on && finger == null) { l.leaf.to(Rack.held(l.leaf.pos.value.roundToInt().toFloat(), n).roundToInt(), moves); delay(2_600); l.end() } }
    fun act(k: Ring.Key) { when (k) {
        Ring.Key.Up -> { l.end(); nav.deck(Deck.Queue) }; Ring.Key.Down -> { l.end(); nav.deck(Deck.Lyrics) }; Ring.Key.Next -> { l.end(); p.next() }; Ring.Key.Back -> { l.end(); p.back() }
        Ring.Key.Middle -> { val i = l.leaf.front(n); if (l.on && i != at) { p.to(i); l.end() } else { l.end(); if (!p.playing) permit(Manifest.permission.POST_NOTIFICATIONS) {}; p.toggle() } } } }
    BoxWithConstraints(modifier.fillMaxWidth().height(WheelTall).clip(RoundedCornerShape(36.dp)).background(Color.Black.copy(alpha = .46f)).rim(36.dp)) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat(); val ring = remember(w, h) { Ring(Offset(w / 2, h / 2), h / 2 - with(d) { 16.dp.toPx() }) }
        Box(Modifier.fillMaxSize().pointerInput(ring, n, at) { awaitEachGesture {
            val first = awaitFirstDown(requireUnconsumed = false); val key = ring.key(first.position) ?: return@awaitEachGesture
            down = key; view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); var last = first.position; var total = 0f; var turning = false; var kept = true
            while (true) { val c = awaitPointerEvent(PointerEventPass.Main).changes.firstOrNull { it.id == first.id } ?: break
                if (key == Ring.Key.Middle) { if (c.isConsumed || (c.position - first.position).getDistance() > viewConfiguration.touchSlop) { kept = false; break } }
                else if (c.position != last) { val by = ring.turned(last, c.position); last = c.position; total += by; c.consume()
                    if (!turning && abs(total) > Ring.START && n > 1) { turning = true; down = null; l.touch() }
                    if (turning) { finger = last; l.moved++; run.follow { l.leaf.by(by / Ring.NOTCH, n) } } }
                if (!c.pressed) break }
            down = null; finger = null; if (!turning && kept) { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); act(key) } } }
            .drawBehind { val r = ring.radius; val c = ring.centre
                drawCircle(Brush.verticalGradient(listOf(Color.White.copy(alpha = .17f), Color.White.copy(alpha = .08f)), c.y - r, c.y + r), r, c); drawCircle(Brush.verticalGradient(listOf(Color.White.copy(alpha = .26f), Color.White.copy(alpha = .03f)), c.y - r, c.y + r), r, c, style = Stroke(1.dp.toPx()))
                // The light under the finger goes round with it.
                finger?.let { f -> val v = f - c; val len = v.getDistance().coerceAtLeast(1f); val on = c + v / len * ((r + ring.hole) / 2); drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .34f), Color.Transparent), on, r * .42f), r * .42f, on) }
                drawCircle(Color.Black.copy(alpha = .40f), ring.hole, c); drawCircle(Brush.verticalGradient(listOf(Color.White.copy(alpha = .04f), Color.White.copy(alpha = .18f)), c.y - ring.hole, c.y + ring.hole), ring.hole, c)
                if (down == Ring.Key.Middle) drawCircle(Color.White.copy(alpha = .12f), ring.hole, c) }) {
            val mid = with(d) { ((ring.radius + ring.hole) / 2).toDp() }
            Mark(Ion.list, "Up next", 24.dp, 0.dp, -mid, down == Ring.Key.Up) { act(Ring.Key.Up) }; Mark(Ion.next, "Next song", 30.dp, mid, 0.dp, down == Ring.Key.Next) { act(Ring.Key.Next) }
            Mark(Ion.quote, "Lyrics", 23.dp, 0.dp, mid, down == Ring.Key.Down) { act(Ring.Key.Down) }; Mark(Ion.back, "Previous song", 30.dp, -mid, 0.dp, down == Ring.Key.Back) { act(Ring.Key.Back) }
            Mark(if (p.playing && !l.on) Ion.pause else Ion.play, if (l.on) "Play this one" else if (p.playing) "Pause" else "Play", 34.dp, 0.dp, 0.dp, down == Ring.Key.Middle) { act(Ring.Key.Middle) }
        }
        Corner(Ion.speaker, if (app.connect.view.far) "Devices" else "Sound and player tools", Modifier.align(Alignment.BottomStart)) { if (app.connect.view.far) nav.show(Sheet.Devices) else PlayerTools.open = true }
        Corner(Ion.timer, "Sleep timer", Modifier.align(Alignment.BottomEnd), p.sleepLeft > 0 || p.pauseAtEnd) { nav.show(Sheet.Sleep) }
    }
}
/** A sign on the wheel. The wheel itself takes the touch; this is what a screen reader finds. */
@Composable private fun androidx.compose.foundation.layout.BoxScope.Mark(icon: Path, name: String, size: Dp, x: Dp, y: Dp, down: Boolean, run: () -> Unit) = Box(Modifier.align(Alignment.Center).offset(x, y).size(56.dp).semantics { contentDescription = name; role = Role.Button; onClick { run(); true } }.graphicsLayer { val s = if (down) .88f else 1f; scaleX = s; scaleY = s }, Alignment.Center) { Solid(icon, size, Color.White.copy(alpha = if (down) 1f else .86f)) }
@Composable private fun Corner(icon: Path, name: String, modifier: Modifier, on: Boolean = false, run: () -> Unit) = Box(modifier.padding(6.dp).size(48.dp).semantics { contentDescription = name }.press(name, CircleShape, give = .88f, run = run), Alignment.Center) { Solid(icon, 21.dp, Color.White.copy(alpha = if (on) 1f else .6f)) }

/** The covers of the queue over the big cover, for as long as the wheel turns. */
@Composable fun Leaves(l: Leafing, songs: List<Song>, at: Int, modifier: Modifier) { val p = LocalApp.current.player
    Box(modifier.graphicsLayer { alpha = l.up.value; val s = .94f + .06f * l.up.value; scaleX = s; scaleY = s }) {
        Flow(songs, l.leaf, Modifier.fillMaxSize(), share = .60f, name = "Up next") { i -> if (i != at) p.to(i); l.end() } } }

/** A stage for pages that need an account first: what the page is for, shown with light instead of words. */
@Composable fun Lit(modifier: Modifier = Modifier, draw: androidx.compose.ui.graphics.drawscope.DrawScope.(Glow.Light, Float) -> Unit) { val app = LocalApp.current; val calm = LocalMoves.current.calm; val s = app.player.song ?: app.library.recent.firstOrNull() ?: app.discover.forYou.firstOrNull()
    val light = Glow.light(s?.art(150)) ?: Glow.Light(Color(0xFF8C8C8C), Color(0xFF606060)); val t = remember { Animatable(0f) }
    LaunchedEffect(calm, app.inFront) { if (!calm && app.inFront) while (true) t.animateTo(t.value + 1f, androidx.compose.animation.core.tween(6_000, easing = androidx.compose.animation.core.LinearEasing)) }
    Box(modifier.fillMaxWidth().height(300.dp).drawBehind { draw(light, t.value) }) }
private fun wave(t: Float, by: Float = 0f) = sin((t + by) * 2 * Math.PI.toFloat())

/** Two lights that drift into each other: two people's taste. */
@Composable fun BlendLight() = Lit { l, t -> val r = size.width * .34f; val gap = size.width * (.17f + .045f * wave(t)); val y = size.height * .52f
    for ((c, x) in listOf(l.main to size.width / 2 - gap, l.other to size.width / 2 + gap)) { val at = Offset(x, y); drawCircle(Brush.radialGradient(0f to c, .45f to c.copy(alpha = .75f), 1f to Color.Transparent, center = at, radius = r), r, at, blendMode = androidx.compose.ui.graphics.BlendMode.Plus) }
    val m = Offset(size.width / 2, y); drawCircle(Brush.radialGradient(0f to Color.White.copy(alpha = .85f), .35f to Color.White.copy(alpha = .28f), 1f to Color.Transparent, center = m, radius = r * .5f), r * .5f, m, blendMode = androidx.compose.ui.graphics.BlendMode.Plus) }
/** Two places that send the same ring at the same moment. */
@Composable fun TogetherLight() = Lit { l, t -> val y = size.height * .52f; val far = size.width * .24f
    for (side in listOf(-1f, 1f)) { val at = Offset(size.width / 2 + side * far, y); val c = if (side < 0) l.main else l.other
        for (i in 0..2) { val k = ((t * 2 + i / 3f) % 1f + 1f) % 1f; drawCircle(c, size.width * (.05f + .24f * k), at, alpha = (1 - k) * .8f, style = Stroke((3.5f - 2.5f * k).dp.toPx())) }
        val r = size.width * .16f; drawCircle(Brush.radialGradient(0f to Color.White, .22f to c, 1f to Color.Transparent, center = at, radius = r), r, at) } }
/** Two songs of your own that lean into each other: only one of them stays. */
@Composable fun CupLight() { val app = LocalApp.current; val two = (app.library.recent + app.discover.forYou + app.discover.trending).filter { it.art(500).isNotEmpty() }.distinctBy { it.art(500) }.take(2); val size = 148.dp
    if (two.size < 2) return; val calm = LocalMoves.current.calm; val meet = remember { Animatable(if (calm) 1f else 0f) }; LaunchedEffect(Unit) { meet.animateTo(1f, androidx.compose.animation.core.spring(.62f, 160f)) }
    Lit { l, _ -> for ((c, x) in listOf(l.main to .24f, l.other to .76f)) { val at = Offset(this.size.width * x, this.size.height * .55f); val r = this.size.width * .46f; drawCircle(Brush.radialGradient(0f to c.copy(alpha = .5f), 1f to Color.Transparent, center = at, radius = r), r, at) } }
    Box(Modifier.fillMaxWidth().layout { m, c -> val x = m.measure(c); layout(x.width, 0) { x.place(0, -(300.dp.toPx() - (300.dp.toPx() - x.height) / 2).roundToInt()) } }, Alignment.Center) {
        two.forEachIndexed { i, s -> val way = if (i == 0) -1 else 1; Cover(s.art(500), size, Modifier.graphicsLayer { translationX = way * (size.toPx() * .47f + (1 - meet.value) * size.toPx() * 1.6f); rotationZ = way * -7f * meet.value }, 22.dp) }
        Box(Modifier.graphicsLayer { val k = ((meet.value - .7f) / .3f).coerceIn(0f, 1.1f); scaleX = k; scaleY = k }.size(48.dp).clip(CircleShape).background(Color.White), Alignment.Center) { Say("or", type(16, androidx.compose.ui.text.font.FontWeight.Bold, Color.Black)) } } }
