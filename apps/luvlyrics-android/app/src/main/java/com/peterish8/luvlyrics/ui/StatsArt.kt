package com.peterish8.luvlyrics.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.identityKey
import com.peterish8.luvlyrics.taste.Heard
import java.util.Calendar
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.sin

/*
 * The pictures of the lower half of "Your listening": the light that follows down the page, the hours as a horizon,
 * the small sky, and the soft bars. Colour comes only from the covers of what was really played.
 */

/** The sums behind the pictures. Nothing here draws. */
object StatsMath {
    /** One hour or one weekday: how long, and the song heard most in it. */
    data class Bucket(val seconds: Double, val song: Song?)
    class Buckets(val hours: List<Bucket>, val weekdays: List<Bucket>, val days: Map<Long, Bucket>)

    private fun top(l: List<Heard>) = Bucket(l.sumOf { it.heardSec }, l.groupBy { identityKey(it.song.title, it.song.artist) }.values.maxByOrNull { g -> g.sumOf { it.heardSec } }?.let { g -> (g.lastOrNull { it.song.artwork.isNotEmpty() } ?: g.last()).song })
    private fun startOfDay(c: Calendar, ms: Long): Long { c.timeInMillis = ms; c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0); return c.timeInMillis }

    /** [events] are the plays of the chosen time, already joined. Weekdays start on Monday. */
    fun buckets(events: List<Heard>, zone: TimeZone = TimeZone.getDefault()): Buckets { val c = Calendar.getInstance(zone)
        val hours = events.groupBy { c.timeInMillis = it.at; c.get(Calendar.HOUR_OF_DAY) }; val week = events.groupBy { c.timeInMillis = it.at; (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 }
        return Buckets(List(24) { top(hours[it].orEmpty()) }, List(7) { top(week[it].orEmpty()) }, events.groupBy { startOfDay(c, it.at) }.mapValues { top(it.value) }) }

    /** Which of [n] equal parts a finger at [x] is on, across [width]. */
    fun pick(x: Float, width: Float, n: Int): Int = if (width <= 0f || n <= 0) 0 else (x / width * n).toInt().coerceIn(0, n - 1)

    /** Heights from 0 to 1, the loudest one at 1. */
    fun shape(values: List<Double>): FloatArray { val top = values.maxOrNull() ?: 0.0; return FloatArray(values.size) { if (top <= 0) 0f else (values[it] / top).toFloat() } }

    /** For each place, the nearest one that has something, so a quiet hour takes the colour beside it. With [round] the ends touch, as hours do. -1 when nothing has. */
    fun nearest(has: List<Boolean>, round: Boolean = true): IntArray { val n = has.size
        return IntArray(n) { i -> var best = -1; var far = Int.MAX_VALUE
            for (j in 0 until n) if (has[j]) { val d = kotlin.math.abs(i - j).let { if (round) minOf(it, n - it) else it }; if (d < far) { far = d; best = j } }
            best } }

    /** Where the sun or the moon stands at [hour]: [x] from left to right, [y] from the horizon (0) to the top (1). */
    data class Sky(val x: Float, val y: Float, val moon: Boolean)
    fun sky(hour: Int): Sky { val h = ((hour % 24) + 24) % 24
        return if (h in 5..20) { val x = (h - 4.4f) / 17.2f; Sky(x, sin(PI.toFloat() * x).coerceAtLeast(0f), false) }
        else { val x = (((h - 21 + 24) % 24) + 1f) / 10f; Sky(x, .45f + .5f * sin(PI.toFloat() * x), true) } }

    /** How much of the part of the screen from [from] to [to] a row from [top] to [bottom] takes. */
    fun seen(top: Float, bottom: Float, from: Float, to: Float): Float = (minOf(bottom, to) - maxOf(top, from)).coerceAtLeast(0f)
}

/**
 * The light that goes down the page. Each part has its own two colours, and the light on screen is the mix of the parts that
 * are on screen, by how much of it each takes. So it melts from one to the next with the finger, and no part has an edge.
 */
