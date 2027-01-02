package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import coil3.request.crossfade
import android.graphics.Bitmap
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.peterish8.luvlyrics.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

/*
 * LuvLyrics: true black, greys with no blue in them, a hair of light along the edge of what stands on it, and very round pictures.
 * White is for actions. All other colour comes from artwork. Every colour, size and movement in the app is named here.
 */
object Ink {
    val ground = Color.Black; val deep = Color(0xFF090909); val card = Color(0xFF0E0E0E); val raised = Color(0xFF121212); val control = Color(0xFF1C1C1C); val pressed = Color(0xFF282828)
    /** A pane that lets the light of the room through: the parts of Settings and what belongs together on its pages. */
    val glass = Color.White.copy(alpha = .08f)
    val text = Color(0xFFF5F5F5); val soft = Color(0xFFA3A3A3); val faint = Color(0xFF858585); val danger = Color(0xFFFF6B61)
}
/** How round things are: a small cover, a card, and a sheet. Buttons and fields are pills. */
object Bend { val small = 12.dp; val card = 22.dp; val sheet = 32.dp
    /** A picture with words under it: round on top only, or the words would lose their corners. */
    val tile = RoundedCornerShape(topStart = card, topEnd = card) }
/** The light along the edge of a dark surface: stronger on top, where light falls. */
fun Modifier.rim(corner: Dp) = border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = .17f), Color.White.copy(alpha = .05f))), RoundedCornerShape(corner))
object Gap { val gutter = 16.dp; val row = 56.dp; val cover = 44.dp; val touch = 48.dp; val nav = 56.dp; val mini = 64.dp }

/** Movement. All springs, so anything can change its mind half-way without a jump. [calm] is reduced motion: things arrive, nothing travels. */
class Moves(val calm: Boolean) {
    private fun <T> of(stiffness: Float, damping: Float): FiniteAnimationSpec<T> = if (calm) snap() else spring(damping, stiffness)
    /** A finger lands: quick and firm. */
    fun <T> press(): FiniteAnimationSpec<T> = of(1400f, .8f)
    /** It lifts: softer. */
    fun <T> release(): FiniteAnimationSpec<T> = of(420f, .62f)
    /** Something opens or a page arrives. */
    fun <T> open(): FiniteAnimationSpec<T> = of(400f, 1f)
    /** Small things settling: a chip, a heart, a row. */
    fun <T> settle(): FiniteAnimationSpec<T> = of(700f, .86f)
    /** A number counting up to what it is: slow enough to be seen, gone in under a second. */
    fun <T> count(): FiniteAnimationSpec<T> = of(34f, 1f)
    /** Fades stay with reduced motion. */
    fun <T> fade(): FiniteAnimationSpec<T> = spring(Spring.DampingRatioNoBouncy, 900f)
    /** Words that take each other's place: the old ones are gone before the new ones can be read, so they never lie over each other. */
    fun <T> leave(): FiniteAnimationSpec<T> = tween(80)
    fun <T> arrive(): FiniteAnimationSpec<T> = tween(200, 80)
}
val LocalMoves = staticCompositionLocalOf { Moves(false) }

val Geist = FontFamily(Font(R.font.geist_regular, FontWeight.Normal), Font(R.font.geist_semibold, FontWeight.SemiBold), Font(R.font.geist_bold, FontWeight.Bold))
/** Sizes are sp: the listener's font size applies everywhere. */
fun type(size: Int, weight: FontWeight = FontWeight.Normal, color: Color = Ink.text, line: Float = size * 1.3f, align: TextAlign = TextAlign.Start) =
    TextStyle(color = color, fontSize = size.sp, fontWeight = weight, fontFamily = Geist, lineHeight = line.sp, letterSpacing = (if (size >= 24) -.02f * size else 0f).sp, textAlign = align)
object Type {
    val page = type(24, FontWeight.Bold, line = 30f); val section = type(18, FontWeight.SemiBold); val row = type(15); val rowOn = type(15, FontWeight.SemiBold)
    val meta = type(13, color = Ink.soft); val tiny = type(11, FontWeight.SemiBold); val action = type(15, FontWeight.SemiBold); val hero = type(34, FontWeight.Bold, line = 40f)
}
/** How many lines a name gets where one is enough at the usual size: with large text a second one, so it can still be read. */
@Composable fun roomy() = if (LocalDensity.current.fontScale >= 1.3f) 2 else 1
/** Words. One line that is too long goes out softly at its end; more lines end in dots. */
@Composable fun Say(text: androidx.compose.ui.text.AnnotatedString, style: TextStyle, modifier: Modifier = Modifier, lines: Int = 1) { if (lines > 1) return BasicText(text, modifier, style, maxLines = lines, overflow = TextOverflow.Ellipsis)
    val long = remember { mutableStateOf(false) }; BasicText(text, modifier.softEnd(long), style, { long.value = it.didOverflowWidth }, TextOverflow.Clip, false, 1) }
