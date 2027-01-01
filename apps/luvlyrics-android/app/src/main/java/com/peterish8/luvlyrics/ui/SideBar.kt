package com.peterish8.luvlyrics.ui

import com.peterish8.luvlyrics.core.countOf
import androidx.compose.ui.semantics.heading
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.BuildConfig
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The listener's own side of the app. It comes in from the left edge, follows the finger back out, and is thrown at the finger's speed. */
@Composable fun SideBar() {
    val app = LocalApp.current; val nav = app.nav; val moves = LocalMoves.current; val run = rememberCoroutineScope(); val open = nav.sheet == Sheet.Me; val k = remember { Animatable(0f) }
    // Built once the app is quiet, so the first opening is as smooth as the tenth.
    val warm by produceState(false) { delay(2_000); value = true }
    LaunchedEffect(open) { k.animateTo(if (open) 1f else 0f, moves.open()) }
    val light = LocalLight.current; val top = LocalEdges.current.top; val shown = open || k.value > 0f; if (!shown && !warm) return
    val wide = minOf(340.dp, (LocalConfiguration.current.screenWidthDp * .84f).dp); val px = with(LocalDensity.current) { wide.toPx() }
    val drag = rememberDraggableState { by -> run.follow { k.snapTo((k.value + by / px).coerceIn(0f, 1f)) } }
    Box(Modifier.fillMaxSize().layout { m, c -> val it = m.measure(c); layout(it.width, it.height) { if (shown) it.place(0, 0) } }
        .draggable(drag, Orientation.Horizontal, onDragStopped = { v -> if (v < -800 || (v < 800 && k.value < .5f)) { nav.show(null); launch { k.animateTo(0f, moves.open(), v / px) } } else launch { k.animateTo(1f, moves.open(), v / px) } })) {
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = .62f * k.value.coerceIn(0f, 1f)) }.semantics { contentDescription = "Close" }.pointerInput(Unit) { detectTapGestures { nav.show(null) } })
        Column(Modifier.width(wide).fillMaxHeight().graphicsLayer { translationX = (k.value * (1 - .3f * nav.backing) - 1) * px }.background(Color.Black).drawBehind { headerGlow(light.now, 0f, top.toPx(), light.power) }.drawBehind { val x = size.width - .5.dp.toPx(); drawLine(Color.White.copy(alpha = .10f), Offset(x, 0f), Offset(x, size.height), 1.dp.toPx()) }
            .pointerInput(Unit) { detectTapGestures { } }.semantics { paneTitle = "You" }.padding(top = LocalEdges.current.top + 12.dp).navigationBarsPadding()) { Inside(open) }
    }
}

@Composable private fun androidx.compose.foundation.layout.ColumnScope.Inside(open: Boolean) { val app = LocalApp.current; val here = app.library.downloaded.size
    // This week's own number, looked up each time the bar opens. Nothing is said before there is something to say.
    val week by produceState(0, open) { if (open && app.started) value = app.library.plays(7).sumOf { it.heardSec }.toInt() / 60 }
    val nav = app.nav; val a = app.account
    Row(Modifier.fillMaxWidth().press(if (a.signedIn) "Your account" else "Sign in", RoundedCornerShape(Bend.card), give = .985f) { if (a.signedIn) nav.push(Place(Kind.Profile)) else { nav.show(null); app.signIn() } }.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        OwnFace(40.dp, awake = open)
        Column(Modifier.weight(1f)) { Say(if (a.signedIn) a.name ?: "Your account" else "Sign in", type(20, FontWeight.Bold), Modifier.semantics { heading() }); Say(if (a.signedIn) app.self?.let { "@${it.name}" } ?: "Your account and sync" else "Keep your likes and playlists everywhere", Type.meta, Modifier.padding(top = 2.dp), 4) } }
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).drawBehind { drawLine(Color.White.copy(alpha = .10f), Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) })
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Chapter("Your", "listening", 12.dp)
        SideWay(Glass.Stats, "Listening stats", if (week > 0) "${if (week >= 60) "${week / 60} h ${week % 60} min" else "$week min"} in the last seven days" else "Your top songs, artists and habits") { nav.push(Place(Kind.Stats)) }
        SideWay(Glass.Downloads, "Downloads", if (here > 0) "${countOf(here, "song")} on this phone" else "Songs saved on this phone for offline") { nav.push(Place(Kind.Downloads)) }
        SideWay(Glass.Import, "Import from Spotify", "Bring your playlists and likes here") { nav.push(Place(Kind.Import)) }

        if (open) Needs(com.peterish8.luvlyrics.social.Friends.ME)
        if (app.started && app.friends.there) SideWay(Glass.Friends, "Friends", "Moments, knocks and who is near") { nav.push(Place(Kind.Friends)) }
        SideWay(Glass.Scan, "Scan", "A code someone shared, or any cover to find its song") { nav.push(Place(Kind.Scan)) }
        Chapter("The", "app", 16.dp)
        DevicesWay { nav.show(Sheet.Devices) }
        SideWay(Glass.Settings, "Settings", "Playback, lyrics, look and what is saved") { nav.push(Place(Kind.Settings)) }
        SideWay(Glass.About, "About", "Who made it, help and credits") { nav.push(Place(Kind.About)) }
    }
    Say("LuvLyrics ${BuildConfig.VERSION_NAME}", type(12, color = Ink.faint), Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
}
@Composable internal fun SideWay(icon: Glass, title: String, under: String, run: () -> Unit) { val touch = remember { MutableInteractionSource() }
    Row(Modifier.fillMaxWidth().heightIn(min = 62.dp).press(title, RoundedCornerShape(Bend.card), give = .985f, feel = touch, run = run).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
    GlassIcon(icon, 36.dp, touch); Column(Modifier.weight(1f)) { Say(title, type(16, FontWeight.SemiBold, line = 21f), lines = 2); Say(under, Type.meta, lines = 4) }; Icon(Glyph.forward, 14.dp, Ink.faint) } }

/** The app's own mark, top right on Stream. It opens the updates, and a dot says there is a newer LuvLyrics. */
@Composable fun Logo(modifier: Modifier = Modifier) { val app = LocalApp.current
    // Looked at only once the app has settled: it costs a launch more than a dot is worth.
    val news by produceState(false, app.started) { if (app.started) { delay(2_500); androidx.compose.runtime.snapshotFlow { app.updates.waiting }.collect { value = it } } }
    val name = if (news) "App updates, a new version is ready" else "App updates"
    Box(modifier.size(Gap.touch).spot(MarkSpot).semantics { contentDescription = name }.press(name, CircleShape, give = .92f) { app.nav.show(Sheet.News) }, Alignment.Center) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Color.Black).border(1.dp, Color.White.copy(alpha = .18f), CircleShape), Alignment.Center) { AppMark(32.dp) }
        if (news) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(10.dp).clip(CircleShape).background(Ink.text).border(2.dp, Ink.ground, CircleShape)) } }
