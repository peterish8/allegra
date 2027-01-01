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
import com.peterish8.luvlyrics.core.clock
import com.peterish8.luvlyrics.core.Song
import kotlinx.coroutines.delay
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.stateDescription
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Choosing the next song with the wheel: the covers of the queue come up while it turns, and go again when nothing is chosen. */
@Stable class Leafing { val leaf = Leaf(0f); val up = Animatable(0f); var on by mutableStateOf(false); internal set; internal var moved by mutableIntStateOf(0)
    /** The place of the cover that was chosen. It has left the row for the player (see [Landing]), so the row goes without it. */
    internal var gone by mutableStateOf<Int?>(null)
    fun touch() { on = true; gone = null; moved++ } ; fun end(gone: Int? = null) { if (on) this.gone = gone; on = false } }

val WheelTall = 292.dp
/** Below this the ring lies on the plain play button, which takes its place. */
const val LANDED = .012f

/**
 * The click wheel. Its four sides are what plays next, forwards, the words and back; the middle plays and pauses. A finger that
 * goes round it leafs through the queue, faster the faster it goes, and then the middle turns white and plays the cover in front.
 * [here] is how much of it there is. When the queue or the words open it closes round its middle, and lands [away] from its own
 * centre as the plain play button that they have. [choose] gets the place in the row of a cover that shall play.
 */
