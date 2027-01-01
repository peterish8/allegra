package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/* What a page of choices is made of. Each one shows its answer on the next frame, says its name and state, and works from a keyboard. */

/** The white ring that shows a keyboard where it is. */
internal fun Modifier.ring(on: Boolean, shape: Shape = RoundedCornerShape(Bend.small)) = if (on) border(2.dp, Color.White.copy(alpha = .9f), shape) else this

/** On or off, with the whole row as the target. */
@Composable fun Toggle(text: String, under: String, on: Boolean, enabled: Boolean = true, set: (Boolean) -> Unit) { val touch = remember { MutableInteractionSource() }; val focused by touch.collectIsFocusedAsState()
    Row(Modifier.fillMaxWidth().ring(focused).toggleable(on, touch, null, enabled, Role.Switch, set).heightIn(min = Gap.row).padding(horizontal = Gap.gutter, vertical = 10.dp).graphicsLayer { alpha = if (enabled) 1f else .45f }, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        val long = under.length > 48
        Column(Modifier.weight(1f)) { Say(text, Type.row, lines = 3); if (under.isNotEmpty() && !long) Say(under, Type.meta, Modifier.padding(top = 2.dp), 5) }
        if (long) InfoButton("About $text", text, under, emptyList(), { false })
        Lever(on, touch) }
}
/**
 * The switch itself. Its knob has some weight: the front of it leaves first and the back follows, so it stretches on the way and
 * is round again when it lands. Under a finger it swells a little. A tick stands in it when it is on, so colour is not the only sign.
 */
@Composable private fun Lever(on: Boolean, touch: MutableInteractionSource) { val moves = LocalMoves.current; val tint = LocalTint.current; val down by touch.collectIsPressedAsState()
    val front = animateFloatAsState(if (on) 1f else 0f, moves.settle(), label = "front"); val back = animateFloatAsState(if (on) 1f else 0f, if (moves.calm) snap() else spring(.92f, 260f), label = "back"); val held = animateFloatAsState(if (down) 1f else 0f, if (down) moves.press() else moves.release(), label = "held")
    Box(Modifier.size(48.dp, 28.dp).drawBehind { val f = front.value; val b = back.value; val h = held.value; val full = size.height
        drawRoundRect(lerp(Color.White.copy(alpha = .14f), tint, b.coerceIn(0f, 1f)), cornerRadius = CornerRadius(full / 2))
        val d = full - 8.dp.toPx() + 2.dp.toPx() * h; val pad = (full - d) / 2; val way = size.width - d - 2 * pad; val left = pad + way * minOf(f, b) - 3.dp.toPx() * h * f.coerceIn(0f, 1f); val right = pad + way * maxOf(f, b) + d + 3.dp.toPx() * h * (1 - f).coerceIn(0f, 1f)
        drawRoundRect(lerp(Ink.soft, Ink.ground, f.coerceIn(0f, 1f)), Offset(left, pad), Size(right - left, d), CornerRadius(d / 2))
        if (f > .02f) glyph(Glyph.tick, Offset(right - d + d * .18f, pad + d * .18f), d * .64f, tint, f.coerceIn(0f, 1f), 2.6f) })
}
/** A box that is ticked or not. The colour grows from its middle and the tick is written on top of it. */
@Composable fun Tick(on: Boolean) { val tint = LocalTint.current; val k = animateFloatAsState(if (on) 1f else 0f, LocalMoves.current.settle(), label = "tick")
    Box(Modifier.size(24.dp).drawBehind { val v = k.value; val r = CornerRadius(7.dp.toPx()); val line = 1.5.dp.toPx(); drawRoundRect(Ink.faint, Offset(line / 2, line / 2), Size(size.width - line, size.height - line), r, Stroke(line), (1 - v).coerceIn(0f, 1f))
        if (v > .01f) { val s = size.width * (.5f + .5f * v); drawRoundRect(tint, Offset((size.width - s) / 2, (size.height - s) / 2), Size(s, s), r, alpha = v.coerceIn(0f, 1f)); val g = 18.dp.toPx() * (.4f + .6f * v); glyph(Glyph.tick, Offset((size.width - g) / 2, (size.height - g) / 2), g, Ink.ground, v.coerceIn(0f, 1f), 2.4f) } }) }

