package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.luvs.LuvsPlayer
import com.peterish8.luvlyrics.social.Battle
import com.peterish8.luvlyrics.social.Bracket
import com.peterish8.luvlyrics.social.Cup
import com.peterish8.luvlyrics.social.Entrant
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/* ---------- hearing a song without losing the queue ---------- */

/** Plays a song's best part beside the queue, which waits and comes back when the page is left. Never two sounds. */
@Stable class Ear(private val app: App, val sound: LuvsPlayer) {
    private var was = false
    fun on(s: Song) = sound.playing && sound.song?.ref == s.ref
    fun toggle(s: Song, next: Song?) { if (on(s)) return sound.pause(); if (app.together) return app.say("You’re listening with others. You can hear songs here after you leave the room."); if (app.player.playing) { was = true; app.player.pause() }; sound.show(s, next, true) { app.library.files[it.ref] }; sound.resume() }
    fun quiet() { if (sound.playing) sound.pause() }
    fun leave() { sound.leave(); sound.rest(app.scope); if (was && !app.player.playing) app.player.toggle(); was = false }
    /** The queue was started from somewhere else: that is what they want to hear now. */
    fun yield() { was = false; quiet() }
}
@Composable fun rememberEar(): Ear { val app = LocalApp.current; val context = LocalContext.current; val ear = remember { Ear(app, LuvsPlayer.of(context)) }
    LaunchedEffect(Unit) { snapshotFlow { app.player.playing }.collect { if (it) ear.yield() } }; LaunchedEffect(app.inFront) { if (!app.inFront) ear.quiet() }
    DisposableEffect(Unit) { onDispose { ear.leave() } }; return ear }

/* ---------- the tree ---------- */

/** Where the songs of a Cup of [n] stand: the draw along the foot, the winner at the top. All in parts of the box. */
object Tree {
    fun rounds(n: Int) = Integer.numberOfTrailingZeros(n)
    fun x(n: Int, round: Int, i: Int) = (i + .5f) / (n shr round)
    fun y(n: Int, round: Int) = .90f - .80f * round / rounds(n)
    /** The round a battle's winner reaches and its place there, or null for the third place battle, which has none. */
    fun after(n: Int, battle: Battle): Pair<Int, Int>? { val p = battle.id.split(':'); val size = p.getOrNull(p.size - 2)?.toIntOrNull() ?: return null; return rounds(n) - rounds(size) + 1 to battle.number - 1 }
}

/** The whole Cup in one drawing. A song's way up is lit as far as it has come; the last step draws itself. */
@Composable fun CupTree(c: Cup, light: Glow.Light, modifier: Modifier = Modifier, tall: Dp = 108.dp) {
    val moves = LocalMoves.current; val n = c.entrants.size; val step = remember(c.id) { Animatable(1f) }; var seen by remember(c.id) { mutableStateOf(c.votes) }
    LaunchedEffect(c.votes) { if (c.votes > seen) { step.snapTo(0f); seen = c.votes; step.animateTo(1f, moves.open()) } else { seen = c.votes; step.snapTo(1f) } }
    val lit = lerp(light.main, Color.White, .30f); val won = c.battles.filter { b -> b.sides.any { it.id == b.winner } }; val last = won.maxByOrNull { c.battles.indexOf(it) }
    val out = remember(c.battles) { won.flatMap { b -> b.sides.filter { it.id != b.winner } }.mapTo(HashSet()) { it.id } }; val small = n <= 16
    BoxWithConstraints(modifier.fillMaxWidth().height(tall).clearAndSetSemantics { contentDescription = "${c.votes} of ${countOf(c.total, "battle")} picked" }.drawBehind {
        fun at(r: Int, i: Int) = Offset(Tree.x(n, r, i) * size.width, Tree.y(n, r) * size.height)
        fun way(r: Int, i: Int): Path { val a = at(r, i); val b = at(r + 1, i / 2); val turn = min(6.dp.toPx(), kotlin.math.abs(b.x - a.x)); val s = if (b.x > a.x) 1 else -1
            return Path().apply { moveTo(a.x, a.y); lineTo(a.x, b.y + turn); quadraticTo(a.x, b.y, a.x + turn * s, b.y); lineTo(b.x, b.y) } }
        val thin = Stroke(1.25.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        for (r in 0 until Tree.rounds(n)) for (i in 0 until (n shr r)) drawPath(way(r, i), Color.White, .13f, thin)
        for (b in won) { val (r, i) = Tree.after(n, b) ?: continue; val from = i * 2 + b.sides.indexOfFirst { it.id == b.winner }; val gone = b.winner in out; val whole = way(r - 1, from)
            val path = if (b === last && step.value < 1f) Path().also { p -> PathMeasure().run { setPath(whole, false); getSegment(0f, length * step.value.coerceIn(0f, 1f), p, true) } } else whole
            drawPath(path, if (gone) lerp(lit, Color.Black, .55f) else lit, 1f, Stroke((if (gone) 1.5f else 2.25f).dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)) }
        // Where the two on the stage are fighting for.
        c.current?.let { b -> Tree.after(n, b)?.let { (r, i) -> val p = at(r, i); drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .5f), Color.Transparent), p, 12.dp.toPx()), 12.dp.toPx(), p); drawCircle(Color.White, 3.dp.toPx(), p) } }
        if (!small) for (i in 0 until n) drawCircle(if (c.entrants[i].id in out) Color(0xFF3A3A3A) else Color(0xFFCFCFCF), (if (n > 32) 1.6f else 2.4f).dp.toPx(), at(0, i))
        if (c.done) { val p = at(Tree.rounds(n), 0); drawCircle(Brush.radialGradient(listOf(lit.copy(alpha = .8f), Color.Transparent), p, 22.dp.toPx()), 22.dp.toPx(), p); drawCircle(Color.White, 4.dp.toPx(), p) }
    }) {
        // Few enough to show who they are.
        if (small) { val s = (maxWidth / n * .66f).coerceAtMost(30.dp); c.entrants.forEachIndexed { i, e -> Cover(e.song.art(150), s, Modifier.align(Alignment.TopStart).graphicsLayer { translationX = Tree.x(n, 0, i) * maxWidth.toPx() - s.toPx() / 2; translationY = Tree.y(n, 0) * tall.toPx() - s.toPx() / 2; alpha = if (e.id in out) .28f else 1f }, s * .26f) } }
    }
}

