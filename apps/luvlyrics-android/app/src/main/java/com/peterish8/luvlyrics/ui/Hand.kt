package com.peterish8.luvlyrics.ui

import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.zIndex
import com.peterish8.luvlyrics.core.Song
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A playlist as a hand of cards: its own cover in front, and every song behind it. The front one is the picture that was touched
 * to come here; once it has landed the others spread out from under it. A finger leafs through them, round and round, and touching
 * any card plays from that song. Scrolling closes the hand again ([shut], 0 to 1). Where the cards lie is [Deal]'s to say; here it
 * is only read while drawing, so leafing composes nothing but the card that comes into sight.
 */
@Composable fun Hand(page: String, art: String, first: String, songs: List<Song>, side: Dp, shut: () -> Float, modifier: Modifier = Modifier, shadow: Boolean = true, play: (Song) -> Unit) {
    val cards = remember(songs, art) { Deal.cards(art, songs) }; val n = cards.size; val moves = LocalMoves.current; val view = LocalView.current; val run = rememberCoroutineScope(); val corner = side * .13f; val playing = LocalApp.current.player.song?.ref
    var been by rememberSaveable(page) { mutableStateOf(false) }; val open = remember { Animatable(if (been) 1f else 0f) }; val at = remember(page) { Animatable(0f) }; val front by remember(cards, at) { derivedStateOf { Deal.front(at.value, n) } }
    LaunchedEffect(n > 1) { if (n > 1 && !been) { if (moves.calm) open.snapTo(1f) else { delay(200); open.animateTo(1f, spring(.66f, 150f)) }; been = true } }
    LaunchedEffect(at) { var was = at.value.roundToInt(); snapshotFlow { at.value.roundToInt() }.collect { if (it != was) { was = it; view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } } }
    fun go(to: Float, speed: Float = 0f) { run.launch { at.animateTo(Deal.hold(to, n), if (moves.calm) moves.open() else spring(.8f, 210f), speed) } }
    val step = with(LocalDensity.current) { side.toPx() } * .56f; val pull = rememberDraggableState { by -> run.launch(start = CoroutineStart.UNDISPATCHED) { at.snapTo(Deal.hold(at.value - by / step, n)) } }
    val turn = if (n < 2) Modifier else Modifier.draggable(pull, Orientation.Horizontal, onDragStopped = { v -> go(Deal.rest(at.value, -v / step, n), -v / step) })
        .semantics { customActions = listOf(CustomAccessibilityAction("Next card") { go(at.value.roundToInt() + 1f); true }, CustomAccessibilityAction("Previous card") { go(at.value.roundToInt() - 1f); true }) }
    // Two cards lean to one side, so the pair moves back to the middle.
    Box(modifier.fillMaxWidth().height(side).then(turn).graphicsLayer { if (n == 2) translationX = side.toPx() * Deal.SIDE * (at.value - .5f) * open.value * (1 - shut()) }, Alignment.Center) {
        for (i in cards.indices) { val near = Deal.off(i, front.toFloat(), n); if (abs(near) > SEEN) continue; key(i) { val c = cards[i]; val s = c.song; val spot = remember { Spot() }; val up by animateFloatAsState(if (s != null && playing == s.ref) 1f else 0f, moves.settle(), label = "up")
            // Closed the others are not there at all: the front one is still on its way, and a card waiting in its place would be another picture.
            Box(Modifier.zIndex(-abs(near)).size(side).graphicsLayer { val k = open.value * (1 - shut()); val px = side.toPx(); val off = Deal.off(i, at.value, n); val p = Deal.pose(off, n); val far = abs(off)
                    alpha = p.seen * if (far < .5f) 1f else (open.value * 9f).coerceIn(0f, 1f); rotationZ = p.turn * k; translationX = p.x * px * k; translationY = (p.y - up * .11f * far.coerceAtMost(1f)) * px * k; scaleX = p.size; scaleY = p.size }
                // The front card stands off the others by its own shadow, which goes with it.
                .drawBehind { if (!shadow) return@drawBehind; val k = 1 - abs(Deal.off(i, at.value, n)); if (k > 0f) for (m in 1..14) { val g = m * 2.dp.toPx(); drawRoundRect(Color.Black, Offset(-g, -g * .5f), Size(size.width + 2 * g, size.height + 2 * g), CornerRadius(corner.toPx() + g), alpha = .055f * k) } }
                .then(if (songs.isEmpty()) Modifier else Modifier.press(if (i == 0) "Play" else "Play from ${s!!.name}, ${s.by}", RoundedCornerShape(corner)) { if (s != null && playing != s.ref) Flight.go(s.art(500), spot); if (Deal.front(at.value, n) != i) go(at.value.roundToInt() + near); play(s ?: songs.first()) })) {
                Cover(c.art, side, if (i == 0) Modifier.lands(page).spot(spot) else Modifier.spot(spot), corner, first = if (i == 0) first else c.art)
                // Whose card it is, once it lies in front. The list's own cover says it on the page.
                if (i > 0) Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().graphicsLayer { alpha = (1 - 2.4f * abs(Deal.off(i, at.value, n))).coerceIn(0f, 1f) * (1 - shut()) }.background(Foot).padding(start = 14.dp, end = 14.dp, top = 34.dp, bottom = 12.dp).clearAndSetSemantics { }) { Say(s!!.name, type(14, FontWeight.SemiBold)); Say(s.by, type(12, color = Color.White.copy(alpha = .78f))) }
                Box(Modifier.matchParentSize().drawBehind { drawRect(Color.Black, alpha = Deal.pose(Deal.off(i, at.value, n), n).dark) }) } } }
    }
}
/** How far out cards are kept ready: one more than can be seen, so its picture is there when it is turned to. */
private const val SEEN = 4f
private val Foot = Brush.verticalGradient(0f to Color.Transparent, .55f to Color.Black.copy(alpha = .62f), 1f to Color.Black.copy(alpha = .84f))

/** Where the cards of a hand will lie, in hair lines, while nobody knows yet which they are. */
@Composable fun HandPlaces(side: Dp, modifier: Modifier) { val room = LocalLight.current; val calm = LocalMoves.current.calm; val t = remember { Animatable(0f) }
    LaunchedEffect(calm) { if (!calm) t.animateTo(1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(1_500, easing = androidx.compose.animation.core.LinearEasing))) }
    Box(modifier.fillMaxWidth().height(side).drawBehind { val px = side.toPx(); val c = androidx.compose.ui.graphics.lerp(room.main, Color.White, .35f); val r = androidx.compose.ui.geometry.CornerRadius(px * .13f); val line = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()); val lit = if (calm) .3f else kotlin.math.sin(t.value * Math.PI.toFloat()).let { it * it }
        for (off in listOf(-2, 2, -1, 1, 0)) { val far = abs(off); val z = 1 - .075f * far; val at = androidx.compose.ui.geometry.Offset((size.width - px) / 2, 0f); val whole = androidx.compose.ui.geometry.Size(px, px)
            withTransform({ translate(off * px * .285f, far * far * px * .032f); rotate(off * 9.5f, at + androidx.compose.ui.geometry.Offset(px / 2, px / 2)); scale(z, z, at + androidx.compose.ui.geometry.Offset(px / 2, px / 2)) }) { drawRoundRect(Color.Black, at, whole, r); drawRoundRect(c, at, whole, r, line, alpha = (.10f + .22f * lit) / (1 + far * .8f)) } } }) }
