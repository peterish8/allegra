package com.peterish8.luvlyrics.ui

import android.Manifest
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import com.peterish8.luvlyrics.App
import kotlinx.coroutines.CoroutineScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.clock
import com.peterish8.luvlyrics.luvs.Lane
import com.peterish8.luvlyrics.luvs.LuvsPlayer
import com.peterish8.luvlyrics.luvs.Signal
import com.peterish8.luvlyrics.luvs.Watch
import com.peterish8.luvlyrics.luvs.judge
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** What is laid over the previews. */
private enum class Panel { None, Vault, Languages }

private val bookmark = PathParser().parsePathString("M7 4.5h10v15l-5-3.6-5 3.6Z").toPath()
private val globe = PathParser().parsePathString("M12 4.5a7.5 7.5 0 1 0 0 15a7.5 7.5 0 1 0 0-15M4.5 12h15M12 4.5c-4.4 4.6-4.4 10.4 0 15c4.4-4.6 4.4-10.4 0-15Z").toPath()

/** Short previews, one song to a screen. Up and down digs into a lane; sideways, or the chips, changes lanes. */
@Composable fun LuvsPage() {
    val app = LocalApp.current; val feed = app.luvs; val nav = app.nav; val edges = LocalEdges.current
    val context = LocalContext.current; val preview = remember { LuvsPlayer.of(context) }
    val life by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    var panel by rememberSaveable { mutableStateOf(Panel.None) }
    // Out of sight, under a panel or the full player, or in the background, the preview is quiet.
    val active = nav.tab == Tab.Luvs && nav.top == null && nav.deck == Deck.Closed && panel == Panel.None && life.isAtLeast(Lifecycle.State.STARTED) && !app.together
    val lane = feed.lane; val song = if (lane?.over == true) null else lane?.songs?.getOrNull(lane.at); val next = lane?.songs?.getOrNull(lane.at + 1)
    fun leftBehind(w: Watch?, moved: Boolean) { if (w != null) judge(w.heard, w.length, moved)?.let { feed.heard(w.song, it) } }

    // The music that was on when Luvs opened comes back when the listener leaves for another place, not when the app closes.
    // Once they have played something from here, that is their choice and nothing is brought back over it. In a room the music belongs to everyone, so it is left alone.
    var was by remember { mutableStateOf(app.player.playing && !app.together) }; DisposableEffect(Unit) { onDispose { if (was && app.nav.tab != Tab.Luvs && !app.player.playing) app.player.toggle() } }
    LaunchedEffect(Unit) { if (!app.together) app.player.pause(); snapshotFlow { app.player.playing }.collect { if (it) { preview.pause(); if (app.nav.tab == Tab.Luvs && !app.together) was = false } } }
    preview.hook = app.settings.luvsHook
    LaunchedEffect(app.library.liked, app.online) { feed.start(); if (app.online) feed.back() }
    LaunchedEffect(app.library.hidden) { feed.prune() }
    LaunchedEffect(active, song?.ref, next?.ref) {
        if (!active || song == null) return@LaunchedEffect preview.rest(app.scope)
        val moved = preview.song?.ref != song.ref
        // Swiping to a new preview is asking to hear it, so anything else stops.
        if (moved) app.player.pause()
        leftBehind(preview.show(song, next, !app.player.playing) { app.library.files[it.ref] }, true)
        if (moved) feed.shown(song)
    }
    LaunchedEffect(active) { while (active) { preview.tick(); delay(200) } }
    DisposableEffect(Unit) { onDispose { leftBehind(preview.leave(), false); preview.rest(app.scope) } }
    // The lanes on either side are fetched once this one has songs, so their covers are there when the finger pulls them in.
    val ready = !lane?.songs.isNullOrEmpty()
    LaunchedEffect(feed.lanes, feed.picked, ready) { if (ready) for (i in listOf(feed.picked - 1, feed.picked + 1)) feed.lanes.getOrNull(i)?.let(feed::load) }

    val tint by androidx.compose.animation.animateColorAsState(Glow.of(song?.art(150)) ?: Color(0xFF9A9A9A), LocalMoves.current.fade(), label = "tint"); val shelf = remember { Spot() }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().then(if (panel != Panel.None) Modifier.clearAndSetSemantics {} else Modifier)) {
            if (lane == null) Placeholder() else key(feed.lanes) { LanesPager(preview, shelf) }
            Column(Modifier.fillMaxWidth().padding(top = edges.top + 4.dp)) { val low = low()
                val chips = rememberLazyListState(); val moves = LocalMoves.current
                LaunchedEffect(feed.picked, feed.lanes) { if (feed.picked in feed.lanes.indices) { if (moves.calm) chips.scrollToItem(feed.picked) else chips.animateScrollToItem(feed.picked) } }
                val lanes: @Composable (Modifier) -> Unit = { m -> CompositionLocalProvider(LocalTint provides tint) { LazyRow(m, chips, contentPadding = PaddingValues(horizontal = Gap.gutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(feed.lanes, { _, l -> l.id }) { i, l -> Chip(l.title, i == feed.picked, Modifier.heightIn(min = Gap.touch)) { feed.pick(i) } } } } }
                Row(Modifier.fillMaxWidth().padding(start = Gap.gutter, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Title("Luvs", if (low) Modifier else Modifier.weight(1f), Type.page); if (low) lanes(Modifier.weight(1f))
                    IconKey(bookmark, "Saved Luvs", Modifier.spot(shelf)) { panel = Panel.Vault }
                    IconKey(globe, "Languages and where songs start") { panel = Panel.Languages }
                    IconKey(Glyph.shuffle, "Fresh lanes", enabled = lane != null) { feed.refresh() } }
                if (!low) lanes(Modifier)
                if (app.together) Notice("You’re listening with others, so previews stay quiet here. Leave the room to hear them.") else if (lane?.home == true) Say("You’re offline. These are from your downloads.", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), 2)
            }
        }
        if (panel == Panel.Vault) LuvsVaultPanel { panel = Panel.None }
        if (panel == Panel.Languages) {
            val before = remember { app.settings.languages }
            LuvsLanguagesPanel { panel = Panel.None; if (app.settings.languages != before) feed.relanguage() }
        }
    }
}

