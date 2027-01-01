package com.peterish8.luvlyrics.ui

import android.Manifest
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.runtime.Stable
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
import androidx.compose.ui.draw.clipToBounds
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

/**
 * The mini player and the full player are one object, and its cover is one picture. At rest it is the card above the bar. A tap
 * or an upward pull grows the card to the whole screen while the cover opens into the top of it and melts into its own light;
 * with the lyrics open the same cover shrinks to a thumbnail beside the title. Every one of these can turn back half-way.
 */
@Composable fun PlayerSheet(foot: Dp, open: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>) {
    val app = LocalApp.current; val had = remember { app.player.song != null }; val born = remember { Animatable(if (had) 1f else 0f) }; val song = app.player.song ?: return; val p = app.player; val set = app.settings
    val nav = app.nav; val moves = LocalMoves.current; val run = rememberCoroutineScope(); val d = LocalDensity.current; val context = LocalContext.current; val view = LocalView.current
    fun turn(ms: Int): AnimationSpec<Float> = if (moves.calm) snap() else tween(ms, easing = Morph)
    // A tablet frames the cover instead of letting it fill, and a wide one puts the words and the queue beside the song.
    val space = LocalSpace.current; val split = space.split; val framed = space.tablet && (split || space.height > space.width)
    val words = remember { Animatable(if (!split && nav.deck == Deck.Lyrics) 1f else 0f) }; val line = remember { Animatable(if (!split && nav.deck == Deck.Queue) 1f else 0f) }
    val full = remember { Animatable(if (set.coverFull) 1f else 0f) }; val bare = remember { Animatable(0f) }
    fun fill() = if (framed) 0f else full.value
    val flat = LocalConfiguration.current.screenHeightDp < 480
    LaunchedEffect(nav.deck != Deck.Closed) { open.animateTo(if (nav.deck == Deck.Closed) 0f else 1f, moves.open()) }
    LaunchedEffect(nav.deck, split) {
        nav.beside = split
        // A phone on its side has room for the words or for the buttons; the words come first and one button brings the rest back.
        PlayerTools.fullLyrics = !split && nav.deck == Deck.Lyrics && (PlayerTools.fullLyrics || flat)
        // Closing keeps what was open until it is out of sight, so nothing changes under the falling sheet.
        if (nav.deck == Deck.Closed) { PlayerTools.ambient = false; kotlinx.coroutines.delay(320); words.snapTo(0f); line.snapTo(0f); return@LaunchedEffect }
        // Beside the song, nothing in the song's own half moves for the words or the queue.
        if (split) { words.snapTo(0f); line.snapTo(0f); return@LaunchedEffect }
        launch { words.animateTo(if (nav.deck == Deck.Lyrics) 1f else 0f, turn(520)) }; line.animateTo(if (nav.deck == Deck.Queue) 1f else 0f, moves.open())
    }
    // On a wide tablet the player rests beside the page. It walks there from the foot of the page and back, still the one object.
    val docked = space.panel > 0.dp; val dock = remember { Animatable(if (docked) 1f else 0f) }; LaunchedEffect(docked) { dock.animateTo(if (docked) 1f else 0f, moves.open()) }
    val aside = remember { Animatable(0f) }; val put = nav.sheet == Sheet.Create && nav.deck == Deck.Closed && !docked; LaunchedEffect(put) { aside.animateTo(if (put) 1f else 0f, moves.settle()) }
    // The first song brings the player up from the bar. One that was restored is simply there.
    LaunchedEffect(Unit) { born.animateTo(1f, moves.open()) }
    // The wheel takes the place of the buttons while the big cover is up. Words and queue have the plain buttons.
    val squat = LocalConfiguration.current.let { if (split) space.height < 640.dp else it.screenHeightDp < 640 || (it.screenWidthDp > 700 && it.screenWidthDp > it.screenHeightDp) }; val round = remember { Animatable(if (set.wheel && !squat) 1f else 0f) }; val leafing = remember { Leafing() }; val wheeled = set.wheel && !squat && (split || (nav.deck != Deck.Lyrics && nav.deck != Deck.Queue))
    LaunchedEffect(wheeled) { if (!wheeled) leafing.end(); round.animateTo(if (wheeled) 1f else 0f, moves.open()) }
    LaunchedEffect(set.coverFull) { full.animateTo(if (set.coverFull) 1f else 0f, moves.open()) }
    LaunchedEffect(PlayerTools.fullLyrics) { bare.animateTo(if (PlayerTools.fullLyrics) 1f else 0f, turn(460)) }
    val grown by remember { derivedStateOf { open.value > .001f } }; val small by remember { derivedStateOf { open.value < .5f } }; val settled by remember { derivedStateOf { open.value > .98f } }

    // The cover leans in a little while there is music, and back when it stops.
    val breath = remember { Animatable(if (p.playing) 1f else 0f) }; val sounding = moves.calm || (p.playing && !p.waiting); LaunchedEffect(sounding) { breath.animateTo(if (sounding) 1f else 0f, moves.release()) }

    // The big player is built once the app is quiet, not under the finger that opens it for the first time.
    val warm by androidx.compose.runtime.produceState(false) { kotlinx.coroutines.delay(1_500); quiet(); value = true }
    // Built is not yet drawn, and the first drawing is the slow part: every letter, sign and soft edge is made ready for the graphics
    // chip then. So it is drawn a few times almost unseen (see [rehearsed]), then put away again.
    val unseen by androidx.compose.runtime.produceState(false, warm) { if (warm) { repeat(2) { androidx.compose.runtime.withFrameNanos { } }; value = true; repeat(4) { androidx.compose.runtime.withFrameNanos { } }; value = false } }

    val light = LocalLight.current; val bloom = remember { Animatable(1f) }; var heart by remember { mutableStateOf(Offset.Zero) }; val scrub = remember { Scrub() }; val stage = remember { Stage() }; val moving = remember { Moving() }; var carried by remember { mutableStateOf<String?>(null) }; val url = song.art(500)
    LaunchedEffect(url) { val a = Arts.load(context, url); val by = carried == url; carried = null
        // A cover that was thrown here is the one that lands: only then do the card and the light of the room turn, in the same breath.
        val lit = Glow.seek(context, song.art(150)); val flown = Flight.landed(); launch { light.turn(lit ?: RoomLight.Plain, moves.calm); if (lit != null) set.light(lit) }; stage.show(a, moves.calm, by || flown) }
    val landing = remember { Landing() }; LaunchedEffect(nav.deck) { if (nav.deck == Deck.Closed || (!split && nav.deck != Deck.Player)) landing.stop() }
    // The covers next door are ready before a finger asks for them.
    val before = if (p.outside == null) p.queue.getOrNull(p.index - 1)?.song else null; val after = p.upcoming.firstOrNull()?.song
    LaunchedEffect(settled, before?.ref, after?.ref) { if (settled) { after?.let { Arts.load(context, it.art(500)) }; before?.let { Arts.load(context, it.art(500)) } } }
    // Asked for while the cover is still being looked at, so the words are there when their button is touched.
    LaunchedEffect(settled, song.ref) { if (settled) app.words.want(song) }
    val video = set.canvas && set.quality != QualityChoice.Low && !moves.calm && app.thrift.why(app.metered) == null
    LaunchedEffect(settled, song.ref, video, app.online) { if (settled && video && app.online && !song.onPhone) app.canvas.want(song) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat(); val wide = maxWidth > 700.dp && maxWidth > maxHeight; val low = maxHeight < 600.dp
        // The song's side of the player: all of it, or the left half. [column] is how wide its controls get, [at] how far in they start.
        val laneDp = if (split) maxWidth / 2 else maxWidth; val lane = if (split) w / 2 else w; val column = minOf(laneDp, if (space.tablet) 560.dp else 640.dp); val at = (laneDp - column) / 2
        val miniStart = with(d) { space.miniStart.toPx() }; val miniEnd = w - with(d) { space.miniEnd.toPx() }
        val inset = LocalEdges.current.top; val mini = with(d) { Gap.mini.toPx() }; val footTop = h - with(d) { (foot + space.bar + 8.dp).toPx() } - mini
        // The side player's own place, and the one it has at this moment on its way between the two.
        val sideTop = with(d) { (inset + 8.dp).toPx() }; val sideStart = w - with(d) { (space.dock - 4.dp).toPx() }; val sideEnd = w - with(d) { 12.dp.toPx() }; val sideTall = (h - sideTop - with(d) { (foot + 12.dp).toPx() }).coerceAtLeast(mini)
        val sideCover = with(d) { val s = minOf(sideEnd - sideStart - 32.dp.toPx(), sideTall * .32f); Rect(Offset((sideStart + sideEnd - s) / 2, SideHead.toPx()), Size(s, s)) }
        val top0 by remember(footTop, sideTop) { derivedStateOf { lerp(footTop, sideTop, dock.value.coerceIn(0f, 1f)) } }; val pull = if (docked) h * .6f else footTop
        androidx.compose.runtime.SideEffect { Flight.side = sideCover.translate(0f, sideTop) }
        /** Where a part of the song's side stands, hung from the top or from the foot. A phone on its side keeps the right half for it. */
        fun Modifier.seat(top: Boolean): Modifier = if (split) align(if (top) Alignment.TopStart else Alignment.BottomStart).padding(start = at).width(column)
            else if (wide) align(if (top) Alignment.TopEnd else Alignment.BottomEnd).fillMaxWidth(.52f) else align(if (top) Alignment.TopCenter else Alignment.BottomCenter).width(column)
        // The controls' own measurements, so the thumbnail lands on the title row and the queue opens just under the play button.
        // On its side a phone gives the list the whole height, and the buttons step back for it.
        val panelTop = if (wide && low) with(d) { (inset + 14.dp).toPx() } else h * .5f; val under = maxOf(foot, 16.dp); val b = remember(d) { Body(d, words, line, round, bare, scrub) }; b.at(h, wide, under)
        val spots = remember(w, h, wide, d, foot, inset, miniStart) { Spots(w, h, d, wide, inset, foot, mini, miniStart) }
        /** Where the cover of the resting player lies, on it. */
        fun low() = StageMath.mix(spots.mini, sideCover, dock.value.coerceIn(0f, 1f))
        /** The framed cover of a tablet: as large as stands between the handle and the song's name, and never larger than a record. */
        fun frame(): Rect = with(d) {
            val top = (inset + 44.dp).toPx(); val end = h - b.tall + b.titleAt - b.raise * round.value - 24.dp.toPx()
            val s = minOf(lane - 64.dp.toPx(), end - top, 520.dp.toPx()).coerceAtLeast(96.dp.toPx())
            Rect(Offset((lane - s) / 2, top + ((end - top - s) / 2).coerceAtLeast(0f)), Size(s, s)) }
        /** Where the open player's cover rests. */
        fun rest(): Rect = if (framed) frame() else StageMath.mix(spots.card, spots.hero, full.value)
        fun put(shift: Float = 0f): Rect { val card = if (framed) frame() else spots.card; val breathed = card.inflate(-card.width * .05f * (1 - breath.value)); val stageAt = (if (framed) breathed else StageMath.mix(breathed, spots.hero, full.value)).translate(shift, 0f)
            val dock = if (wide) stageAt else with(d) { Rect(Offset((w - column.toPx()) / 2 + Over.side.toPx(), h - b.tall + b.titleAt + (b.titleTall - Over.thumb.toPx()) / 2 + b.up()), Size(Over.thumb.toPx(), Over.thumb.toPx())) }
            val k = open.value.coerceIn(0f, 1f); val wd = words.value; val wx = if (wide) wd else lerp(wd, wd * wd * wd, fill()); val to = StageMath.mix(stageAt, dock, wd).let { Rect(lerp(stageAt.left, dock.left, wx), it.top, lerp(stageAt.right, dock.right, wx), it.bottom) }; val rest = low(); val r = StageMath.mix(rest, to, k)
            // A cover that will fill the player reaches both sides first and then grows down, so no strip of it stands beside the room.
            val far = fill() * (1 - words.value) * if (wide) 0f else 1f; if (far <= 0f || k >= 1f) return r; val x = lerp(k, 1 - (1 - k) * (1 - k) * (1 - k), far); return Rect(lerp(rest.left, to.left, x), r.top, lerp(rest.right, to.right, x), r.bottom) }
        fun melt() = if (wide) 0f else fill() * (1 - words.value) * (open.value * 1.7f).coerceIn(0f, 1f)
        fun corner() = with(d) { lerp(13.dp.toPx(), lerp(lerp(12.dp.toPx(), 0f, fill()),8.dp.toPx(), if (wide) 0f else words.value), open.value.coerceIn(0f, 1f)) }
        fun named() = h - b.tall + b.titleAt + b.up() - b.sink * bare.value
        /** How much the title stands on the framed cover [at]: only where the wheel has pushed it up there, which a tall screen never needs. */
        fun overlaid(at: Rect) = if (wide) 0f else ((at.bottom - named()) / (28 * d.density)).coerceIn(0f, 1f) * (round.value * (1 - fill()) * (1 - words.value) * (1 - line.value) * ((open.value - .5f) * 2)).coerceIn(0f, 1f)
        fun seen() = ((open.value - .6f) / .4f).coerceIn(0f, 1f) * (1 - words.value) * (1 - .86f * line.value)

        val shape = remember(w, h, miniStart, miniEnd, mini, sideStart, sideEnd, sideTall) { object : Shape { override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
            val k = open.value.coerceIn(0f, 1f); val r = with(density) { lerp(Bend.card.toPx(), 0f, k) }; val s = dock.value.coerceIn(0f, 1f); return Outline.Rounded(RoundRect(Rect(lerp(lerp(miniStart, sideStart, s), 0f, k), 0f, lerp(lerp(miniEnd, sideEnd, s), w, k), lerp(lerp(mini, sideTall, s), h, k)), CornerRadius(r))) } } }
        val drag = rememberDraggableState { by -> run.follow { open.snapTo((open.value - by / pull).coerceIn(0f, 1f)) } }
        // `size` in the layer is what the outline is made from, so reading `open` there redraws without laying anything out again.
        Box(Modifier.fillMaxSize().graphicsLayer { val k = open.value; translationY = top0 * (1 - k) + aside.value * 24.dp.toPx() + Flight.give.value.dp.toPx() * (1 - k) + (1 - born.value) * 48.dp.toPx(); alpha = (1 - aside.value) * born.value.coerceIn(0f, 1f); this.shape = Grown(shape); clip = true }
            .draggable(drag, Orientation.Vertical, onDragStopped = { v ->
                // Already open: a flick up lines up what plays next.
                if (nav.deck == Deck.Player && open.value > .98f && v < -800) { launch { open.animateTo(1f, moves.open()) }; nav.deck(Deck.Queue); return@draggable }
                val to = if (v < -800) true else if (v > 800) false else open.value > if (nav.deck == Deck.Closed) .25f else .75f
                // The spring starts at the speed the finger had.
                launch { open.animateTo(if (to) 1f else 0f, moves.open(), -v / pull) }; if (to != (nav.deck != Deck.Closed)) nav.deck(if (to) Deck.Player else Deck.Closed)
            })
            .drawBehind { drawRect(Ink.raised); room(stage, 1f); drawRect(Color.Black, alpha = .34f * (1 - open.value.coerceIn(0f, 1f))); if (open.value < .01f) caught(low().center, size.width) }) {
            if (grown) {
                val lit by remember { derivedStateOf { words.value > 0f } }
                if (lit) FlowLight((stage.now?.tones ?: Tones.plain), p.playing && !app.thrift.battery, { words.value * open.value.coerceIn(0f, 1f) }, Modifier.fillMaxSize())
                if (!wide && !framed) WashLight(moving, { full.value * seen() },Modifier.fillMaxSize().padding(top = with(d) { (spots.hero.height * .7f).toDp() }))
            }
            // The one cover, and while a finger moves it, the one beside it.
            Box(Modifier.fillMaxSize().drawBehind {
                val s = stage.shift.value; val at = put(s * (1 - words.value)); val m = melt(); val c = corner(); val still = 1f - moving.up.value * seen().coerceIn(0f, 1f); val dim = (1 - (if (wide) 0f else .86f) * line.value * (1 - words.value)) * StageMath.swiped(if (m > 0) s else 0f, size.width) * still
                val leaving = stage.last; val now = stage.now; val title = named(); val lean = 1f + .045f * breath.value * fill() *open.value.coerceIn(0f, 1f) * (1 - words.value)
                if (landing.art != null) { with(landing) { leaves(at, c, m, title) }; return@drawBehind }
                val over = overlaid(at)
                if (now == null) { drawRoundRect(Ink.control, at.topLeft, at.size, CornerRadius(c), alpha = 1 - m); glyph(Glyph.disc, Offset(at.center.x - at.width * .2f, at.center.y - at.width * .2f), at.width * .4f, Ink.faint, .5f); return@drawBehind }
                // Beside the words a cover that is swiped stays in its own half.
                clipRect(right = if (split && s != 0f) lane else size.width) {
                    if (leaving != null && stage.cover.value < 1f) cover(leaving, at, c, m, dim * (1 - stage.cover.value * stage.cover.value), title, lean, over)
                    cover(now, at, c, m, dim * if (leaving == null) 1f else stage.cover.value, title, lean, over)
                    if (s != 0f) Arts[(if (s < 0) after else before)?.art(500)]?.let { cover(it, put(s + if (s < 0) lane else -lane), c, m, StageMath.swiped(lane - kotlin.math.abs(s), lane), title, lean) }
                }
            })
            // A song that is loved lights the room for a moment, from the heart outwards.
            Box(Modifier.fillMaxSize().drawBehind { val k = bloom.value; if (k >= 1f) return@drawBehind; val c = Color(stage.now?.tones?.light ?: return@drawBehind); val r = size.width * if (moves.calm) .9f else .2f + 1.25f * k
                drawCircle(Brush.radialGradient(0f to c.copy(alpha = .14f), .42f to c.copy(alpha = .32f), .72f to c.copy(alpha = .13f), 1f to Color.Transparent, center = heart, radius = r), r, heart, alpha = (1 - k) * (k * 9).coerceAtMost(1f), blendMode = androidx.compose.ui.graphics.BlendMode.Plus) })
            if (grown && (split || !low)) {
                val clip = app.canvas.url.takeIf { video && app.canvas.of == song.ref && nav.deck != Deck.Closed && (split || nav.deck != Deck.Lyrics) }
                CanvasVideo(clip, p.playing && settled, moving, { if (wide) 0f else fill() }, { corner() }, { seen() }, Modifier.layout { m, _ -> val at = rest(); val x = m.measure(Constraints.fixed(at.width.roundToInt(), at.height.roundToInt())); layout(x.width, x.height) { x.placeWithLayer(at.left.roundToInt(), at.top.roundToInt()) { translationX = stage.shift.value; val k = 1 - .1f * (1 - breath.value) * (1 - fill()); scaleX = k; scaleY = k } } })
            }
            // Over the wheel the name of the song lies on the cover, so the foot of the cover is dark there.
            if (grown && !wide) Box(Modifier.fillMaxSize().drawBehind { val at = put(stage.shift.value); val k = overlaid(at); if (k <= .001f) return@drawBehind; val c = CornerRadius(corner()); drawRoundRect(Brush.verticalGradient(0f to Color.Transparent, .5f to Color.Black.copy(alpha = .50f), 1f to Color.Black.copy(alpha = .72f), startY = at.bottom - at.height * .42f, endY = at.bottom), at.topLeft, at.size, c, alpha = k) })
            // A calm night: the room goes dark with the sleep timer, the words and the buttons stay.
            val night by animateFloatAsState(p.night, if (moves.calm) snap() else tween(2_400, easing = Standard), label = "night")
            Box(Modifier.fillMaxSize().drawBehind { if (night > .003f) drawRect(Color.Black, alpha = .8f * night) })
            // On a tablet the fingers' ground is the cover's own half, down to where the cover ends.
            val ground = if (framed) Modifier.padding(top = inset + 48.dp).layout { m, _ -> val x = m.measure(Constraints.fixed(lane.roundToInt(), (frame().bottom - (inset + 48.dp).toPx()).roundToInt().coerceAtLeast(0))); layout(x.width, x.height) { x.place(0, 0) } }
                else Modifier.fillMaxWidth().height(with(d) { (h * .56f).toDp() }).padding(top = inset + 48.dp)
            if ((split && nav.deck != Deck.Closed || nav.deck == Deck.Player) && !small) Touch(song, stage, before, after, framed, ground) { carried = it }

            // While it is only prepared it has no place, so it draws nothing and nothing can touch or read it.
            if (grown || warm) Box(Modifier.fillMaxSize().layout { m, c -> val x = m.measure(c); layout(x.width, x.height) { if (grown || unseen) x.place(0, 0) } }.rehearsed(unseen, top0) { stage.now?.let { cover(it, spots.hero, 0f, 1f, 1f, h * .6f) } }.graphicsLayer { alpha = ((open.value - .35f) / .65f).coerceIn(0f, 1f); translationY = (1 - open.value) * 40.dp.toPx() }) {
                val reading by remember { derivedStateOf { words.value > .01f } }
                if (reading) LyricsPage(song, Modifier.seat(true).padding(top = inset + 28.dp).layout { m, c -> val room = (h - (inset + 28.dp).toPx() - (b.tall - 40.dp.toPx()) + b.sink * bare.value).roundToInt().coerceAtLeast(0); val x = m.measure(c.copy(minHeight = room, maxHeight = room)); layout(x.width, x.height) { x.place(0, 0) } }
                    .graphicsLayer { alpha = ((words.value - .66f) / .34f).coerceIn(0f, 1f); translationY = (1 - alpha) * 28.dp.toPx() }, scrub)
                val turning by remember { derivedStateOf { round.value > .001f } }; val leafed by remember { derivedStateOf { leafing.up.value > .001f } }
                // Dark behind the row of covers. Once one is chosen it clears at once, so the landing is seen, and that lies under the words.
                if (turning && leafed) Box(Modifier.width(laneDp).height(with(d) { (h * .62f).toDp() }).graphicsLayer { val k = leafing.up.value; alpha = (if (leafing.gone != null) k * k * k else k) * .9f }.background(Brush.verticalGradient(0f to Color.Black, .72f to Color.Black, 1f to Color.Transparent)))
                if (landing.art != null) Box(Modifier.fillMaxSize().drawBehind { with(landing) { lands(stage.now, put(), corner(), melt(), h - b.tall + b.titleAt + b.up(), 1f + .045f * breath.value * fill()) } })
                Controls(b, song, wheeled, Modifier.seat(false).graphicsLayer { if (wide && low) alpha = 1 - line.value.coerceIn(0f, 1f) }) { at -> heart = at; run.launch { bloom.snapTo(0f); bloom.animateTo(1f, tween(if (moves.calm) 300 else 900, easing = Standard)) } }
                if (turning) { val songs = remember(p.queue) { p.queue.map { it.song } }
                    // The row lies in this box. A cover chosen from it leaves from there and lands on the big one.
                    fun choose(slot: Int) { val i = Rack.index(slot, songs.size); if (i == p.index) { leafing.end(); return }; val next = songs[i].art(500); val row = with(d) { Rect(Offset(0f, (inset + 40.dp).toPx()), Size(lane, h * .40f)) }
                        Arts.near(next)?.let { a -> carried = next; landing.start(run, a, stage.now, leafAt(slot, leafing.leaf.pos.value, row), moves.calm, { stage.now?.url == next || p.song?.art(500) != next }) { view.performHapticFeedback(android.view.HapticFeedbackConstants.CONTEXT_CLICK) } }
                        p.to(i); leafing.end(slot) }
                    if (leafed) Leaves(leafing, songs, p.index, Modifier.width(laneDp).padding(top = inset + 40.dp).height(with(d) { (h * .40f).toDp() }), ::choose)
                    Wheel(leafing, songs, p.index, ::choose, (if (split) Modifier.align(Alignment.BottomStart).padding(start = at) else Modifier.align(Alignment.BottomCenter)).width(column).padding(start = 14.dp, end = 14.dp, bottom = under + 6.dp), { round.value }) { b.play() - with(d) { h - (under + 6.dp + WheelTall / 2).toPx() } } }
                val lined by remember { derivedStateOf { line.value > .001f } }
                if (lined) UpNext(stage, Modifier.seat(true).fillMaxHeight().padding(top = with(d) { panelTop.toDp() }).graphicsLayer { translationY = (1 - line.value) * (h - panelTop) }, foot) { v -> run.launch { nav.deck(if (v) Deck.Player else Deck.Queue) } }
                Halt(Modifier.seat(false).padding(horizontal = 20.dp).layout { m, c -> val x = m.measure(c); layout(x.width, x.height) { x.place(0, -(b.tall - 32.dp.toPx()).roundToInt()) } }.graphicsLayer { translationY = b.up() - b.sink * bare.value })
                Top((if (split) Modifier.align(Alignment.TopStart).width(laneDp) else Modifier.align(Alignment.TopCenter)).padding(top = inset)) { nav.deck(Deck.Closed) }
                if (split) Beside(stage, song, scrub, Modifier.align(Alignment.TopEnd).width(laneDp).fillMaxHeight().padding(start = 4.dp, end = 20.dp, top = inset + 16.dp, bottom = under + 16.dp))
            }
            // On its side the phone is a window of covers.
            val sideways = wide && low && !split; if (sideways && grown) { val songs = remember(p.queue) { p.queue.map { it.song } }; val shown by remember { derivedStateOf { words.value < .99f && line.value < .99f } }
                if (shown) Sideways(leafing.leaf, songs, p.index, Modifier.fillMaxSize().graphicsLayer { alpha = ((open.value - .35f) / .65f).coerceIn(0f, 1f) * (1 - words.value) * (1 - line.value) }) }
            // Two lines have to stand in it whole, so the largest letters stop growing here. The player itself lets them grow.
            if (small && docked) CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.2f))) { with(d) {
                SidePlayer(song, stage, sideCover.width.toDp(), Modifier.padding(start = sideStart.toDp()).width((sideEnd - sideStart).toDp()).height(sideTall.toDp()).graphicsLayer { alpha = ((dock.value - .5f) * 2).coerceIn(0f, 1f) * (1 - open.value * 5.5f).coerceIn(0f, 1f) }) } }
            else if (small) CompositionLocalProvider(LocalDensity provides Density(d.density, d.fontScale.coerceAtMost(1.35f))) { MiniRow(song, Modifier.padding(start = space.miniStart, end = space.miniEnd).graphicsLayer { alpha = (1 - open.value * 5.5f).coerceIn(0f, 1f) * (1 - dock.value * 2).coerceIn(0f, 1f) }) { nav.deck(Deck.Player) } }
        }
        PlayerExtras(song)
    }
}

