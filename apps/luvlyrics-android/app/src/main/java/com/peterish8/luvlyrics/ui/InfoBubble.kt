package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties

/** Where the bubble stands: under the button, or above it when there is no room, never closer than [edge] to the sides. */
private class Beside(private val edge: Int, private val said: (x: Float, above: Boolean) -> Unit) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val middle = anchorBounds.center.x
        val x = (middle - popupContentSize.width / 2).coerceIn(edge, (windowSize.width - popupContentSize.width - edge).coerceAtLeast(edge))
        val above = anchorBounds.bottom + popupContentSize.height > windowSize.height - edge && anchorBounds.top - popupContentSize.height >= edge
        said((middle - x).toFloat(), above)
        return IntOffset(x, if (above) anchorBounds.top - popupContentSize.height else anchorBounds.bottom)
    }
}

/**
 * A small "i" that opens a bubble of glass with a little pointer. It grows out of the button on a soft spring and goes back
 * into it: touching outside, Back, its own cross or a page that starts to scroll all close it. No dark veil, no dialog.
 */
@Composable fun InfoButton(name: String, title: String, text: String, facts: List<String>, scrolling: () -> Boolean, modifier: Modifier = Modifier) {
    var open by rememberSaveable { mutableStateOf(false) }; val k = remember { Animatable(0f) }; val moves = LocalMoves.current
    var tip by remember { mutableStateOf(0f) }; var above by remember { mutableStateOf(false) }
    LaunchedEffect(open) { k.animateTo(if (open) 1f else 0f, if (moves.calm) moves.fade() else if (open) moves.release() else moves.settle()) }
    LaunchedEffect(open) { if (open) snapshotFlow(scrolling).collect { if (it) open = false } }
    Box(modifier.size(Gap.touch).semantics { contentDescription = name; stateDescription = if (open) "Open" else "Closed" }.press(name, CircleShape, give = .86f) { open = !open }, Alignment.Center) {
        Box(Modifier.size(30.dp).drawBehind { drawCircle(Color.White.copy(alpha = if (open) .20f else .10f)) }, Alignment.Center) { Solid(Ion.info, 18.dp) }
        // It stays until it has shrunk back into the button.
        if (open || k.value > .01f) {
            val edge = with(LocalDensity.current) { Gap.gutter.roundToPx() }
            val place = remember(edge) { Beside(edge) { x, up -> tip = x; above = up } }
            val screen = LocalConfiguration.current
            Popup(place, { open = false }, PopupProperties(focusable = true)) {
                Bubble(title, text, facts, minOf(320, screen.screenWidthDp - 32).dp, (screen.screenHeightDp * .6f).dp, tip, above,
                    Modifier.graphicsLayer {
                        val v = k.value; alpha = (v * 1.6f).coerceIn(0f, 1f)
                        if (!moves.calm) { val s = .55f + .45f * v; scaleX = s; scaleY = s; transformOrigin = TransformOrigin(if (size.width > 0) tip / size.width else .5f, if (above) 1f else 0f) }
                    }) { open = false }
            }
        }
    }
}

/** The glass itself: one outline for the box and its pointer, so the hairline runs round both. */
@Composable private fun Bubble(title: String, text: String, facts: List<String>, wide: androidx.compose.ui.unit.Dp, tall: androidx.compose.ui.unit.Dp, tip: Float, above: Boolean, modifier: Modifier, close: () -> Unit) {
    val point = 9.dp
    Column(modifier.width(wide).heightIn(max = tall).semantics { paneTitle = "About $title" }.drawBehind {
        val p = point.toPx(); val r = CornerRadius(Bend.card.toPx())
        val body = Rect(0f, if (above) 0f else p, size.width, size.height - if (above) p else 0f)
        val x = tip.coerceIn(Bend.card.toPx() + p, (size.width - Bend.card.toPx() - p).coerceAtLeast(Bend.card.toPx() + p))
        val base = if (above) body.bottom - 1 else body.top + 1; val end = if (above) size.height else 0f
        val box = Path().apply { addRoundRect(RoundRect(body, r)) }
        val arrow = Path().apply { moveTo(x - p * 1.2f, base); lineTo(x, end); lineTo(x + p * 1.2f, base); close() }
        val all = Path.combine(PathOperation.Union, box, arrow)
        drawPath(all, Ink.raised, alpha = .97f)
        drawPath(all, Brush.verticalGradient(listOf(Color.White.copy(alpha = .10f), Color.White.copy(alpha = .03f))))
        drawPath(all, Color.White.copy(alpha = .18f), style = Stroke(1.dp.toPx()))
    }.padding(top = if (above) 0.dp else point, bottom = if (above) point else 0.dp)) {
        Row(Modifier.padding(start = 18.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Say("About", type(13, androidx.compose.ui.text.font.FontWeight.SemiBold, Ink.soft), Modifier.weight(1f))
            IconKey(Glyph.close, "Close", size = 16.dp, color = Ink.soft, onClick = close)
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = 16.dp), Arrangement.spacedBy(4.dp)) {
            Say(text, type(15, line = 22f), Modifier.padding(bottom = 8.dp), 40)
            for (f in facts) Say(f, Type.meta, lines = 3)
        }
    }
}
