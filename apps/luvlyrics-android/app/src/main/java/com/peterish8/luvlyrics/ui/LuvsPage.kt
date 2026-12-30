package com.peterish8.luvlyrics.ui

import android.Manifest
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.collectIsDraggedAsState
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

/** What each lane is lit by at this moment. The pagers write it and one light behind them all reads it, so colours melt while the finger moves. */
private class Lamps { val of = androidx.compose.runtime.mutableStateMapOf<String, () -> Color>() }
private fun between(x: Float, of: (Int) -> Color): Color { val i = kotlin.math.floor(x).toInt(); return lerp(of(i), of(i + 1), x - i) }

/**
 * The lanes side by side, each with its own up-and-down list. A drag belongs to whichever direction it first clearly takes, and
 * can be taken back before letting go. The light stands still behind them and only changes its colour.
 */
@Composable private fun LanesPager(preview: LuvsPlayer, shelf: Spot) {
    val app = LocalApp.current; val feed = app.luvs; val moves = LocalMoves.current; val lamps = remember { Lamps() }
    val across = rememberPagerState(feed.picked) { feed.lanes.size }
    LaunchedEffect(across) { snapshotFlow { across.settledPage }.collect { if (it != feed.picked) feed.pick(it) } }
    // A chip was tapped.
    LaunchedEffect(feed.picked) { if (across.settledPage != feed.picked) { if (moves.calm) across.scrollToPage(feed.picked) else across.animateScrollToPage(feed.picked) } }
    Box(Modifier.fillMaxSize().drawBehind { val c = between(across.currentPage + across.currentPageOffsetFraction) { i -> feed.lanes.getOrNull(i)?.let { lamps.of[it.id]?.invoke() } ?: Ink.card }; val m = Offset(size.width * .5f, size.height * .36f); val r = size.width * 1.02f
        drawCircle(Brush.radialGradient(0f to c.copy(alpha = .66f), .5f to c.copy(alpha = .30f), 1f to Color.Transparent, center = m, radius = r), r, m); val low = Offset(size.width * .85f, size.height * .86f); drawCircle(Brush.radialGradient(0f to c.copy(alpha = .22f), 1f to Color.Transparent, center = low, radius = r * .7f), r * .7f, low) }) {
        HorizontalPager(across, Modifier.fillMaxSize(), key = { feed.lanes.getOrNull(it)?.id ?: it }, beyondViewportPageCount = 1,
            flingBehavior = PagerDefaults.flingBehavior(across, snapAnimationSpec = moves.settle())) { i ->
            val lane = feed.lanes.getOrNull(i) ?: return@HorizontalPager
            Box(Modifier.fillMaxSize().then(if (i == feed.picked) Modifier else Modifier.clearAndSetSemantics { })) {
                if (lane.songs.isNotEmpty()) LanePager(lane, preview, lamps, shelf)
                else if (lane.problem != null) Box(Modifier.fillMaxSize(), Alignment.Center) { Empty(lane.problem!!, if (app.online) "This lane has nothing to play right now." else "Previews need the network. Songs you download play here without it.", "Try again") { feed.load(lane) } }
                else Placeholder() }
        }
    }
}

@Composable private fun LanePager(lane: Lane, preview: LuvsPlayer, lamps: Lamps, shelf: Spot) {
    val app = LocalApp.current; val feed = app.luvs; val moves = LocalMoves.current; val run = rememberCoroutineScope()
    val songs by rememberUpdatedState(lane.songs)
    // One page more than there are songs: the end says so, and turns into the next song the moment one arrives.
    val pager = rememberPagerState(lane.at) { songs.size + 1 }; val dragged by pager.interactionSource.collectIsDraggedAsState()
    // Letting go decides: the next song is asked for then, not when its page has come to rest.
    LaunchedEffect(pager) { snapshotFlow { Triple(if (dragged) pager.settledPage else pager.targetPage, feed.lane === lane, songs.size) }.collect { (page, here, _) -> lane.moveTo(page); if (here) feed.deepen(lane) } }
    DisposableEffect(lane) { lamps.of[lane.id] = { between(pager.currentPage + pager.currentPageOffsetFraction) { i -> Glow[songs.getOrNull(i)?.art(150)] ?: Ink.card } }; onDispose { lamps.of.remove(lane.id) } }
    fun go(by: Int): Boolean {
        val to = pager.targetPage + by; if (to !in 0..songs.size) return false
        run.launch { if (moves.calm) pager.scrollToPage(to) else pager.animateScrollToPage(to, animationSpec = moves.open()) }; return true
    }
    // The first visit ever: the page lifts a little by itself, once, to show that there is another one below. A finger ends it at once.
    val d = LocalDensity.current; LaunchedEffect(Unit) { val box = app.getSharedPreferences("luvs", android.content.Context.MODE_PRIVATE); if (moves.calm || feed.lane !== lane || box.getBoolean("shown", false)) return@LaunchedEffect
        delay(1_800); if (pager.isScrollInProgress || pager.currentPage != 0) return@LaunchedEffect; box.edit().putBoolean("shown", true).apply(); val far = with(d) { 72.dp.toPx() }; pager.animateScrollBy(far, moves.open()); pager.animateScrollBy(-far, moves.release()) }
    VerticalPager(pager, Modifier.fillMaxSize(), key = { songs.getOrNull(it)?.ref ?: "end:${songs.size}" }, beyondViewportPageCount = 1, flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = moves.settle())) { i ->
        // How far this page is past the middle: 1 when it has gone up, -1 while it waits below.
        val off = { pager.currentPage - i + pager.currentPageOffsetFraction }; val s = songs.getOrNull(i); val here = i == lane.at && !lane.over || i == songs.size && lane.over
        Box(Modifier.fillMaxSize().then(if (here) Modifier else Modifier.clearAndSetSemantics { })) { if (s != null) PreviewCard(s, i, preview, here && feed.lane === lane, off, shelf) { go(it) } else TheEnd(lane, off) }
    }
}