@Composable fun Say(text: String, style: TextStyle, modifier: Modifier = Modifier, lines: Int = 1) { if (lines > 1) return BasicText(text, modifier, style, maxLines = lines, overflow = TextOverflow.Ellipsis)
    val long = remember { mutableStateOf(false) }; BasicText(text, modifier.softEnd(long), style, { long.value = it.didOverflowWidth }, TextOverflow.Clip, false, 1) }
/** Clear frosted glass: a thin white wash, brighter at the top, and a hairline that catches the light. */
fun Modifier.frost(round: androidx.compose.ui.unit.Dp = Bend.card) = clip(RoundedCornerShape(round)).background(Brush.verticalGradient(listOf(Color.White.copy(alpha = .09f), Color.White.copy(alpha = .03f))))
    .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = .28f), Color.White.copy(alpha = .05f))), RoundedCornerShape(round))
/** What scrolls under the end of a row goes out softly, not at a hard edge. Only while there is more to scroll to. */
fun Modifier.fadeEnd(wide: androidx.compose.ui.unit.Dp = 36.dp, start: () -> Boolean = { false }, on: () -> Boolean) = drawWithContent {
    val back = start(); val ahead = on()
    if (!back && !ahead) { drawContent(); return@drawWithContent }
    // The layer reaches past the row above and below, so a glow round a pill is not cut to a hard band.
    val spill = 40.dp.toPx(); val canvas = drawContext.canvas
    canvas.saveLayer(androidx.compose.ui.geometry.Rect(0f, -spill, size.width, size.height + spill), androidx.compose.ui.graphics.Paint())
    drawContent()
    if (ahead) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - wide.toPx(), size.width), androidx.compose.ui.geometry.Offset(size.width - wide.toPx(), -spill), androidx.compose.ui.geometry.Size(wide.toPx(), size.height + spill * 2), blendMode = BlendMode.DstIn)
    if (back) drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), 0f, wide.toPx()), androidx.compose.ui.geometry.Offset(0f, -spill), androidx.compose.ui.geometry.Size(wide.toPx(), size.height + spill * 2), blendMode = BlendMode.DstIn)
    canvas.restore() }
/** Only a line that is too long pays for its own layer. */
private fun Modifier.softEnd(long: androidx.compose.runtime.State<Boolean>) = graphicsLayer { compositingStrategy = if (long.value) CompositingStrategy.Offscreen else CompositingStrategy.Auto }.drawWithContent { drawContent()
    if (long.value) { val w = minOf(28.dp.toPx(), size.width * .4f); drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - w, size.width), blendMode = BlendMode.DstIn) } }
@Composable fun Title(text: String, modifier: Modifier = Modifier, style: TextStyle = Type.section) = Say(text, style, modifier.semantics { heading() }, 2)

