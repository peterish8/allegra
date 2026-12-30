package com.peterish8.luvlyrics.ui

import android.provider.Settings
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import kotlinx.coroutines.CancellationException

val LocalApp = staticCompositionLocalOf<App> { error("no app") }
/** Asks Android for a permission, then says whether it was given. */
val LocalPermit = staticCompositionLocalOf<(String, (Boolean) -> Unit) -> Unit> { { _, _ -> } }
/** What a page keeps clear: the clock above, the mini player and the bar below. */
class Edges(val top: Dp, val bottom: Dp) { fun list(top: Dp = 0.dp) = PaddingValues(top = this.top + top, bottom = bottom) }
val LocalEdges = staticCompositionLocalOf { Edges(0.dp, 0.dp) }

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
    val edges = Edges(safe.calculateTopPadding(), foot + Gap.nav + (if (hasSong) Gap.mini + 8.dp else 0.dp) + 16.dp)
    // The first real frame is on the glass: only now does the rest of the app start.
    val clock = androidx.compose.runtime.rememberCoroutineScope(); androidx.compose.runtime.SideEffect { app.uiClock = clock.coroutineContext.minusKey(kotlinx.coroutines.Job) }
    LaunchedEffect(Unit) { withFrameNanos { }; withFrameNanos { }; ready() }

    CompositionLocalProvider(LocalApp provides app, LocalMoves provides moves, LocalEdges provides edges, LocalPermit provides permit, androidx.compose.ui.platform.LocalDensity provides density) {
        val lean = remember { Animatable(0f) }
        // Back follows the finger, and lets go of nothing until it is really meant.
        PredictiveBackHandler(nav.canGoBack) { swipe ->
            try { swipe.collect { if (nav.sheet == null && nav.deck == Deck.Closed && !still) lean.snapTo(it.progress) }; nav.back(); lean.snapTo(0f) } catch (e: CancellationException) { lean.animateTo(0f, moves.settle()); throw e }
        }
        Box(Modifier.fillMaxSize().background(Ink.ground).opening(reveal && !still)) {
            val keep = rememberSaveableStateHolder()
            AnimatedContent(Shown(nav.tab, nav.top, nav.key), Modifier.fillMaxSize().graphicsLayer { val k = lean.value; translationX = k * 40.dp.toPx(); alpha = 1 - k * .35f }, contentKey = { it.key }, label = "page",
                transitionSpec = {
                    val d = nav.direction
                    if (still || d == 0) ContentTransform(fadeIn(moves.fade()), fadeOut(moves.fade()), sizeTransform = null)
                    // Deeper comes in from the right over the page it came from; back uncovers that page again.
                    else ContentTransform(fadeIn(moves.fade()) + slideInHorizontally(moves.open()) { it / 6 * d }, fadeOut(moves.fade()) + slideOutHorizontally(moves.open()) { -it / 10 * d }, targetContentZIndex = d.toFloat(), sizeTransform = null)
                }) { shown ->
                keep.SaveableStateProvider(shown.key) { Box(Modifier.fillMaxSize().background(Ink.ground)) { Page(shown.tab, shown.place, shown.key) } }
            }
            Bar(foot)
            PlayerSheet(foot)
            if (app.started) EchoRequest()
            SheetHost()
            Notes(foot)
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

@Composable private fun Page(tab: Tab, place: Place?, key: String) {
    if (place != null) return PlacePage(place, key)
    when (tab) { Tab.Stream -> StreamPage(key); Tab.Search -> SearchPage(key); Tab.Luvs -> LuvsPage(); Tab.Library -> LibraryPage(key) }
}

/** The four places. The page runs behind it and fades to black, so it reads as part of the page and not a strip on top. */
@Composable private fun Bar(foot: Dp) {
    val app = LocalApp.current; val nav = app.nav
    Column(Modifier.fillMaxSize(), Arrangement.Bottom) {
        Box(Modifier.fillMaxWidth().height(foot + Gap.nav + 72.dp).background(Brush.verticalGradient(0f to Color.Transparent, .25f to Color(0x26000000), .55f to Color(0x8C000000), .8f to Color(0xD9000000), 1f to Color.Black)), Alignment.BottomCenter) {
            Row(Modifier.padding(bottom = foot).widthIn(max = 520.dp).fillMaxWidth().height(Gap.nav).selectableGroup(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                for (t in Tab.entries) {
                    val on = nav.tab == t; val icon = when (t) { Tab.Stream -> Glyph.stream; Tab.Search -> Glyph.search; Tab.Luvs -> Glyph.luvs; Tab.Library -> Glyph.library }
                    // Holding Library opens the playlist chosen in Settings. With none chosen, a hold is an ordinary press.
                    val held = if (t != Tab.Library || app.settings.holdPlaylist.isEmpty()) null else app.library.playlists?.firstOrNull { it.id == app.settings.holdPlaylist }
                    Column(Modifier.weight(1f).height(Gap.nav).semantics { selected = on }.press(t.label, role = Role.Tab, give = .92f, hold = held?.let { p -> { nav.open(Tab.Library); nav.push(Place(Kind.Playlist, p.id, p.name)) } }, holdName = held?.let { "Open ${it.name}" }) { if (nav.open(t)) app.toTop() }, Arrangement.Center, Alignment.CenterHorizontally) {
                        Icon(icon, 24.dp, if (on) Ink.text else Ink.faint); Say(t.label, Type.tiny.copy(color = if (on) Ink.text else Ink.faint), Modifier.padding(top = 3.dp))
                    }
                }
            }
        }
    }
}