/** A few short answers fit side by side on one track; more, or longer ones, or large text, stand on one line that opens. */
internal fun sideBySide(names: List<String>, large: Boolean) = !large && names.size in 2..4 && names.sumOf { it.length } <= 32 && (names.size < 4 || names.maxOf { it.length } <= 9)

/**
 * One of a few, or some of a few. Short answers are segments of one track. Otherwise a single line says what is chosen and opens
 * where it stands, so a page is not a wall of pills.
 */
@Composable fun <T> Choice(text: String, under: String, all: List<Pair<T, String>>, on: (T) -> Boolean, set: (T) -> Unit) {
    val moves = LocalMoves.current; val large = LocalDensity.current.fontScale >= 1.3f
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        if (sideBySide(all.map { it.second }, large)) Column(Modifier.padding(horizontal = Gap.gutter, vertical = 6.dp)) {
            Say(text, Type.row, lines = 3); if (under.isNotEmpty()) Say(under, Type.meta, Modifier.padding(top = 2.dp), 5)
            val shape = RoundedCornerShape(Bend.card)
            Row(Modifier.padding(top = 10.dp).fillMaxWidth().height(IntrinsicSize.Min).clip(shape).background(Color.Black.copy(alpha = .34f)).rim(Bend.card).padding(3.dp).selectableGroup()) { for ((v, n) in all) Segment(n, on(v), Modifier.weight(1f).fillMaxHeight()) { set(v) } }
        } else {
            var open by rememberSaveable(text) { mutableStateOf(false) }; val turn = animateFloatAsState(if (open) 1f else 0f, moves.settle(), label = "open")
            val now = all.filter { on(it.first) }.joinToString { it.second }.ifEmpty { "None" }
            Row(Modifier.fillMaxWidth().heightIn(min = Gap.row).semantics { stateDescription = "$now, ${if (open) "open" else "closed"}" }.press(text, RoundedCornerShape(Bend.card), give = .99f) { open = !open }.padding(horizontal = Gap.gutter, vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { Say(text, Type.row, lines = 3); Say(now, type(13, FontWeight.SemiBold, LocalTint.current), Modifier.padding(top = 2.dp), 3) }
                Icon(Glyph.down, 16.dp, Ink.faint, Modifier.graphicsLayer { rotationZ = 180f * turn.value }) }
            AnimatedVisibility(open, enter = expandVertically(moves.open(), Alignment.Top) + fadeIn(moves.fade()), exit = shrinkVertically(moves.open(), Alignment.Top) + fadeOut(moves.fade())) {
                Column(Modifier.padding(horizontal = 10.dp).fillMaxWidth().clip(RoundedCornerShape(Bend.card)).background(Color.Black.copy(alpha = .28f)).padding(vertical = 4.dp).selectableGroup()) {
                    if (under.isNotEmpty()) Say(under, Type.meta, Modifier.padding(horizontal = 14.dp, vertical = 8.dp), 6)
                    for ((v, n) in all) { val yes = on(v)
                        Row(Modifier.fillMaxWidth().heightIn(min = Gap.touch).semantics { selected = yes }.press(n, RoundedCornerShape(Bend.small), role = Role.Tab, give = .99f) { set(v) }.padding(horizontal = 14.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                            Say(n, type(15, if (yes) FontWeight.SemiBold else FontWeight.Normal, if (yes) Ink.text else Ink.soft), Modifier.weight(1f), 3); if (yes) Icon(Glyph.tick, 18.dp, LocalTint.current) } } } }
        }
    }
}
/** One answer of the track. The chosen one is raised out of it, edged in the part's colour. */
@Composable private fun Segment(name: String, on: Boolean, modifier: Modifier, run: () -> Unit) { val tint = LocalTint.current; val k = animateFloatAsState(if (on) 1f else 0f, LocalMoves.current.settle(), label = "segment")
    Box(modifier.heightIn(min = Gap.touch).semantics { selected = on }.press(name, RoundedCornerShape(Bend.card - 3.dp), role = Role.Tab, run = run)
        .drawBehind { val v = k.value.coerceIn(0f, 1f); val r = CornerRadius((Bend.card - 3.dp).toPx()); drawRoundRect(lerp(Ink.control, tint, .16f), cornerRadius = r, alpha = v); drawRoundRect(lerp(Color.White, tint, .5f), cornerRadius = r, alpha = .38f * v, style = Stroke(1.dp.toPx())) }
        .padding(horizontal = 6.dp, vertical = 8.dp), Alignment.Center) { Say(name, type(13, FontWeight.SemiBold, if (on) Ink.text else Ink.soft, align = androidx.compose.ui.text.style.TextAlign.Center), lines = 2) } }

/** Dragging, arrow keys and a screen reader move a slider by the same steps. */
internal fun stepped(now: Float, by: Int, steps: Int) = (now + by.toFloat() / steps).coerceIn(0f, 1f)
internal fun Modifier.slides(name: String, now: Float, words: String, steps: Int, touch: MutableInteractionSource, set: (Float) -> Unit) = semantics { contentDescription = name; stateDescription = words; progressBarRangeInfo = ProgressBarRangeInfo(now, 0f..1f, steps - 1); setProgress { set(it.coerceIn(0f, 1f)); true } }
    .onKeyEvent { e -> val by = when (e.key) { Key.DirectionRight, Key.Plus, Key.Equals -> 1; Key.DirectionLeft, Key.Minus -> -1; else -> return@onKeyEvent false }; if (e.type == KeyEventType.KeyDown) set(stepped(now, by, steps)); true }.focusable(true, touch)

/** A line between two ends. The finger moves it directly and it swells while held; a tap sends it there. [live] changes the thing itself on the way, not only when let go. */
@Composable fun Slide(name: String, value: Float, left: String, right: String, words: (Float) -> String, live: Boolean = false, steps: Int = 10, set: (Float) -> Unit) {
    var held by remember { mutableFloatStateOf(-1f) }; val now = if (held >= 0) held else value; val tint = LocalTint.current; val moves = LocalMoves.current; val touch = remember { MutableInteractionSource() }; val focused by touch.collectIsFocusedAsState(); val put by rememberUpdatedState(set); val say by rememberUpdatedState(words)
    val at = animateFloatAsState(now, if (held >= 0) snap() else moves.settle(), label = "at"); val big = animateFloatAsState(if (held >= 0) 1f else 0f, if (held >= 0) moves.press() else moves.release(), label = "big")
    fun drag(x: Float, w: Int) { val v = (x / w).coerceIn(0f, 1f); val new = held < 0 || say(v) != say(held); held = v; if (live && new) put(v) }
    Column(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 4.dp)) {
        Box(Modifier.fillMaxWidth().height(Gap.touch).ring(focused, CircleShape).slides(name, now, words(now), steps, touch) { put(it) }
            .pointerInput(Unit) { detectTapGestures { put((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) { detectHorizontalDragGestures({ drag(it.x, size.width) }, { if (held >= 0) put(held); held = -1f }, { held = -1f }) { c, _ -> drag(c.position.x, size.width) } }
            .drawBehind { val k = big.value; val h = 4.dp.toPx() + 3.dp.toPx() * k; val y = size.height / 2; val r = 9.dp.toPx() + 3.dp.toPx() * k; val x = r + (size.width - 2 * r) * at.value
                drawRoundRect(Color.White.copy(alpha = .14f), Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2)); drawRoundRect(tint, Offset(0f, y - h / 2), Size(x, h), CornerRadius(h / 2))
                if (k > .01f) drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = .34f * k.coerceAtMost(1f)), Color.Transparent), Offset(x, y), r * 2.6f), r * 2.6f, Offset(x, y)); drawCircle(tint, r, Offset(x, y)) })
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) { Say(left, Type.meta, Modifier.weight(1f)); Say(words(now), Type.meta.copy(color = Ink.text)); Say(right, Type.meta.copy(textAlign = androidx.compose.ui.text.style.TextAlign.End), Modifier.weight(1f)) } }
}

