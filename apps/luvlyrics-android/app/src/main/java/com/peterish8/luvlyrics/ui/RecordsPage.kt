package com.peterish8.luvlyrics.ui

import android.content.Context
import android.graphics.Matrix
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.calculateTargetValue
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Song
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

/** One sleeve per cover, from what the listener has had on most lately to what was picked for them. */
fun records(app: App): List<Song> { val l = app.library
    return (listOfNotNull(app.player.song) + l.recent + l.liked.orEmpty() + app.discover.forYou + app.discover.trending).filter { it.art(500).isNotEmpty() }.distinctBy { it.ref }.distinctBy { it.art(500) }.take(60) }

/** A sleeve as the shelf draws it: its picture, the colour of its spine and the words on it. */
private class Sleeve(val art: Art, val words: TextLayoutResult, val spine: Color)

/**
 * The records room. The covers are sleeves on a shelf that tilt as they pass the eye. Touching one takes it out, the record
 * slides from it onto the table, and the song starts when the needle is put down: further in on the record is further into the song.
 */
@Composable fun RecordsPage(p: Place, key: String) {
    val room = LocalLight.current; val app = LocalApp.current; val nav = app.nav; val player = app.player; val moves = LocalMoves.current; val context = LocalContext.current; val view = LocalView.current; val run = rememberCoroutineScope(); val d = LocalDensity.current; val edges = LocalEdges.current; val measure = rememberTextMeasurer(40)
    val ready = app.library.liked != null; val songs = remember(ready, app.discover.forYou.isEmpty(), p.key) { p.songs.filter { it.art(500).isNotEmpty() }.distinctBy { it.ref }.ifEmpty { records(app) } }; val from = p.title.ifEmpty { "Your records" }
    if (songs.isEmpty()) { Column(Modifier.fillMaxSize()) { Head("Records"); Empty("No records yet", "Play or like a few songs and their covers fill this shelf.") }; return }

    var kept by rememberSaveable(key) { mutableFloatStateOf(0f) }; val pos = remember(songs) { Animatable(Rack.held(kept, songs.size)) }; val middle by remember(songs) { derivedStateOf { Rack.index(pos.value.roundToInt(), songs.size) } }
    val sleeves = remember(songs) { mutableStateMapOf<Int, Sleeve>() }
    // Only the sleeves near the eye are kept in memory.
    LaunchedEffect(songs) { snapshotFlow { pos.value.roundToInt() }.collectLatest { at -> kept = at.toFloat(); val near = Rack.order(at.toFloat(), REACH, songs.size).reversed().map { Rack.index(it, songs.size) }.distinct()
        sleeves.keys.filter { it !in near }.forEach(sleeves::remove); for (i in near) if (i !in sleeves) sleeve(context, songs[i], measure, d.density)?.let { sleeves[i] = it } } }
    LaunchedEffect(songs) { var was = pos.value.roundToInt(); snapshotFlow { pos.value.roundToInt() }.collect { if (it != was) { was = it; view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } } }

    var slot by remember(songs) { mutableStateOf<Int?>(null) }; var record by remember(songs) { mutableIntStateOf(0) }; val out = remember { Animatable(0f) }; val slip = remember { Animatable(0f) }; val swap = remember { Animatable(0f) }
    var arm by remember { mutableFloatStateOf(0f) }; var spin by remember { mutableFloatStateOf(0f) }; var finger by remember { mutableStateOf<Float?>(null) }; var lifted by remember { mutableStateOf(false) }; var dropped by remember { mutableStateOf<Float?>(null) }
    val song = songs[record]; val mine = player.song?.ref == song.ref; val turning = mine && player.playing

    fun take(s: Int) { if (slot != null) return; slot = s; record = Rack.index(s, songs.size); lifted = false; view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        run.launch { out.snapTo(0f); slip.snapTo(0f); swap.snapTo(0f); launch { out.animateTo(1f, if (moves.calm) moves.open() else spring(.74f, 130f)) }; if (!moves.calm) delay(420); slip.animateTo(1f, if (moves.calm) moves.open() else spring(.92f, 60f)) } }
    fun back() { val s = slot ?: return; run.launch { slip.animateTo(0f, if (moves.calm) moves.open() else spring(1f, 190f)); out.animateTo(0f, if (moves.calm) moves.open() else spring(1f, 230f)); if (slot == s) slot = null } }
    fun drop(part: Float) { val start = part * (if (mine) player.length() else song.duration.toFloat()); lifted = false; view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        if (mine) { player.seek(start); if (!player.playing) player.toggle() } else { dropped = part; player.play(songs, record, from); if (start > 0) player.seek(start) } }
    fun touch() { if (mine) { lifted = player.playing; player.toggle() } else drop(0f) }
    // A finger's code is made once, when the record is put on the table. What it asks has to be asked now, not then.
    val dropNow by rememberUpdatedState<(Float) -> Unit> { drop(it) }; val touchNow by rememberUpdatedState { touch() }
    /** A needle in the air makes no sound. True when it was this record that fell silent. */
    val liftNow by rememberUpdatedState { val was = turning; if (was) player.pause(); was }
    BackHandler(slot != null && nav.sheet == null && nav.deck == Deck.Closed) { back() }
    LaunchedEffect(turning) { if (turning) lifted = false }
    LaunchedEffect(dropped, mine) { if (dropped != null) { if (!mine) delay(5_000); dropped = null } }
    // The next song on the shelf is the next record on the table.
    var before by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(player.song?.ref) { val now = player.song?.ref; val next = songs.indexOfFirst { it.ref == now }; if (slot != null && before == song.ref && next >= 0 && next != record) { if (!moves.calm) swap.animateTo(1f, moves.open()); record = next; Arts.load(context, songs[next].art(500)); swap.snapTo(-1f); swap.animateTo(0f, moves.open()) }; before = now }
    var art by remember { mutableStateOf<Art?>(null) }; LaunchedEffect(song.art(500), slot != null) { if (slot != null) art = Arts.load(context, song.art(500)) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat(); val top = with(d) { (edges.top + 56.dp).toPx() }; val foot = with(d) { edges.bottom.toPx() }; val tall = (182 + 84 * (d.fontScale - 1).coerceIn(0f, 1.2f)).dp; val words = with(d) { tall.toPx() }; val aside = w > h * 1.2f; val floor = h - foot - if (aside) 0f else words
        // On its side the phone has no room under the shelf: the words stand to the left of it.
        val mid = if (aside) w * .70f else w / 2
        val u = minOf(w, (floor - top) * .92f); val deck = remember(w, h, u, top, mid) { Deckle(Offset(mid - u * .20f, top + u * .56f), u) }; val eye = top + (floor - top) * .52f; val step = u * .175f; val half = u * if (aside) .56f else .39f; val thick = u * .036f; val flat = Offset(mid, top + u * .5f)
        // The arm and the turning record are heavy: both follow what they should do instead of jumping to it. Nothing runs once they rest.
        LaunchedEffect(slot != null, turning, mine, lifted, finger != null, dropped, moves.calm, deck) {
            if (slot == null) { arm = 0f; return@LaunchedEffect }; var speed = if (turning) TURN else 0f; if (!turning) speed = spinning; var last = 0L
            while (true) { var rest = false; withFrameNanos { now -> val s = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(.05f); last = now
                val to = finger ?: dropped?.let(deck::angle) ?: if (mine && !lifted) deck.angle(player.length().let { if (it > 0) player.position() / it else 0f }) else 0f
                arm = if (moves.calm) to else toward(arm, to, s, if (finger != null) .035f else .16f); speed = toward(speed, if (turning && finger == null) TURN else 0f, s, .45f); spinning = speed; if (!moves.calm) spin = (spin + speed * s) % 360f
                rest = !turning && finger == null && abs(arm - to) < .05f && speed < .5f }; if (rest) break } }

        val pull = rememberDraggableState { by -> run.follow { pos.snapTo(Rack.held(pos.value - by / step, songs.size)) } }
        Canvas(Modifier.fillMaxSize().semantics { contentDescription = if (slot == null) "${songs[middle].name}, ${songs[middle].by}. Record ${middle + 1} of ${songs.size}" else "${song.name} on the table"
            onClick(if (slot == null) "Take it out" else if (turning) "Pause" else "Put the needle down") { if (slot == null) take(pos.value.roundToInt()) else touch(); true }
            if (slot == null) customActions = listOf(CustomAccessibilityAction("Next record") { run.launch { pos.snapTo(Rack.held(pos.value.roundToInt() + 1f, songs.size)) }; true }, CustomAccessibilityAction("Previous record") { run.launch { pos.snapTo(Rack.held(pos.value.roundToInt() - 1f, songs.size)) }; true }) }
            .draggable(pull, Orientation.Vertical, enabled = slot == null, onDragStopped = { v -> val to = Rack.held(exponentialDecay<Float>(1.1f).calculateTargetValue(pos.value, -v / step), songs.size).roundToInt().toFloat(); launch { pos.animateTo(to, if (moves.calm) moves.open() else spring(1f, 42f), -v / step) } })
            // Where the finger came down decides, not where it is once it has moved: a quick flick is off the arm by then.
            .pointerInput(songs, slot, deck) { if (slot != null) awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false); if (!deck.onArm(down.position, arm, 56.dp.toPx())) return@awaitEachGesture
                val moved = awaitTouchSlopOrCancellation(down.id) { c, _ -> c.consume() } ?: return@awaitEachGesture
                val was = liftNow(); finger = deck.angleTo(moved.position); view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                val laid = drag(down.id) { it.consume(); finger = deck.angleTo(it.position) }; val part = deck.part(finger ?: 0f); finger = null
                if (!laid) { if (was && !player.playing) player.toggle() } else if (part != null) dropNow(part) else lifted = true } }
            .pointerInput(songs, slot, deck) { detectTapGestures { at -> if (slot != null) { if (slip.value > .8f && (deck.onDisc(at) || deck.onArm(at, arm, 40.dp.toPx()))) touchNow() } else Rack.touched(at.y, eye, pos.value, step, thick, songs.size, REACH)?.let(::take) } }) {
            val o = out.value; val q = slip.value; val picked = slot
            if (o < .99f || picked == null) for (s in Rack.order(pos.value, REACH, songs.size)) { if (s == picked) continue; val off = s - pos.value; val y = eye + off * step + off * step * o * 1.6f; if (y < -u * .3f || y > h + u * .3f) continue
                val fade = (1 - o * 2.2f) * (1 - ((abs(off) - 3.6f) / 2.4f).coerceIn(0f, 1f)); if (fade <= 0f) continue; sleeve(sleeves[Rack.index(s, songs.size)], Rack.face(y, eye, mid, half), y, mid, half, thick, fade, 1f, .10f + .10f * abs(off).coerceAtMost(4f) / 4) }
            // The dark ends of the shelf.
            if (o < 1f) { val a = 1 - o.coerceIn(0f, 1f); drawRect(Brush.verticalGradient(0f to Color.Black, .55f to Color.Black.copy(alpha = .92f), 1f to Color.Transparent, startY = 0f, endY = top + u * .10f), alpha = a, size = Size(w, top + u * .10f)); val low = floor - u * .16f; drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = low, endY = floor + 6.dp.toPx()), Offset(0f, low), Size(w, h - low), alpha = a) }
            if (picked == null) return@Canvas
            // The record lies in the room's light, which is up while it turns and low while it waits.
            room.now?.let { l -> val a = q.coerceIn(0f, 1f) * room.power; val r = deck.radius * 1.62f; drawCircle(Brush.radialGradient(.45f to l.main.copy(alpha = .34f * a), .72f to l.other.copy(alpha = .12f * a), 1f to Color.Transparent, center = deck.disc, radius = r), r, deck.disc) }
            val away = ((q - .06f) / .5f).coerceIn(0f, 1f); val go = ((q - .38f) / .62f).coerceIn(0f, 1.1f); val a = art
            if (q > .001f) { val at = Offset(flat.x + (deck.disc.x - flat.x) * go - swap.value * w * 1.1f, flat.y + (deck.disc.y - flat.y) * go); val r = half * .96f + (deck.radius - half * .96f) * go; vinyl(at, r, spin, a, (q * 5).coerceAtMost(1f)) }
            if (away < 1f) { val y = eye + (picked - pos.value) * step; val k = o; val turned = if (moves.calm) 0f else -16f * sin(PI.toFloat() * k.coerceIn(0f, 1f)); val quad = Rack.mix(Rack.face(y, eye, mid, half), Rack.square(flat - Offset(away * away * w, 0f), half, turned), k); sleeve(sleeves[Rack.index(picked, songs.size)], quad, y, mid, half, thick, 1 - away * away * .5f, (1 - k * 3).coerceIn(0f, 1f), 0f) }
            val show = ((q - .6f) / .35f).coerceIn(0f, 1f); if (show > 0f) needle(deck, arm, finger != null || arm < deck.first - 3f, show, (1 - show) * u * .2f)
        }

        Row(Modifier.fillMaxWidth().padding(top = edges.top, start = 4.dp, end = 4.dp).height(56.dp), verticalAlignment = Alignment.CenterVertically) { IconKey(Glyph.chevron, "Back") { if (slot != null) back() else nav.back() }; Title(if (p.title.isEmpty()) "Records" else p.title, Modifier.weight(1f), type(16, FontWeight.SemiBold)) }
        val shown = if (slot == null) songs[middle] else song
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth(if (aside) .44f else 1f).padding(start = Gap.gutter, end = Gap.gutter, bottom = edges.bottom + 10.dp).height(tall - 18.dp), Arrangement.spacedBy(2.dp)) {
            // A name of two lines takes its room from the words, never from the button under them.
            Column(Modifier.weight(1f, fill = false), Arrangement.spacedBy(2.dp)) { Roll(shown.name, type(30, FontWeight.Bold, line = 36f)); Roll(shown.by, type(22, color = Ink.soft, line = 28f)) }
            Row(Modifier.padding(top = 12.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                if (slot == null) Pill("Take it out", main = true) { take(pos.value.roundToInt()) }
                else { Pill(if (turning) "Pause" else if (mine) "Play on" else if (d.fontScale > 1.4f) "Play" else "Put the needle down", main = true) { touch() }; Pill("Put it back", Modifier.weight(1f, fill = false)) { back() } } }
        }
    }
}
private const val REACH = 7; private const val TURN = 100f
/** The record's speed outlives the loop that turns it, so stopping and starting again never jumps. */
private var spinning = 0f

