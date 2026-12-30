package com.peterish8.luvlyrics.ui

import android.Manifest
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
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
    val active = nav.tab == Tab.Luvs && nav.top == null && nav.deck == Deck.Closed && panel == Panel.None && life.isAtLeast(Lifecycle.State.STARTED)
    val lane = feed.lane; val song = lane?.songs?.getOrNull(lane.at); val next = lane?.songs?.getOrNull(lane.at + 1)
    fun leftBehind(w: Watch?, moved: Boolean) { if (w != null) judge(w.heard, w.length, moved)?.let { feed.heard(w.song, it) } }

    // The music that was on when Luvs opened comes back when the listener leaves for another place, not when the app closes.
    val was = remember { app.player.playing }; DisposableEffect(Unit) { onDispose { if (was && app.nav.tab != Tab.Luvs && !app.player.playing) app.player.toggle() } }
    LaunchedEffect(Unit) { app.player.pause(); snapshotFlow { app.player.playing }.collect { if (it) preview.pause() } }
    LaunchedEffect(app.library.liked, app.online) { feed.start() }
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

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().then(if (panel != Panel.None) Modifier.clearAndSetSemantics {} else Modifier)) {
            if (lane == null) Placeholder() else key(feed.lanes) { LanesPager(preview) }
            Column(Modifier.fillMaxWidth().padding(top = edges.top + 4.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = Gap.gutter, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Title("Luvs", Modifier.weight(1f), Type.page)
                    IconKey(bookmark, "Saved Luvs") { panel = Panel.Vault }
                    IconKey(globe, "Song languages") { panel = Panel.Languages }
                    IconKey(Glyph.shuffle, "Fresh lanes", enabled = lane != null) { feed.refresh() } }
                val chips = rememberLazyListState(); val moves = LocalMoves.current
                LaunchedEffect(feed.picked, feed.lanes) { if (feed.picked in feed.lanes.indices) { if (moves.calm) chips.scrollToItem(feed.picked) else chips.animateScrollToItem(feed.picked) } }
                LazyRow(state = chips, contentPadding = PaddingValues(horizontal = Gap.gutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(feed.lanes, { _, l -> l.id }) { i, l -> Chip(l.title, i == feed.picked, Modifier.height(Gap.touch)) { feed.pick(i) } } }
            }
        }
        if (panel == Panel.Vault) LuvsVaultPanel { panel = Panel.None }
        if (panel == Panel.Languages) {
            val before = remember { app.settings.languages }
            LuvsLanguagesPanel { panel = Panel.None; if (app.settings.languages != before) feed.relanguage() }
        }
    }
}

/**
 * The lanes side by side, each with its own up-and-down list. A drag belongs to whichever direction it first clearly takes, and
 * can be taken back before letting go.
 */
@Composable private fun LanesPager(preview: LuvsPlayer) {
    val feed = LocalApp.current.luvs; val moves = LocalMoves.current
    val across = rememberPagerState(feed.picked) { feed.lanes.size }
    LaunchedEffect(across) { snapshotFlow { across.settledPage }.collect { if (it != feed.picked) feed.pick(it) } }
    // A chip was tapped.
    LaunchedEffect(feed.picked) { if (across.settledPage != feed.picked) { if (moves.calm) across.scrollToPage(feed.picked) else across.animateScrollToPage(feed.picked) } }
    HorizontalPager(across, Modifier.fillMaxSize(), key = { feed.lanes.getOrNull(it)?.id ?: it }, beyondViewportPageCount = 1,
        flingBehavior = PagerDefaults.flingBehavior(across, snapAnimationSpec = moves.settle())) { i ->
        val lane = feed.lanes.getOrNull(i) ?: return@HorizontalPager
        if (lane.songs.isNotEmpty()) LanePager(lane, preview)
        else if (lane.problem != null) Box(Modifier.fillMaxSize(), Alignment.Center) { Empty(lane.problem!!, "Previews need the network.", "Try again") { feed.load(lane) } }
        else Placeholder()
    }
}

@Composable private fun LanePager(lane: Lane, preview: LuvsPlayer) {
    val feed = LocalApp.current.luvs; val moves = LocalMoves.current; val run = rememberCoroutineScope()
    val songs by rememberUpdatedState(lane.songs)
    val pager = rememberPagerState(lane.at) { songs.size }
    LaunchedEffect(pager) { snapshotFlow { pager.settledPage to (feed.lane === lane) }.collect { (page, here) -> lane.moveTo(page); if (here) feed.deepen(lane) } }
    fun go(by: Int): Boolean {
        val to = pager.currentPage + by; if (to !in songs.indices) return false
        run.launch { if (moves.calm) pager.scrollToPage(to) else pager.animateScrollToPage(to) }; return true
    }
    VerticalPager(pager, Modifier.fillMaxSize(), key = { songs.getOrNull(it)?.ref ?: it }, flingBehavior = PagerDefaults.flingBehavior(pager, snapAnimationSpec = moves.settle())) { i ->
        songs.getOrNull(i)?.let { PreviewCard(it, i, preview, i == lane.at && feed.lane === lane, ::go) }
    }
}

