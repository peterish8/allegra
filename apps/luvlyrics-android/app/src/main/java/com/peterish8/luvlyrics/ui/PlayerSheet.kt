package com.peterish8.luvlyrics.ui

import android.Manifest
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.clock
import com.peterish8.luvlyrics.play.Repeat
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** A new outline for every frame, so the layer knows it has changed. */
private class Grown(of: Shape) : Shape by of
private fun mix(a: Float, b: Float, k: Float) = a + (b - a) * k

/**
 * The mini player and the full player are one object. At rest it is the strip above the bar; a tap or an upward pull grows the
 * same surface to the whole screen, and the same cover travels to its place. It can turn back at any point.
 */
@Composable fun PlayerSheet(foot: Dp) {
    val app = LocalApp.current; val song = app.player.song ?: return
    val nav = app.nav; val moves = LocalMoves.current; val run = rememberCoroutineScope(); val d = LocalDensity.current
    val open = remember { Animatable(if (nav.deck == Deck.Closed) 0f else 1f) }
    LaunchedEffect(nav.deck != Deck.Closed) { open.animateTo(if (nav.deck == Deck.Closed) 0f else 1f, moves.open()) }
    val grown by remember { derivedStateOf { open.value > .001f } }; val small by remember { derivedStateOf { open.value < .5f } }
    val glow = Glow.of(song.art(150)) ?: Ink.control

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat(); val wide = maxWidth > 700.dp
        val side = with(d) { 8.dp.toPx() }; val mini = with(d) { Gap.mini.toPx() }; val top0 = h - with(d) { (foot + Gap.nav).toPx() } - mini
        val shape = remember(w, h, side, mini) { object : Shape { override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
            val k = open.value.coerceIn(0f, 1f); val r = with(density) { mix(12.dp.toPx(), 0f, k) }; return Outline.Rounded(RoundRect(Rect(side * (1 - k), 0f, w - side * (1 - k), mix(mini, h, k)), CornerRadius(r))) } } }
        val drag = rememberDraggableState { by -> run.launch { open.snapTo((open.value - by / top0).coerceIn(0f, 1f)) } }
        // `size` in the layer is what the outline is made from, so reading `open` there redraws without laying anything out again.
        Box(Modifier.fillMaxSize().graphicsLayer { val k = open.value; translationY = top0 * (1 - k); this.shape = Grown(shape); clip = true }
            .draggable(drag, Orientation.Vertical, onDragStopped = { v ->
                // Already open: a flick up shows the words, and a flick down from them or the queue goes back to the cover.
                if (nav.deck == Deck.Player && open.value > .98f && v < -800) { launch { open.animateTo(1f, moves.open()) }; nav.deck(Deck.Lyrics); return@draggable }
                if ((nav.deck == Deck.Lyrics || nav.deck == Deck.Queue) && v > 800) { launch { open.animateTo(1f, moves.open()) }; nav.deck(Deck.Player); return@draggable }
                val to = if (v < -800) true else if (v > 800) false else open.value > if (nav.deck == Deck.Closed) .25f else .75f
                // The spring starts at the speed the finger had.
                launch { open.animateTo(if (to) 1f else 0f, moves.open(), -v / top0) }; if (to != (nav.deck != Deck.Closed)) nav.deck(if (to) Deck.Player else Deck.Closed)
            })
            .drawBehind { val k = open.value.coerceIn(0f, 1f); drawRect(lerp(lerp(Ink.control, glow, .16f), Ink.ground, k)); if (k > 0f) drawRect(Brush.verticalGradient(0f to glow.copy(alpha = .42f * k), .62f to glow.copy(alpha = .06f * k), 1f to Color.Transparent)) }) {
            if (grown) Box(Modifier.fillMaxSize().graphicsLayer { alpha = ((open.value - .35f) / .65f).coerceIn(0f, 1f) }) { Full(song, wide) }
            if (small) MiniRow(song, Modifier.padding(horizontal = 8.dp).graphicsLayer { alpha = (1 - open.value * 3.2f).coerceIn(0f, 1f) }) { nav.deck(Deck.Player) }
            // The one cover, from the strip to the page.
            val at = coverAt(w, h, d, LocalEdges.current.top, foot, wide); val s0 = with(d) { Gap.cover.toPx() }; val from = with(d) { 16.dp.toPx() }
            Box(Modifier.graphicsLayer {
                val k = open.value; val s = mix(s0, at.width, k) / at.width; transformOrigin = TransformOrigin(0f, 0f); scaleX = s; scaleY = s
                translationX = mix(from, at.left, k); translationY = mix((mini - s0) / 2, at.top, k); alpha = if (nav.deck == Deck.Lyrics || nav.deck == Deck.Queue) 0f else 1f
            // Only where the cover can be seen: hidden behind the words or the queue it must not take their touches.
            }.size(with(d) { at.width.toDp() }).then(if (small || nav.deck != Deck.Player) Modifier else Modifier.pointerInput(song.ref) {
                var x = 0f; detectHorizontalDragGestures(onDragStart = { x = 0f }, onDragEnd = { if (x < -120) app.player.next() else if (x > 120) app.player.back() }) { _, by -> x += by }
            }.pointerInput(song.ref) {
                // Twice on the left goes back five seconds, twice on the right goes on.
                detectTapGestures(onDoubleTap = { o -> app.player.seek((app.player.position() + if (o.x < size.width / 2) -5f else 5f).coerceIn(0f, app.player.length())) })
            }).clearAndSetSemantics { }) { Cover(song.art(500), with(d) { at.width.toDp() }, corner = 12.dp) }
        }
        LaunchedEffect(nav.deck) { if (nav.deck != Deck.Lyrics) PlayerTools.fullLyrics = false; if (nav.deck == Deck.Closed) { PlayerTools.open = false; PlayerTools.ambient = false } }
        PlayerExtras(song)
    }
}