/**
 * The right half on a wide tablet: the words, or what comes next, with a switch between them. A song known to have no words shows
 * what comes next, so the half is never empty; its "Lyrics" still leads to the page that offers to add them.
 */
@Composable private fun Beside(stage: Stage, song: Song, scrub: Scrub, modifier: Modifier) {
    val app = LocalApp.current; val nav = app.nav; val w = app.words
    val none = w.of == song.ref && w.done && w.lyrics == null; val queue = nav.deck == Deck.Queue || (nav.deck == Deck.Player && none)
    Column(modifier.clip(RoundedCornerShape(Bend.sheet)).background(Color.Black.copy(alpha = .24f)).background(Color.White.copy(alpha = .05f)).rim(Bend.sheet)) {
        Row(Modifier.fillMaxWidth().padding(12.dp).selectableGroup(), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
            Chip("Lyrics", !queue, Modifier.heightIn(min = Gap.touch), hold = { nav.show(Sheet.LyricsChoices(song)) }, holdName = "Choose other lyrics") { nav.deck(if (none) Deck.Lyrics else Deck.Player) }
            Chip("Up next", queue, Modifier.heightIn(min = Gap.touch)) { nav.deck(Deck.Queue) }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) { if (queue) UpNext(stage, Modifier.fillMaxSize(), 0.dp, set = true) { } else LyricsPage(song, Modifier.fillMaxSize(), scrub) }
    }
}