@Composable fun Wheel(l: Leafing, songs: List<Song>, at: Int, choose: (Int) -> Unit, modifier: Modifier = Modifier, here: () -> Float = { 1f }, away: () -> Float = { 0f }) {
    val app = LocalApp.current; val p = app.player; val nav = app.nav; val moves = LocalMoves.current; val permit = LocalPermit.current; val run = rememberCoroutineScope(); val view = LocalView.current; val d = LocalDensity.current
    var down by remember { mutableStateOf<Ring.Key?>(null) }; var finger by remember { mutableStateOf<Offset?>(null) }; val n = songs.size
    LaunchedEffect(l.on) { l.up.animateTo(if (l.on) 1f else 0f, moves.open()) }
    // At rest the front cover is the song that plays. Left alone for a moment, the covers go back to it.
    LaunchedEffect(at, l.on, n) { if (!l.on && n > 0) { while (l.up.value > .01f) androidx.compose.runtime.withFrameNanos { }; l.leaf.pos.snapTo(at.toFloat()) } }
    LaunchedEffect(l.moved, finger == null) { if (l.on && finger == null) { delay(3_200); l.end() } }
    // The next song may begin under a finger that is turning, which must not take the wheel out of its hand.
    val count by androidx.compose.runtime.rememberUpdatedState(n)
    fun act(k: Ring.Key) { when (k) {
        Ring.Key.Up -> { l.end(); nav.deck(Deck.Queue) }; Ring.Key.Down -> { l.end(); nav.show(Sheet.Sleep) }; Ring.Key.Next -> { l.end(); p.next() }; Ring.Key.Back -> { l.end(); p.back() }
        Ring.Key.Middle -> { if (l.on && l.leaf.front(n) != at) choose(l.leaf.pos.value.roundToInt()) else { l.end(); if (!p.playing) permit(Manifest.permission.POST_NOTIFICATIONS) {}; p.toggle() } } } }
    val press by androidx.compose.runtime.rememberUpdatedState(::act)
    // Previous and next wait a moment for a second tap. Kept down on that second tap and turned, the wheel winds the song.
    var waiting by remember { mutableStateOf<Pair<Ring.Key, kotlinx.coroutines.Job>?>(null) }; var wound by remember { mutableStateOf<Float?>(null) }
    BoxWithConstraints(modifier.fillMaxWidth().height(WheelTall)) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat(); val ring = remember(w, h) { Ring(Offset(w / 2, h / 2), h / 2 - with(d) { 16.dp.toPx() }) }; val key = with(d) { 36.dp.toPx() } / ring.radius
        fun size() = androidx.compose.ui.util.lerp(key, 1f, here().coerceIn(0f, 1f))
        fun rest() = ((here() - .55f) / .45f).coerceIn(0f, 1f)
        val plate = RoundedCornerShape(Bend.sheet); Box(Modifier.fillMaxSize().graphicsLayer { alpha = rest(); translationY = (1 - here()) * 40.dp.toPx() }.clip(plate).background(Color.Black.copy(alpha = .46f)).rim(Bend.sheet))
        Box(Modifier.fillMaxSize().graphicsLayer { val k = size(); scaleX = k; scaleY = k; translationY = away() * (1 - here()); alpha = if (here() > LANDED) 1f else 0f }.pointerInput(ring) { awaitEachGesture { val n = count; val first = awaitFirstDown(requireUnconsumed = false); val side = ring.key(first.position) ?: return@awaitEachGesture
            val skips = side == Ring.Key.Next || side == Ring.Key.Back; val twice = skips && waiting?.let { it.first == side && it.second.isActive } == true; if (twice) { waiting?.second?.cancel(); waiting = null }
            wound = null; down = side; view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); var last = first.position; var then = first.uptimeMillis; var total = 0f; var speed = 0f; var turning = false; var kept = true
            // However the gesture ends, even by being taken away, nothing of it is left on the wheel.
            try { while (true) { val c = awaitPointerEvent(PointerEventPass.Main).changes.firstOrNull { it.id == first.id } ?: break
                if (side == Ring.Key.Middle) { if (c.isConsumed || (c.position - first.position).getDistance() > viewConfiguration.touchSlop) { kept = false; break } }
                else if (c.position != last) { val by = ring.turned(last, c.position); val ms = (c.uptimeMillis - then).coerceAtLeast(1); speed = speed * .6f + by / ms * 1000 * .4f; last = c.position; then = c.uptimeMillis; total += by; c.consume()
                    if (!turning && abs(total) > Ring.START && (twice || n > 1)) { turning = true; down = null; if (twice) { l.end(); wound = p.position() } else l.touch() }
                    // A turn of the wheel is a minute and a half of the song, more for a quick finger.
                    if (turning && twice) { finger = last; val was = wound ?: 0f; val now = (was + by / 360f * 90f * Ring.gain(speed)).coerceIn(0f, p.length().coerceAtLeast(0f)); wound = now; if ((was / 5).toInt() != (now / 5).toInt()) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
                    else if (turning) { finger = last; l.moved++; run.follow { l.leaf.by(by * Ring.gain(speed) / Ring.NOTCH, n) } } }
                // A finger that stopped before it lifted throws nothing.
                else if (c.uptimeMillis - then > 80) speed = 0f
                if (!c.pressed) { if (c.uptimeMillis - then > 80) speed = 0f; break } }
            if (twice && turning) wound?.let { p.seek(it) } } finally { down = null; finger = null; wound = null }
            if (twice && turning) Unit
            else if (turning) { l.moved++; val to = Rack.held((l.leaf.pos.value + Ring.throws(speed)).roundToInt().toFloat(), n).roundToInt(); run.launch { l.leaf.to(to, moves, speed / Ring.NOTCH) } }
            else if (kept) { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                // Two quick taps that never turn are two skips.
                if (twice) { press(side); press(side) } else if (skips) waiting = side to run.launch { delay(280); press(side) } else press(side) } } }
            .drawBehind { val r = ring.radius; val c = ring.centre; val lit = l.up.value.coerceIn(0f, 1f)
                drawCircle(Brush.verticalGradient(listOf(Color.White.copy(alpha = .17f), Color.White.copy(alpha = .08f)), c.y - r, c.y + r), r, c); drawCircle(Brush.verticalGradient(listOf(Color.White.copy(alpha = .26f), Color.White.copy(alpha = .03f)), c.y - r, c.y + r), r, c, style = Stroke(1.dp.toPx()))
                // The light is under the finger: on the side it presses, and round with it when it turns.
                val mid = (r + ring.hole) / 2; val on = finger?.let { f -> val v = f - c; c + v / v.getDistance().coerceAtLeast(1f) * mid } ?: when (down) { Ring.Key.Up -> c + Offset(0f, -mid); Ring.Key.Down -> c + Offset(0f, mid); Ring.Key.Next -> c + Offset(mid, 0f); Ring.Key.Back -> c + Offset(-mid, 0f); else -> null }
                if (on != null) drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = if (finger != null) .34f else .24f), Color.Transparent), on, r * .42f), r * .42f, on)
                drawCircle(Color.Black.copy(alpha = .40f * rest()), ring.hole, c); drawCircle(Brush.verticalGradient(listOf(Color.White.copy(alpha = .04f), Color.White.copy(alpha = .18f)), c.y - ring.hole, c.y + ring.hole), ring.hole, c, alpha = rest())
                wound?.let { at -> val rim = ring.hole + 5.dp.toPx(); drawArc(Color.White, -90f, 360f * (at / p.length().coerceAtLeast(1f)), false, Offset(c.x - rim, c.y - rim), androidx.compose.ui.geometry.Size(rim * 2, rim * 2), style = Stroke(3.dp.toPx(), cap = androidx.compose.ui.graphics.StrokeCap.Round)) }
                if (lit > 0f) drawCircle(Color.White, ring.hole * (.82f + .18f * lit), c, alpha = lit * .96f); if (down == Ring.Key.Middle) drawCircle(if (lit > .5f) Color.Black.copy(alpha = .14f) else Color.White.copy(alpha = .14f), ring.hole, c) }) {
            val mid = with(d) { ((ring.radius + ring.hole) / 2).toDp() }; val far = Modifier.graphicsLayer { alpha = rest() }
            Mark(Ion.list, "Up next", 24.dp, 0.dp, -mid, down == Ring.Key.Up, far) { act(Ring.Key.Up) }; Mark(Ion.next, "Next song", 30.dp, mid, 0.dp, down == Ring.Key.Next, far) { act(Ring.Key.Next) }
            Mark(Ion.timer, if (p.sleepLeft > 0 || p.pauseAtEnd) "Sleep timer, on" else "Sleep timer", 23.dp, 0.dp, mid, down == Ring.Key.Down, far) { act(Ring.Key.Down) }; Mark(Ion.back, "Previous song", 30.dp, -mid, 0.dp, down == Ring.Key.Back, far) { act(Ring.Key.Back) }
            val front by remember(songs) { androidx.compose.runtime.derivedStateOf { l.leaf.front(n) } }; val other = l.on && front != at
            // The sign stays as large as a finger expects while the ring closes round it.
            Spoke(if (other) "Play ${songs.getOrNull(front)?.name}" else playName(), 0.dp, 0.dp, down == Ring.Key.Middle, Modifier.graphicsLayer { val k = androidx.compose.ui.util.lerp(36f / 34f, 1f, here().coerceIn(0f, 1f)) / size(); scaleX = k; scaleY = k }, if (p.waiting) "Waiting for the network" else null, { act(Ring.Key.Middle) }) {
                val ink = androidx.compose.ui.graphics.lerp(Color.White, Ink.ground, l.up.value.coerceIn(0f, 1f)); val at = wound; if (at != null) Say(clock(at.toInt()), type(19, androidx.compose.ui.text.font.FontWeight.Bold, Color.White)) else if (p.waiting && !l.on) Pulse() else if (p.trouble != null && p.outside == null && !l.on) Icon(Glyph.again, 32.dp, ink) else PlayMark(p.playing && !other, 34.dp, ink) }
        }
        val corner = Modifier.graphicsLayer { alpha = rest() }
        Corner(Ion.speaker, if (app.connect.view.far) "Devices" else "Sound and player tools", corner.align(Alignment.BottomStart)) { if (app.connect.view.far) nav.show(Sheet.Devices) else nav.show(Sheet.Tools) }
        // The words are in the bottom right corner in every kind of player. From the wheel they open over the whole screen.
        Corner(Ion.quote, "Lyrics", corner.align(Alignment.BottomEnd)) { l.end(); nav.deck(Deck.Lyrics); PlayerTools.fullLyrics = true }
    }
}
@Composable private fun androidx.compose.foundation.layout.BoxScope.Mark(icon: Path, name: String, size: Dp, x: Dp, y: Dp, down: Boolean, modifier: Modifier, run: () -> Unit) = Spoke(name, x, y, down, modifier, null, run) { Solid(icon, size, Color.White.copy(alpha = if (down) 1f else .88f)) }
/** A sign on the wheel. The wheel itself takes the touch; this is what a screen reader finds and what a keyboard stops at. */
@Composable private fun androidx.compose.foundation.layout.BoxScope.Spoke(name: String, x: Dp, y: Dp, down: Boolean, modifier: Modifier, state: String?, run: () -> Unit, sign: @Composable () -> Unit) { val moves = LocalMoves.current; val give = remember { Animatable(1f) }; LaunchedEffect(down) { give.animateTo(if (down) .86f else 1f, if (down) moves.press() else moves.release()) }; var seen by remember { mutableStateOf(false) }
    Box(Modifier.align(Alignment.Center).offset(x, y).then(modifier).size(56.dp).semantics { contentDescription = name; if (state != null) stateDescription = state; role = Role.Button; onClick { run(); true } }.onFocusChanged { seen = it.isFocused }.onKeyEvent { e -> if (e.key in OK) { if (e.type == KeyEventType.KeyUp) run(); true } else false }.focusable().then(if (seen) Modifier.border(2.dp, Color.White.copy(alpha = .9f), CircleShape) else Modifier).graphicsLayer { scaleX = give.value; scaleY = give.value }, Alignment.Center) { sign() } }