fun DrawScope.sectionLight(list: LazyListState, lights: Map<String, Glow.Light>) {
    val from = size.height * .1f; val to = size.height * .9f; var all = 0f
    var r = 0f; var g = 0f; var b = 0f; var r2 = 0f; var g2 = 0f; var b2 = 0f
    for (item in list.layoutInfo.visibleItemsInfo) { val key = item.key as? String ?: continue; val l = lights[if (key.startsWith("a:")) "as" else if (key.startsWith("s:")) "ss" else key] ?: continue
        val w = StatsMath.seen(item.offset.toFloat(), (item.offset + item.size).toFloat(), from, to); if (w <= 0f) continue
        all += w; r += l.main.red * w; g += l.main.green * w; b += l.main.blue * w; r2 += l.other.red * w; g2 += l.other.green * w; b2 += l.other.blue * w }
    if (all <= 0f) return
    val k = (all / (size.height * .55f)).coerceAtMost(1f)
    fun pool(c: Color, x: Float, y: Float, rx: Float, ry: Float, a: Float) = withTransform({ scale(1f, ry / rx, Offset(x, y)) }) { drawCircle(Brush.radialGradient(0f to c.copy(alpha = a * k), .5f to c.copy(alpha = a * .45f * k), 1f to Color.Transparent, center = Offset(x, y), radius = rx), rx, Offset(x, y)) }
    pool(lerp(Color(r / all, g / all, b / all), Color.Black, .3f), 0f, size.height * .36f, size.width * 1.05f, size.height * .36f, .46f)
    pool(lerp(Color(r2 / all, g2 / all, b2 / all), Color.Black, .3f), size.width, size.height * .76f, size.width * .95f, size.height * .32f, .38f)
}

/** 0 to 1 the first time something is seen, and 1 at once every time after, or with less motion. */
@Composable fun drawnIn(key: String): Animatable<Float, AnimationVector1D> {
    val moves = LocalMoves.current; var seen by rememberSaveable(key) { mutableStateOf(false) }
    val k = remember(key) { Animatable(if (seen || moves.calm) 1f else 0f) }
    LaunchedEffect(key) { seen = true; k.animateTo(1f, moves.count()) }
    return k
}

/** A finger laid or drawn across picks one of [n], with a soft tick at each new one. Up and down still scrolls the page. */
@Composable private fun Modifier.across(n: Int, at: Int, pick: (Int) -> Unit): Modifier { val view = LocalView.current; val now by rememberUpdatedState(at); val go by rememberUpdatedState(pick)
    fun take(x: Float, width: Int) { val i = StatsMath.pick(x, width.toFloat(), n); if (i != now) { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); go(i) } }
    return pointerInput(n) { detectTapGestures { take(it.x, size.width) } }.pointerInput(n) { detectHorizontalDragGestures(onDragStart = { take(it.x, size.width) }) { c, _ -> c.consume(); take(c.position.x, size.width) } } }

/** What the finger is on: the cover, the time and how long, and the song heard most. */
@Composable private fun Reading(title: String, under: String, art: String) =
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(bottom = 8.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Cover(art, Gap.cover)
        Column(Modifier.weight(1f)) { Say(title, Type.rowOn, lines = roomy()); Say(under, Type.meta, lines = roomy()) } }

/** The spoken side of a picture one can draw a finger over: what it says, what is chosen, and two actions that move it. */
private fun Modifier.spoken(words: String, chosen: String, later: String, earlier: String, n: Int, at: Int, pick: (Int) -> Unit) =
    clearAndSetSemantics { contentDescription = words; stateDescription = chosen
        customActions = listOf(CustomAccessibilityAction(later) { pick((at + 1) % n); true }, CustomAccessibilityAction(earlier) { pick((at - 1 + n) % n); true }) }

/**
 * The day as a horizon: the light stands up over the hours with the most music, in the colours of the covers heard then.
 * [colours] has one for each hour.
 */