/** What the controls share with the sheet they lie on: how far each view is open, and how tall they turned out. */
@Stable private class Body(d: Density, val words: Turn, val line: Turn, val round: Turn, val bare: Turn, val scrub: Scrub) {
    var tall by mutableFloatStateOf(with(d) { 372.dp.toPx() }); var titleAt by mutableFloatStateOf(with(d) { 40.dp.toPx() }); var titleTall by mutableFloatStateOf(with(d) { 54.dp.toPx() }); var playEnd by mutableFloatStateOf(with(d) { 270.dp.toPx() })
    private var h by mutableFloatStateOf(0f); var wide by mutableStateOf(false); private set; var under by mutableStateOf(16.dp); private set
    private val gap = with(d) { 14.dp.toPx() }; private val more = with(d) { 90.dp.toPx() }; private val density = d
    fun at(h: Float, wide: Boolean, under: Dp) { this.h = h; this.wide = wide; this.under = under }
    /** How far they rise for the queue, sink under the words, and rise for the wheel. */
    val lift get() = if (wide) 0f else (h - tall + playEnd - h * .5f + gap).coerceAtLeast(0f); val sink get() = tall - playEnd + more
    val raise get() = with(density) { (h - tall + playEnd - more - (h - (under + 6.dp + WheelTall + 16.dp).toPx())).coerceAtLeast(0f) }
    /** Where the middle of the plain play button is, once the wheel is gone. */
    fun play() = h - tall + playEnd - more * .4f - lift * line.value + sink * bare.value
    fun up() = -lift * line.value + sink * bare.value - raise * round.value
}
private typealias Turn = Animatable<Float, androidx.compose.animation.core.AnimationVector1D>