private suspend fun sleeve(context: Context, s: Song, measure: TextMeasurer, density: Float): Sleeve? { val a = Arts.small(context, s.art(500)) ?: return null; val spine = Color(a.tones.main); val ink = if (spine.luminance() > .42f) Color.Black else Color.White
    val words = measure.measure(buildAnnotatedString { withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(s.name) }; append("  ${s.by}") }, type(11, color = ink, line = 13f), TextOverflow.Ellipsis, maxLines = 1, constraints = Constraints(maxWidth = (280 * density).toInt())); return Sleeve(a, words, spine) }

private val warp = Matrix(); private val pen = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG or android.graphics.Paint.ANTI_ALIAS_FLAG)
/** A sleeve: its picture on the four corners [q], and its spine along the edge at [y]. */
private fun DrawScope.sleeve(s: Sleeve?, q: FloatArray, y: Float, mid: Float, half: Float, thick: Float, alpha: Float, spine: Float, shade: Float) {
    if (s == null) { drawRoundRect(Ink.control, Offset(mid - half, y - thick / 2), Size(half * 2, thick), CornerRadius(3f), alpha = alpha * spine); return }
    if (abs(q[5] - q[1]) > 1.5f || abs(q[7] - q[1]) > 1.5f) { val b = s.art.image.asAndroidBitmap(); val bw = b.width.toFloat(); val bh = b.height.toFloat()
        if (warp.setPolyToPoly(floatArrayOf(0f, 0f, bw, 0f, bw, bh, 0f, bh), 0, q, 0, 4)) drawIntoCanvas { pen.alpha = (alpha * 255).toInt(); it.nativeCanvas.drawBitmap(b, warp, pen) }
        if (shade > 0f) drawPath(Path().apply { moveTo(q[0], q[1]); lineTo(q[2], q[3]); lineTo(q[4], q[5]); lineTo(q[6], q[7]); close() }, Color.Black, alpha * shade * 2) }
    if (spine > 0f) { val at = Offset(mid - half, y - thick / 2); drawRoundRect(s.spine, at, Size(half * 2, thick), CornerRadius(3f), alpha = alpha * spine); drawRoundRect(Brush.horizontalGradient(0f to Color.Black.copy(alpha = .28f), .12f to Color.Transparent, .5f to Color.White.copy(alpha = .16f), .88f to Color.Transparent, 1f to Color.Black.copy(alpha = .28f), startX = at.x, endX = at.x + half * 2), at, Size(half * 2, thick), CornerRadius(3f), alpha = alpha * spine)
        clipRect(at.x + thick, 0f, at.x + half * 2 - thick, size.height) { drawText(s.words, topLeft = Offset((mid - s.words.size.width / 2f).coerceAtLeast(at.x + thick * 1.4f), y - s.words.size.height / 2f), alpha = alpha * spine) } }
}

