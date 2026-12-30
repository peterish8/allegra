package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Stream, Search, Library and More. The page runs behind it and fades to black, so it reads as part of the page. Luvs is a place
 * of its own reached from More; while it is open the bar keeps the place the listener came from.
 */
@Composable fun Bar(foot: Dp) {
    val app = LocalApp.current; val nav = app.nav; val more = nav.sheet == Sheet.Create; var tapped by remember { mutableLongStateOf(0L) }
    Column(Modifier.fillMaxSize(), Arrangement.Bottom) {
        Box(Modifier.fillMaxWidth().height(foot + Gap.nav + 96.dp).background(Brush.verticalGradient(0f to Color.Transparent, .25f to Color(0x33000000), .5f to Color(0xB3000000), .64f to Color(0xEB000000), .8f to Color(0xFA000000), 1f to Color.Black)), Alignment.BottomCenter) {
            Row(Modifier.padding(bottom = foot).widthIn(max = 520.dp).fillMaxWidth().height(Gap.nav).selectableGroup(), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                for (t in Tab.bar) {
                    val on = nav.lit == t && !more
                    // Holding Library opens the playlist chosen in Settings. With none chosen, a hold is an ordinary press.
                    val held = if (t != Tab.Library || app.settings.holdPlaylist.isEmpty()) null else app.library.playlists?.firstOrNull { it.id == app.settings.holdPlaylist }
                    Place(t.label, on, Modifier.weight(1f).semantics { selected = on }.press(t.label, role = Role.Tab, give = .92f, hold = held?.let { p -> { nav.open(Tab.Library); nav.push(Place(Kind.Playlist, p.id, p.name)) } }, holdName = held?.let { "Open ${it.name}" }) {
                        val now = android.os.SystemClock.uptimeMillis(); val twice = now - tapped < 320; tapped = now
                        // Twice on Stream goes straight to searching.
                        if (twice && t == Tab.Stream) { nav.open(Tab.Search); app.search.activate() } else if (nav.open(t)) app.toTop()
                    }) { when (t) { Tab.Stream -> if (on) Ion.radio else Ion.radioLine; Tab.Search -> if (on) Ion.search else Ion.searchLine; else -> if (on) Ion.library else Ion.libraryLine } }
                }
                Box(Modifier.weight(1f).height(Gap.nav).semantics { contentDescription = if (more) "Close more" else "More" }.press(if (more) "Close more" else "More", give = .92f) { nav.show(if (more) null else Sheet.Create) }, Alignment.Center) {
                    // The dots become the way to close what they opened.
                    val k = remember { Animatable(0f) }; val moves = LocalMoves.current; LaunchedEffect(more) { k.animateTo(if (more) 1f else 0f, moves.settle()) }
                    Place("More", false, Modifier.graphicsLayer { alpha = 1 - k.value }) { Ion.dots }
                    Box(Modifier.size(40.dp).graphicsLayer { alpha = k.value.coerceIn(0f, 1f); scaleX = .6f + .4f * k.value; scaleY = scaleX; rotationZ = -90f * (1 - k.value) }.clip(CircleShape).background(Ink.text), Alignment.Center) { Solid(Ion.close, 24.dp, Ink.ground) }
                }
            }
        }
    }
}
@Composable private fun Place(label: String, on: Boolean, modifier: Modifier, icon: () -> Path) = Column(modifier.height(Gap.nav), Arrangement.Center, Alignment.CenterHorizontally) {
    val c = if (on) Ink.text else Ink.soft; Box(Modifier.size(56.dp, 28.dp), Alignment.Center) { Solid(icon(), 24.dp, c) }; Say(label, type(12, if (on) FontWeight.SemiBold else FontWeight.Normal, c, 16f), Modifier.padding(top = 2.dp)) }

/** What More opens: a card resting on the bar. The bar stays, and the mini player steps aside for it. */
@Composable fun MoreCard(foot: Dp) {
    val nav = LocalApp.current.nav; val open = nav.sheet == Sheet.Create; val k = remember { Animatable(0f) }; val moves = LocalMoves.current; LaunchedEffect(open) { k.animateTo(if (open) 1f else 0f, moves.open()) }
    if (!open && k.value == 0f) return
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = .62f * k.value.coerceIn(0f, 1f)) }.pointerInput(Unit) { detectTapGestures { nav.show(null) } }, Alignment.BottomCenter) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = foot + Gap.nav + 12.dp).widthIn(max = 496.dp).fillMaxWidth().graphicsLayer { val s = .92f + .08f * k.value; scaleX = s; scaleY = s; alpha = k.value.coerceIn(0f, 1f); translationY = (1 - k.value) * 60.dp.toPx(); transformOrigin = TransformOrigin(.88f, 1f) }
            .clip(RoundedCornerShape(16.dp)).background(Ink.raised).pointerInput(Unit) { detectTapGestures { } }.semantics { paneTitle = "More" }.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
            Title("More", Modifier.padding(horizontal = 16.dp, vertical = 8.dp), type(19, FontWeight.Bold, line = 25f))
            Entry(Ion.trophy, "Music World Cup", "Pick a winner, one matchup at a time") { nav.push(Place(Kind.WorldCup)) }
            Entry(Ion.heartLine, "Luvs", "Swipe through songs picked for your taste") { nav.open(Tab.Luvs) }
            Entry(Ion.notes, "Playlist", "Make a playlist of your songs") { nav.show(Sheet.NewPlaylist()) }
            Entry(Ion.merge, "Blend", "Mix your taste with a friend’s") { nav.push(Place(Kind.Blends)) }
            Entry(Ion.people, "LuvLink", "Listen together in sync") { nav.push(Place(Kind.LuvLink)) }
        }
    }
}
@Composable private fun Entry(icon: Path, title: String, under: String, run: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).press(title, RoundedCornerShape(12.dp), give = .985f, run = run).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(Ink.control), Alignment.Center) { Solid(icon, 20.dp) }; Column(Modifier.weight(1f)) { Say(title, type(15, FontWeight.SemiBold, line = 20f)); Say(under, Type.meta, lines = 2) } }

