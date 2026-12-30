package com.peterish8.luvlyrics.ui

import android.Manifest
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.peterish8.luvlyrics.canvas.CanvasVideo
import com.peterish8.luvlyrics.canvas.Moving
import com.peterish8.luvlyrics.canvas.WashLight
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.clock
import com.peterish8.luvlyrics.play.QualityChoice
import com.peterish8.luvlyrics.play.Repeat
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** White at the strengths the player uses over a cover: text, a quiet icon, a glass button. */
private val Quiet = Color.White.copy(alpha = .62f); private val Glass = Color.White.copy(alpha = .16f)
private val Side = 28.dp; private val Thumb = 46.dp

/**
 * The mini player and the full player are one object, and its cover is one picture. At rest it is the card above the bar. A tap
 * or an upward pull grows the card to the whole screen while the cover opens into the top of it and melts into its own light;
 * with the lyrics open the same cover shrinks to a thumbnail beside the title. Every one of these can turn back half-way.
 */
@Composable fun PlayerSheet(foot: Dp, open: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>) {
    val app = LocalApp.current; val had = remember { app.player.song != null }; val born = remember { Animatable(if (had) 1f else 0f) }; val song = app.player.song ?: return; val p = app.player; val set = app.settings
    val nav = app.nav; val moves = LocalMoves.current; val run = rememberCoroutineScope(); val d = LocalDensity.current; val context = LocalContext.current; val view = LocalView.current
    fun turn(ms: Int): AnimationSpec<Float> = if (moves.calm) snap() else tween(ms, easing = Morph)
    val words = remember { Animatable(if (nav.deck == Deck.Lyrics) 1f else 0f) }; val line = remember { Animatable(if (nav.deck == Deck.Queue) 1f else 0f) }
    val full = remember { Animatable(if (set.coverFull) 1f else 0f) }; val bare = remember { Animatable(0f) }
    LaunchedEffect(nav.deck != Deck.Closed) { open.animateTo(if (nav.deck == Deck.Closed) 0f else 1f, moves.open()) }
    LaunchedEffect(nav.deck) {
        if (nav.deck != Deck.Lyrics) PlayerTools.fullLyrics = false
        // Closing keeps what was open until it is out of sight, so nothing changes under the falling sheet.
        if (nav.deck == Deck.Closed) { PlayerTools.open = false; PlayerTools.ambient = false; kotlinx.coroutines.delay(320); words.snapTo(0f); line.snapTo(0f); return@LaunchedEffect }
        launch { words.animateTo(if (nav.deck == Deck.Lyrics) 1f else 0f, turn(520)) }; line.animateTo(if (nav.deck == Deck.Queue) 1f else 0f, moves.open())
    }
    val aside = remember { Animatable(0f) }; val put = nav.sheet == Sheet.Create && nav.deck == Deck.Closed; LaunchedEffect(put) { aside.animateTo(if (put) 1f else 0f, moves.settle()) }
    // The first song brings the player up from the bar. One that was restored is simply there.
    LaunchedEffect(Unit) { born.animateTo(1f, moves.open()) }
    // The wheel takes the place of the buttons while the big cover is up. Words and queue have the plain buttons.
    val squat = LocalConfiguration.current.let { it.screenHeightDp < 640 || it.screenWidthDp > 700 }; val round = remember { Animatable(if (set.wheel && !squat) 1f else 0f) }; val leafing = remember { Leafing() }; val wheeled = set.wheel && !squat && nav.deck != Deck.Lyrics && nav.deck != Deck.Queue
    LaunchedEffect(wheeled) { if (!wheeled) leafing.end(); round.animateTo(if (wheeled) 1f else 0f, moves.open()) }
    LaunchedEffect(set.coverFull) { full.animateTo(if (set.coverFull) 1f else 0f, moves.open()) }
    LaunchedEffect(PlayerTools.fullLyrics) { bare.animateTo(if (PlayerTools.fullLyrics) 1f else 0f, turn(460)) }
    val grown by remember { derivedStateOf { open.value > .001f } }; val small by remember { derivedStateOf { open.value < .5f } }; val settled by remember { derivedStateOf { open.value > .98f } }

    // The big player is built once the app is quiet, not under the finger that opens it for the first time.
    val warm by androidx.compose.runtime.produceState(false) { kotlinx.coroutines.delay(1_500); value = true }
    // Built is not yet drawn, and the first drawing is the slow part: it is drawn a few times unseen, then put away again.
    val unseen by androidx.compose.runtime.produceState(false, warm) { if (warm) { repeat(2) { androidx.compose.runtime.withFrameNanos { } }; value = true; repeat(4) { androidx.compose.runtime.withFrameNanos { } }; value = false } }

    val light = LocalLight.current; val stage = remember { Stage() }; val moving = remember { Moving() }; var carried by remember { mutableStateOf<String?>(null) }; val url = song.art(500)
    LaunchedEffect(url) { val a = Arts.load(context, url); val by = carried == url; carried = null
        // A cover that was thrown here is the one that lands: only then do the card and the light of the room turn, in the same breath.
        val lit = Glow.seek(context, song.art(150)); val flown = Flight.landed(); launch { light.turn(lit, moves.calm); if (lit != null) set.light(lit) }; stage.show(a, moves.calm, by || flown) }
    // The covers next door are ready before a finger asks for them.
    val before = if (p.outside == null) p.queue.getOrNull(p.index - 1)?.song else null; val after = p.upcoming.firstOrNull()?.song
    LaunchedEffect(settled, before?.ref, after?.ref) { if (settled) { after?.let { Arts.load(context, it.art(500)) }; before?.let { Arts.load(context, it.art(500)) } } }
    // Asked for while the cover is still being looked at, so the words are there when their button is touched.
    LaunchedEffect(settled, song.ref) { if (settled) app.words.want(song) }
    val video = set.canvas && set.quality != QualityChoice.Low && !moves.calm
    LaunchedEffect(settled, song.ref, video, app.online) { if (settled && video && app.online && !song.onPhone) app.canvas.want(song) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat(); val wide = maxWidth > 700.dp; val low = maxHeight < 600.dp
        val side = with(d) { 8.dp.toPx() }; val mini = with(d) { Gap.mini.toPx() }; val top0 = h - with(d) { (foot + Gap.nav + 8.dp).toPx() } - mini; val inset = LocalEdges.current.top
        // The controls' own measurements, so the thumbnail lands on the title row and the queue opens just under the play button.
        var tall by remember { mutableFloatStateOf(with(d) { 372.dp.toPx() }) }; var titleAt by remember { mutableFloatStateOf(with(d) { 40.dp.toPx() }) }; var titleTall by remember { mutableFloatStateOf(with(d) { 54.dp.toPx() }) }; var playEnd by remember { mutableFloatStateOf(with(d) { 270.dp.toPx() }) }
        val panelTop = h * .5f; val lift = if (wide) 0f else (h - tall + playEnd - panelTop + with(d) { 14.dp.toPx() }).coerceAtLeast(0f); val sink = tall - playEnd + with(d) { 72.dp.toPx() + 18.dp.toPx() }
        val spots = remember(w, h, wide, d, foot, inset) { Spots(w, h, d, wide, inset, foot, mini, side) }
        val under = maxOf(foot, 16.dp); val raise = with(d) { val seekEnd = h - tall + playEnd - 90.dp.toPx(); (seekEnd - (h - (under + 6.dp + WheelTall + 16.dp).toPx())).coerceAtLeast(0f) }
        fun put(shift: Float = 0f): Rect { val stageAt = StageMath.mix(spots.card, spots.hero, full.value).translate(shift, 0f); val up = -lift * line.value + sink * bare.value - raise * round.value
            val dock = if (wide) stageAt else with(d) { Rect(Offset(Side.toPx(), h - tall + titleAt + (titleTall - Thumb.toPx()) / 2 + up), Size(Thumb.toPx(), Thumb.toPx())) }
            return StageMath.mix(spots.mini, StageMath.mix(stageAt, dock, words.value), open.value.coerceIn(0f, 1f)) }
        fun melt() = if (wide) 0f else full.value * (1 - words.value) * open.value.coerceIn(0f, 1f)
        fun corner() = with(d) { lerp(13.dp.toPx(), lerp(lerp(12.dp.toPx(), 0f, full.value), 8.dp.toPx(), if (wide) 0f else words.value), open.value.coerceIn(0f, 1f)) }
        fun seen() = ((open.value - .6f) / .4f).coerceIn(0f, 1f) * (1 - words.value) * (1 - .75f * line.value)

        val shape = remember(w, h, side, mini) { object : Shape { override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
            val k = open.value.coerceIn(0f, 1f); val r = with(density) { lerp(22.dp.toPx(), 0f, k) }; return Outline.Rounded(RoundRect(Rect(side * (1 - k), 0f, w - side * (1 - k), lerp(mini, h, k)), CornerRadius(r))) } } }
        val drag = rememberDraggableState { by -> run.follow { open.snapTo((open.value - by / top0).coerceIn(0f, 1f)) } }
        // `size` in the layer is what the outline is made from, so reading `open` there redraws without laying anything out again.
        Box(Modifier.fillMaxSize().graphicsLayer { val k = open.value; translationY = top0 * (1 - k) + aside.value * 24.dp.toPx() + Flight.give.value.dp.toPx() * (1 - k) + (1 - born.value) * 48.dp.toPx(); alpha = (1 - aside.value) * born.value.coerceIn(0f, 1f); this.shape = Grown(shape); clip = true }
            .draggable(drag, Orientation.Vertical, onDragStopped = { v ->
                // Already open: a flick up lines up what plays next.
                if (nav.deck == Deck.Player && open.value > .98f && v < -800) { launch { open.animateTo(1f, moves.open()) }; nav.deck(Deck.Queue); return@draggable }
                val to = if (v < -800) true else if (v > 800) false else open.value > if (nav.deck == Deck.Closed) .25f else .75f
                // The spring starts at the speed the finger had.
                launch { open.animateTo(if (to) 1f else 0f, moves.open(), -v / top0) }; if (to != (nav.deck != Deck.Closed)) nav.deck(if (to) Deck.Player else Deck.Closed)
            })
            .drawBehind { drawRect(Ink.raised); room(stage, 1f); drawRect(Color.Black, alpha = .34f * (1 - open.value.coerceIn(0f, 1f))); if (open.value < .01f) caught(spots.mini.center, size.width) }) {
            if (grown) {
                val lit by remember { derivedStateOf { words.value > 0f } }
                if (lit) FlowLight((stage.now?.tones ?: Tones.plain), p.playing, { words.value * open.value.coerceIn(0f, 1f) }, Modifier.fillMaxSize())
                if (!wide) WashLight(moving, { full.value * seen() }, Modifier.fillMaxSize().padding(top = with(d) { (spots.hero.height * .7f).toDp() }))
            }
            // The one cover, and while a finger moves it, the one beside it.
            Box(Modifier.fillMaxSize().drawBehind {
                val s = stage.shift.value; val at = put(s * (1 - words.value)); val m = melt(); val c = corner(); val still = 1f - moving.up.value * seen().coerceIn(0f, 1f); val dim = (1 - .75f * line.value * (1 - words.value)) * StageMath.swiped(if (m > 0) s else 0f, size.width) * still
                val leaving = stage.last; val now = stage.now
                if (now == null) { drawRoundRect(Ink.control, at.topLeft, at.size, CornerRadius(c), alpha = 1 - m); glyph(Glyph.disc, Offset(at.center.x - at.width * .2f, at.center.y - at.width * .2f), at.width * .4f, Ink.faint, .5f); return@drawBehind }
                if (leaving != null && stage.cover.value < 1f) cover(leaving, at, c, m, dim * (1 - stage.cover.value * stage.cover.value))
                cover(now, at, c, m, dim * if (leaving == null) 1f else stage.cover.value)
                if (s != 0f) Arts[(if (s < 0) after else before)?.art(500)]?.let { cover(it, put(s + if (s < 0) size.width else -size.width), c, m, StageMath.swiped(size.width - kotlin.math.abs(s), size.width)) }
            })
            if (grown && !low) {
                val clip = app.canvas.url.takeIf { video && app.canvas.of == song.ref && nav.deck != Deck.Closed && nav.deck != Deck.Lyrics }
                CanvasVideo(clip, p.playing && settled, moving, { if (wide) 0f else full.value }, { corner() }, { seen() }, Modifier.layout { m, _ -> val at = StageMath.mix(spots.card, spots.hero, full.value); val x = m.measure(Constraints.fixed(at.width.roundToInt(), at.height.roundToInt())); layout(x.width, x.height) { x.placeWithLayer(at.left.roundToInt(), at.top.roundToInt()) { translationX = stage.shift.value } } })
            }
            if (nav.deck == Deck.Player && !small) Touch(song, stage, before, after, spots, Modifier.fillMaxWidth().height(with(d) { (h * .56f).toDp() }).padding(top = inset + 48.dp)) { carried = it }

            // While it is only prepared it has no place, so it draws nothing and nothing can touch or read it.
            if (grown || warm) Box(Modifier.fillMaxSize().layout { m, c -> val x = m.measure(c); layout(x.width, x.height) { if (grown || unseen) x.place(0, 0) } }.graphicsLayer { alpha = ((open.value - .35f) / .65f).coerceIn(0f, 1f); translationY = (1 - open.value) * 40.dp.toPx() }) {
                val reading by remember { derivedStateOf { words.value > .01f } }
                if (reading) LyricsPage(song, Modifier.then(if (wide) Modifier.align(Alignment.TopEnd).fillMaxWidth(.52f) else Modifier.fillMaxWidth()).padding(top = inset + 28.dp).layout { m, c -> val room = (h - (inset + 28.dp).toPx() - (tall - 40.dp.toPx()) + sink * bare.value).roundToInt().coerceAtLeast(0); val x = m.measure(c.copy(minHeight = room, maxHeight = room)); layout(x.width, x.height) { x.place(0, 0) } }
                    .graphicsLayer { alpha = ((words.value - .3f) / .7f).coerceIn(0f, 1f); translationY = (1 - alpha) * 28.dp.toPx() })
                Column(Modifier.align(if (wide) Alignment.BottomEnd else Alignment.BottomCenter).fillMaxWidth(if (wide) .52f else 1f).onSizeChanged { tall = it.height.toFloat() }.graphicsLayer { translationY = -lift * line.value + sink * bare.value - raise * round.value }
                    .drawBehind { if (!wide) drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), endY = size.height), size = Size(size.width, size.height + lift * line.value + raise * round.value), alpha = .28f * (1 - words.value)) }.padding(start = Side, end = Side, top = 40.dp, bottom = maxOf(foot, 16.dp) + 14.dp)) {
                    TitleRow(song, { if (wide) 0f else words.value }, Modifier.onPlaced { titleAt = it.positionInParent().y + with(d) { 40.dp.toPx() }; titleTall = it.size.height.toFloat() })
                    Seek(Modifier.padding(top = 15.dp))
                    Transport(Modifier.padding(top = 18.dp).onPlaced { playEnd = it.positionInParent().y + it.size.height + with(d) { 40.dp.toPx() } }.graphicsLayer { alpha = (1 - bare.value) * (1 - round.value * 1.6f).coerceIn(0f, 1f) }.gone(wheeled))
                    Foot(song, Modifier.padding(top = 26.dp).graphicsLayer { alpha = (1 - bare.value) * (1 - line.value) * (1 - round.value * 1.6f).coerceIn(0f, 1f) }.gone(wheeled))
                }
                val turning by remember { derivedStateOf { round.value > .001f } }; val leafed by remember { derivedStateOf { leafing.up.value > .001f } }
                if (turning) { val songs = remember(p.queue) { p.queue.map { it.song } }
                    if (leafed) { Box(Modifier.fillMaxWidth().height(with(d) { (h * .62f).toDp() }).graphicsLayer { alpha = leafing.up.value * .9f }.background(Brush.verticalGradient(0f to Color.Black, .72f to Color.Black, 1f to Color.Transparent))); Leaves(leafing, songs, p.index, Modifier.fillMaxWidth().padding(top = inset + 40.dp).height(with(d) { (h * .40f).toDp() })) }
                    Wheel(leafing, songs, p.index, Modifier.align(Alignment.BottomCenter).padding(start = 14.dp, end = 14.dp, bottom = under + 6.dp).graphicsLayer { alpha = ((round.value - .3f) / .7f).coerceIn(0f, 1f); translationY = (1 - round.value) * 60.dp.toPx() }) }
                val lined by remember { derivedStateOf { line.value > .001f } }
                if (lined) UpNext(stage, Modifier.align(if (wide) Alignment.TopEnd else Alignment.TopCenter).fillMaxWidth(if (wide) .52f else 1f).fillMaxHeight().padding(top = with(d) { panelTop.toDp() }).graphicsLayer { translationY = (1 - line.value) * (h - panelTop) }, foot) { v -> run.launch { nav.deck(if (v) Deck.Player else Deck.Queue) } }
                Top(Modifier.align(Alignment.TopCenter).padding(top = inset)) { nav.deck(Deck.Closed) }
            }
            // On its side the phone is a window of covers.
            val sideways = wide && low; if (sideways && grown) { val songs = remember(p.queue) { p.queue.map { it.song } }; val shown by remember { derivedStateOf { words.value < .99f && line.value < .99f } }
                if (shown) Sideways(leafing.leaf, songs, p.index, Modifier.fillMaxSize().graphicsLayer { alpha = ((open.value - .35f) / .65f).coerceIn(0f, 1f) * (1 - words.value) * (1 - line.value) }) }
            if (small) MiniRow(song, Modifier.padding(horizontal = 8.dp).graphicsLayer { alpha = (1 - open.value * 5.5f).coerceIn(0f, 1f) }) { nav.deck(Deck.Player) }
        }
        PlayerExtras(song)
    }
}

