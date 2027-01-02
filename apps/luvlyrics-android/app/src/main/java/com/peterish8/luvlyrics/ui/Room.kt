package com.peterish8.luvlyrics.ui

import kotlinx.coroutines.launch
import android.provider.Settings
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.peterish8.luvlyrics.App
import kotlinx.coroutines.CancellationException

val LocalApp = staticCompositionLocalOf<App> { error("no app") }
/** Asks Android for a permission, then says whether it was given. */
val LocalPermit = staticCompositionLocalOf<(String, (Boolean) -> Unit) -> Unit> { { _, _ -> } }
/** What a page keeps clear: the clock above, the mini player and the bar below. */
class Edges(val top: Dp, val bottom: Dp) { fun list(top: Dp = 0.dp) = PaddingValues(top = this.top + top, bottom = bottom) }
val LocalEdges = staticCompositionLocalOf { Edges(0.dp, 0.dp) }

/** How much room there is. A phone, held either way, is Compact and looks as it always has. */
enum class Span { Compact, Medium, Expanded }
/**
 * The one place that decides how the screen is laid out, by the window and never by the machine. [width] and [height] are in the
 * app's own dp, so a listener who made everything larger gets the layout that still fits.
 */
data class Space(val width: Dp, val height: Dp, val docked: Boolean = false) {
    // A phone on its side is wide but has no height for two of anything.
    val span = if (width < 600.dp || height < 480.dp) Span.Compact else if (width < 840.dp) Span.Medium else Span.Expanded
    val tablet get() = span != Span.Compact
    /** The four places stand at the left edge instead of along the bottom. */
    val rail get() = span == Span.Expanded
    /** The player has two halves: the song on the left, its words or what comes next on the right. */
    val split get() = rail && width > height
    val side get() = if (rail) 88.dp else 0.dp
    /** Wide enough for the player to stand beside the page instead of over its foot. */
    val docks get() = split && width >= 1000.dp && height >= 600.dp
    /** How wide the side player is where there is one, and what of the window it takes now. */
    val dock get() = (width * .28f).coerceIn(300.dp, 360.dp)
    val panel get() = if (docked && docks) dock else 0.dp
    /** How wide a page is, beside the rail and the side player where there are any. */
    val page get() = width - side - panel
    /** Room for a page to put two things next to each other. */
    val two get() = split && page >= 760.dp
    /** How tall the bar along the bottom is. */
    val bar get() = if (rail) 0.dp else Gap.nav
    /** The mini player's distance from the screen's two sides: on a tablet it keeps a hand's width in the middle of the page. */
    val miniEnd get() = if (tablet) ((page - 640.dp) / 2).coerceAtLeast(8.dp) else 8.dp
    val miniStart get() = side + miniEnd
}
val LocalSpace = staticCompositionLocalOf { Space(360.dp, 800.dp) }

private data class Shown(val tab: Tab, val place: Place?, val key: String)

/**
 * The whole app: one page, one bar, one player. Pages come and go behind the bar and the player, which never leave, so the
 * music and the way around stay where they are.
 */