/** A phone on its side: no height to spare. */
@Composable private fun low() = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp < 480
/** What the head keeps clear over the cover: the title, the lanes, and a note when there is one. */
@Composable private fun head(): androidx.compose.ui.unit.Dp { val app = LocalApp.current; val scale = LocalDensity.current.fontScale.coerceIn(1f, 1.5f); return LocalEdges.current.top + (if (low()) 60 else (56 + 52 * scale).toInt()).dp + (if (app.together) 70 * scale else if (app.luvs.lane?.home == true) 30 * scale else 0f).dp }

/** One lane's list of songs, and the finger that turns it from the buttons that stand over it. */
private class Reel(val pager: PagerState, val finger: MutableInteractionSource)
/** What each lane is lit by at this moment. The pagers write it and one light behind them all reads it, so colours melt while the finger moves. */
private class Lamps { val of = androidx.compose.runtime.mutableStateMapOf<String, () -> Color>(); val reels = androidx.compose.runtime.mutableStateMapOf<String, Reel>() }
/** To the song above or below. False when there is none that way. */
private fun PagerState.go(by: Int, run: CoroutineScope, moves: Moves): Boolean {
    val to = targetPage + by; if (to !in 0 until pageCount) return false
    run.launch { if (moves.calm) scrollToPage(to) else animateScrollToPage(to, animationSpec = moves.open()) }; return true
}

/** What a finger does to a preview. It is the same on the cover and on what stands under it. */
private class Hand(private val app: App, private val preview: LuvsPlayer) {
    /** The song a double tap was last made on, and how many times. */
    var burst by mutableStateOf("" to 0)
    fun tap() { if (app.together) return app.say("You’re listening with others. Previews wait until you leave the room."); if (!preview.playing) app.player.pause(); preview.toggle() }
    fun like(s: Song, from: Spot) { val on = !app.library.isLiked(s); app.library.toggleLike(s); if (on) { app.luvs.heard(s, Signal.Liked); Flight.light(from) } }
    // A double tap only ever adds: the heart button is the way to take one back.
    fun love(s: Song, from: Spot) { burst = s.ref to (if (burst.first == s.ref) burst.second + 1 else 1); if (!app.library.isLiked(s)) like(s, from) }
    fun menu(s: Song) = app.nav.show(Sheet.SongMenu(s))
}
/** Tap to pause, twice to like, hold for more. */
private fun Modifier.fingers(s: Song, from: Spot, hand: Hand, live: Boolean, view: View) = pointerInput(s.ref, live) {
    detectTapGestures(onDoubleTap = { hand.love(s, from) }, onLongPress = { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); hand.menu(s) }, onTap = { if (live) hand.tap() })
}
private fun between(x: Float, of: (Int) -> Color): Color { val i = kotlin.math.floor(x).toInt(); return lerp(of(i), of(i + 1), x - i) }