/** Past the last song. Says so and offers more, or waits with the same shape as a song. */
@Composable private fun TheEnd(lane: Lane, off: () -> Float) { val app = LocalApp.current; val feed = app.luvs; if (lane.loading) return Placeholder()
    val edges = LocalEdges.current; val some = remember(lane.songs) { lane.songs.takeLast(5) }
    Column(Modifier.fillMaxSize().padding(top = edges.top + 108.dp, bottom = edges.bottom).graphicsLayer { alpha = (1 - 1.4f * kotlin.math.abs(off())).coerceIn(0f, 1f) }, Arrangement.spacedBy(14.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().height(170.dp), Alignment.Center) { some.forEachIndexed { i, s -> val x = i - (some.size - 1) / 2f; Cover(s.art(150), 112.dp, Modifier.graphicsLayer { val open = (1 - kotlin.math.abs(off())).coerceIn(0f, 1f); translationX = x * 46.dp.toPx() * open; translationY = x * x * 6.dp.toPx() * open; rotationZ = x * 9f * open }, Bend.card) } }
        Title("That’s all of ${if (lane.kind == com.peterish8.luvlyrics.luvs.LaneKind.ForYou) "these" else lane.title}", Modifier.padding(horizontal = 32.dp), Type.page.copy(textAlign = TextAlign.Center)); Say(if (app.online) "Fresh lanes bring other artists and songs you haven’t seen." else "You’re offline. More songs come when you’re back.", Type.meta.copy(textAlign = TextAlign.Center), Modifier.padding(horizontal = 32.dp), 3)
        Pill("Fresh lanes", main = true, enabled = app.online, icon = Glyph.shuffle) { feed.refresh() } } }