/** The song, its time and the buttons. Opening the player does not build them again: nothing here depends on which view is open except what says so itself. */
@Composable private fun Controls(b: Body, song: Song, wheeled: Boolean, modifier: Modifier, loved: (Offset) -> Unit) { val top = with(LocalDensity.current) { 40.dp.toPx() }; val room = with(LocalDensity.current) { (Over.thumb + 12.dp).toPx() }
    Column(modifier.onSizeChanged { b.tall = it.height.toFloat() }.graphicsLayer { translationY = b.up() }
        .drawBehind { if (!b.wide) drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color.Black), endY = size.height), Offset(-size.width, 0f), Size(size.width * 3, size.height + b.lift * b.line.value + b.raise * b.round.value), alpha = .28f * (1 - b.words.value)) }.padding(start = Over.side, end = Over.side, top = 40.dp, bottom = b.under + 14.dp)) {
        TitleRow(song, { if (b.wide) 0f else b.words.value }, Modifier.onPlaced { b.titleAt = it.positionInParent().y + top; b.titleTall = it.size.height.toFloat() }.graphicsLayer { alpha = 1 - b.scrub.up.value.coerceIn(0f, 1f) }, loved)
        Seek(song, b.scrub, Modifier.padding(top = 15.dp), { room * if (b.wide) 0f else b.words.value })
        Transport(Modifier.padding(top = 18.dp).onPlaced { b.playEnd = it.positionInParent().y + it.size.height + top }.graphicsLayer { alpha = 1 - b.bare.value }.gone(wheeled), { (1 - b.round.value * 1.6f).coerceIn(0f, 1f) }, { if (b.round.value > LANDED) 0f else 1f })
        Foot(song, Modifier.padding(top = 26.dp).graphicsLayer { alpha = (1 - b.bare.value) * (1 - b.line.value) * (1 - b.round.value * 1.6f).coerceIn(0f, 1f) }.gone(wheeled))
    } }