/** Drawn as nothing while the wheel is there, so a screen reader must not find it. */
private fun Modifier.gone(yes: Boolean) = if (yes) clearAndSetSemantics { } else this

/** The queue as covers, over the whole screen of a phone on its side. The front one plays and pauses. */
@Composable private fun Sideways(leaf: Leaf, songs: List<Song>, at: Int, modifier: Modifier) { val app = LocalApp.current; val p = app.player; val moves = LocalMoves.current
    LaunchedEffect(at, songs.size) { leaf.to(at, moves) }; val edges = LocalEdges.current
    Box(modifier.background(Color.Black)) { Flow(songs, leaf, Modifier.fillMaxSize(), share = .42f, name = "Up next") { i -> if (i == at) p.toggle() else p.to(i) }
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 8.dp), Arrangement.SpaceBetween) { Round("Up next", run = { app.nav.deck(Deck.Queue) }) { Solid(Ion.list, 20.dp) }; Round("Lyrics", run = { app.nav.deck(Deck.Lyrics) }) { Solid(Ion.quote, 19.dp) } }
        Box(Modifier.align(Alignment.TopStart).padding(start = 20.dp, top = edges.top + 4.dp)) { Round("Close the player", run = { app.nav.deck(Deck.Closed) }) { Icon(Glyph.close, 18.dp) } }
        Box(Modifier.align(Alignment.TopEnd).padding(end = 20.dp, top = edges.top + 4.dp)) { Round(if (p.playing) "Pause" else "Play", run = { p.toggle() }) { Solid(if (p.playing) Ion.pause else Ion.play, 20.dp) } }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp).drawBehind { p.beat; drawRect(Color.White.copy(alpha = .85f), size = Size(size.width * (p.position() / p.length().coerceAtLeast(1f)).coerceIn(0f, 1f), size.height)) }) } }