/* ---------- two songs, one choice ---------- */

/** One pair on the stage. [come] brings it on; [go] takes it off, and either can turn round half-way. */
@Stable class Duel(val battle: Battle, from: Float) { val come = Animatable(from); val go = Animatable(0f); /** How far each side is pressed. */ val left = Animatable(0f); val right = Animatable(0f); var won by mutableStateOf<String?>(null)
    /** A second tap of the same finger must not pick a song nobody has seen yet. */
    val open get() = won == null && come.value > .5f }

/**
 * Two covers face each other. A touch picks one: it grows and rises to its place in the tree while the other falls away, and the
 * next two are already on their way in. The half of the stage a song stands in is its button, so nothing moves away from a finger.
 */
@Composable fun Arena(c: Cup, ear: Ear, modifier: Modifier = Modifier, most: Dp = 240.dp, pick: (Battle, Entrant) -> Unit) {
    val moves = LocalMoves.current; val calm = moves.calm; val view = LocalView.current; val run = rememberCoroutineScope(); val b = c.current
    val on = remember(c.id) { mutableStateListOf<Duel>() }; var known by rememberSaveable(c.id) { mutableStateOf("") }
    LaunchedEffect(b?.id) {
        // Undone, or picked on another device: it leaves without a winner.
        for (d in on.toList()) if (d.battle.id != b?.id && d.won == null) run.launch { d.come.animateTo(0f, moves.fade()); on.remove(d) }
        if (b == null) return@LaunchedEffect
        val back = on.firstOrNull { it.battle.id == b.id }
        if (back != null) run.launch { back.go.animateTo(0f, if (calm) moves.fade() else moves.open()); back.won = null; back.come.animateTo(1f, moves.settle()) }
        else { val d = Duel(b, if (known == b.id) 1f else 0f); val wait = on.any { it.won != null }; on.add(d); known = b.id; run.launch { if (wait && !calm) delay(110); d.come.animateTo(1f, if (calm) moves.fade() else moves.settle()) } }
    }
    fun choose(d: Duel, e: Entrant) { if (!d.open) return; d.won = e.id; view.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK); ear.quiet(); run.launch { d.go.animateTo(1f, if (calm) moves.fade() else moves.open()); on.remove(d) }; pick(d.battle, e) }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale; val side = ((maxWidth - Gap.gutter * 2 - 20.dp) / 2).coerceAtMost(most); val tall = Above + side + 18.dp + (68 * scale).dp
        Box(Modifier.fillMaxWidth().height(tall)) { for (d in on) key(d.battle.id) { Pair(d, c.entrants.size, side, tall) } }
        val front = on.lastOrNull { it.battle.id == b?.id }
        // The buttons stand still while the covers move. Under each, a way to hear it first.
        Row(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter), Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally)) { b?.sides?.forEach { e -> val other = b.sides.firstOrNull { it.id != e.id }
            Column(Modifier.width(side), horizontalAlignment = Alignment.CenterHorizontally) {
                val touch = remember { MutableInteractionSource() }; val focused by touch.collectIsFocusedAsState(); val down by touch.collectIsPressedAsState(); front?.let { LaunchedEffect(down, front) { if (e.id == front.battle.sides[0].id) front.left.animateTo(if (down) 1f else 0f, moves.press()) else front.right.animateTo(if (down) 1f else 0f, moves.press()) } }
                Box(Modifier.fillMaxWidth().height(tall).then(if (focused) Modifier.border(2.dp, Color.White.copy(alpha = .9f), RoundedCornerShape(Bend.card)) else Modifier).semantics { contentDescription = "${e.song.name}, ${e.song.by}" }.clickable(touch, null, role = Role.Button, onClickLabel = "Pick ${e.song.name}") { front?.let { choose(it, e) } })
                val heard = ear.on(e.song)
                Row(Modifier.height(Gap.touch).press("${if (heard) "Stop" else "Hear"} ${e.song.name}", CircleShape) { ear.toggle(e.song, other?.song) }.semantics { contentDescription = "${if (heard) "Stop" else "Hear"} ${e.song.name}" }.background(Color.White.copy(alpha = if (heard) .16f else .07f)).rim(100.dp).padding(horizontal = 18.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    if (heard) Bars(!ear.sound.buffering, 14.dp) else Icon(Glyph.play, 15.dp, fill = true); Say(if (heard) "Playing" else "Hear it", type(14, FontWeight.SemiBold)) }
            } } }
    }
    if (ear.sound.failed) Say("That one didn’t play just now. You can still pick.", Type.meta.copy(textAlign = TextAlign.Center), Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, 2)
}