@Composable private fun PreviewCard(s: Song, at: Int, preview: LuvsPlayer, live: Boolean, go: (Int) -> Boolean) {
    val app = LocalApp.current; val feed = app.luvs; val vault = feed.vault; val nav = app.nav; val edges = LocalEdges.current; val permit = LocalPermit.current; val view = LocalView.current
    val glow = Glow.of(s.art(150)) ?: Ink.control; val liked = app.library.isLiked(s); val saved = vault.has(s)
    var taps by remember { mutableIntStateOf(0) }
    fun like() { val on = !app.library.isLiked(s); app.library.toggleLike(s); if (on) feed.heard(s, Signal.Liked) }
    fun tap() { if (!live) return; if (!preview.playing) app.player.pause(); preview.toggle() }
    // A double tap only ever adds: the heart button is the way to take one back.
    fun love() { taps++; if (!app.library.isLiked(s)) like() }
    fun menu() = nav.show(Sheet.SongMenu(s))
    fun keep() { if (vault.has(s)) app.say("Removed from saved Luvs", vault.remove(s)) else { vault.add(s); app.say("Saved to your Luvs") } }
    val playing = live && preview.playing

    Box(Modifier.fillMaxSize().drawBehind { drawRect(Brush.verticalGradient(0f to glow.copy(alpha = .46f), .7f to glow.copy(alpha = .08f), 1f to Color.Transparent)) }
        .pointerInput(s.ref, live) { detectTapGestures(onDoubleTap = { love() }, onLongPress = { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); menu() }, onTap = { tap() }) }) {
        Column(Modifier.fillMaxSize().padding(top = edges.top + 108.dp, bottom = edges.bottom - 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp).semantics {
                contentDescription = "${s.name}, ${s.by}"; stateDescription = if (playing) "Preview playing" else "Preview paused"
                onClick(if (playing) "Pause preview" else "Play preview") { tap(); true }
                customActions = listOf(CustomAccessibilityAction("Next song") { go(1) }, CustomAccessibilityAction("Previous song") { go(-1) }, CustomAccessibilityAction("Like") { love(); true }, CustomAccessibilityAction("More") { menu(); true })
            }, Alignment.Center) {
                val size = min(min(maxWidth, maxHeight), 420.dp)
                Cover(s.art(500), size, corner = 16.dp)
                if (live && !preview.playing && !preview.failed) Box(Modifier.size(72.dp).clip(CircleShape).background(Ink.ground.copy(alpha = .6f)), Alignment.Center) { Icon(Glyph.play, 30.dp, fill = true) }
                Burst(taps)
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Title(s.name, style = type(22, androidx.compose.ui.text.font.FontWeight.Bold))
                Say(if (live && preview.failed) "This preview didn’t play" else if (live && preview.buffering) "Loading" else s.by, type(15, color = Ink.soft))
                if (live && preview.failed) Pill("Try again", Modifier.padding(top = 8.dp)) { app.player.pause(); preview.resume() }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 32.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Heart(liked) { like() }
                IconKey(bookmark, if (saved) "Remove ${s.name} from saved Luvs" else "Save ${s.name} to your Luvs", fill = saved, state = if (saved) "Saved" else "Not saved") { keep() }
                IconKey(Glyph.plus, "Add ${s.name} to a playlist") { nav.show(Sheet.SaveTo(listOf(s))) }
                IconKey(Glyph.more, "More for ${s.name}") { menu() }
            }
            Pill("Full song", main = true, icon = Glyph.play) {
                permit(Manifest.permission.POST_NOTIFICATIONS) {}
                feed.heard(s, Signal.FullPlay); preview.pause()
                app.player.play(feed.lane?.songs ?: listOf(s), at, "Luvs"); nav.deck(Deck.Player)
            }
            Progress(preview, live)
        }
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
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) { Box(Modifier.size(min(min(maxWidth, maxHeight), 420.dp)).clip(RoundedCornerShape(16.dp)).background(Ink.raised)) }
        Box(Modifier.width(180.dp).height(16.dp).clip(RoundedCornerShape(4.dp)).background(Ink.raised))
        Box(Modifier.width(110.dp).height(12.dp).clip(RoundedCornerShape(4.dp)).background(Ink.raised))
        Box(Modifier.width(140.dp).height(Gap.touch).clip(CircleShape).background(Ink.raised))
    }
}