/**
 * A first performance nobody sees. While [on], everything inside is drawn where it will stand when the player is open, together
 * with [also], at one step above invisible: hidden altogether, Android would skip the work that this is for. Only the drawing
 * moves, so nothing here can be touched.
 */
private fun Modifier.rehearsed(on: Boolean, up: Float, also: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit) = if (!on) this else drawWithContent { drawContext.canvas.saveLayer(Rect(0f, -up, size.width, size.height - up), androidx.compose.ui.graphics.Paint().apply { alpha = .008f }); translate(0f, -up) { also(); this@drawWithContent.drawContent() }; drawContext.canvas.restore() }
/** Returns when the main thread has nothing else to do, or after two seconds. */
suspend fun quiet() { kotlinx.coroutines.withTimeoutOrNull(2_000) { kotlinx.coroutines.suspendCancellableCoroutine { c -> android.os.Looper.myQueue().addIdleHandler { if (c.isActive) c.resumeWith(Result.success(Unit)); false } } } }

/** Drawn as nothing while the wheel is there, so a screen reader must not find it. */
private fun Modifier.gone(yes: Boolean) = if (yes) clearAndSetSemantics { } else this

/** The queue as covers, over the whole screen of a phone on its side. The front one plays and pauses. */
@Composable private fun Sideways(leaf: Leaf, songs: List<Song>, at: Int, modifier: Modifier) { val app = LocalApp.current; val p = app.player; val moves = LocalMoves.current
    LaunchedEffect(at, songs.size) { leaf.to(at, moves) }; val edges = LocalEdges.current
    Box(modifier.background(Color.Black)) { Flow(songs, leaf, Modifier.fillMaxSize(), share = .42f, name = "Up next") { i -> if (i == at) p.toggle() else p.to(i) }
        Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 8.dp), Arrangement.SpaceBetween) { Round("Up next", run = { app.nav.deck(Deck.Queue) }) { Solid(Ion.list, 20.dp) }; Round("Lyrics", run = { app.nav.deck(Deck.Lyrics) }) { Solid(Ion.quote, 19.dp) } }
        Box(Modifier.align(Alignment.TopStart).padding(start = 20.dp, top = edges.top + 4.dp)) { Round("Close the player", run = { app.nav.deck(Deck.Closed) }) { Icon(Glyph.close, 18.dp) } }
        Box(Modifier.align(Alignment.TopEnd).padding(end = 20.dp, top = edges.top + 4.dp)) { Round(playName(), run = rememberPlay()) { PlayMark(p.playing, 20.dp) } }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(2.dp).drawBehind { p.beat; drawRect(Color.White.copy(alpha = .85f), size = Size(size.width * (p.position() / p.length().coerceAtLeast(1f)).coerceIn(0f, 1f), size.height)) }) } }