/** Room over the covers: turned towards each other, their near edges stand taller than they are. */
private val Above = 22.dp
@Composable private fun Pair(d: Duel, n: Int, side: Dp, tall: Dp) { val calm = LocalMoves.current.calm; val b = d.battle; val glow = b.sides.map { Glow.of(it.song.art(150)) ?: Ink.control }
    BoxWithConstraints(Modifier.fillMaxWidth().height(tall).clearAndSetSemantics { }.drawBehind {
        // Each song lights its own side; the winner's light takes the stage before it leaves.
        b.sides.forEachIndexed { i, e -> val won = d.won == e.id; val k = d.go.value; val a = d.come.value.coerceIn(0f, 1f) * (if (won) 1f - max(0f, k - .5f) * 2 else 1 - k).coerceIn(0f, 1f); if (a > 0f) { val x = size.width * (if (i == 0) .24f else .76f).let { if (won) it + (.5f - it) * k else it }; val r = size.width * (.44f + if (won) .22f * k else 0f)
            drawCircle(Brush.radialGradient(0f to glow[i].copy(alpha = .55f * a), .5f to glow[i].copy(alpha = .20f * a), 1f to Color.Transparent, center = Offset(x, size.height * .46f), radius = r), r, Offset(x, size.height * .46f)) } }
    }) {
        val wide = maxWidth; val goal = Tree.after(n, b)
        b.sides.forEachIndexed { i, e -> val way = if (i == 0) -1 else 1; val won = d.won == e.id
            Column(Modifier.align(Alignment.TopCenter).padding(top = Above).width(side).graphicsLayer {
                val come = d.come.value; val k = d.go.value; val rest = way * (side.toPx() + 20.dp.toPx()) / 2; val hold = if (i == 0) d.left.value else d.right.value
                translationX = rest; compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha; cameraDistance = 14f; alpha = come.coerceIn(0f, 1f); scaleX = 1 - .03f * hold; scaleY = scaleX
                if (calm) { alpha = (come * (1 - k)).coerceIn(0f, 1f); return@graphicsLayer }
                translationX += way * (1 - come) * wide.toPx() * .45f; rotationZ = way * (1 - come) * 14f
                if (d.won != null) if (won) {
                    // First it takes the middle, then it rises and shrinks to where the tree wants it.
                    val a = (k / .5f).coerceIn(0f, 1f); val u = ((k - .5f) / .5f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }; val top = ((goal?.let { Tree.x(n, it.first, it.second) } ?: .5f) - .5f) * wide.toPx()
                    translationX = rest * (1 - a) + top * u; translationY = -u * (Above.toPx() + side.toPx() * .5f + 108.dp.toPx() * (goal?.let { 1 - Tree.y(n, it.first) } ?: .3f)); scaleX = (1 + .16f * a) * (1 - u) + .10f * u; scaleY = scaleX; alpha = 1 - ((u - .8f) / .2f).coerceIn(0f, 1f)
                } else { translationY = k * k * side.toPx() * 1.5f; rotationZ = way * 22f * k; scaleX = 1 - .12f * k; scaleY = scaleX; alpha = (1 - k * 1.25f).coerceIn(0f, 1f) }
            }, Arrangement.spacedBy(2.dp), Alignment.CenterHorizontally) {
                // The covers turn towards each other, and the one that is picked turns to the listener.
                Cover(e.song.art(500), side, Modifier.graphicsLayer { cameraDistance = 9f; rotationY = if (calm) 0f else way * -13f * (if (won) 1 - (d.go.value * 2).coerceAtMost(1f) else 1f) }, Bend.card, first = e.song.art(150))
                Column(Modifier.padding(top = 10.dp).graphicsLayer { alpha = 1 - (d.go.value * 3).coerceIn(0f, 1f) }, horizontalAlignment = Alignment.CenterHorizontally) { Say(e.song.name, type(16, FontWeight.SemiBold, line = 20f, align = TextAlign.Center), lines = 2); Say(e.song.by, Type.meta) }
            } }
        Box(Modifier.align(Alignment.TopCenter).padding(top = Above + (side - 44.dp) / 2).graphicsLayer { val k = ((d.come.value - .6f) / .4f).coerceIn(0f, 1.1f) * (1 - (d.go.value * 4).coerceIn(0f, 1f)); scaleX = k; scaleY = k }.size(44.dp).clip(CircleShape).background(Color.White), Alignment.Center) { Say("or", type(15, FontWeight.Bold, Color.Black)) }
    }
}