@Composable fun Room(app: App, reveal: Boolean, permit: (String, (Boolean) -> Unit) -> Unit, ready: () -> Unit) {
    val context = LocalContext.current; val nav = app.nav
    val calm = remember { Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
    val still = calm || app.settings.lessMotion; val moves = remember(still) { Moves(still) }
    val view = androidx.compose.ui.platform.LocalView.current; val haptics = app.settings.haptics; val lit = app.settings.stayOn && nav.deck != Deck.Closed
    androidx.compose.runtime.SideEffect { view.isHapticFeedbackEnabled = haptics; view.keepScreenOn = lit }
    val own = androidx.compose.ui.platform.LocalDensity.current; val density = remember(own, app.settings.scale) { androidx.compose.ui.unit.Density(own.density * app.settings.scale, own.fontScale) }
    val safe = WindowInsets.statusBars.union(WindowInsets.displayCutout).asPaddingValues(); val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val hasSong = app.player.song != null
    // Every page reads this one. A new one each time would draw all of them anew at each change of tab, song or player.
    val window = androidx.compose.ui.platform.LocalConfiguration.current; val scale = app.settings.scale
    val docked = hasSong && app.settings.sidePlayer
    val space = remember(window.screenWidthDp, window.screenHeightDp, scale, docked) { val asIs = Space(window.screenWidthDp.dp, window.screenHeightDp.dp, docked); if (!asIs.tablet) asIs else Space(asIs.width / scale, asIs.height / scale, docked) }
    val top = safe.calculateTopPadding(); val bottom = foot + space.bar + (if (hasSong && space.panel == 0.dp) Gap.mini + 16.dp else 0.dp) + 16.dp; val edges = remember(top, bottom) { Edges(top, bottom) }
    // The first real frame is on the glass: only now does the rest of the app start.
    val clock = androidx.compose.runtime.rememberCoroutineScope(); androidx.compose.runtime.SideEffect { app.uiClock = clock.coroutineContext.minusKey(kotlinx.coroutines.Job) }
    LaunchedEffect(Unit) { withFrameNanos { }; withFrameNanos { }; ready() }

    // One light for every page. It starts from the colours the last launch ended with, so the first frame is already in them.
    val light = remember { RoomLight(app.settings.light) }; val playing = app.player.playing
    LaunchedEffect(playing, app.player.night) { light.rest(playing, still, app.player.night) }
    // Nothing is on: the room keeps the colours of what was on last. With a song, the player turns the light as its cover lands.
    if (app.started && !hasSong) (app.library.recent.firstOrNull() ?: app.discover.forYou.firstOrNull())?.let { s -> LaunchedEffect(s.ref) { Glow.seek(context, s.art(150))?.let { light.turn(it, still) } } }
    CompositionLocalProvider(LocalApp provides app, LocalMoves provides moves, LocalLight provides light, LocalEdges provides edges, LocalSpace provides space, LocalPermit provides permit, androidx.compose.ui.platform.LocalDensity provides density) {
        val lean = remember { Animatable(0f) }
        // Back follows the finger, and lets go of nothing until it is really meant.
        PredictiveBackHandler(nav.canGoBack) { swipe ->
            fun rest() { if (nav.backing > 0f) clock.launch { Animatable(nav.backing).animateTo(0f, moves.open()) { nav.backing = value } } }
            try { swipe.collect { if (still) return@collect; if (nav.sheet != null) nav.backing = it.progress else if (nav.deck == Deck.Closed) lean.snapTo(it.progress) }; nav.back(); rest(); lean.snapTo(0f) } catch (e: CancellationException) { rest(); clock.launch { lean.animateTo(0f, moves.settle()) }; throw e }
        }
        Box(Modifier.fillMaxSize().background(Ink.ground).opening(reveal && !still)) {
            val behind = rememberBehind()
            Box(Modifier.fillMaxSize().seenThrough(behind)) {
            val keep = rememberSaveableStateHolder()
            // How far the player is open. The page rides on top of it: it is pushed up and out as the player rises, and comes down with it.
            val rise = remember { Animatable(if (nav.deck == Deck.Closed) 0f else 1f) }
            Box(Modifier.fillMaxSize().pushed(rise, foot, space.bar, still, space.panel > 0.dp).padding(start = space.side, end = space.panel)) {
            // A page under the player or a sheet is not read out and cannot be stepped into.
            @OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class) androidx.compose.animation.SharedTransitionLayout(Modifier.fillMaxSize().then(if (nav.deck == Deck.Closed && nav.sheet == null) Modifier else Modifier.clearAndSetSemantics { })) { val floor = this
            Box(Modifier.fillMaxSize()) { KeptPages(floor, keep, still) { lean.value } }
            // Luvs and everything deeper come and go over them.
            AnimatedContent(Shown(nav.tab, nav.top, if (nav.top == null && nav.tab in KEPT) "" else nav.key), Modifier.fillMaxSize().graphicsLayer { val k = lean.value; translationX = k * 40.dp.toPx(); alpha = 1 - k * .35f }, contentKey = { it.key }, label = "page",
                transitionSpec = {
                    val d = nav.direction
                    // When a picture carries the change, the pages only cross over under it.
                    if (still || d == 0 || (if (d > 0) targetState else initialState).place?.key in nav.lifted) ContentTransform(fadeIn(moves.fade()), fadeOut(moves.fade()), sizeTransform = null)
                    // Deeper comes in from the right over the page it came from; back uncovers that page again.
                    else ContentTransform(fadeIn(moves.fade()) + slideInHorizontally(moves.open()) { it / 6 * d }, fadeOut(moves.fade()) + slideOutHorizontally(moves.open()) { -it / 10 * d }, targetContentZIndex = d.toFloat(), sizeTransform = null)
                }) { shown ->
                if (shown.key.isNotEmpty()) CompositionLocalProvider(LocalFloor provides floor, LocalLeaf provides this) { Safe(keep, shown.tab, shown.place, shown.key) }
            } }
            LaunchedEffect(nav.key) { if (app.trouble.page != nav.key) app.trouble.over() }
            // Whatever scrolls up fades before it reaches the clock.
            // A page with its own picture up there does this itself.
            if (nav.top?.kind !in Pictured) Box(Modifier.fillMaxWidth().height(LocalEdges.current.top + 12.dp).background(Brush.verticalGradient(0f to Color.Black.copy(alpha = .94f), .6f to Color.Black.copy(alpha = .7f), 1f to Color.Transparent)))
            }
            MoreCard(foot)
            // What lies under a sheet, the side bar, a card or the open player is not read out either. The menu stays while More rests on it.
            fun quiet(yes: Boolean) = if (yes) Modifier.fillMaxSize().clearAndSetSemantics { } else Modifier.fillMaxSize()
            Box(quiet((nav.sheet != null && nav.sheet != Sheet.Create) || nav.deck != Deck.Closed)) { Bar(foot) }
            Box(quiet(nav.sheet != null)) { PlayerSheet(foot, rise) }
            NewsCard()
            SideBar()
            if (app.started) EchoRequest()
            if (app.started) InviteCard()
            SheetHost()
            }
            if (app.started) { PalHost(behind); FriendsOverlay(behind) }
            Notes(foot, behind)
            Overhead(foot)
        }
    }
}

