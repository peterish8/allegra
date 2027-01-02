package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Song
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/*
 * The pictures of the pages that are about more than one person. Each shows what its page does: two lights that become one list,
 * the same song in two places at once, people round the song they share. Made of the room's light and the listener's own covers.
 */

/** Goes up by one every [ms], only while [on], the app is in front and movement is wanted. Read it while drawing. */
@Composable internal fun loop(ms: Int, on: Boolean = true): Animatable<Float, androidx.compose.animation.core.AnimationVector1D> { val app = LocalApp.current; val calm = LocalMoves.current.calm; val t = remember { Animatable(0f) }
    LaunchedEffect(calm, app.inFront, on) { if (on && !calm && app.inFront) while (true) t.animateTo(t.value + 1f, tween(ms, easing = LinearEasing)) }; return t }
private fun part(x: Float) = ((x % 1f) + 1f) % 1f
private fun wave(t: Float) = sin(t * 2 * PI.toFloat())
private fun ease(x: Float) = x * x * (3 - 2 * x)
private val Quiet = Glow.Light(Color(0xFF8C8C8C), Color(0xFF606060))

/** The same colour, dark enough for white words on two of its lights at once: a yellow or a lime cover would swallow them. */
private fun deep(c: Color): Color { var x = c; while (x.luminance() > .20f) x = lerp(x, Color.Black, .08f); return x }

/** A round light that adds to what is under it, so two of them make a third colour where they meet. */
private fun DrawScope.lamp(c: Color, at: Offset, r: Float, a: Float = 1f) = drawCircle(Brush.radialGradient(0f to c.copy(alpha = .85f * a), .45f to c.copy(alpha = .55f * a), 1f to Color.Transparent, center = at, radius = r), r, at, blendMode = BlendMode.Plus)
private fun DrawScope.core(at: Offset, r: Float, a: Float = 1f) = drawCircle(Brush.radialGradient(0f to Color.White.copy(alpha = .80f * a), .35f to Color.White.copy(alpha = .26f * a), 1f to Color.Transparent, center = at, radius = r), r, at, blendMode = BlendMode.Plus)

/** The listener's own covers, for a page that wants a few of them. */
@Composable fun ownCovers(n: Int): List<Song> { val app = LocalApp.current; val lib = app.library; val d = app.discover
    return remember(lib.recent, lib.liked, d.forYou, n) { (lib.recent + lib.liked.orEmpty() + d.forYou).filter { it.artwork.isNotEmpty() }.distinctBy { it.artwork }.take(n) } }

/**
 * What a Blend does: covers leave the listener's light, empty places leave the other one, because nobody is there yet, and they
 * meet in the middle as one pile. With less motion they lie there already.
 */
@Composable fun BlendLight() { val room = LocalLight.current; val calm = LocalMoves.current.calm; val t = loop(7_000); val own = ownCovers(3)
    BoxWithConstraints(Modifier.fillMaxWidth().height(300.dp).clearAndSetSemantics { }.drawBehind { val l = room.now ?: Quiet; val r = size.width * .36f; val gap = size.width * (.20f + .02f * wave(t.value)); val y = size.height * .52f
        lamp(l.main, Offset(size.width / 2 - gap, y), r); lamp(lerp(l.other, Color.White, .12f), Offset(size.width / 2 + gap, y), r); core(Offset(size.width / 2, y), r * .62f, .8f) }, Alignment.Center) { val far = maxWidth * .34f; val side = 84.dp
        for (i in 5 downTo 0) { val mine = i % 2 == 0; val way = if (mine) -1 else 1; val at = i / 6f
            Box(Modifier.graphicsLayer { val lie = (i - 2.5f) * 7f; if (calm) { translationX = (i - 2.5f) * 22.dp.toPx(); translationY = kotlin.math.abs(i - 2.5f) * 5.dp.toPx(); rotationZ = lie; return@graphicsLayer }
                // In from its own side, a rest on the pile, and away into it.
                val p = part(t.value + at); val go = ease((p / .45f).coerceIn(0f, 1f)); val out = ((p - .82f) / .18f).coerceIn(0f, 1f)
                translationX = way * far.toPx() * (1 - go); translationY = 8.dp.toPx() - 26.dp.toPx() * sin(PI.toFloat() * go) ; rotationZ = way * 10f * (1 - go) + lie * go; val s = .62f + .38f * go - .14f * out; scaleX = s; scaleY = s; alpha = (p / .12f).coerceIn(0f, 1f) * (1 - out) }) {
                if (mine && own.isNotEmpty()) Cover(own[(i / 2) % own.size].art(150), side, corner = Bend.card)
                else Box(Modifier.size(side).clip(RoundedCornerShape(Bend.card)).background(Color.White.copy(alpha = .10f)).rim(Bend.card), Alignment.Center) { Icon(Glyph.person, 30.dp, Color.White.copy(alpha = .75f)) } } }
    } }