/** A way deeper in. */
@Composable fun Go(text: String, under: String, run: () -> Unit) = Line(text, under, run) { Icon(Glyph.forward, 16.dp, Ink.faint, Modifier.padding(end = 12.dp)) }
@Composable fun Group(title: String, body: @Composable ColumnScope.() -> Unit) = Column(Modifier.padding(bottom = 8.dp)) { Section(title); body() }

/** A small coloured sign, as beside every part of Settings. Its corners and its drawing keep their share of whatever size it has, so it can grow on the way to a page. */
@Composable fun Sign(icon: Path, tint: Color, size: Dp, modifier: Modifier = Modifier, solid: Boolean = false) = Box(modifier.size(size).clip(RoundedCornerShape(30)).drawBehind { drawRect(tint.copy(alpha = .16f)); val s = this.size.width * .52f; val at = Offset((this.size.width - s) / 2, (this.size.height - s) / 2)
    if (solid) withTransform({ translate(at.x, at.y); scale(s / 24f, s / 24f, Offset.Zero) }) { drawPath(icon, tint) } else glyph(icon, at, s, tint) })
/** A way to a page of its own. Its sign grows into that page's, see [Crest], and comes back to this row. */
@Composable fun Way(text: String, under: String, icon: Path, to: Place, solid: Boolean = false, tint: Color = LocalTint.current) { val lift = rememberLift()
    Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = Gap.row).press(text, RoundedCornerShape(Bend.card), give = .985f) { lift.open(to) }.padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Sign(icon, tint, 40.dp, Modifier.leaves(lift, to), solid); Column(Modifier.weight(1f)) { Say(text, Type.row, lines = 2); if (under.isNotEmpty()) Say(under, Type.meta, Modifier.padding(top = 2.dp), 4) }; Icon(Glyph.forward, 16.dp, Ink.faint) }
}
/** The head of a page that a [Way] leads to: the same sign, larger, then what the page is for. */
@Composable fun Crest(place: String, icon: Path, tint: Color, title: String, under: String, solid: Boolean = false) = Column {
    val nav = LocalApp.current.nav
    Row(Modifier.padding(top = LocalEdges.current.top + 4.dp, start = 4.dp)) { if (nav.stack.isNotEmpty()) IconKey(Glyph.chevron, "Back") { nav.back() } }
    Column(Modifier.padding(start = Gap.gutter, end = Gap.gutter, top = 8.dp, bottom = 12.dp), Arrangement.spacedBy(6.dp)) { Sign(icon, tint, 72.dp, Modifier.lands(place), solid); Title(title, Modifier.padding(top = 10.dp), Type.page); if (under.isNotEmpty()) Say(under, type(15, color = Ink.soft, line = 22f), lines = 8) }
}
/** Things that belong together, on one piece of dark glass. */
@Composable fun Slab(modifier: Modifier = Modifier, tint: Color = LocalTint.current, body: @Composable ColumnScope.() -> Unit) = Column(modifier.padding(horizontal = Gap.gutter, vertical = 5.dp).fillMaxWidth().clip(RoundedCornerShape(Bend.card)).background(Ink.glass).rim(Bend.card).padding(vertical = 8.dp)) {
    androidx.compose.runtime.CompositionLocalProvider(LocalTint provides tint) { body() } }