/** Where the cover can be: the card's corner, the whole top of the screen, or a floating card. */
private class Spots(w: Float, h: Float, d: Density, wide: Boolean, top: Dp, foot: Dp, miniTall: Float, side: Float) {
    val mini: Rect; val hero: Rect; val card: Rect
    init { with(d) {
        val s = Gap.cover.toPx(); mini = Rect(Offset(side + 8.dp.toPx(), (miniTall - s) / 2), Size(s, s))
        if (wide) { val c = minOf(w * .42f, h - (top + foot + 64.dp).toPx()); card = Rect(Offset(w * .04f, (h - c) / 2), Size(c, c)); hero = card }
        else { val y = (top + 52.dp).toPx(); val c = minOf(w - 48.dp.toPx(), 342.dp.toPx(), h - y - 360.dp.toPx()).coerceAtLeast(120.dp.toPx()); card = Rect(Offset((w - c) / 2, y), Size(c, c)); hero = Rect(0f, 0f, w, h * StageMath.HERO) }
    } }
}

/** What fingers do on the big cover: sideways for the next song, once to frame it or let it fill, twice to jump five seconds. */
@Composable private fun Touch(s: Song, stage: Stage, before: Song?, after: Song?, spots: Spots, modifier: Modifier, carry: (String) -> Unit) {
    val app = LocalApp.current; val p = app.player; val run = rememberCoroutineScope(); val view = LocalView.current; var raw by remember { mutableFloatStateOf(0f) }; var wide by remember { mutableIntStateOf(1) }
    var hop by remember { mutableStateOf<Pair<Int, Float>?>(null) }; val puff = remember { Animatable(0f) }; val most = with(LocalDensity.current) { 120.dp.toPx() }
    LaunchedEffect(hop) { if (hop != null) { puff.snapTo(1f); puff.animateTo(0f, tween(520, easing = Standard)); hop = null } }
    fun there(x: Float) = if (x < 0) after != null else before != null
    val drag = rememberDraggableState { by -> raw += by; run.follow { stage.shift.snapTo(if (there(raw)) raw else StageMath.rubber(raw, most)) } }
    Box(modifier.onSizeChanged { wide = it.width.coerceAtLeast(1) }.draggable(drag, Orientation.Horizontal, onDragStarted = { raw = stage.shift.value }, onDragStopped = { v ->
        val go = there(raw) && StageMath.commits(raw, v, wide.toFloat())
        if (!go) { if (!there(raw)) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); stage.shift.animateTo(0f, spring(.95f, 320f), v); return@draggable }
        val next = raw < 0; val art = Arts[(if (next) after else before)?.art(500)]; view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
        stage.shift.animateTo(if (next) -wide.toFloat() else wide.toFloat(), spring(.95f, 320f, 1f), v)
        carry((if (next) after else before)!!.art(500)); if (next) p.next() else p.to(p.index - 1)
        // The cover that slid in is the one that plays now, in the same place.
        if (art != null) run.launch { stage.show(art, false, true) } else stage.shift.snapTo(0f)
    }).pointerInput(s.ref) { detectTapGestures(onDoubleTap = { o -> val on = o.x >= size.width / 2; p.seek((p.position() + if (on) 5f else -5f).coerceIn(0f, p.length())); hop = (if (on) 5 else -5) to o.x }, onTap = { app.settings.coverFull(!app.settings.coverFull) }) }.clearAndSetSemantics { }) {
        hop?.let { (by, _) -> Box(Modifier.align(if (by > 0) Alignment.CenterEnd else Alignment.CenterStart).padding(horizontal = 36.dp).graphicsLayer { alpha = puff.value; scaleX = 1.1f - .1f * puff.value; scaleY = scaleX }.size(64.dp).clip(CircleShape).background(Color.Black.copy(alpha = .35f)), Alignment.Center) { Say(if (by > 0) "+5" else "−5", type(17, FontWeight.Bold)) } }
    }
}