/**
 * The opening: the finished screen settles from a hair larger while one soft band of light crosses it. It plays over the real
 * page, which already answers touches, and lasts about a fifth of a second.
 */
@Composable private fun Modifier.opening(on: Boolean): Modifier {
    val p = remember { Animatable(if (on) 0f else 1f) }
    LaunchedEffect(Unit) { if (on) p.animateTo(1f, androidx.compose.animation.core.tween(220, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
    return if (!on) this else graphicsLayer { val s = 1f + .02f * (1 - p.value); scaleX = s; scaleY = s }.drawWithContent {
        drawContent(); val k = p.value; if (k >= 1f) return@drawWithContent
        val at = size.width * (-.6f + 2.2f * k); val wide = size.width * .55f
        drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = .10f * (1 - k)), Color.Transparent), Offset(at - wide, 0f), Offset(at + wide, size.height * .35f)))
    }
}

/** The tabs whose first page stays once it has been opened. Luvs is not one: it plays, so it must be gone when it is left. */
private val KEPT = listOf(Tab.Stream, Tab.Search, Tab.Library)

/**
 * The first page of each tab, kept as it was. Building one takes several frames' time, so a tab that is opened again is only shown
 * again. One that is out of sight is not drawn, touched or read out, and [LocalAwake] tells it to rest.
 */
@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
@Composable private fun KeptPages(floor: androidx.compose.animation.SharedTransitionScope, keep: androidx.compose.runtime.saveable.SaveableStateHolder, still: Boolean, lean: () -> Float) { val app = LocalApp.current; val nav = app.nav; val moves = LocalMoves.current
    androidx.compose.runtime.key(nav.era) { val opened = remember { androidx.compose.runtime.mutableStateListOf<Tab>() }
        // The ones not opened yet are built while nothing moves, so the first touch on their tab finds them ready.
        LaunchedEffect(app.started) { if (!app.started) return@LaunchedEffect; for (t in KEPT) { if (t in opened) continue; do kotlinx.coroutines.delay(900) while (nav.moving || nav.deck != Deck.Closed || nav.sheet != null || nav.tab == Tab.Luvs); if (t !in opened) opened += t } }
        for (t in KEPT) { val on = nav.tab == t && nav.top == null; if (on || t in opened) androidx.compose.runtime.key(t) {
            LaunchedEffect(on) { if (on && t !in opened) opened += t }
            // A page that something slides over moves aside a little, and comes back when that leaves.
            val aside = remember(on) { if (!on && !still && nav.direction > 0 && nav.top?.key !in nav.lifted) 1f else 0f }
            val change = androidx.compose.animation.core.updateTransition(on, "tab"); val show = change.animateFloat({ moves.fade() }, "show") { if (it) 1f else 0f }; val off = change.animateFloat({ moves.open() }, "aside") { if (it) 0f else aside }
            val awake = remember { mutableStateOf(on) }; androidx.compose.runtime.SideEffect { awake.value = on }
            // Asleep it lies beside the screen and unseen, so what was drawn of it is still there when it comes back.
            Box(Modifier.fillMaxSize().zIndex(if (on) 1f else 0f).then(if (on) Modifier else Modifier.clearAndSetSemantics { }).focusProperties { onEnter = { if (!awake.value) cancelFocusChange() } }.focusGroup()
                .graphicsLayer { val k = lean(); val a = show.value; alpha = a * (1 - k * .35f); translationX = if (a <= 0f && !awake.value) size.width * 4 else k * 40.dp.toPx() - off.value * size.width / 10 }) {
                CompositionLocalProvider(LocalFloor provides floor, LocalAwake provides awake) { Safe(keep, t, null, "${t.name}/root") } } } } }
}