@Composable fun SlabTitle(text: String, under: String = "") = Column(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp)) { Title(text, style = type(16, androidx.compose.ui.text.font.FontWeight.SemiBold)); if (under.isNotEmpty()) Say(under, Type.meta, Modifier.padding(top = 2.dp), 6) }

/**
 * The player as it will look, small: the cover fills it or floats, the buttons lie in a row or on a wheel, and a cover that may
 * move takes one breath to show it. It turns with the switches under it, so nobody has to go and look.
 */
@Composable fun SmallPlayer(art: String, full: Boolean, wheel: Boolean, moving: Boolean, modifier: Modifier = Modifier) { val moves = LocalMoves.current; val tint = LocalTint.current
    val k = animateFloatAsState(if (full) 1f else 0f, moves.open(), label = "full"); val w = animateFloatAsState(if (wheel) 1f else 0f, moves.open(), label = "wheel"); val life = remember { Animatable(0f) }; val was = remember { booleanArrayOf(moving) }
    LaunchedEffect(moving) { if (moving && !was[0] && !moves.calm) { life.snapTo(0f); life.animateTo(1f, tween(2_600, easing = LinearEasing)) } else life.snapTo(0f); was[0] = moving }
    Box(modifier.size(132.dp, 232.dp).clip(RoundedCornerShape(Bend.card)).background(Ink.ground).rim(Bend.card)) {
        val card = remember { object : Shape { override fun createOutline(size: Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection, density: androidx.compose.ui.unit.Density) = androidx.compose.ui.graphics.Outline.Rounded(androidx.compose.ui.geometry.RoundRect(androidx.compose.ui.geometry.Rect(0f, 0f, size.width, size.height), CornerRadius(with(density) { 18.dp.toPx() } * (1 - k.value)))) } }
        Box(Modifier.size(132.dp).graphicsLayer { val f = k.value; val s = .77f + .23f * f; scaleX = s; scaleY = s; translationY = 15.dp.toPx() * (1 - f); shape = card; clip = true }) {
            Cover(art, 132.dp, Modifier.graphicsLayer { val t = life.value; val a = kotlin.math.sin(t * 2 * Math.PI.toFloat()); val e = kotlin.math.sin(t * Math.PI.toFloat()); val s = 1f + .14f * e; scaleX = s; scaleY = s; rotationZ = 5f * a; transformOrigin = TransformOrigin.Center }, 0.dp)
            // The cover melts into the page, as it does in the player.
            Box(Modifier.size(132.dp).drawBehind { drawRect(Brush.verticalGradient(.45f to Color.Transparent, 1f to Ink.ground), alpha = k.value.coerceIn(0f, 1f)) }) }
        Box(Modifier.size(132.dp, 232.dp).drawBehind { val x = 15.dp.toPx(); val r = CornerRadius(4.dp.toPx()); val y = 142.dp.toPx() - 8.dp.toPx() * w.value; val wide = size.width - 2 * x; val q = w.value; val c = Offset(size.width / 2, 192.dp.toPx())
            drawRoundRect(Ink.text, Offset(x, y), Size(wide * .62f, 7.dp.toPx()), r); drawRoundRect(Ink.faint, Offset(x, y + 12.dp.toPx()), Size(wide * .4f, 5.dp.toPx()), r)
            drawRoundRect(Color.White.copy(alpha = .16f), Offset(x, y + 26.dp.toPx()), Size(wide, 2.dp.toPx()), r, alpha = 1 - q); drawRoundRect(tint, Offset(x, y + 26.dp.toPx()), Size(wide * .4f, 2.dp.toPx()), r, alpha = 1 - q)
            drawCircle(Ink.raised, 33.dp.toPx() * (.7f + .3f * q), c, q.coerceIn(0f, 1f)); drawCircle(Color.White.copy(alpha = .14f), 33.dp.toPx() * (.7f + .3f * q), c, q.coerceIn(0f, 1f), Stroke(1.dp.toPx()))
            drawCircle(lerp(Ink.text, tint, q), 15.dp.toPx() - 1.dp.toPx() * q, c); glyph(Glyph.play, c - Offset(8.dp.toPx(), 8.5.dp.toPx()), 17.dp.toPx(), Ink.ground, fill = true)
            val far = 38.dp.toPx() - 14.dp.toPx() * q; val s = 15.dp.toPx() - 5.dp.toPx() * q; glyph(Glyph.back, Offset(c.x - far - s / 2, c.y - s / 2), s, Ink.text, fill = true); glyph(Glyph.skip, Offset(c.x + far - s / 2, c.y - s / 2), s, Ink.text, fill = true) })
    } }