/** Where the cover can be: the card's corner, the whole top of the screen, or a floating card. */
private class Spots(w: Float, h: Float, d: Density, wide: Boolean, top: Dp, foot: Dp, miniTall: Float, miniStart: Float) {
    val mini: Rect; val hero: Rect; val card: Rect
    init { with(d) {
        val s = Gap.cover.toPx(); mini = Rect(Offset(miniStart + 8.dp.toPx(),(miniTall - s) / 2), Size(s, s))
        if (wide) { val c = minOf(w * .42f, h - (top + foot + 64.dp).toPx()); card = Rect(Offset(w * .04f, (h - c) / 2), Size(c, c)); hero = card }
        else { val y = (top + 52.dp).toPx(); val c = minOf(w - 48.dp.toPx(), 342.dp.toPx(), h - y - 360.dp.toPx()).coerceAtLeast(120.dp.toPx()); card = Rect(Offset((w - c) / 2, y), Size(c, c)); hero = Rect(0f, 0f, w, h * StageMath.HERO) }
    } }
}

/** What fingers do on the big cover: sideways for the next song, once to frame it or let it fill, twice to jump five seconds. */
@Composable private fun Touch(s: Song, stage: Stage, before: Song?, after: Song?, framed: Boolean, modifier: Modifier, carry: (String) -> Unit) {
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
    }).pointerInput(s.ref, framed) { detectTapGestures(onDoubleTap = { o -> val on = o.x >= size.width / 2; p.seek((p.position() + if (on) 5f else -5f).coerceIn(0f, p.length())); hop = (if (on) 5 else -5) to o.x }, onTap = { if (!framed) app.settings.coverFull(!app.settings.coverFull) }) }.clearAndSetSemantics { }) {
        hop?.let { (by, _) -> Box(Modifier.align(if (by > 0) Alignment.CenterEnd else Alignment.CenterStart).padding(horizontal = 36.dp).graphicsLayer { alpha = puff.value; scaleX = 1.1f - .1f * puff.value; scaleY = scaleX }.size(64.dp).clip(CircleShape).background(Color.Black.copy(alpha = .35f)), Alignment.Center) { Say(if (by > 0) "+5" else "−5", type(17, FontWeight.Bold)) } }
    }
}