/**
 * The lanes side by side, each with its own up-and-down list. A drag belongs to whichever direction it first clearly takes, and
 * can be taken back before letting go. The light stands still behind them and only changes its colour. Only the covers travel:
 * the words and buttons stand still over all of it, and change what they say when another song settles.
 */
@Composable private fun LanesPager(preview: LuvsPlayer, shelf: Spot) {
    val app = LocalApp.current; val feed = app.luvs; val moves = LocalMoves.current; val lamps = remember { Lamps() }
    val across = rememberPagerState(feed.picked) { feed.lanes.size }
    LaunchedEffect(across) { snapshotFlow { across.settledPage }.collect { if (it != feed.picked) feed.pick(it) } }
    // A chip was tapped.
    LaunchedEffect(feed.picked) { if (across.settledPage != feed.picked) { if (moves.calm) across.scrollToPage(feed.picked) else across.animateScrollToPage(feed.picked) } }
    val hand = remember(preview) { Hand(app, preview) }
    // How tall what stands under the cover is, so that the cover ends above it.
    var foot by remember { mutableIntStateOf(0) }; val under = if (low()) 0.dp else LocalEdges.current.bottom - 8.dp + with(LocalDensity.current) { foot.toDp() }
    val lane = feed.lane; val song = if (lane == null || lane.over) null else lane.songs.getOrNull(lane.at)
    // The last song stays written there while the whole layer fades away.
    val kept = remember { arrayOfNulls<Song>(1) }; if (song != null) kept[0] = song
    LaunchedEffect(song?.ref) { hand.burst = "" to 0 }
    Box(Modifier.fillMaxSize().drawBehind { val c = between(across.currentPage + across.currentPageOffsetFraction) { i -> feed.lanes.getOrNull(i)?.let { lamps.of[it.id]?.invoke() } ?: Ink.card }; val m = Offset(size.width * .5f, size.height * .36f); val r = size.width * 1.02f
        drawCircle(Brush.radialGradient(0f to c.copy(alpha = .66f), .5f to c.copy(alpha = .30f), 1f to Color.Transparent, center = m, radius = r), r, m); val low = Offset(size.width * .85f, size.height * .86f); drawCircle(Brush.radialGradient(0f to c.copy(alpha = .22f), 1f to Color.Transparent, center = low, radius = r * .7f), r * .7f, low) }) {
        HorizontalPager(across, Modifier.fillMaxSize(), key = { feed.lanes.getOrNull(it)?.id ?: it }, beyondViewportPageCount = 1,
            flingBehavior = PagerDefaults.flingBehavior(across, snapAnimationSpec = moves.settle())) { i ->
            val lane = feed.lanes.getOrNull(i) ?: return@HorizontalPager
            Box(Modifier.fillMaxSize().then(if (i == feed.picked) Modifier else Modifier.clearAndSetSemantics { })) {
                if (lane.songs.isNotEmpty()) LanePager(lane, preview, lamps, hand, under)
                else if (lane.problem != null) Box(Modifier.fillMaxSize(), Alignment.Center) { Empty(lane.problem!!, if (app.online) "This lane has nothing to play right now." else "Previews need the network. Songs you download play here without it.", "Try again") { feed.load(lane) } }
                else Placeholder() }
        }
        kept[0]?.let { Standing(it, song != null, lamps, across, preview, hand, shelf) { h -> foot = h } }
    }
}