/** The handle that closes the player, and what is special about this listening: another device, or other people. */
@Composable private fun Top(modifier: Modifier, close: () -> Unit) { val app = LocalApp.current; val p = app.player; val nav = app.nav
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(96.dp).height(32.dp).semantics { contentDescription = "Close the player" }.press("Close", RoundedCornerShape(16.dp), run = close).padding(top = 6.dp), Alignment.TopCenter) { Box(Modifier.size(38.dp, 5.dp).clip(CircleShape).background(Color.White.copy(alpha = .55f))) }
        val away = p.outside?.takeIf { it.away }
        if (app.together) Badge(if (app.room.on && app.room.people.size > 1) "Listening together · ${app.room.people.size}" else "Listening together") { nav.push(Place(Kind.LuvLink)) }
        else if (away != null) Badge("Playing on ${away.name}") { nav.show(Sheet.Devices) }
    } }
@Composable private fun Badge(text: String, run: () -> Unit) = Box(Modifier.defaultMinSize(minHeight = 30.dp).press(text, CircleShape, run = run).background(Color.Black.copy(alpha = .35f)).padding(horizontal = 14.dp, vertical = 6.dp), Alignment.Center) { Say(text, type(13, FontWeight.SemiBold)) }

/** A round glass button of 38, with a finger's worth of room around it. */
@Composable private fun Round(name: String, state: String? = null, run: () -> Unit, icon: @Composable () -> Unit) = Box(Modifier.width(48.dp).height(48.dp).semantics { contentDescription = name; if (state != null) stateDescription = state }.press(name, CircleShape, give = .9f, run = run), Alignment.Center) { Box(Modifier.size(38.dp).clip(CircleShape).background(Glass), Alignment.Center) { icon() } }