/** Where the big cover sits. The page leaves exactly this space for it. */
private fun coverAt(w: Float, h: Float, d: Density, top: Dp, foot: Dp, wide: Boolean): Rect = with(d) {
    val y = (top + 60.dp).toPx(); val room = h - y - (foot + 330.dp).toPx()
    val s = if (wide) minOf(w * .42f, h - y - (foot + 40.dp).toPx()) else minOf(w - 48.dp.toPx(), room.coerceAtLeast(120.dp.toPx())); val x = if (wide) w * .04f else (w - s) / 2
    Rect(Offset(x, y), Size(s, s))
}

@Composable private fun MiniRow(s: Song, modifier: Modifier, onOpen: () -> Unit) { val app = LocalApp.current; val p = app.player; val permit = LocalPermit.current
    // A sideways swipe skips, as in the full player.
    Box(modifier.fillMaxWidth().height(Gap.mini).pointerInput(s.ref) { var x = 0f; detectHorizontalDragGestures(onDragStart = { x = 0f }, onDragEnd = { if (x < -120) p.next() else if (x > 120) p.back() }) { _, by -> x += by } }) {
        Row(Modifier.fillMaxSize().semantics { customActions = listOf(CustomAccessibilityAction("Next song") { p.next(); true }, CustomAccessibilityAction("Previous song") { p.back(); true }) }.press(hold = { app.nav.show(Sheet.SongMenu(s)) }, holdName = "More", name = "Open the player, ${s.name}, ${s.by}", shape = RoundedCornerShape(12.dp), give = 1f, run = onOpen).padding(start = 8.dp + Gap.cover + 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Say(s.name, Type.rowOn); Say(if (p.waiting) "Waiting for the network" else if (p.outside?.away == true) "On ${p.outside?.name}" else s.by, Type.meta) }
            IconKey(if (p.playing) Glyph.pause else Glyph.play, if (p.playing) "Pause" else "Play", fill = !p.playing) { if (!p.playing) permit(Manifest.permission.POST_NOTIFICATIONS) {}; p.toggle() }
            IconKey(Glyph.skip, "Next song", fill = true) { p.next() }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 10.dp).height(2.dp).drawBehind { p.beat; val k = (p.position() / p.length().coerceAtLeast(1f)).coerceIn(0f, 1f); drawRect(Color.White.copy(alpha = .14f)); drawRect(Ink.text, size = Size(size.width * k, size.height)) })
    }
}