/** A record with the song's cover as its label. The light on it stays where it is while the record turns under it. */
private fun DrawScope.vinyl(at: Offset, r: Float, spin: Float, art: Art?, alpha: Float) {
    drawCircle(Ink.ground, r, at, alpha = alpha); for (i in 0..15) drawCircle(Color.White, r * (.985f - i * .033f), at, alpha = alpha * (if (i % 5 == 0) .10f else .045f), style = Stroke(1.dp.toPx() * .8f))
    val none = Color.Transparent; val lit = Color.White.copy(alpha = .17f); drawCircle(Brush.sweepGradient(0f to none, .06f to none, .14f to lit, .22f to none, .56f to none, .64f to lit, .72f to none, 1f to none, center = at), r, at, alpha = alpha)
    drawCircle(Color.White, r, at, alpha = alpha * .22f, style = Stroke(1.dp.toPx()))
    val inner = r * .44f; if (art != null) { val round = Path().apply { addOval(Rect(at, inner)) }; rotate(spin, at) { clipPath(round) { drawImage(art.image, IntOffset.Zero, IntSize(art.image.width, art.image.height), IntOffset((at.x - inner).toInt(), (at.y - inner).toInt()), IntSize((inner * 2).toInt() + 1, (inner * 2).toInt() + 1), alpha) } } } else drawCircle(Ink.control, inner, at, alpha = alpha)
    drawCircle(Color.Black, inner, at, alpha = alpha * .5f, style = Stroke(2.dp.toPx())); drawCircle(Color.Black, r * .022f, at, alpha = alpha)
}