@Composable private fun LanePager(lane: Lane, preview: LuvsPlayer, lamps: Lamps, hand: Hand, under: Dp) {
    val app = LocalApp.current; val feed = app.luvs; val moves = LocalMoves.current; val run = rememberCoroutineScope()
    val songs by rememberUpdatedState(lane.songs)
    // One page more than there are songs: the end says so, and turns into the next song the moment one arrives.
    val pager = rememberPagerState(lane.at) { songs.size + 1 }; val dragged by pager.interactionSource.collectIsDraggedAsState()
    val finger = remember { MutableInteractionSource() }; val held by finger.collectIsDraggedAsState()
    // Letting go decides: the next song is asked for then, not when its page has come to rest.
    LaunchedEffect(pager) { snapshotFlow { Triple(if (dragged || held) pager.settledPage else pager.targetPage, feed.lane === lane, songs.size) }.collect { (page, here, _) -> lane.moveTo(page); if (here) feed.deepen(lane) } }
    DisposableEffect(lane) { lamps.of[lane.id] = { between(pager.currentPage + pager.currentPageOffsetFraction) { i -> Glow[songs.getOrNull(i)?.art(150)] ?: Ink.card } }; lamps.reels[lane.id] = Reel(pager, finger); onDispose { lamps.of.remove(lane.id); lamps.reels.remove(lane.id) } }
    // The first visit ever: the page lifts a little by itself, once, to show that there is another one below. A finger ends it at once.
    val d = LocalDensity.current; LaunchedEffect(Unit) { val box = app.getSharedPreferences("luvs", android.content.Context.MODE_PRIVATE); if (moves.calm || feed.lane !== lane || box.getBoolean("shown", false)) return@LaunchedEffect
        delay(1_800); if (pager.isScrollInProgress || pager.currentPage != 0) return@LaunchedEffect; box.edit().putBoolean("shown", true).apply(); val far = with(d) { 72.dp.toPx() }; pager.animateScrollBy(far, moves.open()); pager.animateScrollBy(-far, moves.release()) }
    // While it moves, a cover goes softly under the words instead of across them. The end page has no words there, so it has all the room.
    val window = Modifier.graphicsLayer { compositingStrategy = if (pager.isScrollInProgress && under > 0.dp) CompositingStrategy.Offscreen else CompositingStrategy.Auto }.drawWithContent { drawContent()
        val k = (songs.size - pager.currentPage - pager.currentPageOffsetFraction).coerceIn(0f, 1f); if (under <= 0.dp || k <= 0f || !pager.isScrollInProgress) return@drawWithContent
        val edge = size.height - under.toPx() * k; val soft = 32.dp.toPx(); drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), edge - soft, edge), Offset(0f, edge - soft), Size(size.width, size.height - edge + soft), blendMode = BlendMode.DstIn) }
    VerticalPager(pager, Modifier.fillMaxSize().then(window), key = { songs.getOrNull(it)?.ref ?: "end:${songs.size}" }, beyondViewportPageCount = 1, flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = moves.settle())) { i ->
        // How far this page is past the middle: 1 when it has gone up, -1 while it waits below.
        val off = { pager.currentPage - i + pager.currentPageOffsetFraction }; val s = songs.getOrNull(i); val here = i == lane.at && !lane.over || i == songs.size && lane.over
        Box(Modifier.fillMaxSize().then(if (here) Modifier else Modifier.clearAndSetSemantics { })) { if (s != null) PreviewCard(s, preview, hand, here && feed.lane === lane, off, under) { pager.go(it, run, moves) } else TheEnd(lane, off) }
    }
}

/** Past the last song. Says so and offers more, or waits with the same shape as a song. */
@Composable private fun TheEnd(lane: Lane, off: () -> Float) { val app = LocalApp.current; val feed = app.luvs; if (lane.loading) return Placeholder()
    val edges = LocalEdges.current; val some = remember(lane.songs) { lane.songs.takeLast(5) }
    Column(Modifier.fillMaxSize().padding(top = edges.top + 108.dp, bottom = edges.bottom).graphicsLayer { alpha = (1 - 1.4f * kotlin.math.abs(off())).coerceIn(0f, 1f) }, Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(170.dp), Alignment.Center) { some.forEachIndexed { i, s -> val x = i - (some.size - 1) / 2f; Cover(s.art(150), 112.dp, Modifier.graphicsLayer { val open = (1 - kotlin.math.abs(off())).coerceIn(0f, 1f); translationX = x * 46.dp.toPx() * open; translationY = x * x * 6.dp.toPx() * open; rotationZ = x * 9f * open }, Bend.card) } }
        Title("That’s all of ${if (lane.kind == com.peterish8.luvlyrics.luvs.LaneKind.ForYou) "these" else lane.title}", Modifier.padding(horizontal = 32.dp), Type.page.copy(textAlign = TextAlign.Center)); Say(if (app.online) "Fresh lanes bring other artists and songs you haven’t seen." else "You’re offline. More songs come when you’re back.", Type.meta.copy(textAlign = TextAlign.Center), Modifier.padding(horizontal = 32.dp), 3)
        Pill("Fresh lanes", main = true, enabled = app.online, icon = Glyph.shuffle) { feed.refresh() } } }

