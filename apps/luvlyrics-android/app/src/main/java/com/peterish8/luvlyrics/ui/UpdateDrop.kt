package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.R
import com.peterish8.luvlyrics.update.Updates
import kotlinx.coroutines.launch

/** Where the app's mark was touched, so the panel can come out of that very place. */
internal val MarkSpot = Spot()

/** The panel between the mark's own circle, at [x] 0, and its whole self, at 1. It spreads sideways first and then unrolls down. */
private class Unroll(val x: Float, val mark: Rect) : Shape {
    fun at(size: Size, density: Density): RoundRect {
        val wide = (x * 1.7f).coerceIn(0f, 1f); val e = 1 - (1 - wide) * (1 - wide)
        val box = Rect(mark.left * (1 - e), mark.top * (1 - e), mark.right + (size.width - mark.right) * e, mark.bottom + (size.height - mark.bottom) * x)
        val round = with(density) { Bend.sheet.toPx() }; val c = CornerRadius(mark.width / 2 + (round - mark.width / 2) * e)
        // At rest its top corners are square: it hangs from the top edge of the screen.
        val top = CornerRadius(c.x * (1 - e * e * e))
        return RoundRect(box, top, top, c, c)
    }
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = Outline.Rounded(at(size, density))
}

/**
 * What is new, let down from the app's mark: the mark stays where it was as the handle, the panel comes out of it and unrolls,
 * and the words follow. It goes back the same way, by the mark, by a push upwards, by a tap outside or by Back.
 */