@Composable fun Horizon(hours: List<StatsMath.Bucket>, colours: List<Color>, key: String, words: String) {
    val values = hours.map { it.seconds }; val heights = remember(values) { StatsMath.shape(values) }; val peak = values.indices.maxByOrNull { values[it] } ?: 0
    var chosen by rememberSaveable(key) { mutableIntStateOf(-1) }; val at = if (chosen in 0..23) chosen else peak
    val b = hours[at]; val title = "${hourWords(at).replaceFirstChar { it.uppercase() }} · ${if (b.seconds <= 0) "no music" else heard(b.seconds)}"; val under = b.song?.takeIf { b.seconds > 0 }?.let { "Mostly ${it.name}" } ?: "Nothing at this hour yet"
    val grow = drawnIn("horizon-$key")
    Column(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 8.dp).spoken("When you listen. $words", "$title. $under", "Later hour", "Earlier hour", 24, at) { chosen = it }) {
        Reading(title, under, b.song?.art(150).orEmpty())
        Box(Modifier.fillMaxWidth().height(136.dp).across(24, at) { chosen = it }) {
            // The hills, on their own layer so their light can thin out toward the ground without touching the page.
            Box(Modifier.fillMaxWidth().height(136.dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawBehind { val line = hill(heights, grow.value)
                val shade = Path().apply { addPath(line); lineTo(size.width, size.height); lineTo(0f, size.height); close() }
                drawPath(shade, Brush.horizontalGradient(colours), alpha = .62f)
                drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Black.copy(alpha = .08f))), blendMode = BlendMode.DstIn)
                drawPath(line, Brush.horizontalGradient(colours), alpha = .26f, style = Stroke(9.dp.toPx(), cap = StrokeCap.Round))
                drawPath(line, Brush.horizontalGradient(colours.map { lerp(it, Color.White, .3f) }), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)) })
            Box(Modifier.fillMaxWidth().height(136.dp).drawBehind { val x = size.width * (at + .5f) / 24; val y = top(heights[at], grow.value); val c = colours[at]
                drawLine(Color.White.copy(alpha = .1f), Offset(0f, size.height - 1f), Offset(size.width, size.height - 1f), 1.dp.toPx())
                drawLine(Brush.verticalGradient(listOf(Color.White.copy(alpha = .7f), Color.White.copy(alpha = .05f)), y, size.height), Offset(x, y), Offset(x, size.height), 1.5.dp.toPx())
                drawCircle(Brush.radialGradient(listOf(c.copy(alpha = .8f), Color.Transparent), Offset(x, y), 18.dp.toPx()), 18.dp.toPx(), Offset(x, y)); drawCircle(Color.White, 5.dp.toPx(), Offset(x, y)) })
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.SpaceBetween) { Say("Midnight", Type.meta); Say("Noon", Type.meta); Say("11 pm", Type.meta) }
    }
}
/** "Less than a minute" rather than "0 min" for an hour that did have music. */
private fun heard(seconds: Double) = if (seconds < 60) "under a minute" else com.peterish8.luvlyrics.core.lengthWords(seconds)
private fun DrawScope.top(k: Float, grow: Float) = size.height - 2.dp.toPx() - (size.height - 20.dp.toPx()) * k * grow
/** A rolling line through the middle of each hour. It never dips under the ground or over a real value. */
private fun DrawScope.hill(k: FloatArray, grow: Float) = Path().apply { val step = size.width / k.size
    moveTo(0f, top(k[0], grow)); lineTo(step / 2, top(k[0], grow))
    for (i in 1 until k.size) { val a = step * (i - .5f); val b = step * (i + .5f); cubicTo(a + step / 2, top(k[i - 1], grow), b - step / 2, top(k[i], grow), b, top(k[i], grow)) }
    lineTo(size.width, top(k[k.size - 1], grow)) }