/** One song's page holds its cover and nothing else. */
@Composable private fun PreviewCard(s: Song, preview: LuvsPlayer, hand: Hand, live: Boolean, off: () -> Float, under: Dp, go: (Int) -> Boolean) {
    val app = LocalApp.current; val edges = LocalEdges.current; val view = LocalView.current; val moves = LocalMoves.current
    // Read here so the light behind has its colour before this page is asked for.
    Glow.of(s.art(150)); val cover = remember { Spot() }
    val playing = live && preview.playing; val tall = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp

    Box(Modifier.fillMaxSize().fingers(s, cover, hand, live, view)) {
        val picture: @Composable (Modifier) -> Unit = { m ->
            BoxWithConstraints(m.padding(horizontal = 24.dp).graphicsLayer {
                // The song that goes sinks back and stays behind while the next one slides over it.
                val o = off().coerceIn(-1f, 1f); if (moves.calm) { alpha = 1 - kotlin.math.abs(o); return@graphicsLayer }
                if (o > 0) { translationY = o * tall.toPx() * .74f; val k = 1 - .20f * o; scaleX = k; scaleY = k; alpha = (1 - 1.5f * o).coerceIn(0f, 1f) } else { val k = 1 + .06f * o; scaleX = k; scaleY = k; cameraDistance = 14f; rotationX = 10f * o }
            }.semantics {
                contentDescription = "${s.name}, ${s.by}"; stateDescription = if (playing) "Preview playing" else "Preview paused"
                onClick(if (playing) "Pause preview" else "Play preview") { if (live) hand.tap(); true }
                customActions = listOf(CustomAccessibilityAction("Next song") { go(1) }, CustomAccessibilityAction("Previous song") { go(-1) }, CustomAccessibilityAction("Like") { hand.love(s, cover); true }, CustomAccessibilityAction("More") { hand.menu(s); true })
            }, Alignment.Center) {
                val size = min(min(maxWidth, maxHeight), 420.dp); val press by androidx.compose.animation.core.animateFloatAsState(if (live && !preview.playing && !preview.failed && !preview.buffering) .965f else 1f, moves.release(), label = "rest")
                Cover(s.art(500), size, Modifier.spot(cover).graphicsLayer { scaleX = press; scaleY = press }, Bend.sheet, first = s.art(150))
                if (live && !preview.playing && !preview.failed) Box(Modifier.size(72.dp).clip(CircleShape).background(Ink.ground.copy(alpha = .6f)), Alignment.Center) { Icon(Glyph.play, 30.dp, fill = true) }
                if (live && preview.failed) Pill("Try again") { app.player.pause(); preview.resume() }
                Burst(if (hand.burst.first == s.ref) hand.burst.second else 0)
            } }
        // On its side the phone has no height for both, so the words stand beside the cover.
        if (low()) Row(Modifier.fillMaxSize().padding(top = head(), bottom = edges.bottom - 12.dp), verticalAlignment = Alignment.CenterVertically) { picture(Modifier.weight(.7f).fillMaxSize().padding(bottom = Gap.touch)); Spacer(Modifier.weight(1f)) }
        else picture(Modifier.fillMaxSize().padding(top = head(), bottom = under + 10.dp))
    }
}