@OptIn(ExperimentalLayoutApi::class) @Composable fun NewsCard() {
    val app = LocalApp.current; val nav = app.nav; val moves = LocalMoves.current; val run = rememberCoroutineScope(); val open = nav.sheet == Sheet.News; val k = remember { Animatable(0f) }; val room = LocalLight.current
    LaunchedEffect(open) { k.animateTo(if (open) 1f else 0f, moves.open()) }
    val gone by remember { derivedStateOf { k.value <= 0f } }
    if (!open && gone) return
    val size = remember { floatArrayOf(600f) }
    val drag = rememberDraggableState { by -> run.follow { k.snapTo((k.value + by / size[0]).coerceIn(0f, 1f)) } }
    val let: suspend (Float) -> Unit = { v -> if (v < -700 || (v < 700 && k.value < .72f)) { nav.show(null); k.animateTo(0f, moves.open(), v / size[0]) } else k.animateTo(1f, moves.open(), v / size[0]) }
    val u = app.updates; val r = u.latest; val newer = u.step != Updates.Step.Idle && u.step != Updates.Step.Checking
    // With less motion the panel is simply there, and fades.
    fun x() = if (moves.calm) 1f else (k.value * (1 - .12f * nav.backing)).coerceIn(0f, 1f)
    fun words() = if (moves.calm) 1f else ((x() - .45f) / .5f).coerceIn(0f, 1f)
    BoxWithConstraints(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = .62f * k.value.coerceIn(0f, 1f)) }.semantics { contentDescription = "Close" }.pointerInput(Unit) { detectTapGestures { nav.show(null) } }, Alignment.TopEnd) {
        val d = LocalDensity.current; val top = LocalEdges.current.top
        // The mark's place on the screen. Without one, the place it has at the head of Stream.
        val spot = remember(open) { MarkSpot.rect() }
        val markTop = with(d) { spot?.top?.toDp()?.coerceAtLeast(top) ?: (top + 12.dp) }; val markEnd = with(d) { spot?.let { (constraints.maxWidth - it.right).toDp() } ?: 12.dp }
        val wide = minOf(maxWidth - 16.dp, 420.dp); val after = (markEnd - 8.dp).coerceAtLeast(0.dp)
        val mark = with(d) { val right = (wide - after - 4.dp).toPx(); val y = (markTop + 4.dp).toPx(); Rect(right - 40.dp.toPx(), y, right, y + 40.dp.toPx()) }
        Column(Modifier.padding(horizontal = 8.dp).widthIn(max = wide).fillMaxWidth().heightIn(max = maxHeight - 48.dp).onSizeChanged { size[0] = it.height.toFloat().coerceAtLeast(1f) }
            .graphicsLayer { alpha = if (moves.calm) k.value.coerceIn(0f, 1f) else 1f; clip = true; shape = Unroll(x(), mark) }
            .drawWithContent { val edge = Unroll(x(), mark).at(this.size, this)
                drawRect(Ink.raised); drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = .07f), Color.White.copy(alpha = .02f))))
                drawRect(Brush.radialGradient(listOf(room.main.copy(alpha = .24f), Color.Transparent), mark.center, this.size.width * .8f))
                drawContent()
                drawPath(Path().apply { addRoundRect(edge) }, Color.White.copy(alpha = .16f), style = Stroke(1.dp.toPx())) }
            .pointerInput(Unit) { detectTapGestures { } }.semantics { paneTitle = "App updates" }
            .draggable(drag, Orientation.Vertical, onDragStopped = { v -> run.launch { let(v) } })) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, top = markTop, end = after), Arrangement.spacedBy(8.dp), Alignment.Top) {
                Column(Modifier.weight(1f).padding(top = 6.dp).graphicsLayer { alpha = words() }) {
                    Say(when { u.step == Updates.Step.Ready -> "Ready to install"; newer -> "There is a newer one"; r == null -> "LuvLyrics ${u.installed}"; else -> "You have the newest" }, type(22, FontWeight.Bold, line = 28f), Modifier.semantics { heading() }, 3)
                    Say(if (newer && r != null) "LuvLyrics ${r.version}. This phone has ${u.installed}." else if (r == null) "Look whether there is a newer one." else "LuvLyrics ${u.installed}", Type.meta, Modifier.padding(top = 2.dp), 3) }
                // The mark itself, lit and a little turned: touching it lets the panel go back in.
                Box(Modifier.size(Gap.touch).semantics { contentDescription = "Close updates" }.press("Close updates", CircleShape, give = .92f) { nav.show(null) }, Alignment.Center) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(Color.Black).drawBehind { val x = x(); drawCircle(lerp(Color.White.copy(alpha = .18f), room.main, x), this.size.width / 2 - 1.dp.toPx(), style = Stroke((1f + x).dp.toPx())) }, Alignment.Center) {
                        Image(painterResource(R.drawable.logo), null, Modifier.size(24.dp).graphicsLayer { rotationZ = -18f * x() }) } }
            }
            val scroll = rememberScrollState()
            Column(Modifier.weight(1f, fill = false).graphicsLayer { val a = words(); alpha = a; translationY = (a - 1) * 14.dp.toPx() }.verticalScroll(scroll, enabled = scroll.maxValue > 0).padding(horizontal = 20.dp)) {
                r?.notes?.firstOrNull()?.let { n -> Column(Modifier.padding(top = 14.dp), Arrangement.spacedBy(8.dp)) { Say("New in ${n.version}", type(13, FontWeight.SemiBold))
                    for (line in n.items.take(4)) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { Box(Modifier.padding(top = 8.dp).size(5.dp).clip(CircleShape).drawBehind { drawRect(room.main) }); Say(line, type(14, color = Ink.soft, line = 20f), Modifier.weight(1f), 4) } } }
                if (u.step == Updates.Step.Loading) Box(Modifier.padding(top = 18.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = .14f)).drawBehind { drawRect(Ink.text, size = Size(this.size.width * u.progress.coerceIn(0f, 1f), this.size.height)) })
                if (u.say.isNotEmpty()) Say(u.say, Type.meta, Modifier.padding(top = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }, 5)
                FlowRow(Modifier.padding(top = 18.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                    when (u.step) { Updates.Step.Idle -> Pill("Check now", main = true, enabled = app.online) { u.check() }; Updates.Step.Checking -> Pill("Checking", main = true, enabled = false) { }; Updates.Step.Found -> Pill("Download", main = true, icon = Glyph.download, enabled = app.online) { u.download() }; Updates.Step.Loading -> Pill("Stop") { u.stop() }; Updates.Step.Ready -> Pill("Install", main = true) { u.install() } }
                    Pill("All updates") { nav.push(Place(Kind.Updates)) } }
            }
            Box(Modifier.fillMaxWidth().padding(vertical = 14.dp), Alignment.Center) { Box(Modifier.size(36.dp, 5.dp).clip(CircleShape).background(Color.White.copy(alpha = .3f))) }
        }
    }
}
