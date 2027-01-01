package com.peterish8.luvlyrics.ui

import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.countOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/** What a [SleevePick] says. [ask] is the button before, [done] the same button after. */
class Asking(val title: String, val under: String, val ask: String, val done: String, val most: Int)

/**
 * Choosing playlists by their sleeves. Closed it is one row with what is chosen. Open, the sleeves stand on a shelf that a finger
 * turns; touching the front one opens it like a record's, with every song inside. The button writes a tick, on itself and on the
 * sleeve, and that is all the saving there is.
 */
@Composable fun SleevePick(app: App, a: Asking, chosen: List<String>, set: (List<String>) -> Unit) {
    val lists = app.library.playlists.orEmpty(); val here = chosen.filter { id -> lists.any { it.id == id } }; val moves = LocalMoves.current; var open by rememberSaveable(a.title) { mutableStateOf(false) }
    // A sleeve is a song to the shelf: its name, how much is in it, and its picture, which is the first song's when it has none of its own.
    val arts by produceState(emptyMap<String, String>(), lists) { value = lists.associate { p -> p.id to (p.cover ?: app.library.songsOf(p.id).first().firstOrNull { it.artwork.isNotEmpty() }?.art(500).orEmpty()) } }
    val sleeves = remember(lists, arts) { lists.map { Song(it.id, it.name, countOf(it.songs, "song"), artwork = arts[it.id].orEmpty()) } }
    val turned by animateFloatAsState(if (open) 1f else 0f, moves.settle(), label = "turned")
    // Opened, all of it comes above the bar at the bottom.
    val sight = remember { BringIntoViewRequester() }; var size by remember { mutableStateOf(IntSize.Zero) }; val under = with(LocalDensity.current) { LocalEdges.current.bottom.toPx() }; var fresh by remember { mutableStateOf(false) }
    LaunchedEffect(size) { if (open && fresh) sight.bringIntoView(Rect(0f, 0f, size.width.toFloat(), size.height + under)) }
    Column(Modifier.fillMaxWidth().bringIntoViewRequester(sight).onSizeChanged { size = it }) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).semantics { stateDescription = if (open) "Open" else "Closed" }.press(a.title, RoundedCornerShape(Bend.card), give = .985f) { open = !open; fresh = true }.padding(horizontal = Gap.gutter, vertical = 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Say(a.title, Type.row, lines = 2); Say(if (here.isEmpty()) a.under else here.joinToString(", ") { id -> lists.first { it.id == id }.name }, Type.meta.copy(color = if (here.isEmpty()) Ink.soft else Ink.text), Modifier.padding(top = 2.dp), 2) }
            Pile(here.map { id -> id to sleeves.first { it.ref == id }.art(150) }); Icon(Glyph.down, 18.dp, Ink.faint, Modifier.graphicsLayer { rotationX = 180 * turned })
        }
        AnimatedVisibility(open, enter = expandVertically(moves.open(), Alignment.Top) + fadeIn(moves.fade()), exit = shrinkVertically(moves.open(), Alignment.Top) + fadeOut(moves.fade())) {
            Shelf(app, a, sleeves, here) { id -> if (id in here) { set(here - id); true } else if (a.most == 1) { set(listOf(id)); true } else if (here.size < a.most) { set(here + id); true } else { app.say("${a.most} is the most. Take one off first."); false } } }
    }
}

/** What is chosen, as a small pile of sleeves. A new one drops onto it. */
@Composable private fun Pile(all: List<Pair<String, String>>) { val moves = LocalMoves.current; if (all.isEmpty()) return
    Box(Modifier.width(40.dp + 14.dp * (all.size - 1)).height(44.dp).clearAndSetSemantics { }) { for ((i, s) in all.withIndex()) key(s.first) { val k = remember { Animatable(0f) }; LaunchedEffect(Unit) { k.animateTo(1f, if (moves.calm) snap() else spring(.55f, 320f)) }
        Cover(s.second, 38.dp, Modifier.offset(x = 14.dp * i, y = 3.dp).graphicsLayer { val v = k.value; alpha = v.coerceIn(0f, 1f); translationY = (v - 1) * 26.dp.toPx(); rotationZ = (i % 2 * 2 - 1) * 5f + (1 - v) * 24; shadowElevation = 6.dp.toPx(); shape = RoundedCornerShape(9.dp) }, 9.dp) } }
}

private val Tall = 236.dp
/** How far a sleeve's front swings open, in degrees. */
private const val DOOR = 66f