/** The song and what can be done with it. [aside] makes room at the start for the cover once it is a thumbnail. */
@Composable private fun TitleRow(s: Song, aside: () -> Float, modifier: Modifier) {
    val app = LocalApp.current; val nav = app.nav; val liked = app.library.isLiked(s); val calm = LocalMoves.current.calm
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.layout { m, _ -> val x = m.measure(Constraints.fixed(((Thumb + 12.dp).toPx() * aside()).roundToInt(), 0)); layout(x.width, 0) { x.place(0, 0) } })
        Column(Modifier.weight(1f)) {
            val still = if (calm || nav.deck == Deck.Closed) Modifier else Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 5000, repeatDelayMillis = 5000, velocity = 24.dp)
            Box(Modifier.heightIn(min = 30.dp).then(still), Alignment.CenterStart) { Title(s.name, style = type(24, FontWeight.Bold, Color.White, 30f)) }
            Box(Modifier.heightIn(min = 24.dp).press("Go to ${s.leadArtist}", enabled = !s.onPhone && s.leadArtist.isNotBlank()) { nav.push(Place(Kind.Artist, s.leadArtist, s.leadArtist)) }, Alignment.CenterStart) { Say(s.by, type(16, color = Color.White.copy(alpha = .86f), line = 22f)) }
        }
        Spacer(Modifier.width(6.dp))
        if (nav.deck != Deck.Queue) Round(if (PlayerTools.fullLyrics) "Leave full screen" else "Full screen lyrics", run = { if (nav.deck != Deck.Lyrics) nav.deck(Deck.Lyrics); PlayerTools.fullLyrics = !PlayerTools.fullLyrics }) { Solid(if (PlayerTools.fullLyrics) Ion.shrink else Ion.grow, 19.dp) }
        if (!PlayerTools.fullLyrics) Round("More for ${s.name}", run = { nav.show(Sheet.SongMenu(s)) }) { Solid(Ion.more, 18.dp) }
        Round(if (liked) "Remove from Liked songs" else "Add to Liked songs", run = { app.library.toggleLike(s) }) { Beat(liked) { Solid(if (liked) Ion.heart else Ion.heartLine, 20.dp) } }
    }
}