@Composable private fun Full(s: Song, wide: Boolean) {
    val app = LocalApp.current; val nav = app.nav; val p = app.player; val d = LocalDensity.current; val edges = LocalEdges.current
    Column(Modifier.fillMaxSize().padding(top = edges.top + 4.dp)) {
        val full = nav.deck == Deck.Lyrics && PlayerTools.fullLyrics
        if (!full) Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconKey(Glyph.down, "Close the player") { nav.deck(Deck.Closed) }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) { Say(when (nav.deck) { Deck.Lyrics -> "Lyrics"; Deck.Queue -> "Up next"; else -> if (p.from.isEmpty()) "Now playing" else if (p.outside?.away == true) "Playing on" else "Playing from" }, Type.meta); if (nav.deck == Deck.Player && p.from.isNotEmpty()) Say(p.from, Type.rowOn) }
            IconKey(Glyph.more, "More for ${s.name}") { nav.show(Sheet.SongMenu(s)) }
        }
        when (nav.deck) {
            Deck.Lyrics -> LyricsPage(s, Modifier.weight(1f))
            Deck.Queue -> QueuePage(Modifier.weight(1f))
            else -> BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                // The strip of the page the cover does not use, whatever the screen's shape.
                if (wide) Row(Modifier.fillMaxSize()) { Spacer(Modifier.weight(.48f)); Column(Modifier.weight(.52f).fillMaxSize().padding(end = 32.dp), Arrangement.Center) { Controls(s) } }
                else Column(Modifier.fillMaxSize().padding(bottom = 8.dp), Arrangement.Bottom) { Controls(s) }
            }
        }
        if (nav.deck != Deck.Player && nav.deck != Deck.Closed && !full) Compact()
        Spacer(Modifier.height(with(d) { edges.bottom - Gap.nav - Gap.mini - 24.dp }))
    }
}

@Composable private fun Controls(s: Song) {
    val app = LocalApp.current; val p = app.player; val nav = app.nav; val liked = app.library.isLiked(s)
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Title(s.name, style = type(24, androidx.compose.ui.text.font.FontWeight.Bold)); Box(Modifier.press("Go to ${s.leadArtist}", enabled = !s.onPhone) { nav.push(Place(Kind.Artist, s.leadArtist, s.leadArtist)) }.padding(vertical = 4.dp)) { Say(s.by, type(15, color = Color.White.copy(alpha = .7f))) } }
        Heart(liked) { app.library.toggleLike(s) }
    }
    Seek(Modifier.padding(horizontal = 24.dp, vertical = 6.dp))
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        IconKey(Glyph.shuffle, "Shuffle", color = if (p.shuffle) Ink.text else Color.White.copy(alpha = .45f), state = if (p.shuffle) "On" else "Off") { p.changeShuffle(!p.shuffle) }
        IconKey(Glyph.back, "Previous song", size = 30.dp, fill = true) { p.back() }
        PlayKey(68.dp)
        IconKey(Glyph.skip, "Next song", size = 30.dp, fill = true) { p.next() }
        Box { IconKey(Glyph.repeat, "Repeat", color = if (p.repeat != Repeat.Off) Ink.text else Color.White.copy(alpha = .45f), state = when (p.repeat) { Repeat.Off -> "Off"; Repeat.All -> "All songs"; Repeat.One -> "This song" }) { p.cycleRepeat() }; if (p.repeat == Repeat.One) Say("1", Type.tiny, Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 8.dp)) }
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), Arrangement.SpaceBetween) {
        IconKey(Glyph.moon, "Sleep timer", state = if (p.sleepLeft > 0) "${clock((p.sleepLeft / 1000).toInt())} left" else if (p.pauseAtEnd) "At the end of this song" else "Off", color = if (p.sleepLeft > 0 || p.pauseAtEnd) Ink.text else Color.White.copy(alpha = .6f)) { nav.show(Sheet.Sleep) }
        Pill("Lyrics", icon = Glyph.words) { nav.deck(Deck.Lyrics) }
        IconKey(Glyph.devices, "Devices", state = app.connect.view.active?.name, color = if (app.connect.view.far) Ink.text else Color.White.copy(alpha = .6f)) { nav.show(Sheet.Devices) }
        IconKey(Glyph.queue, "Up next", color = Color.White.copy(alpha = .8f)) { nav.deck(Deck.Queue) }
        IconKey(Glyph.settings, "Sound and player tools", color = Color.White.copy(alpha = .6f)) { PlayerTools.open = true }
    }
}