@Composable private fun Shelf(app: App, a: Asking, sleeves: List<Song>, chosen: List<String>, toggle: (String) -> Boolean) {
    if (sleeves.isEmpty()) return; val n = sleeves.size; val moves = LocalMoves.current; val view = LocalView.current; val run = rememberCoroutineScope(); val ids = remember(sleeves) { sleeves.map { it.ref } }
    val leaf = remember(ids) { Leaf(Rack.held(ids.indexOf(chosen.firstOrNull()).coerceAtLeast(0).toFloat(), n)) }; val front by remember(ids, leaf) { derivedStateOf { leaf.front(n) } }; val at = sleeves[front]; val on = at.ref in chosen
    var peek by rememberSaveable { mutableStateOf(false) }; val door = remember { Animatable(if (peek) 1f else 0f) }; LaunchedEffect(peek) { door.animateTo(if (peek) 1f else 0f, if (moves.calm) moves.fade() else spring(if (peek) .72f else .95f, 150f)) }; val ajar by remember { derivedStateOf { peek || door.value > .001f } }
    val burst = remember { Animatable(1f) }; val hop = remember { Animatable(1f) }; val light = Glow.light(at.art(150)); val glow by animateColorAsState(light?.main ?: Color.Transparent, tween(420), label = "glow")
    BackHandler(peek) { peek = false }
    Column(Modifier.fillMaxWidth().padding(bottom = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        // A small black stage: the shade between the sleeves is made for black.
        BoxWithConstraints(Modifier.padding(horizontal = 10.dp).fillMaxWidth().height(Tall).clip(RoundedCornerShape(Bend.card)).background(Color.Black).drawBehind { val r = size.width * .5f; drawRect(Brush.radialGradient(0f to glow.copy(alpha = glow.alpha * .38f), 1f to Color.Transparent, center = Offset(size.width / 2, size.height * .56f), radius = r)) }) {
            val wide = maxWidth; val side = minOf(wide * SHARE, maxHeight * TALL); val from = (wide - side) / 2; val top = (maxHeight - side) / 2; val end = Gap.gutter; val open = end + side * .5f + 12.dp
            Flow(sleeves, leaf, Modifier.fillMaxSize().graphicsLayer { val d = door.value.coerceIn(0f, 1f); alpha = (1 - 1.8f * d).coerceIn(0f, 1f); val s = (1 - .14f * d) * (1 + .05f * sin(hop.value * PI.toFloat())); scaleX = s; scaleY = s }, SHARE, a.title, gone = { if (ajar) leaf.pos.value.roundToInt() else null }, act = "Look inside") { peek = true }
            // A sleeve that is chosen carries its tick, in the corner where a price would be.
            Box(Modifier.offset(from + side - 38.dp, top + 8.dp).size(30.dp).graphicsLayer { alpha = (1 - abs(leaf.pos.value - leaf.pos.value.roundToInt()) * 3.4f).coerceIn(0f, 1f) * (1 - 3 * door.value).coerceIn(0f, 1f) }) { Written(on, burst, light?.main ?: Ink.text) }
            if (ajar) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { peek = false } }) {
                Inside(app, at, Modifier.offset(x = open).width(wide - open - end).height(Tall), { door.value }) { peek = false }
                Box(Modifier.offset(from, top).graphicsLayer { val d = door.value; translationX = (end - from).toPx() * d; transformOrigin = TransformOrigin(0f, .5f); cameraDistance = 30f; if (moves.calm) { val s = lerp(1f, .5f, d); scaleX = s; scaleY = s } else rotationY = -DOOR * d }.press("Close the sleeve", RoundedCornerShape(18.dp)) { peek = false }) {
                    Cover(at.art(500), side, corner = 18.dp); Box(Modifier.matchParentSize().drawBehind { drawRect(Brush.horizontalGradient(0f to Color.Black, 1f to Color.Transparent), alpha = .55f * door.value.coerceIn(0f, 1f)) }) } }
        }
        Keep(if (on) a.done else a.ask, on, light?.main ?: Ink.text) { val was = on; if (toggle(at.ref) && !was) { view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); run.launch { burst.snapTo(0f); burst.animateTo(1f, tween(760, easing = Standard)) }; if (!moves.calm) run.launch { hop.snapTo(0f); hop.animateTo(1f, tween(420, easing = Standard)) } } }
    }
}
private const val SHARE = .46f