/** A page with what it remembered. One that broke waits here until it is asked for again, and starts with nothing of what it held when it did. */
@Composable private fun Safe(keep: androidx.compose.runtime.saveable.SaveableStateHolder, tab: Tab, place: Place?, key: String) { val app = LocalApp.current
    val widest = widest(place, LocalSpace.current)
    // A page that stands in the middle can be scrolled from the empty sides too.
    val sides = if (widest == Dp.Unspecified) Modifier else Modifier.scrollable(app.nav.list(key), androidx.compose.foundation.gestures.Orientation.Vertical, reverseDirection = true)
    keep.SaveableStateProvider(key) { Box(Modifier.fillMaxSize().background(Ink.ground).then(sides), Alignment.TopCenter) { Box(Modifier.widthIn(max = widest).fillMaxSize()) {
        var hurt by remember { mutableStateOf(app.trouble.page == key) }
        if (hurt) TroublePage { keep.removeState(key); app.trouble.over(); hurt = false } else Page(tab, place, key) } } } }

/** How wide a page grows on a tablet before it stands centred instead: a line that is read, or a row that is touched, can be too long. */
private fun widest(place: Place?, space: Space): Dp = if (!space.tablet) Dp.Unspecified else when (place?.kind) {
    null -> Dp.Unspecified
    // These use the whole width: more covers across, or two columns of their own.
    Kind.Records, Kind.Scan, Kind.Releases, Kind.WorldCup -> Dp.Unspecified
    Kind.Album, Kind.Playlist, Kind.Liked, Kind.Mix, Kind.QuickPicks, Kind.Hidden, Kind.SharedPlaylist, Kind.Artist -> if (space.split) Dp.Unspecified else 840.dp
    Kind.Downloads, Kind.Phone, Kind.LyricsEditor, Kind.Stats, Kind.StatsTop -> 960.dp
    else -> 720.dp
}

@Composable private fun Page(tab: Tab, place: Place?, key: String) {
    if (place != null) return PlacePage(place, key)
    when (tab) { Tab.Stream -> StreamPage(key); Tab.Search -> SearchPage(key); Tab.Luvs -> LuvsPage(); Tab.Library -> LibraryPage(key) }
}

/**
 * The page as a card lying on the player: its lower corners round off and its edge stays on the player's while that pushes it up.
 * Down again it is a page like any other, with no layer of its own: one that stayed behind with its clip taken off kept the page
 * black on a phone until something else drew it anew.
 */
@Composable private fun Modifier.pushed(rise: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>, foot: Dp, bar: Dp, still: Boolean, beside: Boolean): Modifier {
    val card = remember(foot, bar) { Pushed(foot, bar) { rise.value } }; val up by remember { androidx.compose.runtime.derivedStateOf { rise.value > .001f } }
    return if (still || !up) this
    // A player that stands beside the page grows over it from the side, and the page sinks back a little under it.
    else if (beside) graphicsLayer { val k = rise.value.coerceIn(0f, 1f); scaleX = 1 - .05f * k; scaleY = scaleX; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, .5f); alpha = 1 - .6f * k }
    else graphicsLayer { val k = rise.value; translationY = -card.way(size, this) * k; alpha = 1 - .45f * k.coerceIn(0f, 1f); shape = Grown(card); clip = true }
}
/** All four corners are the same and the upper two lie above the screen: every Android cuts that shape by itself, without a path. */
internal class Pushed(private val foot: Dp, private val bar: Dp = Gap.nav, private val rise: () -> Float) : androidx.compose.ui.graphics.Shape {
    fun way(size: androidx.compose.ui.geometry.Size, d: androidx.compose.ui.unit.Density) = with(d) { size.height - (foot + bar + 8.dp).toPx() - Gap.mini.toPx() }
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection, density: androidx.compose.ui.unit.Density): androidx.compose.ui.graphics.Outline { val k = (rise() * 9).coerceIn(0f, 1f); val r = with(density) { 36.dp.toPx() } * k
        return androidx.compose.ui.graphics.Outline.Rounded(androidx.compose.ui.geometry.RoundRect(0f, -r, size.width, size.height + (way(size, density) - with(density) { 10.dp.toPx() } - size.height) * k, androidx.compose.ui.geometry.CornerRadius(r))) }
}

/** Pages that open with their own picture under the clock. */
private val Pictured = setOf(Kind.Artist, Kind.Album, Kind.Releases, Kind.Playlist, Kind.Liked, Kind.Mix, Kind.QuickPicks, Kind.Hidden, Kind.SharedPlaylist, Kind.Records)