/** Who is listening, at the top left of Stream, Search and Library. A dot says there is a newer LuvLyrics. */
@Composable fun Me(modifier: Modifier = Modifier) { val app = LocalApp.current; val a = app.account; val first = if (a.signedIn) a.name?.trim()?.firstOrNull()?.uppercase() else null; // Looked at only once the app has settled: it costs a launch more than a dot is worth.
    val news by androidx.compose.runtime.produceState(false, app.started) { if (app.started) { kotlinx.coroutines.delay(2_500); androidx.compose.runtime.snapshotFlow { app.updates.waiting }.collect { value = it } } }
    Box(modifier.size(Gap.touch).semantics { contentDescription = if (news) "You, with an update waiting" else "You" }.press("You and settings", CircleShape, give = .92f) { app.nav.show(Sheet.Me) }, Alignment.Center) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(Ink.control), Alignment.Center) { if (first != null) Say(first, type(14, FontWeight.SemiBold)) else Icon(Glyph.person, 18.dp) }
        if (news) Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(10.dp).clip(CircleShape).background(Ink.text).border(2.dp, Ink.ground, CircleShape)) } }

/** The menu under that picture. It grows out of it and goes back into it. */
@Composable fun MeCard() {
    val app = LocalApp.current; val nav = app.nav; val open = nav.sheet == Sheet.Me; val k = remember { Animatable(0f) }; val moves = LocalMoves.current; LaunchedEffect(open) { k.animateTo(if (open) 1f else 0f, moves.open()) }
    if (!open && k.value == 0f) return
    val a = app.account
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = .55f * k.value.coerceIn(0f, 1f)) }.pointerInput(Unit) { detectTapGestures { nav.show(null) } }) {
        Column(Modifier.padding(start = 12.dp, end = 12.dp, top = LocalEdges.current.top + 60.dp).widthIn(max = 340.dp).fillMaxWidth().graphicsLayer { val s = .4f + .6f * k.value; scaleX = s; scaleY = s; alpha = (k.value * 1.6f).coerceIn(0f, 1f); transformOrigin = TransformOrigin(.05f, 0f) }
            .clip(RoundedCornerShape(16.dp)).background(Ink.raised).pointerInput(Unit) { detectTapGestures { } }.semantics { paneTitle = "You" }.verticalScroll(rememberScrollState()).padding(vertical = 8.dp)) {
            Way(Glyph.person, if (a.signedIn) a.name ?: "You" else "Sign in", if (a.signedIn) "Your account and sync" else "Keep your likes and playlists everywhere") { if (a.signedIn) nav.push(Place(Kind.Profile)) else { nav.show(null); app.signIn() } }
            Say("Listening", type(12, FontWeight.SemiBold, Ink.faint), Modifier.padding(start = 16.dp, top = 10.dp, bottom = 2.dp))
            Way(Ion.stats, "Listening stats", "Your top songs, artists and habits", true) { nav.push(Place(Kind.Stats)) }
            Way(Ion.download, "Downloads", "Songs saved on this phone for offline", true) { nav.push(Place(Kind.Downloads)) }
            Way(Glyph.library, "Import from Spotify", "Bring your playlists and likes here") { nav.push(Place(Kind.Import)) }
            Way(Glyph.scan, "Scan a code", "Open a song or playlist someone shared") { nav.push(Place(Kind.Scan)) }
            Say("App", type(12, FontWeight.SemiBold, Ink.faint), Modifier.padding(start = 16.dp, top = 10.dp, bottom = 2.dp))
            Way(Ion.settings, "Settings and privacy", "Playback, lyrics, look and what is saved", true) { nav.push(Place(Kind.Settings)) }
            Way(Ion.info, "About LuvLyrics", if (app.updates.waiting) "An update is ready" else "Version, updates and credits", true) { nav.push(Place(Kind.About)) }
        }
    }
}
@Composable private fun Way(icon: Path, title: String, under: String, solid: Boolean = false, run: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).press(title, RoundedCornerShape(12.dp), give = .985f, run = run).padding(horizontal = 16.dp, vertical = 7.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    if (solid) Solid(icon, 21.dp) else Icon(icon, 21.dp); Column(Modifier.weight(1f)) { Say(title, type(15, FontWeight.SemiBold, line = 20f)); Say(under, Type.meta, lines = 2) } }

/** A round glass button of the header, 40 inside a finger's 48. */
@Composable fun HeadKey(icon: Path, name: String, on: Boolean = false, run: () -> Unit) = Box(Modifier.size(Gap.touch).semantics { contentDescription = name }.press(name, CircleShape, give = .92f, run = run), Alignment.Center) {
    Box(Modifier.size(40.dp).clip(CircleShape).background(if (on) Ink.text else Color.White.copy(alpha = .08f)).border(1.dp, Color.White.copy(alpha = .10f), CircleShape), Alignment.Center) { Solid(icon, 20.dp, if (on) Ink.ground else Ink.text) } }