/* ---------- the end ---------- */

/** Paper in the song's own colours, thrown once. The same throw every time, so it can be drawn from its age alone. */
private fun DrawScope.confetti(l: Glow.Light, k: Float, from: Offset) { if (k <= 0f || k >= 1f) return
    for (i in 0 until 34) { val a = i * 2.399963f; val far = .55f + (i * 37 % 100) / 100f * .75f; val t = 1 - (1 - k) * (1 - k); val x = from.x + cos(a) * far * size.width * .52f * t; val y = from.y + sin(a) * far * size.width * .40f * t - size.width * .16f * t + size.height * .85f * k * k
        val c = when (i % 3) { 0 -> lerp(l.main, Color.White, .25f); 1 -> lerp(l.other, Color.White, .25f); else -> Color.White }; val w = (5 + i % 4).dp.toPx(); val h = w * .55f
        rotate(i * 47f + 540f * k * (if (i % 2 == 0) 1 else -1), Offset(x, y)) { drawRoundRect(c, Offset(x - w / 2, y - h * kotlin.math.abs(cos(k * 9 + i)) / 2), Size(w, h * kotlin.math.abs(cos(k * 9 + i)).coerceAtLeast(.15f)), CornerRadius(h * .3f), alpha = ((1 - k) * 2.2f).coerceIn(0f, 1f)) } } }

/**
 * The winner in front, second and third behind its shoulders, in the winner's light. [fresh] is true when it has just been decided:
 * then the two of the final come here from where they stood, so the picked cover is never out of sight.
 */