/** Something small that jumps once when it becomes true, and only then. */
@Composable private fun Beat(on: Boolean, content: @Composable () -> Unit) { val moves = LocalMoves.current; val s = remember { Animatable(1f) }; var was by remember { mutableStateOf(on) }
    LaunchedEffect(on) { if (on && !was) { s.snapTo(.72f); s.animateTo(1f, moves.release()) }; was = on }; Box(Modifier.graphicsLayer { scaleX = s.value; scaleY = s.value }) { content() } }

@Composable private fun Transport(modifier: Modifier) { val p = LocalApp.current.player
    Row(modifier.fillMaxWidth().height(72.dp), verticalAlignment = Alignment.CenterVertically) {
        Skip(Ion.back, "Previous song", -1) { p.back() }; Box(Modifier.weight(1f), Alignment.Center) { PlayKey(72.dp) }; Skip(Ion.next, "Next song", 1) { p.next() } } }
/** The arrows lean the way they send the song. */
@Composable private fun androidx.compose.foundation.layout.RowScope.Skip(icon: Path, name: String, way: Int, run: () -> Unit) { val moves = LocalMoves.current; val x = remember { Animatable(0f) }; val go = rememberCoroutineScope()
    Box(Modifier.weight(1f), Alignment.Center) { Box(Modifier.size(76.dp, 72.dp).semantics { contentDescription = name }.press(name, RoundedCornerShape(36.dp), give = .92f) { run(); if (!moves.calm) go.launch { x.animateTo(way * 7f, moves.press()); x.animateTo(0f, moves.release()) } }, Alignment.Center) { Solid(icon, 42.dp, Color.White, Modifier.graphicsLayer { translationX = x.value.dp.toPx() }) } } }