/** The same song at the same second in two places: one cover, twice, and every ring leaves both at once. */
@Composable fun TogetherLight() { val app = LocalApp.current; val room = LocalLight.current; val t = loop(6_000); val s = app.player.song ?: ownCovers(1).firstOrNull()
    BoxWithConstraints(Modifier.fillMaxWidth().height(300.dp).clearAndSetSemantics { }.drawBehind { val l = room.now ?: Quiet; val y = size.height * .52f; val far = size.width * .235f; val r = 46.dp.toPx()
        for (side in listOf(-1f, 1f)) { val at = Offset(size.width / 2 + side * far, y); val c = lerp(if (side < 0) l.main else l.other, Color.White, .12f); lamp(c, at, size.width * .27f, .8f); rings(c, at, r, size.width * .30f, t.value * 2)
            drawCircle(Color.White, r + 5.dp.toPx(), at, alpha = .16f, style = Stroke(2.5.dp.toPx())); drawArc(Color.White, -90f, 360 * part(t.value * .5f + .3f), false, Offset(at.x - r - 5.dp.toPx(), at.y - r - 5.dp.toPx()), Size(2 * r + 10.dp.toPx(), 2 * r + 10.dp.toPx()), style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)) } }, Alignment.Center) { val far = maxWidth * .235f
        for (side in listOf(-1, 1)) Cover(s?.art(500).orEmpty(), 88.dp, Modifier.graphicsLayer { translationX = side * far.toPx(); translationY = 300.dp.toPx() * .02f }.clip(CircleShape), round = false, corner = 44.dp, first = s?.art(150).orEmpty()) } }
private fun DrawScope.rings(c: Color, at: Offset, from: Float, to: Float, t: Float, a: Float = .75f) { for (i in 0..2) { val k = part(t + i / 3f); drawCircle(c, from + (to - from) * k, at, alpha = (1 - k) * (k * 6).coerceAtMost(1f) * a, style = Stroke((3f - 2f * k).dp.toPx())) } }

/**
 * Two or more people's taste as light: the closer the match, the further their lights reach into each other. They slide together
 * once and rest. [match] is null while there is nothing to compare.
 */