/** The handle that closes the player, and what is special about this listening: another device, or other people. */
@Composable private fun Top(modifier: Modifier, close: () -> Unit) { val app = LocalApp.current; val p = app.player; val nav = app.nav
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(96.dp).height(32.dp).semantics { contentDescription = "Close the player" }.press("Close", CircleShape, run = close).padding(top = 6.dp), Alignment.TopCenter) { Box(Modifier.size(38.dp, 5.dp).clip(CircleShape).background(Color.White.copy(alpha = .8f))) }
        val away = p.outside?.takeIf { it.away }
        if (app.together) Badge(if (app.room.on && app.room.people.size > 1) "Listening together · ${app.room.people.size}" else "Listening together") { nav.push(Place(Kind.LuvLink)) }
        else if (away != null) Badge("Playing on ${away.name}") { nav.show(Sheet.Devices) }
    } }
@Composable private fun Badge(text: String, run: () -> Unit) = Box(Modifier.defaultMinSize(minHeight = 30.dp).press(text, CircleShape, run = run).background(Color.Black.copy(alpha = .35f)).padding(horizontal = 14.dp, vertical = 6.dp), Alignment.Center) { Say(text, type(13, FontWeight.SemiBold)) }

/**
 * The card above the bar: the same cover, the song, a way to keep it, and play. Its lower edge is the song's own time, and a finger
 * that goes sideways from there moves it. Sideways anywhere else skips; the words go with the finger.
 */