/** Every song of a playlist, on the sheet that comes out of its sleeve. */
@Composable private fun Inside(app: App, list: Song, modifier: Modifier, door: () -> Float, close: () -> Unit) { val songs by produceState<List<Song>?>(null, list.ref) { app.library.songsOf(list.ref).collect { value = it } }; val calm = LocalMoves.current.calm
    /** Each line a little after the one above it. */
    fun Modifier.slides(i: Int) = graphicsLayer { val d = door(); val x = if (calm) d else d * 1.7f - i.coerceAtMost(7) * .09f; val e = x.coerceIn(0f, 1f).let { 1 - (1 - it) * (1 - it) * (1 - it) }; alpha = e; if (!calm) translationX = (1 - e) * -72.dp.toPx() }
    Column(modifier.padding(vertical = 14.dp)) {
        Row(Modifier.fillMaxWidth().slides(0), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Say(list.title, type(17, FontWeight.Bold)); Say(list.artist, Type.meta) }; IconKey(Glyph.close, "Close the sleeve", size = 16.dp, color = Ink.soft, onClick = close) }
        val all = songs; if (all != null && all.isEmpty()) Say("Nothing in it yet.", Type.meta, Modifier.padding(top = 8.dp).slides(1), 2)
        else LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp)) { itemsIndexed(all.orEmpty(), { _, s -> s.ref }) { i, s ->
            Row(Modifier.fillMaxWidth().slides(i + 1).padding(vertical = 5.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Cover(s.art(150), 34.dp, corner = 8.dp); Column(Modifier.weight(1f)) { Say(s.name, type(14)); Say(s.by, type(12, color = Ink.soft)) } } } }
    }
}

/** The one button: empty while the sleeve is not chosen, filled with its light once it is, and the tick writes itself. */
@Composable private fun Keep(text: String, on: Boolean, light: Color, run: () -> Unit) { val moves = LocalMoves.current; val k = animateFloatAsState(if (on) 1f else 0f, if (moves.calm) moves.fade() else if (on) tween(520, easing = Standard) else moves.settle(), label = "keep")
    Row(Modifier.padding(top = 6.dp).heightIn(min = Gap.touch).semantics { stateDescription = if (on) "Chosen" else "Not chosen" }.press(text, CircleShape, run = run).background(Ink.control).drawBehind { val v = k.value.coerceIn(0f, 1f); drawCircle(light, size.width * 1.05f * v, Offset(34.dp.toPx(), size.height / 2), alpha = .34f * v.coerceAtMost(1f)) }.rim(100.dp).padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        Box(Modifier.size(20.dp).drawBehind { drawCircle(Ink.faint, size.width / 2 - 1.dp.toPx(), style = Stroke(1.6.dp.toPx()), alpha = 1 - k.value.coerceIn(0f, 1f)); written(k.value, Ink.text, 2.2.dp.toPx()) }); Say(text, Type.action, lines = 2) }
}

/** The tick on a sleeve: a ring goes out from it, and it stays. */
@Composable private fun Written(on: Boolean, burst: Animatable<Float, *>, light: Color) { val moves = LocalMoves.current; val k = animateFloatAsState(if (on) 1f else 0f, if (moves.calm) moves.fade() else if (on) tween(520, easing = Standard) else moves.settle(), label = "written")
    Box(Modifier.fillMaxSize().drawBehind { val v = k.value.coerceIn(0f, 1f); if (v <= 0f) return@drawBehind; val b = burst.value; val r = size.width / 2
        if (b < 1f && !moves.calm) { drawCircle(light, r * (1 + 2.6f * b), alpha = .7f * (1 - b), style = Stroke(3.dp.toPx() * (1 - b) + .5f)); drawCircle(Color.White, r * (1 + 1.5f * b), alpha = .5f * (1 - b) * (1 - b), style = Stroke(1.5.dp.toPx())) }
        drawCircle(Color.Black, r * (.6f + .4f * v), alpha = .62f * v); drawCircle(Color.White, r * (.6f + .4f * v), alpha = .9f * v, style = Stroke(1.5.dp.toPx())); written(v, Color.White, 2.4.dp.toPx(), .62f) }) }

/** A tick as a pen writes it: [k] is how much of it is there. [part] is its share of the box. */
private fun DrawScope.written(k: Float, color: Color, line: Float, part: Float = 1f) { if (k <= 0f) return; val s = size.width * part; val o = (size.width - s) / 2
    fun at(x: Float, y: Float) = Offset(o + x * s, o + y * s)
    val a = at(.16f, .54f); val b = at(.40f, .77f); val c = at(.86f, .26f); val short = (b - a).getDistance(); val whole = short + (c - b).getDistance(); val gone = whole * k.coerceAtMost(1f)
    drawLine(color, a, a + (b - a) * (gone / short).coerceAtMost(1f), line, StrokeCap.Round); if (gone > short) drawLine(color, b, b + (c - b) * ((gone - short) / (whole - short)), line, StrokeCap.Round) }