@Composable fun TasteLight(people: List<Pair<String, String>>, match: Int?, light: Glow.Light?, again: Boolean = false) { val moves = LocalMoves.current; val meet = remember { Animatable(if (again || moves.calm) 1f else 0f) }
    LaunchedEffect(Unit) { meet.animateTo(1f, androidx.compose.animation.core.spring(.8f, 90f)) }; val l = light ?: Quiet; val n = people.size.coerceIn(1, 6)
    val tints = remember(l, n) { tints(l, n) }
    // How far from the middle each stands: nearly on top of each other at 100, only just touching at 0.
    fun away(k: Float) = (1.02f - .0062f * (match ?: 45)).coerceAtLeast(.34f) * (1 + .5f * (1 - k))
    fun place(i: Int) = stand(i, n)
    BoxWithConstraints(Modifier.fillMaxWidth().height(if (n > 2) 300.dp else 248.dp).drawBehind { val r = size.width * .30f; val k = meet.value; val m = Offset(size.width / 2, size.height / 2); for (i in 0 until n) { val p = place(i); lamp(tints[i], Offset(m.x + p.x * r * away(k), m.y + p.y * r * away(k) * .8f), r * 1.12f, .5f + .5f * k.coerceIn(0f, 1f)) }
        // Alike: their lights add up to white, and the number is dark on it. Not alike: the middle stays dark, and the number is light.
        if (match != null) { if (match >= Alike) core(m, r * (.42f + .006f * match), k.coerceIn(0f, 1f)) else drawCircle(Brush.radialGradient(0f to Color.Black.copy(alpha = .74f), .55f to Color.Black.copy(alpha = .5f), 1f to Color.Transparent, center = m, radius = r * .8f), r * .8f, m) } }.semantics(true) { contentDescription = people.joinToString { it.second } + if (match == null) "" else ". $match percent ${if (n > 2) "group match" else "taste match"}" }, Alignment.Center) { val r = maxWidth * .30f
        people.take(n).forEachIndexed { i, (short, _) -> val p = place(i); Box(Modifier.graphicsLayer { val k = meet.value; val out = if (n == 1) 0f else (away(k) + .42f) * r.toPx(); translationX = p.x * out; translationY = p.y * out * .8f }.clearAndSetSemantics { }.size(46.dp).clip(CircleShape).background(Color.Black.copy(alpha = .56f)).rim(100.dp), Alignment.Center) { Say(short, type(16, FontWeight.Bold)) } }
        if (match != null) Column(Modifier.clearAndSetSemantics { }, horizontalAlignment = Alignment.CenterHorizontally) { Counting(match, moves, again) { type(54, FontWeight.Bold, if (match >= Alike) Color.Black else Color.White, 56f, TextAlign.Center) } }
    } }
private const val Alike = 50
private fun tints(l: Glow.Light, n: Int) = List(n) { i -> when (i) { 0 -> l.main; 1 -> lerp(l.other, Color.White, .12f); else -> lerp(lerp(l.main, l.other, i / n.toFloat()), Color.White, .10f + .08f * i) } }
private fun stand(i: Int, n: Int): Offset { if (n == 1) return Offset(0f, 0f); val a = if (n == 2) (if (i == 0) PI else 0.0) else -PI / 2 + i * 2 * PI / n; return Offset(cos(a).toFloat(), sin(a).toFloat()) }
/** The lights behind the story, one for each of them. [apart] 1 is far from each other and 0 is one light; [low] 1 has sunk to the foot of the page, out of the way of words. */
fun DrawScope.tasteField(l: Glow.Light, n: Int, apart: Float, low: Float) { val r = size.width * (.52f + .22f * low); val m = Offset(size.width / 2, size.height * (.46f + .50f * low)); val c = tints(l, n.coerceIn(1, 6)).map(::deep)
    c.forEachIndexed { i, tint -> val p = stand(i, c.size); lamp(tint, Offset(m.x + p.x * r * (.12f + .62f * apart), m.y + p.y * r * (.12f + .50f * apart)), r, (.70f - .06f * c.size) * (1 - .15f * low)) } }
/** A percentage that counts up once, on the white heart of the light. */
@Composable private fun Counting(to: Int, moves: Moves, again: Boolean, style: () -> androidx.compose.ui.text.TextStyle) { val k = remember { Animatable(if (again || moves.calm) 1f else 0f) }; LaunchedEffect(Unit) { k.animateTo(1f, moves.open()) }
    Say("${(to * k.value.coerceIn(0f, 1f)).roundToInt()}%", style().copy(fontFeatureSettings = "tnum")) }