/** Soft pillars of light, one for each of [values], each in its own colour. [titles] and [unders] are the reading for each. */
@Composable fun Pillars(values: List<Double>, colours: List<Color>, titles: List<String>, unders: List<String>, arts: List<String>, marks: List<String>, key: String, words: String, later: String, earlier: String, start: Int = -1) {
    val n = values.size; val heights = remember(values) { StatsMath.shape(values) }; val peak = start.takeIf { it >= 0 } ?: values.indices.maxByOrNull { values[it] } ?: 0
    var chosen by rememberSaveable(key) { mutableIntStateOf(-1) }; val at = if (chosen in 0 until n) chosen else peak
    val grow = drawnIn("pillars-$key")
    Column(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 8.dp).spoken(words, "${titles[at]}. ${unders[at]}", later, earlier, n, at) { chosen = it }) {
        Reading(titles[at], unders[at], arts[at])
        Box(Modifier.fillMaxWidth().height(116.dp).across(n, at) { chosen = it }.drawBehind { val step = size.width / n; val w = (step * .66f).coerceAtMost(34.dp.toPx()); val r = CornerRadius(w / 2.4f)
            for (i in 0 until n) { val h = ((size.height - 12.dp.toPx()) * heights[i] * grow.value).coerceAtLeast(3.dp.toPx()); val x = step * i + (step - w) / 2; val y = size.height - 8.dp.toPx() - h; val c = colours[i]; val on = i == at
                if (on) drawCircle(Brush.radialGradient(listOf(c.copy(alpha = .55f), Color.Transparent), Offset(x + w / 2, y), w * 1.3f), w * 1.3f, Offset(x + w / 2, y))
                drawRoundRect(Brush.verticalGradient(listOf(c.copy(alpha = if (on) 1f else .62f), c.copy(alpha = if (on) .28f else .12f)), y, y + h), Offset(x, y), Size(w, h), r, alpha = if (values[i] <= 0) .4f else 1f)
                // The chosen one also has a white edge and a dot under it, for eyes that do not tell the colours apart.
                if (on) { drawRoundRect(Color.White, Offset(x, y), Size(w, h), r, style = Stroke(1.5.dp.toPx())); drawCircle(Color.White, 2.5.dp.toPx(), Offset(x + w / 2, size.height - 2.5.dp.toPx())) } } })
        if (marks.size == n) Row(Modifier.fillMaxWidth().padding(top = 6.dp)) { marks.forEachIndexed { i, m -> Say(m, type(12, if (i == at) FontWeight.Bold else FontWeight.Normal, if (i == at) Ink.text else Ink.soft, align = TextAlign.Center), Modifier.weight(1f)) } }
        else Row(Modifier.fillMaxWidth().padding(top = 6.dp), Arrangement.SpaceBetween) { marks.forEach { Say(it, Type.meta) } }
    }
}

/** The sky at the hour the listener listens most: a sun that is as high as that hour, or a moon and stars. */
@Composable fun SkyCard(hour: Int, light: Glow.Light, title: String, under: String, key: String) {
    val sky = StatsMath.sky(hour); val grow = drawnIn("sky-$key"); val tall = 136.dp
    Column(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 8.dp).clip(RoundedCornerShape(Bend.sheet)).background(Ink.deep).rim(Bend.sheet).clearAndSetSemantics { contentDescription = "$title. $under" }) {
        Box(Modifier.fillMaxWidth().height(tall).drawBehind { sky(sky, light, grow.value) })
        Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp), Arrangement.spacedBy(2.dp)) { Say(title, type(22, FontWeight.Bold, line = 28f), lines = 3); Say(under, Type.meta.copy(color = Color.White.copy(alpha = .72f)), lines = 4) }
    }
}
private fun DrawScope.sky(s: StatsMath.Sky, l: Glow.Light, k: Float) {
    val ground = size.height * .76f; val r = 20.dp.toPx()
    // It rises from the horizon to where it stands.
    val at = Offset(size.width * (.08f + .84f * s.x), ground - (ground - r - 14.dp.toPx()) * s.y * k)
    // The sky goes on behind the hills, so there is no line where it stops.
    val air = lerp(l.other, Color.Black, .45f).copy(alpha = if (s.moon) .28f else .5f)
    drawRect(Brush.verticalGradient(0f to Color.Transparent, ground / size.height to air, 1f to Color.Transparent))
    val halo = r * if (s.moon) 3.4f else 5f
    drawCircle(Brush.radialGradient(0f to l.main.copy(alpha = if (s.moon) .34f else .6f), .4f to l.main.copy(alpha = .16f), 1f to Color.Transparent, center = at, radius = halo), halo, at)
    if (s.moon) {
        for ((x, y, big) in STARS) drawCircle(Color.White, big.dp.toPx(), Offset(size.width * x, ground * y), alpha = .75f * k)
        val disc = Path().apply { addOval(Rect(at, r)) }; val bite = Path().apply { addOval(Rect(at + Offset(r * .55f, -r * .35f), r * .92f)) }
        drawPath(Path().apply { op(disc, bite, PathOperation.Difference) }, lerp(l.main, Color.White, .75f))
    } else drawCircle(Brush.verticalGradient(listOf(lerp(l.main, Color.White, .8f), lerp(l.main, Color.White, .2f)), at.y - r, at.y + r), r, at)
    // Two soft hills in front, so a low sun goes down behind them.
    fun hill(from: Float, peak: Float, to: Float, high: Float, c: Color) = drawPath(Path().apply { moveTo(size.width * from, size.height); cubicTo(size.width * (from + peak) / 2, ground - high, size.width * (peak + to) / 2, ground - high, size.width * to, size.height); close() }, c)
    hill(-.35f, .24f, .9f, 26.dp.toPx(), lerp(l.other, Color.Black, .74f)); hill(.2f, .76f, 1.35f, 10.dp.toPx(), lerp(l.main, Color.Black, .84f))
    val foot = size.height - 22.dp.toPx(); drawRect(Brush.verticalGradient(listOf(Color.Transparent, Ink.deep), foot, size.height), Offset(0f, foot), Size(size.width, size.height - foot))
}
private val STARS = listOf(Triple(.08f, .22f, 1.4f), Triple(.2f, .5f, 1f), Triple(.33f, .14f, 1.1f), Triple(.47f, .38f, .8f), Triple(.62f, .16f, 1.3f), Triple(.76f, .46f, .9f), Triple(.89f, .2f, 1.2f), Triple(.95f, .6f, .8f))