/** The title and the buttons of the song that has settled. They never travel; only what they say changes. */
@Composable private fun Standing(s: Song, there: Boolean, lamps: Lamps, across: PagerState, preview: LuvsPlayer, hand: Hand, shelf: Spot, measured: (Int) -> Unit) {
    val app = LocalApp.current; val feed = app.luvs; val vault = feed.vault; val nav = app.nav; val edges = LocalEdges.current; val permit = LocalPermit.current; val view = LocalView.current; val moves = LocalMoves.current; val run = rememberCoroutineScope()
    val reel = feed.lane?.let { lamps.reels[it.id] }; val seen by animateFloatAsState(if (there) 1f else 0f, moves.fade(), label = "standing")
    val liked = app.library.isLiked(s); val saved = vault.has(s); val heart = remember { Spot() }; val mark = remember { Spot() }
    fun keep() { if (vault.has(s)) app.say("Removed from saved Luvs", vault.remove(s)) else { vault.add(s); Flight.light(mark, shelf); app.say("Saved to your Luvs") } }
    // A swipe that starts here turns the same pages as one on the cover. A sideways drag on the bar stays with the bar.
    val direction = LocalLayoutDirection.current
    var touch = Modifier.scrollable(across, Orientation.Horizontal, reverseDirection = ScrollableDefaults.reverseDirection(direction, Orientation.Horizontal, false), flingBehavior = PagerDefaults.flingBehavior(across, snapAnimationSpec = moves.settle()))
    if (reel != null) touch = touch.scrollable(reel.pager, Orientation.Vertical, reverseDirection = ScrollableDefaults.reverseDirection(direction, Orientation.Vertical, false), flingBehavior = PagerDefaults.flingBehavior(reel.pager, snapAnimationSpec = moves.settle()), interactionSource = reel.finger)
    // Gone means gone: while it fades nothing here can be pressed or read out, and once faded it is not there at all.
    val gone = if (there) Modifier else Modifier.clearAndSetSemantics { }.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() } } }
    val fade = Modifier.layout { it, c -> val x = it.measure(c); layout(x.width, x.height) { if (there || seen > .01f) x.place(0, 0) } }.graphicsLayer { alpha = seen }.then(gone)
    // On its side there is height for one line each and no gaps, and the bar goes under the cover.
    val side = low()
    val words: @Composable (Modifier) -> Unit = { m ->
        Column(m.then(fade).then(touch).fingers(s, heart, hand, there, view), Arrangement.spacedBy(if (side) 0.dp else 10.dp), Alignment.CenterHorizontally) {
            val big = type(22, androidx.compose.ui.text.font.FontWeight.Bold, align = TextAlign.Center); val small = type(15, color = Color.White.copy(alpha = .72f), align = TextAlign.Center); val more = if (side) 1 else roomy(); val tall = if (side) 1 else 2
            Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) {
                // Room for two lines of title, whatever this one needs, so nothing under it ever moves.
                Column(Modifier.fillMaxWidth().alpha(0f).clearAndSetSemantics { }) { BasicText(" ", style = big, minLines = tall);BasicText(" ", style = small, minLines = more) }
                Rolls(s, Modifier.matchParentSize(), Alignment.BottomCenter) { x ->
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        if (side) Say(x.name, big, Modifier.semantics { heading() }) else Title(x.name, style = big)
                        val now = preview.song?.ref == x.ref; Say(if (now && preview.failed) if (app.online) "This preview didn’t play" else "You’re offline, so this one can’t play" else if (now && preview.buffering) "Loading" else x.by, small, lines = more)
                    } }
            }
            Strip { key(s.ref) { Heart(liked, Modifier.spot(heart)) { hand.like(s, heart) } }
                key(s.ref) { Beat(saved) { IconKey(bookmark, if (saved) "Remove ${s.name} from saved Luvs" else "Save ${s.name} to your Luvs", Modifier.spot(mark), fill = saved, state = if (saved) "Saved" else "Not saved") { keep() } } }
                IconKey(Glyph.plus, "Add ${s.name} to a playlist") { nav.show(Sheet.SaveTo(listOf(s))) }
                // A song that lives only on the phone has nothing to share; the button stays so the others do not shift.
                IconKey(Glyph.share, "Share ${s.name}", enabled = !s.onPhone) { app.share.song(s) }
                IconKey(Glyph.more, "More for ${s.name}") { hand.menu(s) }
            }
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                Pill("Play whole song", main = true, icon = Glyph.play) {
                    permit(Manifest.permission.POST_NOTIFICATIONS) {}
                    feed.heard(s, Signal.FullPlay); preview.pause()
                    app.player.play(feed.lane?.songs ?: listOf(s), feed.lane?.at ?: 0, "Luvs"); nav.deck(Deck.Player)
                }
                // The same as swiping up, for whoever would rather press.
                Box(Modifier.clip(CircleShape).background(Color.White.copy(alpha = .07f)).rim(100.dp)) { IconKey(Glyph.down, "Next song") { reel?.pager?.go(1, run, moves) } }
            }
            if (!side) Progress(preview, there)
        } }
    if (side) Row(Modifier.fillMaxSize().padding(top = head(), bottom = edges.bottom - 12.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(.7f).fillMaxHeight().then(fade), Alignment.BottomCenter) { Progress(preview, there) }; words(Modifier.weight(1f)) }
    else Box(Modifier.fillMaxSize(), Alignment.BottomCenter) { words(Modifier.padding(bottom = edges.bottom - 8.dp).fillMaxWidth().onSizeChanged { measured(it.height) }) }
}