/** Stroked glyphs on a 24 grid, one family everywhere. */
object Glyph {
    private fun p(d: String) = PathParser().parsePathString(d).toPath()
    val grid = p("M4.5 4.5h6v6h-6ZM13.5 4.5h6v6h-6ZM4.5 13.5h6v6h-6ZM13.5 13.5h6v6h-6Z")
    val rows = p("M4.5 6h3v3h-3ZM11 7.5h8.5M4.5 15h3v3h-3ZM11 16.5h8.5")
    val stream = p("M4 10.6 12 4l8 6.6V19a1.4 1.4 0 0 1-1.4 1.4H14.5V14.6h-5V20.4H5.4A1.4 1.4 0 0 1 4 19Z")
    val search = p("M10.8 4.2a6.6 6.6 0 1 0 0 13.2a6.6 6.6 0 1 0 0-13.2M15.6 15.6 20 20")
    val luvs = p("M7 4.5h10a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-11a2 2 0 0 1 2-2ZM12 15.6s-3.6-2-3.6-4.6A1.95 1.95 0 0 1 12 9.9a1.95 1.95 0 0 1 3.6 1.1c0 2.6-3.6 4.6-3.6 4.6Z")
    val library = p("M4 5.5h4v13H4ZM10 5.5h4v13h-4ZM16.4 6.2l3.8-1 2.6 12.4-3.8 1Z")
    val you = p("M12 4a3.9 3.9 0 1 0 0 7.8a3.9 3.9 0 1 0 0-7.8M4.8 20.2c.7-3.6 3.6-5.4 7.2-5.4s6.5 1.8 7.2 5.4")
    val words = p("M4 6.5H20M4 12H15M4 17.5H18"); val queue = p("M4 6h11M4 11h11M4 16h6M15.5 13.2v6.4l4.8-3.2Z")
    val skip = p("M6 6.2v11.6L15.2 12ZM18 6v12"); val back = p("M18 6.2v11.6L8.8 12ZM6 6v12")
    val chevron = p("M14.5 6 8.5 12l6 6"); val forward = p("M9.5 6l6 6-6 6"); val down = p("M6 9.5 12 15.5 18 9.5"); val close = p("M6.5 6.5 17.5 17.5M17.5 6.5 6.5 17.5")
    val tick = p("M5.5 12.5 10 17 18.5 7.5"); val play = p("M8 5.5v13l10.5-6.5Z"); val pause = p("M8 5.5v13M16 5.5v13"); val plus = p("M12 5v14M5 12h14"); val more = p("M12 5.6v.01M12 12v.01M12 18.4v.01")
    val heart = p("M12 19.5s-7.5-4.4-7.5-10A4.1 4.1 0 0 1 12 7a4.1 4.1 0 0 1 7.5 2.5c0 5.6-7.5 10-7.5 10Z"); val pin = p("M9 4.2h6l-.7 5.1 3.4 3.4H6.3l3.4-3.4ZM12 12.7V20")
    val download = p("M12 4v11M7.5 10.5 12 15l4.5-4.5M5 19.5h14"); val grip = p("M5 9h14M5 15h14"); val moon = p("M19 14.5A7.5 7.5 0 0 1 9.5 5a7.5 7.5 0 1 0 9.5 9.5Z")
    val shuffle = p("M4 7h3.5l8 10H20M4 17h3.5l2.4-3M13.2 10l2.3-3H20M17.5 4.5 20 7l-2.5 2.5M17.5 14.5 20 17l-2.5 2.5"); val repeat = p("M7 5.5 4.5 8 7 10.5M4.5 8H17a2.5 2.5 0 0 1 2.5 2.5v1M17 18.5 19.5 16 17 13.5M19.5 16H7a2.5 2.5 0 0 1-2.5-2.5v-1")
    /** Ask again: round once and on. */
    val again = p("M19 12a7 7 0 1 1-2.2-5.1M19.4 4.2v4h-4")
    val clock = p("M12 4.5a7.5 7.5 0 1 0 0 15a7.5 7.5 0 1 0 0-15M12 8v4.3l2.8 1.7"); val mic = p("M12 4a2.6 2.6 0 0 0-2.6 2.6v4.8a2.6 2.6 0 0 0 5.2 0V6.6A2.6 2.6 0 0 0 12 4ZM6.5 11.2a5.5 5.5 0 0 0 11 0M12 16.8V20")
    /** Runs the predicted search: up and to the right, away from the text. */
    val run = p("M7.5 16.5 16.5 7.5M9 7.5h7.5V15"); val fill = p("M16.5 16.5 7.5 7.5M15 7.5H7.5V15")
    val share = p("M12 14.5V4M8 7.5 12 3.8l4 3.7M6 11.5v7.3h12v-7.3"); val trash = p("M5 7h14M9.5 7V4.8h5V7M7 7l.8 12.2h8.4L17 7"); val edit = p("M5 19l.8-3.6L15.6 5.6l2.8 2.8-9.8 9.8Z"); val hide = p("M4 4.5l16 15M9.7 6.4A8.6 8.6 0 0 1 12 6c4 0 7 3 8.4 6a13 13 0 0 1-2.6 3.6M6.7 8A13.4 13.4 0 0 0 3.6 12c1.4 3 4.4 6 8.4 6 1.2 0 2.3-.3 3.3-.7")
    val cup = p("M8 4.5h8v5.2a4 4 0 0 1-8 0ZM8 6H4.8c0 3 1.2 4.6 3.6 4.8M16 6h3.2c0 3-1.2 4.6-3.6 4.8M12 13.7v3.8M8.5 19.5h7")
    val devices = p("M4 6.5h11v8H4ZM2.8 17.5H12M16.5 9.5h4v9h-4Z"); val phone = p("M8 3.5h8v17H8ZM11 17.6h2"); val radio = p("M12 11v.01M8.6 14.4a4.8 4.8 0 0 1 0-6.8M15.4 14.4a4.8 4.8 0 0 0 0-6.8M6 17a8.5 8.5 0 0 1 0-12M18 17a8.5 8.5 0 0 0 0-12M12 13v6.5")
    val lock = p("M6.5 10.5h11a1.5 1.5 0 0 1 1.5 1.5v6a1.5 1.5 0 0 1-1.5 1.5h-11A1.5 1.5 0 0 1 5 18v-6a1.5 1.5 0 0 1 1.5-1.5ZM8 10.5V8.2a4 4 0 0 1 8 0v2.3M12 14v2")
    val scan = p("M4.5 8.5v-4h4M15.5 4.5h4v4M19.5 15.5v4h-4M8.5 19.5h-4v-4M7.5 12h9"); val settings = p("M4.5 8h8M17 8h2.5M4.5 16H7M11.5 16h8M14.75 5.75a2.25 2.25 0 1 0 0 4.5a2.25 2.25 0 1 0 0-4.5M9.25 13.75a2.25 2.25 0 1 0 0 4.5a2.25 2.25 0 1 0 0-4.5")
    val offline = p("M4 4.5l16 15M8.5 16.5a5 5 0 0 1 5.4-1M5.4 13a9.4 9.4 0 0 1 4.6-2.3M14.6 10.9a9.4 9.4 0 0 1 4 2.1M12 19.5v.01"); val person = you; val disc = p("M12 4.5a7.5 7.5 0 1 0 0 15a7.5 7.5 0 1 0 0-15M12 10.2a1.8 1.8 0 1 0 0 3.6a1.8 1.8 0 1 0 0-3.6"); val link = p("M10 14a3.6 3.6 0 0 0 5.2.2l2.6-2.6a3.6 3.6 0 0 0-5.1-5.1l-1 1M14 10a3.6 3.6 0 0 0-5.2-.2l-2.6 2.6a3.6 3.6 0 0 0 5.1 5.1l1-1")
}
fun DrawScope.glyph(icon: Path, at: Offset, size: Float, color: Color = Ink.text, alpha: Float = 1f, width: Float = 1.7f, fill: Boolean = false) =
    withTransform({ translate(at.x, at.y); scale(size / 24f, size / 24f, Offset.Zero) }) { if (fill) drawPath(icon, color, alpha); drawPath(icon, color, alpha, Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
@Composable fun Icon(icon: Path, size: Dp = 22.dp, color: Color = Ink.text, modifier: Modifier = Modifier, fill: Boolean = false) = Box(modifier.size(size).drawBehind { glyph(icon, Offset.Zero, this.size.width, color, fill = fill) })

/**
 * A press target. It gives a little under the finger and lifts softly; dragging away cancels. [name] is what a screen reader says
 * and [hold] is the long press. [feel] lets something inside move along with the finger. Keyboards and remotes get a white ring.
 */
fun Modifier.press(name: String? = null, shape: Shape = RoundedCornerShape(8.dp), enabled: Boolean = true, give: Float = .97f, role: Role = Role.Button, hold: (() -> Unit)? = null, holdName: String? = null, feel: MutableInteractionSource? = null, run: () -> Unit): Modifier = composed {
    val moves = LocalMoves.current; val view = LocalView.current; val touch = feel ?: remember { MutableInteractionSource() }
    val down by touch.collectIsPressedAsState(); val focused by touch.collectIsFocusedAsState(); val size = remember { Animatable(1f) }
    LaunchedEffect(down) { size.animateTo(if (down) give else 1f, if (down) moves.press() else moves.release()) }
    graphicsLayer { val s = if (moves.calm) 1f else size.value; scaleX = s; scaleY = s }
        .then(if (focused) Modifier.border(2.dp, Color.White.copy(alpha = .9f), shape) else Modifier).clip(shape)
        .combinedClickable(touch, null, enabled, name, role, holdName, hold?.let { h -> { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); h() } }, onClick = run)
}

/** A 48 dp icon button. */
@Composable fun IconKey(icon: Path, name: String, modifier: Modifier = Modifier, color: Color = Ink.text, size: Dp = 22.dp, fill: Boolean = false, enabled: Boolean = true, state: String? = null, onClick: () -> Unit) =
    Box(modifier.size(Gap.touch).alpha(if (enabled) 1f else .4f).semantics { contentDescription = name; if (state != null) stateDescription = state }.press(name, CircleShape, enabled, .9f, run = onClick), Alignment.Center) { Icon(icon, size, color, fill = fill) }

/** One white button is the main action of a view. The rest are quiet. */
@Composable fun Pill(text: String, modifier: Modifier = Modifier, main: Boolean = false, enabled: Boolean = true, icon: Path? = null, onClick: () -> Unit) =
    Row(modifier.defaultMinSize(minHeight = Gap.touch).alpha(if (enabled) 1f else .4f).press(text, CircleShape, enabled, run = onClick).background(if (main) Ink.text else Ink.control).then(if (main) Modifier else Modifier.rim(100.dp)).padding(horizontal = 20.dp, vertical = 12.dp),
        Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { val c = if (main) Ink.ground else Ink.text; if (icon != null) Icon(icon, 18.dp, c, fill = icon === Glyph.play); Say(text, Type.action.copy(color = c, textAlign = TextAlign.Center), lines = 2) }

/** A filter. The chosen one is lit in the colour of the song that plays, or of its part in Settings, and lights the black around it. */
@Composable fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, hold: (() -> Unit)? = null, holdName: String? = null, onClick: () -> Unit) {
    val part = LocalTint.current; val room = LocalLight.current; val tinted = part != Ink.text; val lit by animateFloatAsState(if (on) 1f else 0f, LocalMoves.current.settle(), label = "lit")
    Box(modifier.defaultMinSize(minHeight = 40.dp).semantics { stateDescription = if (on) "Selected" else "" }.drawBehind { halo(if (tinted) part else room.main, lit * if (tinted) 1f else room.breath) }.press(text, CircleShape, role = Role.Tab, hold = hold, holdName = holdName, run = onClick).drawBehind { lamp(if (tinted) part else room.main, lit) }.padding(horizontal = 17.dp, vertical = 9.dp), Alignment.Center) {
        Say(text, type(14, FontWeight.SemiBold, if (on) Color.White else Ink.soft)) }
}
/** What a lit pill throws on the black around it. */
fun DrawScope.halo(c: Color, k: Float) { if (k <= 0f) return; val r = size.width * .5f + size.height * .4f; withTransform({ scale(1f, size.height * 1.05f / r, center) }) { drawCircle(Brush.radialGradient(0f to c.copy(alpha = .28f * k), .5f to c.copy(alpha = .10f * k), 1f to Color.Transparent, center = center, radius = r), r) } }
/** The pill itself: dark glass with a hairline, and when lit a light that stands low in it. White text stays readable on every colour. */
fun DrawScope.lamp(c: Color, k: Float) { val r = CornerRadius(size.height / 2); drawRoundRect(Color.White, cornerRadius = r, alpha = .055f)
    if (k > 0f) { drawRoundRect(lerp(c, Color.Black, .62f), cornerRadius = r, alpha = k.coerceAtMost(1f)); drawRoundRect(Brush.radialGradient(listOf(lerp(c, Color.Black, .30f + .16f * c.luminance()), Color.Transparent), Offset(size.width / 2, size.height), size.width * .62f), cornerRadius = r, alpha = k.coerceAtMost(1f)) }
    drawRoundRect(Brush.verticalGradient(listOf(lerp(Color.White, c, .35f * k).copy(alpha = .13f + .27f * k), lerp(Color.White, c, .35f * k).copy(alpha = .06f + .54f * k))), Offset(.5.dp.toPx(), .5.dp.toPx()), Size(size.width - 1.dp.toPx(), size.height - 1.dp.toPx()), r, style = Stroke(1.dp.toPx())) }

/** Buttons that belong together, on one piece of dark glass. With large text they take a second line, so none leaves the screen. */
@OptIn(ExperimentalLayoutApi::class) @Composable fun Strip(modifier: Modifier = Modifier, inside: @Composable RowScope.() -> Unit) = FlowRow(modifier.clip(RoundedCornerShape(Bend.sheet)).background(Color.White.copy(alpha = .07f)).rim(Bend.sheet).padding(6.dp), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) { inside() }

/** Artwork, or a quiet disc while it loads or when there is none. */
@Composable fun Cover(url: String, size: Dp, modifier: Modifier = Modifier, corner: Dp = Bend.small, round: Boolean = false, glyph: Path = Glyph.disc, first: String = url) {
    val shape = if (round) CircleShape else RoundedCornerShape(corner)
    Box(modifier.size(size).clip(shape).background(Color.White.copy(alpha = .07f)), Alignment.Center) {
        Icon(if (round) Glyph.person else glyph, size * .42f, Ink.faint.copy(alpha = .5f))
        // [first] is a copy that is already in memory, often a smaller one. It stands there until this one is ready.
        val context = LocalContext.current; if (url.isNotEmpty()) AsyncImage(remember(url, first) { ImageRequest.Builder(context).data(url).placeholderMemoryCacheKey(first).crossfade(200).build() }, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop)
    }
}

/** A list row: cover, two lines, something at the end. It grows with the listener's text size. */
@Composable fun Line(title: String, under: String, onClick: () -> Unit, modifier: Modifier = Modifier, on: Boolean = false, hold: (() -> Unit)? = null, name: String = title, dim: Boolean = false, shown: androidx.compose.ui.text.AnnotatedString? = null, shownUnder: androidx.compose.ui.text.AnnotatedString? = null, below: (@Composable () -> Unit)? = null, cover: @Composable () -> Unit = {}, end: @Composable RowScope.() -> Unit = {}) =
    Row(modifier.defaultMinSize(minHeight = Gap.row).press(name, hold = hold, holdName = "More", give = .985f, run = onClick).padding(PaddingValues(start = Gap.gutter, end = 4.dp, top = 6.dp, bottom = 6.dp)), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        // Out of reach is a quieter picture and quieter words, never words too dark to read.
        if (dim) Box(Modifier.alpha(.4f)) { cover() } else cover()
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) { val look = if (dim) Type.row.copy(color = Ink.soft) else if (on) Type.rowOn else Type.row; val two = if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f) 2 else 1; if (shown != null) Say(shown, look, lines = two) else Say(title, look, lines = two); if (below != null) below() else if (shownUnder != null) Say(shownUnder, Type.meta) else if (under.isNotEmpty()) Say(under, if (dim) type(13, color = Ink.faint) else Type.meta) }
        end()
    }