private val OK = setOf(Key.Enter, Key.NumPadEnter, Key.DirectionCenter, Key.Spacebar)
@Composable private fun Corner(icon: Path, name: String, modifier: Modifier, on: Boolean = false, run: () -> Unit) = Box(modifier.padding(6.dp).size(48.dp).semantics { contentDescription = name; if (on) stateDescription = "On" }.press(name, CircleShape, give = .88f, run = run), Alignment.Center) { Solid(icon, 21.dp, Color.White.copy(alpha = if (on) 1f else .78f)) }

/** How wide the front cover of the row is, and the place of any cover of it, when the row lies in [box]. */
private const val LEAF = .60f
fun leafAt(slot: Int, pos: Float, box: androidx.compose.ui.geometry.Rect): androidx.compose.ui.geometry.Rect { val side = minOf(box.width * LEAF, box.height * TALL); val q = Fan.quad(slot - pos, box.center, side); return androidx.compose.ui.geometry.Rect(q[0], minOf(q[1], q[3]), q[2], maxOf(q[5], q[7])) }

/** The covers of the queue over the big cover, for as long as the wheel turns. Touching any of them plays it. */
@Composable fun Leaves(l: Leafing, songs: List<Song>, at: Int, modifier: Modifier, choose: (Int) -> Unit) =
    Box(modifier.graphicsLayer { val k = l.up.value; alpha = if (l.gone != null) k * k else k; val s = if (l.gone != null) 1f + .10f * (1 - k) else .94f + .06f * k; scaleX = s; scaleY = s }) {
        Flow(songs, l.leaf, Modifier.fillMaxSize(), share = LEAF, name = "Up next", gone = { l.gone }, any = choose) { choose(l.leaf.pos.value.roundToInt()) } }