@Composable private fun PreviewCard(s: Song, at: Int, preview: LuvsPlayer, live: Boolean, off: () -> Float, shelf: Spot, go: (Int) -> Boolean) {
    val app = LocalApp.current; val feed = app.luvs; val vault = feed.vault; val nav = app.nav; val edges = LocalEdges.current; val permit = LocalPermit.current; val view = LocalView.current; val moves = LocalMoves.current
    // Read here so the light behind has its colour before this page is asked for.
    Glow.of(s.art(150)); val liked = app.library.isLiked(s); val saved = vault.has(s)
    var taps by remember { mutableIntStateOf(0) }; val heart = remember { Spot() }; val mark = remember { Spot() }; val cover = remember { Spot() }
    fun like(from: Spot = heart) { val on = !app.library.isLiked(s); app.library.toggleLike(s); if (on) { feed.heard(s, Signal.Liked); Flight.light(from) } }
    fun tap() { if (!live) return; if (app.together) return app.say("You’re listening with others. Previews wait until you leave the room."); if (!preview.playing) app.player.pause(); preview.toggle() }
    // A double tap only ever adds: the heart button is the way to take one back.
    fun love() { taps++; if (!app.library.isLiked(s)) like(cover) }
    fun menu() = nav.show(Sheet.SongMenu(s))
    fun keep() { if (vault.has(s)) app.say("Removed from saved Luvs", vault.remove(s)) else { vault.add(s); Flight.light(mark, shelf); app.say("Saved to your Luvs") } }
    val playing = live && preview.playing; val tall = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp

    Box(Modifier.fillMaxSize().pointerInput(s.ref, live) { detectTapGestures(onDoubleTap = { love() }, onLongPress = { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); menu() }, onTap = { tap() }) }) {
        val picture: @Composable (Modifier) -> Unit = { m ->
            BoxWithConstraints(m.padding(horizontal = 24.dp).graphicsLayer {
                // The song that goes sinks back and stays behind while the next one slides over it.
                val o = off().coerceIn(-1f, 1f); if (moves.calm) { alpha = 1 - kotlin.math.abs(o); return@graphicsLayer }
                if (o > 0) { translationY = o * tall.toPx() * .74f; val k = 1 - .20f * o; scaleX = k; scaleY = k; alpha = (1 - 1.5f * o).coerceIn(0f, 1f) } else { val k = 1 + .06f * o; scaleX = k; scaleY = k; cameraDistance = 14f; rotationX = 10f * o }
            }.semantics {
                contentDescription = "${s.name}, ${s.by}"; stateDescription = if (playing) "Preview playing" else "Preview paused"
                onClick(if (playing) "Pause preview" else "Play preview") { tap(); true }
                customActions = listOf(CustomAccessibilityAction("Next song") { go(1) }, CustomAccessibilityAction("Previous song") { go(-1) }, CustomAccessibilityAction("Like") { love(); true }, CustomAccessibilityAction("More") { menu(); true })
            }, Alignment.Center) {
                val size = min(min(maxWidth, maxHeight), 420.dp); val press by androidx.compose.animation.core.animateFloatAsState(if (live && !preview.playing && !preview.failed && !preview.buffering) .965f else 1f, moves.release(), label = "rest")
                Cover(s.art(500), size, Modifier.spot(cover).graphicsLayer { scaleX = press; scaleY = press }, Bend.sheet, first = s.art(150))
                if (live && !preview.playing && !preview.failed) Box(Modifier.size(72.dp).clip(CircleShape).background(Ink.ground.copy(alpha = .6f)), Alignment.Center) { Icon(Glyph.play, 30.dp, fill = true) }
                Burst(taps)
            } }
        val words: @Composable (Modifier) -> Unit = { m ->
            Column(m.graphicsLayer { alpha = (1 - 2.6f * kotlin.math.abs(off())).coerceIn(0f, 1f) }, Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Title(s.name, style = type(22, androidx.compose.ui.text.font.FontWeight.Bold, align = TextAlign.Center))
                    val lost = live && preview.failed; Say(if (lost) if (app.online) "This preview didn’t play" else "You’re offline, so this one can’t play" else if (live && preview.buffering) "Loading" else s.by, type(15, color = Color.White.copy(alpha = .72f), align = TextAlign.Center), lines = 2)
                    if (lost) Pill("Try again", Modifier.padding(top = 8.dp)) { app.player.pause(); preview.resume() }
                }
                Strip { Heart(liked, Modifier.spot(heart)) { like() }
                    Beat(saved) { IconKey(bookmark, if (saved) "Remove ${s.name} from saved Luvs" else "Save ${s.name} to your Luvs", Modifier.spot(mark), fill = saved, state = if (saved) "Saved" else "Not saved") { keep() } }
                    IconKey(Glyph.plus, "Add ${s.name} to a playlist") { nav.show(Sheet.SaveTo(listOf(s))) }
                    if (!s.onPhone) IconKey(Glyph.share, "Share ${s.name}") { app.share.song(s) }
                    IconKey(Glyph.more, "More for ${s.name}") { menu() }
                }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                    Pill("Play whole song", main = true, icon = Glyph.play) {
                        permit(Manifest.permission.POST_NOTIFICATIONS) {}
                        feed.heard(s, Signal.FullPlay); preview.pause()
                        app.player.play(feed.lane?.songs ?: listOf(s), at, "Luvs"); nav.deck(Deck.Player)
                    }
                    // The same as swiping up, for whoever would rather press.
                    Box(Modifier.clip(CircleShape).background(Color.White.copy(alpha = .07f)).rim(100.dp)) { IconKey(Glyph.down, "Next song") { go(1) } }
                }
                Progress(preview, live)
            } }
        // On its side the phone has no height for both, so they stand next to each other.
        if (low()) Row(Modifier.fillMaxSize().padding(top = head(), bottom = edges.bottom - 12.dp), verticalAlignment = Alignment.CenterVertically) { picture(Modifier.weight(.7f).fillMaxSize()); words(Modifier.weight(1f)) }
        else Column(Modifier.fillMaxSize().padding(top = head(), bottom = edges.bottom - 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) { picture(Modifier.weight(1f).fillMaxWidth()); words(Modifier.fillMaxWidth()) }
    }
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