/** The light a cover throws: its own vivid colour, lifted enough to read on black, and a second one beside it. */
object Glow {
    @androidx.compose.runtime.Immutable data class Light(val main: Color, val other: Color)
    private val others = HashMap<String, Color>()
    @Composable fun light(url: String?): Light? = of(url)?.let { Light(it, others[url] ?: it) }
    /** One state for each cover. A single map of them would draw every page anew whenever any cover's colour is learned. */
    private val known = HashMap<String, androidx.compose.runtime.MutableState<Color?>>()
    private fun at(url: String) = known.getOrPut(url) { androidx.compose.runtime.mutableStateOf(null) }
    operator fun get(url: String?): Color? = url?.let { at(it).value }
    /** The light of [url] once its picture has been looked at, for things that are not drawn from composition. */
    suspend fun seek(context: android.content.Context, url: String): Light? { if (url.isEmpty()) return null; load(context, url); return get(url)?.let { Light(it, others[url] ?: it) } }
    @Composable fun of(url: String?): Color? { val context = LocalContext.current; LaunchedEffect(url) { if (!url.isNullOrEmpty()) load(context, url) }; return get(url) }
    internal fun teach(url: String, c: Color) { at(url).value = c }
    private suspend fun load(context: android.content.Context, url: String) {
        if (at(url).value != null) return
        val r = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).size(96).allowHardware(false).build()) as? SuccessResult ?: return
        val (c, two) = withContext(Dispatchers.Default) { r.image.toBitmap().let { mix(it) to Color(Tones.of(it).other) } }; others[url] = two; teach(url, c)
    }
    private fun mix(b: Bitmap): Color {
        val n = 24; val px = IntArray(n * n); Bitmap.createScaledBitmap(b, n, n, true).getPixels(px, 0, n, 0, 0, n, n)
        var r = 0f; var g = 0f; var bl = 0f; var w = 1e-3f; val hsv = FloatArray(3)
        for (c in px) { android.graphics.Color.colorToHSV(c, hsv); val k = hsv[1] * hsv[1] * hsv[2] + .004f; r += (c shr 16 and 255) * k; g += (c shr 8 and 255) * k; bl += (c and 255) * k; w += k }
        android.graphics.Color.RGBToHSV((r / w).toInt(), (g / w).toInt(), (bl / w).toInt(), hsv); hsv[1] = min(hsv[1] * 1.1f, .82f); hsv[2] = hsv[2].coerceIn(.55f, .9f)
        return Color(android.graphics.Color.HSVToColor(hsv))
    }
}