/** What plays next on the left, the sound in the middle, the words on the right. */
@Composable private fun Foot(s: Song, modifier: Modifier) {
    val app = LocalApp.current; val p = app.player; val nav = app.nav; val on = nav.deck == Deck.Lyrics; var taps by remember { mutableIntStateOf(0) }; var tapped by remember { mutableLongStateOf(0L) }
    Row(modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Box(Modifier.size(48.dp).semantics { contentDescription = "Up next" }.press("Up next", CircleShape, give = .86f) { nav.deck(Deck.Queue) }, Alignment.Center) { Solid(Ion.list, 26.dp, Quiet) }
        Row(Modifier.clip(CircleShape).background(Color.White.copy(alpha = .14f)).height(44.dp), verticalAlignment = Alignment.CenterVertically) {
            val far = app.connect.view.far
            Box(Modifier.widthIn(min = 64.dp).fillMaxHeight().semantics { contentDescription = if (far) "Devices" else "Sound and player tools" }.press(if (far) "Devices" else "Sound and player tools") { if (far) nav.show(Sheet.Devices) else PlayerTools.open = true }.padding(horizontal = 16.dp), Alignment.Center) { Solid(if (far) Ion.devices else Ion.speaker, 22.dp, if (far) Color.White else Quiet) }
            Box(Modifier.width(1.dp).height(22.dp).background(Color.White.copy(alpha = .3f)))
            val left = if (p.sleepLeft > 0) clock((p.sleepLeft / 1000).toInt()) else if (p.pauseAtEnd) "End" else null
            Row(Modifier.widthIn(min = 64.dp).fillMaxHeight().semantics { contentDescription = "Sleep timer"; stateDescription = left?.let { "$it left" } ?: "Off" }.press("Sleep timer") { nav.show(Sheet.Sleep) }.padding(horizontal = 16.dp), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { Solid(Ion.timer, 21.dp, if (left != null) Color.White else Quiet); if (left != null) Say(left, type(13, FontWeight.SemiBold)) }
        }
        Box(Modifier.size(48.dp).semantics { contentDescription = "Lyrics"; stateDescription = if (on) "On" else "Off" }.press(null, CircleShape, give = .86f, hold = { nav.show(Sheet.LyricsChoices(s)) }, holdName = "Choose other lyrics") {
            val t = android.os.SystemClock.uptimeMillis(); taps = if (t - tapped < 320) taps + 1 else 1; tapped = t
            // Three quick taps change how a line lights up: all at once, or word by word.
            if (taps == 3) { app.settings.lyricsByWord(!app.settings.lyricsByWord); app.say(if (app.settings.lyricsByWord) "Lyrics light up word by word" else "Lyrics light up line by line"); nav.deck(Deck.Lyrics) } else nav.deck(if (on) Deck.Player else Deck.Lyrics)
        }, Alignment.Center) { Box(Modifier.size(44.dp).clip(CircleShape).background(if (on) Color.White.copy(alpha = .9f) else Color.Transparent), Alignment.Center) { Solid(Ion.quote, 24.dp, if (on) Ink.ground else Quiet) } }
    }
}

@Composable private fun PlayKey(size: Dp) { val p = LocalApp.current.player; val permit = LocalPermit.current
    Box(Modifier.size(size).semantics { contentDescription = if (p.playing) "Pause" else "Play"; if (p.waiting) stateDescription = "Waiting for the network" }.press(null, CircleShape, give = .92f) { if (!p.playing) permit(Manifest.permission.POST_NOTIFICATIONS) {}; p.toggle() }.background(Glass), Alignment.Center) { if (p.waiting) Pulse() else Solid(if (p.playing) Ion.pause else Ion.play, size * .5f, Color.White) } }

/** A quiet sign that sound is on its way. */
@Composable private fun Pulse() { val calm = LocalMoves.current.calm; val k = remember { Animatable(.35f) }
    LaunchedEffect(calm) { if (!calm) k.animateTo(1f, androidx.compose.animation.core.infiniteRepeatable(tween(600), androidx.compose.animation.core.RepeatMode.Reverse)) }
    Box(Modifier.size(14.dp).graphicsLayer { alpha = k.value }.clip(CircleShape).background(Color.White)) }

/** The heart gives a small beat when it is filled, and only then. */
@Composable fun Heart(on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) = Beat(on) { IconKey(Glyph.heart, if (on) "Remove from Liked songs" else "Add to Liked songs", modifier, fill = on, onClick = onClick) }

/** The card above the bar: the same cover, the song, a way to keep it, and play. Its lower edge is the song's own time. */
@Composable private fun MiniRow(s: Song, modifier: Modifier, onOpen: () -> Unit) { val app = LocalApp.current; val p = app.player; val permit = LocalPermit.current; val liked = app.library.isLiked(s)
    // A sideways swipe skips, as in the full player.
    Box(modifier.fillMaxWidth().height(Gap.mini).pointerInput(s.ref) { var x = 0f; detectHorizontalDragGestures(onDragStart = { x = 0f }, onDragEnd = { if (x < -120) p.next() else if (x > 120) p.back() }) { _, by -> x += by } }) {
        Row(Modifier.fillMaxSize().semantics { customActions = listOf(CustomAccessibilityAction("Next song") { p.next(); true }, CustomAccessibilityAction("Previous song") { p.back(); true }) }.press(hold = { app.nav.show(Sheet.SongMenu(s)) }, holdName = "More", name = "Open the player, ${s.name}, ${s.by}", shape = RoundedCornerShape(12.dp), give = 1f, run = onOpen).padding(start = 8.dp + Gap.cover + 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Say(s.name, type(15, FontWeight.SemiBold, Color.White)); Say(if (p.waiting) "Waiting for the network" else if (p.outside?.away == true) "On ${p.outside?.name}" else s.by, type(13, color = Color.White.copy(alpha = .72f))) }
            if (app.connect.view.far) Key("Devices", { app.nav.show(Sheet.Devices) }) { Solid(Ion.devices, 20.dp) }
            Key(if (liked) "Saved. Choose playlists" else "Add to Liked songs", { if (liked) app.nav.show(Sheet.SaveTo(listOf(s))) else { app.library.toggleLike(s); app.say("Added to Liked songs") { app.library.toggleLike(s) } } }) { Beat(liked) { Solid(if (liked) Ion.added else Ion.add, 24.dp) } }
            Key(if (p.playing) "Pause" else "Play", { if (!p.playing) permit(Manifest.permission.POST_NOTIFICATIONS) {}; p.toggle() }) { Solid(if (p.playing) Ion.pause else Ion.play, 26.dp) }
        }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 12.dp).height(2.dp).drawBehind { p.beat; val k = (p.position() / p.length().coerceAtLeast(1f)).coerceIn(0f, 1f); drawRect(Color.White.copy(alpha = .18f)); drawRect(Color.White, size = Size(size.width * k, size.height)) })
    }
}
@Composable private fun Key(name: String, run: () -> Unit, icon: @Composable () -> Unit) = Box(Modifier.size(Gap.touch).semantics { contentDescription = name }.press(name, CircleShape, give = .9f, run = run), Alignment.Center) { icon() }