/** The arm. Lifted, its shadow falls further away. */
private fun DrawScope.needle(t: Deckle, angle: Float, up: Boolean, alpha: Float, aside: Float) { val u = t.u; val shift = Offset(aside, 0f); val p = t.pivot + shift; val tip = t.tip(angle) + shift; val dir = (tip - p) / t.length; val back = p - dir * (u * .10f); val neck = tip - dir * (u * .085f); val drop = Offset(-.012f, .016f) * if (up) u * 1.9f else u * .7f
    drawLine(Color.Black, p + drop, tip + drop, u * .026f, StrokeCap.Round, alpha = alpha * if (up) .35f else .55f)
    drawCircle(Ink.raised, u * .072f, p, alpha = alpha); drawCircle(Color.White, u * .072f, p, alpha = alpha * .12f, style = Stroke(1.dp.toPx())); drawLine(Ink.pressed, p, back, u * .058f, StrokeCap.Round, alpha = alpha)
    val side = Offset(-dir.y, dir.x) * (u * .010f); drawLine(Brush.linearGradient(listOf(Ink.faint, Ink.text, Ink.faint), p + side, p - side), p, neck, u * .018f, StrokeCap.Round, alpha = alpha)
    drawCircle(Ink.pressed, u * .034f, p, alpha = alpha); drawLine(Ink.control, neck, tip, u * .046f, StrokeCap.Round, alpha = alpha); drawLine(Color.White, neck, tip, u * .006f, StrokeCap.Round, alpha = alpha * .35f)
}