@Composable fun Champion(c: Cup, fresh: Boolean, play: (Int) -> Unit) { val top = c.podium.getOrNull(0) ?: return; val moves = LocalMoves.current; val still = !fresh || moves.calm
    val light = Glow.light(top.song.art(150)) ?: Glow.Light(Color(0xFF9A9A9A), Color(0xFF6E6E6E)); val rise = remember { Animatable(if (still) 1f else 0f) }; val fan = remember { Animatable(if (still) 1f else 0f) }; val throwing = remember { Animatable(if (still) 1f else 0f) }; val view = LocalView.current
    LaunchedEffect(Unit) { if (fresh) view.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS); if (still) return@LaunchedEffect; launch { rise.animateTo(1f, moves.release()) }; launch { delay(160); throwing.animateTo(1f, tween(1_700, easing = LinearEasing)) }; delay(220); fan.animateTo(1f, moves.settle()) }
    val came = if (c.battles.lastOrNull()?.sides?.firstOrNull()?.id == top.id) -1 else 1
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.fillMaxWidth().height(292.dp).drawBehind { val m = Offset(size.width / 2, size.height * .5f); val k = rise.value.coerceIn(0f, 1f); val r = size.width * .62f
            drawCircle(Brush.radialGradient(0f to light.main.copy(alpha = .62f * k), .5f to light.main.copy(alpha = .20f * k), 1f to Color.Transparent, center = m, radius = r), r, m)
            // Two rings leave the cover as it lands.
            for (i in 0..1) { val t = ((throwing.value - i * .10f) * 2.1f).coerceIn(0f, 1f); if (t > 0f && t < 1f) drawCircle(lerp(light.main, Color.White, .4f), size.width * (.22f + .5f * t), m, alpha = (1 - t) * .7f, style = Stroke((3 - 2 * t).dp.toPx())) }
        }, Alignment.Center) { val big = 204.dp; val was = ((maxWidth - Gap.gutter * 2 - 20.dp) / 2).coerceAtMost(240.dp); val low = 72.dp + 108.dp + Above + was / 2 - 146.dp
            for ((i, e) in c.podium.withIndex().drop(1).reversed()) { val way = if (i == 1) -1 else 1; Cover(e.song.art(500), 140.dp, Modifier.graphicsLayer { val k = if (i == 1) rise.value else fan.value; val place = way * 98.dp.toPx(); rotationZ = way * 9f * k; if (i == 1) { translationX = -came * (was + 20.dp).toPx() / 2 * (1 - k) + place * k; translationY = low.toPx() * (1 - k) + 12.dp.toPx() * k; val s = (was / 140.dp) * (1 - k) + k; scaleX = s; scaleY = s; alpha = 1 - .18f * k.coerceIn(0f, 1f) } else { translationX = place * k; translationY = 12.dp.toPx(); alpha = .82f * k.coerceIn(0f, 1f) } }.press("Play ${e.song.name}, ${if (i == 1) "second" else "third"}", RoundedCornerShape(Bend.card)) { play(i) }, Bend.card, first = e.song.art(150)) }
            Cover(top.song.art(500), big, Modifier.graphicsLayer { val k = rise.value; val s = (was / 204.dp) * (1 - k) + k; scaleX = s; scaleY = s; translationX = came * (was + 20.dp).toPx() / 2 * (1 - k); translationY = low.toPx() * (1 - k) }.press("Play ${top.song.name}, the winner", RoundedCornerShape(Bend.sheet)) { play(0) }, Bend.sheet, first = top.song.art(150))
            Box(Modifier.matchParentSize().drawBehind { confetti(light, throwing.value, Offset(size.width / 2, size.height * .45f)) }) }
        Column(Modifier.padding(horizontal = 28.dp).graphicsLayer { alpha = rise.value.coerceIn(0f, 1f) }.semantics(true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) { val beat = remember(c) { Bracket.beaten(c, top) }
            Title(top.song.name, style = Type.hero.copy(textAlign = TextAlign.Center)); Say("${top.song.by} · beat ${countOf(beat.size, "song")}", type(15, color = Color.White.copy(alpha = .72f), align = TextAlign.Center), lines = 3) }
    }
}

/* ---------- before the first Cup ---------- */

/**
 * What a Cup is, played by the listener's own covers: two face each other, one is picked, the next two come. Then it
 * rests. With less motion two of them stand still.
 */
@Composable fun CupPreview(songs: List<Song>) { val all = remember(songs) { songs.filter { it.art(500).isNotEmpty() }.distinctBy { it.art(500) }.take(6) }; if (all.size < 2) return; val app = LocalApp.current; val moves = LocalMoves.current
    val battles = remember(all) { all.chunked(2).filter { it.size == 2 }.mapIndexed { i, pair -> Battle("show:x:$i", "", i + 1, 3, pair.map { Entrant(it.ref, it) }, null) } }
    val on = remember(all) { mutableStateListOf(Duel(battles[0], 0f)) }; val run = rememberCoroutineScope(); val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
    LaunchedEffect(all, app.inFront) { if (!app.inFront) return@LaunchedEffect; on.last().come.animateTo(1f, if (moves.calm) moves.fade() else moves.release()); if (moves.calm) return@LaunchedEffect
        for (b in battles.drop(on.last().battle.number)) { delay(1_300); val d = on.last(); d.won = d.battle.sides[(d.battle.number - 1) % 2].id; val e = Duel(b, 0f); on.add(e); run.launch { d.go.animateTo(1f, moves.open()); on.remove(d) }; delay(110); e.come.animateTo(1f, moves.settle()) } }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 12.dp).clearAndSetSemantics { }) { val side = ((maxWidth - Gap.gutter * 4 - 20.dp) / 2).coerceAtMost(200.dp); val tall = Above + side + 18.dp + (62 * scale).dp; Box(Modifier.fillMaxWidth().height(tall)) { for (d in on) key(d.battle.id) { Pair(d, 8, side, tall) } } } }