/** Drag or tap to move. The time follows the finger; the sound follows when it lifts. */
@Composable private fun Seek(modifier: Modifier) {
    val p = LocalApp.current.player; val moves = LocalMoves.current; var held by remember { mutableFloatStateOf(-1f) }; val length = p.length().coerceAtLeast(1f); val thick = remember { Animatable(1f) }
    LaunchedEffect(held >= 0) { thick.animateTo(if (held >= 0) 1.6f else 1f, moves.settle()) }
    fun now(): Float { p.beat; return if (held >= 0) held * length else p.position() }
    Column(modifier) {
        Box(Modifier.fillMaxWidth().height(28.dp).semantics { contentDescription = "Position"; val at = now(); stateDescription = "${clock(at.roundToInt())} of ${clock(length.roundToInt())}"; progressBarRangeInfo = ProgressBarRangeInfo(at.coerceIn(0f, length), 0f..length); customActions = listOf(CustomAccessibilityAction("Forward 10 seconds") { p.seek((now() + 10).coerceAtMost(length)); true }, CustomAccessibilityAction("Back 10 seconds") { p.seek((now() - 10).coerceAtLeast(0f)); true }); setProgress { p.seek(it.coerceIn(0f, length)); true } }
            .pointerInput(length) { detectTapGestures { p.seek(it.x / size.width * length) } }
            .pointerInput(length) { detectHorizontalDragGestures({ held = (it.x / size.width).coerceIn(0f, 1f) }, { if (held >= 0) p.seek(held * length); held = -1f }, { held = -1f }) { c, _ -> held = (c.position.x / size.width).coerceIn(0f, 1f) } }
            .drawBehind {
                val t = 10.dp.toPx() * thick.value; val y = (size.height - t) / 2; val k = (now() / length).coerceIn(0f, 1f); val b = (p.buffered() / length).coerceIn(0f, 1f); val r = CornerRadius(t / 2); val all = Path().apply { addRoundRect(RoundRect(Rect(Offset(0f, y), Size(size.width, t)), r)) }
                drawPath(all, Color.White.copy(alpha = .22f)); drawContext.canvas.save(); drawContext.canvas.clipPath(all); drawRect(Color.White.copy(alpha = .10f), Offset(0f, y), Size(size.width * b, t)); drawRect(Color.White.copy(alpha = .78f), Offset(0f, y), Size(size.width * k, t)); drawContext.canvas.restore()
            })
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 2.dp).clearAndSetSemantics { }, Arrangement.SpaceBetween) { val t = type(13, FontWeight.SemiBold, Color.White.copy(alpha = .72f)); Say(clock(now().roundToInt()), t); Say(clock(length.roundToInt()), t) }
    }
}

/** An outline that is made again whenever something it reads changes. */
class Grown(private val shape: Shape) : Shape { override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = shape.createOutline(size, layoutDirection, density) }