/** Something about the room that the listener should know now, in words, read out when it appears. */
@Composable fun Notice(text: String) = Box(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 6.dp).clip(RoundedCornerShape(Bend.card)).background(Ink.card).rim(Bend.card).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }.padding(horizontal = 18.dp, vertical = 14.dp)) { Say(text, Type.row, lines = 5) }

/** Someone in a room, as the stage shows them. */
data class Seat(val name: String, val under: String, val here: Boolean = true, val busy: Boolean = false, /** Their own colours. */ val tide: Tide? = null)

/** The room as a picture: everyone stands round the song they are hearing. Rings go out while it plays and rest when it does not. */
@Composable fun RoomStage(song: Song?, playing: Boolean, seats: List<Seat>, says: String) { val app = LocalApp.current; val room = LocalLight.current; val moves = LocalMoves.current; val t = loop(5_200, playing); val own = Glow.light(song?.art(150)); val shown = if (seats.size > 8) seats.take(7) + Seat("+${seats.size - 7}", "more") else seats
    val come = remember { Animatable(if (moves.calm) 1f else 0f) }; LaunchedEffect(Unit) { come.animateTo(1f, moves.release()) }; val on = remember { Animatable(if (playing) 1f else 0f) }; LaunchedEffect(playing) { on.animateTo(if (playing) 1f else 0f, moves.fade()) }
    val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale.coerceAtMost(1.4f)
    BoxWithConstraints(Modifier.fillMaxWidth().height((312 + 40 * scale).dp).clearAndSetSemantics { contentDescription = says }.drawBehind { val l = own ?: room.now ?: Quiet; val m = Offset(size.width / 2, size.height / 2); lamp(deep(l.main), m, size.width * .46f, .9f); if (on.value > 0f) rings(lerp(l.main, Color.White, .25f), m, 60.dp.toPx(), size.width * .54f, t.value, .7f * on.value); drawCircle(Color.White, 128.dp.toPx(), m, alpha = .10f, style = Stroke(1.dp.toPx())) }, Alignment.Center) { val wide = maxWidth
        Cover(song?.art(500).orEmpty(), 112.dp, Modifier.graphicsLayer { val s = .9f + .1f * come.value; scaleX = s; scaleY = s }, 56.dp, glyph = Glyph.disc, first = song?.art(150).orEmpty())
        shown.forEachIndexed { i, s -> val a = PI / 2 + PI / shown.size * (if (shown.size == 1) 0 else 1) + i * 2 * PI / shown.size
            Column(Modifier.graphicsLayer { val k = come.value; val x = 128.dp.toPx().coerceAtMost(wide.toPx() / 2 - 44.dp.toPx()); translationX = cos(a).toFloat() * x * (1.25f - .25f * k); translationY = sin(a).toFloat() * 128.dp.toPx() * (1.25f - .25f * k) + 12.dp.toPx(); alpha = k.coerceIn(0f, 1f) * if (s.here) 1f else .45f }.widthIn(max = 96.dp), Arrangement.spacedBy(3.dp), Alignment.CenterHorizontally) {
                Box(Modifier.size(50.dp).clip(CircleShape).background(Ink.control).then(if (s.here) Modifier.drawBehind { drawCircle(Color.White, size.minDimension / 2 - 1.dp.toPx(), alpha = .85f, style = Stroke(2.dp.toPx())) } else Modifier.rim(100.dp)), Alignment.Center) { if (s.tide != null) FlowWash(s.tide, Modifier.matchParentSize().padding(3.dp).clip(CircleShape), false); if (s.busy) Bars(true) else Say(if (s.name.startsWith("+")) s.name else s.name.take(1).uppercase(), type(17, FontWeight.Bold)) }
                Say(s.name, type(12, FontWeight.SemiBold, line = 14f, align = TextAlign.Center)); if (s.under.isNotEmpty()) Say(s.under, type(11, color = Color.White.copy(alpha = .72f), line = 13f, align = TextAlign.Center)) } }
    } }