/** Play and seek for the lyrics and the queue, so neither page takes the controls away. */
@Composable private fun Compact() { val p = LocalApp.current.player; Column { Seek(Modifier.padding(horizontal = 24.dp)); Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { IconKey(Glyph.back, "Previous song", size = 26.dp, fill = true) { p.back() }; PlayKey(56.dp); IconKey(Glyph.skip, "Next song", size = 26.dp, fill = true) { p.next() } } } }

@Composable private fun PlayKey(size: Dp) { val p = LocalApp.current.player; val permit = LocalPermit.current
    Box(Modifier.size(size).semantics { contentDescription = if (p.playing) "Pause" else "Play"; if (p.waiting) stateDescription = "Waiting for the network" }.press(null, CircleShape, give = .92f) { if (!p.playing) permit(Manifest.permission.POST_NOTIFICATIONS) {}; p.toggle() }.background(Ink.text), Alignment.Center) { if (p.waiting) Pulse() else Icon(if (p.playing) Glyph.pause else Glyph.play, size * .42f, Ink.ground, fill = !p.playing) } }

/** A quiet sign that sound is on its way. */
@Composable private fun Pulse() { val calm = LocalMoves.current.calm; val k = remember { Animatable(.35f) }
    LaunchedEffect(calm) { if (!calm) k.animateTo(1f, androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(600), androidx.compose.animation.core.RepeatMode.Reverse)) }
    Box(Modifier.size(14.dp).graphicsLayer { alpha = k.value }.clip(CircleShape).background(Ink.ground)) }

/** The heart gives a small beat when it is filled, and only then. */
@Composable fun Heart(on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) { val moves = LocalMoves.current; val s = remember { Animatable(1f) }; var was by remember { mutableStateOf(on) }
    LaunchedEffect(on) { if (on && !was) { s.snapTo(.72f); s.animateTo(1f, moves.release()) }; was = on }
    IconKey(Glyph.heart, if (on) "Remove from Liked songs" else "Add to Liked songs", modifier.graphicsLayer { scaleX = s.value; scaleY = s.value }, fill = on, onClick = onClick) }

/** Drag or tap to move. The time follows the finger; the sound follows when it lifts. */
@Composable private fun Seek(modifier: Modifier) {
    val p = LocalApp.current.player; var held by remember { mutableFloatStateOf(-1f) }; val length = p.length().coerceAtLeast(1f)
    fun now(): Float { p.beat; return if (held >= 0) held * length else p.position() }
    Column(modifier) {
        Box(Modifier.fillMaxWidth().height(36.dp).semantics { contentDescription = "Position"; val at = now(); stateDescription = "${clock(at.roundToInt())} of ${clock(length.roundToInt())}"; progressBarRangeInfo = ProgressBarRangeInfo(at.coerceIn(0f, length), 0f..length); customActions = listOf(CustomAccessibilityAction("Forward 10 seconds") { p.seek((now() + 10).coerceAtMost(length)); true }, CustomAccessibilityAction("Back 10 seconds") { p.seek((now() - 10).coerceAtLeast(0f)); true }); setProgress { p.seek(it.coerceIn(0f, length)); true } }
            .pointerInput(length) { detectTapGestures { p.seek(it.x / size.width * length) } }
            .pointerInput(length) { detectHorizontalDragGestures({ held = (it.x / size.width).coerceIn(0f, 1f) }, { if (held >= 0) p.seek(held * length); held = -1f }, { held = -1f }) { c, _ -> held = (c.position.x / size.width).coerceIn(0f, 1f) } }
            .drawBehind {
                val t = 4.dp.toPx(); val y = size.height / 2; val k = (now() / length).coerceIn(0f, 1f); val b = (p.buffered() / length).coerceIn(0f, 1f); val r = CornerRadius(t / 2)
                drawRoundRect(Color.White.copy(alpha = .16f), Offset(0f, y - t / 2), Size(size.width, t), r); drawRoundRect(Color.White.copy(alpha = .16f), Offset(0f, y - t / 2), Size(size.width * b, t), r); drawRoundRect(Ink.text, Offset(0f, y - t / 2), Size(size.width * k, t), r)
                drawCircle(Ink.text, (if (held >= 0) 8.dp else 5.dp).toPx(), Offset(size.width * k, y))
            })
        Row(Modifier.fillMaxWidth().clearAndSetSemantics { }, Arrangement.SpaceBetween) { Say(clock(now().roundToInt()), Type.meta); Say(clock(length.roundToInt()), Type.meta) }
    }
}