/** Where the preview is, with its times. Drag or tap to move inside it. */
@Composable private fun Progress(preview: LuvsPlayer, live: Boolean) {
    var held by remember { mutableFloatStateOf(-1f) }
    fun now() = if (held >= 0) held else if (live) preview.progress else 0f
    val length = if (live) preview.seconds else 0f
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Say(clock((now() * length).roundToInt()), Type.meta, Modifier.clearAndSetSemantics {})
        Box(Modifier.weight(1f).height(Gap.touch).semantics {
            contentDescription = "Preview position"; progressBarRangeInfo = ProgressBarRangeInfo(now(), 0f..1f)
            stateDescription = "${clock((now() * length).roundToInt())} of ${clock(length.roundToInt())}"
            setProgress { if (live) preview.seek(it); live }
        }
            .pointerInput(live) { if (live) detectTapGestures { preview.seek(it.x / size.width) } }
            .pointerInput(live) { if (live) detectHorizontalDragGestures({ held = (it.x / size.width).coerceIn(0f, 1f) }, { if (held >= 0) preview.seek(held); held = -1f }, { held = -1f }) { c, _ -> held = (c.position.x / size.width).coerceIn(0f, 1f) } }
            .drawBehind {
                val t = 4.dp.toPx(); val y = size.height / 2 - t / 2; val r = CornerRadius(t / 2)
                drawRoundRect(Color.White.copy(alpha = .22f), Offset(0f, y), Size(size.width, t), r); drawRoundRect(Ink.text, Offset(0f, y), Size(size.width * now(), t), r)
                drawCircle(Ink.text, (if (held >= 0) 8 else 5).dp.toPx(), Offset(size.width * now(), size.height / 2))
            })
        Say(clock(length.roundToInt()), Type.meta, Modifier.clearAndSetSemantics {})
    }
}

/** One white heart for a double tap, with a small beat. With reduced motion it only fades. */
@Composable private fun Burst(taps: Int) {
    val moves = LocalMoves.current; val seen = remember { Animatable(0f) }; val size = remember { Animatable(1f) }
    LaunchedEffect(taps) {
        if (taps == 0) return@LaunchedEffect
        size.snapTo(if (moves.calm) 1f else .5f)
        launch { size.animateTo(1f, moves.settle()); if (!moves.calm) { size.animateTo(1.16f, moves.press()); size.animateTo(1f, moves.release()) } }
        seen.animateTo(1f, moves.fade()); delay(450); seen.animateTo(0f, moves.fade())
    }
    Icon(Glyph.heart, 96.dp, Ink.text, Modifier.graphicsLayer { alpha = seen.value.coerceIn(0f, 1f); scaleX = size.value; scaleY = size.value }, fill = true)
}

/** The shape of a page that is on its way. */
@Composable private fun Placeholder() { val edges = LocalEdges.current
    Column(Modifier.fillMaxSize().padding(top = edges.top + 108.dp, bottom = edges.bottom + 40.dp, start = 24.dp, end = 24.dp).semantics { contentDescription = "Finding songs" }, Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { Box(Modifier.size(min(min(maxWidth, maxHeight), 420.dp)).clip(RoundedCornerShape(Bend.sheet)).background(Ink.raised)) }
        Box(Modifier.width(180.dp).height(16.dp).clip(RoundedCornerShape(4.dp)).background(Ink.raised))
        Box(Modifier.width(110.dp).height(12.dp).clip(RoundedCornerShape(4.dp)).background(Ink.raised))
        Box(Modifier.width(140.dp).height(Gap.touch).clip(CircleShape).background(Ink.raised))
    }
}