@Composable private fun MiniRow(s: Song, modifier: Modifier, onOpen: () -> Unit) { val app = LocalApp.current; val p = app.player; val liked = app.library.isLiked(s); val moves = LocalMoves.current; val run = rememberCoroutineScope()
    val scrub = remember { Scrub() }; val slide = remember { Animatable(0f) }; val view = LocalView.current; LaunchedEffect(scrub.on) { if (scrub.on) { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); app.words.want(s) }; scrub.up.animateTo(if (scrub.on) 1f else 0f, moves.settle()) }
    val words = app.words.lyrics?.takeIf { app.words.of == s.ref && it.synced }; val far = with(LocalDensity.current) { 56.dp.toPx() }; val edge = with(LocalDensity.current) { 12.dp.toPx() }
    // A pause of a moment is not worth a word.
    var slow by remember { mutableStateOf(false) }; LaunchedEffect(p.waiting) { if (p.waiting) kotlinx.coroutines.delay(700); slow = p.waiting }
    fun part() = if (scrub.on) scrub.at else (p.position() / p.length().coerceAtLeast(1f)).coerceIn(0f, 1f)
    fun go(by: Float) = p.seek((p.position() + by).coerceIn(0f, p.length()))
    Box(modifier.fillMaxWidth().height(Gap.mini)
        .pointerInput(s.ref) { var x = 0f; detectHorizontalDragGestures(onDragStart = { x = 0f }, onDragEnd = { val to = if (x < -far) 1 else if (x > far) -1 else 0; if (to != 0) { view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); if (to > 0) p.next() else p.back() }; run.launch { slide.animateTo(0f, moves.settle()) } }, onDragCancel = { run.launch { slide.animateTo(0f, moves.settle()) } }) { c, by -> if (scrub.on) return@detectHorizontalDragGestures; c.consume(); x += by; run.follow { slide.snapTo(StageMath.rubber(x, far * 1.6f)) } } }
        // The inner one is asked first: a finger that starts on the edge is for the time, and the swipe never hears of it.
        .scrubs(scrub, s.ref, edge, still = false, tap = false, starts = { it.y > size.height - 20.dp.toPx() }) { p.seek(it * p.length()) }) {
        Row(Modifier.fillMaxSize().semantics { customActions = listOf(CustomAccessibilityAction("Next song") { p.next(); true }, CustomAccessibilityAction("Previous song") { p.back(); true }, CustomAccessibilityAction("Forward 10 seconds") { go(10f); true }, CustomAccessibilityAction("Back 10 seconds") { go(-10f); true }) }.press(hold = { app.nav.show(Sheet.SongMenu(s)) }, holdName = "More", name = "Open the player, ${s.name}, ${s.by}", shape = RoundedCornerShape(Bend.card), give = 1f, run = onOpen).padding(start = 8.dp + Gap.cover + 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).clipToBounds()) { Column(Modifier.fillMaxWidth().graphicsLayer { translationX = slide.value; alpha = 1 - (kotlin.math.abs(slide.value) / (far * 1.8f)).coerceIn(0f, .8f) }) {
                val at = scrub.at * p.length(); val line = if (scrub.on) words?.let { w -> w.lines.getOrNull(w.at(at + app.words.shift + app.settings.lyricsDelay))?.let { if (it.rest) "Music" else it.text } } else null
                if (scrub.on) { Digits(clock(at.roundToInt()), type(17, FontWeight.Bold, Color.White, 20f)); Say(line ?: "of ${clock(p.length().roundToInt())}", type(13, color = Over.second)) }
                else { Rolls(s.ref to s.name, Modifier.fillMaxWidth()) { Passing(it.second, type(15, FontWeight.SemiBold, Color.White, 20f), move = app.nav.deck == Deck.Closed && p.playing) }
                    val under = if (p.trouble != null && p.outside == null) (if (p.trouble == com.peterish8.luvlyrics.play.Trouble.Away) "LuvLyrics isn’t answering" else "Didn’t play") else if (slow) (if (app.online) "Loading" else "Waiting for the network") else if (p.outside?.away == true) "On ${p.outside?.name}" else s.by
                    Rolls(under, Modifier.fillMaxWidth()) { Passing(it, type(13, color = Over.second, line = 18f), move = false) } } } }
            if (app.connect.view.far) Key("Devices", { app.nav.show(Sheet.Devices) }) { Solid(Ion.devices, 20.dp) }
            if (LocalSpace.current.docks) Key("Show the side player", { app.settings.sidePlayer(true) }) { Solid(Ion.list, 20.dp) }
            val spot = remember { Spot() }
            Key(if (liked) "Saved. Choose playlists" else "Add to Liked songs", { if (!liked) Flight.light(spot); if (liked) app.nav.show(Sheet.SaveTo(listOf(s))) else { app.library.toggleLike(s); app.say("Added to Liked songs") { app.library.toggleLike(s) } } }) { Beat(liked) { Solid(if (liked) Ion.added else Ion.add, 24.dp, modifier = Modifier.spot(spot)) } }
            Key(playName(), rememberPlay()) { if (p.trouble != null && p.outside == null) Icon(Glyph.again, 22.dp, Color.White) else PlayMark(p.playing, 26.dp) }
        }
        val path = remember { Path() }
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 12.dp).height(16.dp).graphicsLayer { translationY = 7.dp.toPx() - 6.dp.toPx() * scrub.up.value }.drawBehind { p.beat; bar(path, part(), 0f, 2.dp.toPx() + 3.dp.toPx() * scrub.up.value, scrub.up.value * .55f, scrub.at) })
    }
}
@Composable private fun Key(name: String, run: () -> Unit, icon: @Composable () -> Unit) = Box(Modifier.size(Gap.touch).semantics { contentDescription = name }.press(name, CircleShape, give = .9f, run = run), Alignment.Center) { icon() }

/** An outline that is made again whenever something it reads changes. */
class Grown(private val shape: Shape) : Shape { override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) = shape.createOutline(size, layoutDirection, density) }
