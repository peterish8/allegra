package com.peterish8.luvlyrics.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** A short message above the bar, with Undo when something was taken away. With [busy] it stays until that is over and then says how it went. */
class Note(val id: Int, val text: String, val undo: (() -> Unit)? = null, val busy: Busy? = null, val sight: Sight? = null)
/**
 * The picture beside a message: the cover of the playlist [list], or the address [art]. With [from] (where something was
 * touched) the cover [flies] from there into the message. A message about a playlist opens it when it is touched.
 */
class Sight(val list: String = "", val name: String = "", val art: String = "", val from: androidx.compose.ui.geometry.Rect? = null, val flies: String = "")
class Busy(val on: () -> Boolean, val after: () -> After)
class After(val text: String, val good: Boolean = true)

/** What is behind a piece of frosted glass. It is only copied while there is glass to look through. */
class Behind(val layer: GraphicsLayer) { var on by mutableStateOf(false); /** A knock card is up and reads through too. */ var card by mutableStateOf(false); /** So is a friend's own card. */ var pal by mutableStateOf(false) }
@Composable fun rememberBehind(): Behind { val layer = rememberGraphicsLayer(); return remember(layer) { Behind(layer) } }
fun Modifier.seenThrough(b: Behind) = drawWithContent { if (b.on || b.card || b.pal) { b.layer.record { this@drawWithContent.drawContent() }; drawLayer(b.layer) } else drawContent() }

/** Frosted glass over [b]. [at] is where this piece is on the screen now. Phones that cannot blur get the same grey, solid. */
@Composable internal fun Modifier.frosted(b: Behind, corner: Dp, at: () -> Offset): Modifier {
    val glass = rememberGraphicsLayer(); val px = with(LocalDensity.current) { 22.dp.toPx() }; val blur = remember(px) { BlurEffect(px, px, TileMode.Clamp) }; val real = remember(blur) { blur.isSupported() }
    return clip(RoundedCornerShape(corner)).drawBehind {
        if (real) { val o = at(); glass.renderEffect = blur; glass.record { translate(-o.x, -o.y) { drawLayer(b.layer) } }; drawLayer(glass); drawRect(Ink.raised, alpha = .62f) } else drawRect(Ink.raised)
        drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .09f), Color.White.copy(alpha = .03f))))
        val line = 1.dp.toPx(); drawRoundRect(Color.White.copy(alpha = .14f), Offset(line / 2, line / 2), androidx.compose.ui.geometry.Size(size.width - line, size.height - line), CornerRadius(corner.toPx()), Stroke(line)) }
}