/** A soft bar of light behind a row, as long as its share of the longest one. The bright foot of it can be seen without colour. */
fun Modifier.shareBar(share: Float, colour: Color, grow: () -> Float) = drawBehind {
    val left = 8.dp.toPx(); val w = ((size.width - 2 * left) * share * grow()).coerceAtLeast(28.dp.toPx()); val top = 2.dp.toPx(); val c = lerp(colour, Color.Black, .55f)
    drawRoundRect(Brush.horizontalGradient(listOf(c.copy(alpha = .08f), c.copy(alpha = .34f)), left, left + w), Offset(left, top), Size(w, size.height - 2 * top), CornerRadius(14.dp.toPx()))
    drawRoundRect(Brush.horizontalGradient(listOf(Color.Transparent, lerp(colour, Color.White, .25f)), left, left + w), Offset(left + 12.dp.toPx(), size.height - top - 2.dp.toPx()), Size((w - 24.dp.toPx()).coerceAtLeast(1f), 2.dp.toPx()), CornerRadius(1.dp.toPx())) }

/** A part of the whole as a ring that draws itself. */
@Composable fun Ring(share: Double, name: String, colour: Color, key: String, modifier: Modifier = Modifier) {
    val grow = drawnIn("ring-$key"); val percent = Math.round(share * 100); val wide = (92 * LocalDensity.current.fontScale.coerceIn(1f, 1.35f)).dp
    Column(modifier.clearAndSetSemantics { contentDescription = "$name, $percent%" }, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(wide).drawBehind { val w = 8.dp.toPx(); val box = Size(size.width - w, size.height - w); val at = Offset(w / 2, w / 2); val sweep = 360f * share.toFloat() * grow.value
            drawCircle(Color.White.copy(alpha = .09f), (size.width - w) / 2, style = Stroke(w))
            drawArc(colour, -90f, sweep, false, at, box, alpha = .24f, style = Stroke(w * 2.1f, cap = StrokeCap.Round)); drawArc(lerp(colour, Color.White, .25f), -90f, sweep, false, at, box, style = Stroke(w, cap = StrokeCap.Round)) }, Alignment.Center) {
            Say("$percent%", type(if (percent >= 100) 17 else 20, FontWeight.Bold)) }
        Say(name, Type.meta.copy(textAlign = TextAlign.Center), lines = 3) }
}