/** The message springs up over the bar. It leaves by itself, or goes with a finger that pulls it down; it waits while it is held. */
@Composable fun Notes(foot: Dp, behind: Behind) {
    val app = LocalApp.current; val moves = LocalMoves.current; val run = rememberCoroutineScope(); val note = app.note; var shown by remember { mutableStateOf<Note?>(null) }
    // How far it is out of its place: 0 is there, 1 is gone, a little under 0 is the bounce.
    val out = remember { Animatable(1f) }; val pop = remember { Animatable(1f) }; var held by remember { mutableStateOf(false) }; var thrown by remember { mutableFloatStateOf(0f) }; var after by remember { mutableStateOf<After?>(null) }; var home by remember { mutableStateOf(Offset.Zero) }
    val far = with(LocalDensity.current) { 96.dp.toPx() }
    // Android's "Time to take action": whoever needs longer to read or reach gets it.
    val time = androidx.compose.ui.platform.LocalAccessibilityManager.current
    LaunchedEffect(app.player.say) { app.player.say?.let { app.say(it); app.player.say = null } }
    LaunchedEffect(note) {
        if (note == null) { if (shown != null) out.animateTo(1f, moves.open(), thrown); thrown = 0f; shown = null; behind.on = false; return@LaunchedEffect }
        // One that takes another's place nudges it, so the change is felt.
        suspend fun nudge() { if (!moves.calm) { pop.snapTo(.93f); pop.animateTo(1f, moves.release()) } }
        val follows = shown != null; after = null; shown = note; behind.on = true; note.sight?.let { if (it.from != null) Flight.fly(it.flies.ifEmpty { it.art }, it.from, Flight.note) }
        launch { out.animateTo(0f, moves.release()) }; if (follows) launch { nudge() }
        if (note.busy != null) { delay(700); snapshotFlow { note.busy.on() }.first { !it }; after = note.busy.after(); launch { nudge() }; delay(2_200) } else { val long = if (note.undo != null) 6_000L else 3_500L; delay(time?.calculateRecommendedTimeoutMillis(long, containsText = true, containsControls = note.undo != null) ?: long) }
        snapshotFlow { held }.first { !it }; app.unsay(note.id)
    }
    // A sheet has its buttons where a message would lie, so over one the message comes down from the top. [way] is where it leaves to.
    val high = app.nav.sheet.let { it != null && !it.own }; val way = if (high) -1 else 1; val place = remember { booleanArrayOf(high) }
    LaunchedEffect(high) { if (place[0] != high) { place[0] = high; if (shown != null) { out.snapTo(1f); if (app.note != null) out.animateTo(0f, moves.release()) } } }
    val n = shown ?: return
    val space = LocalSpace.current
    val drag = rememberDraggableState { d -> val by = d * way; run.follow { val k = out.value; out.snapTo((k + by / far * (if (k < 0f || (k == 0f && by < 0f)) .3f else 1f)).coerceIn(-.4f, 1f)) } }
    Box(if (high) Modifier.fillMaxSize().padding(top = LocalEdges.current.top + 8.dp, start = 16.dp, end = 16.dp) else Modifier.fillMaxSize().padding(bottom = foot + space.bar + (if (app.player.song != null && space.panel == 0.dp && app.nav.deck == Deck.Closed) Gap.mini + 16.dp else 0.dp) + 14.dp, start = 16.dp + space.side, end = 16.dp + space.panel), if (high) Alignment.TopCenter else Alignment.BottomCenter) {
        Box(Modifier.onGloballyPositioned { home = it.positionInRoot() }) {
            Row(Modifier.graphicsLayer { val k = out.value; val s = pop.value * (1 - .14f * k.coerceIn(0f, 1f)); translationY = k * far * way; scaleX = s; scaleY = s; alpha = ((1 - k) * 1.8f).coerceIn(0f, 1f) }
                .draggable(drag, Orientation.Vertical, enabled = note != null, onDragStarted = { held = true }, onDragStopped = { by -> val v = by * way; held = false; if (v > 500 || (v > -500 && out.value > .28f)) { thrown = v / far; app.unsay(n.id) } else run.launch { out.animateTo(0f, moves.release(), v / far) } })
                .frosted(behind, 26.dp) { home + Offset(0f, out.value * far * way) }.widthIn(max = 520.dp).heightIn(min = 52.dp).then(n.sight?.takeIf { it.list.isNotEmpty() }?.let { Modifier.press("Open ${it.name}", RoundedCornerShape(26.dp), give = .985f) { app.unsay(n.id); app.nav.push(Place(Kind.Playlist, it.list, it.name)) } } ?: Modifier).padding(start = if (n.sight != null) 8.dp else 20.dp, end = if (n.undo != null) 6.dp else 20.dp)
                .semantics { liveRegion = LiveRegionMode.Polite; dismiss { app.unsay(n.id); true } }, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                if (n.busy != null) Sign(after)
                n.sight?.let { Box(Modifier.spot(Flight.note)) { if (it.list.isNotEmpty()) PlaylistCover(it.list, null, 38.dp) else Cover(it.art, 38.dp) } }
                AnimatedContent(after?.text ?: n.text, Modifier.weight(1f, false), { (fadeIn(moves.fade()) + slideInVertically(moves.settle()) { it / 2 }).togetherWith(fadeOut(moves.fade()) + slideOutVertically(moves.settle()) { -it / 2 }).using(SizeTransform(false) { _, _ -> moves.settle() }) }, Alignment.CenterStart, "words") { Say(it, type(15, androidx.compose.ui.text.font.FontWeight.SemiBold, line = 20f), Modifier.padding(vertical = 14.dp), 3) }
                if (n.undo != null) Box(Modifier.height(Gap.touch).press("Undo", RoundedCornerShape(24.dp)) { n.undo.invoke(); app.unsay(n.id) }.padding(horizontal = 16.dp), Alignment.Center) { Say("Undo", Type.action) }
            }
        }
    }
}

/** A ring that turns while something is being fetched, then a tick, or a cross when it did not work. */
@Composable private fun Sign(after: After?) = Box(Modifier.size(18.dp), Alignment.Center) { val moves = LocalMoves.current
    if (after != null) { val k = remember { Animatable(if (moves.calm) 1f else .3f) }; LaunchedEffect(Unit) { k.animateTo(1f, moves.release()) }; Icon(if (after.good) Glyph.tick else Glyph.close, 18.dp, Ink.text, Modifier.graphicsLayer { scaleX = k.value; scaleY = k.value }) }
    else { val turn by rememberInfiniteTransition("ring").animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), "turn")
        Box(Modifier.size(16.dp).graphicsLayer { rotationZ = if (moves.calm) 0f else turn }.drawBehind { val w = 2.dp.toPx(); drawCircle(Color.White.copy(alpha = .18f), style = Stroke(w)); drawArc(Ink.text, 0f, 100f, false, style = Stroke(w, cap = StrokeCap.Round)) }) }
}
