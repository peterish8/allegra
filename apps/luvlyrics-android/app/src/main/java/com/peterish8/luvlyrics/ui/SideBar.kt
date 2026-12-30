package com.peterish8.luvlyrics.ui

import com.peterish8.luvlyrics.core.countOf
import androidx.compose.foundation.layout.height
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import com.peterish8.luvlyrics.update.Updates
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberDraggableState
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.BuildConfig
import com.peterish8.luvlyrics.R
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
    val nav = app.nav; val a = app.account; val first = if (a.signedIn) a.name?.trim()?.firstOrNull()?.uppercase() else null
    Row(Modifier.fillMaxWidth().press(if (a.signedIn) "Your account" else "Sign in", RoundedCornerShape(Bend.card), give = .985f) { if (a.signedIn) nav.push(Place(Kind.Profile)) else { nav.show(null); app.signIn() } }.padding(horizontal = 16.dp, vertical = 12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(Color.White.copy(alpha = .08f)), Alignment.Center) { if (first != null) Say(first, type(22, FontWeight.SemiBold)) else Icon(Glyph.person, 26.dp, Ink.soft) }
        Column(Modifier.weight(1f)) { Say(if (a.signedIn) a.name ?: "Your account" else "Sign in", type(20, FontWeight.Bold), Modifier.semantics { heading() }); Say(if (a.signedIn) "Your account and sync" else "Keep your likes and playlists everywhere", Type.meta, Modifier.padding(top = 2.dp), 4) } }
    Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).drawBehind { drawLine(Color.White.copy(alpha = .10f), Offset.Zero, Offset(size.width, 0f), 1.dp.toPx()) })
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        Label("Listening")
        Way(Ion.stats, "Listening stats", if (week > 0) "${if (week >= 60) "${week / 60} h ${week % 60} min" else "$week min"} in the last seven days" else "Your top songs, artists and habits", true) { nav.push(Place(Kind.Stats)) }
        Way(Ion.download, "Downloads", if (here > 0) "${countOf(here, "song")} on this phone" else "Songs saved on this phone for offline", true) { nav.push(Place(Kind.Downloads)) }
        Way(Glyph.library, "Import from Spotify", "Bring your playlists and likes here") { nav.push(Place(Kind.Import)) }
        Way(Glyph.scan, "Scan a code", "Open a song or playlist someone shared") { nav.push(Place(Kind.Scan)) }
        Label("App")
        Way(Ion.devices, "Devices", if (app.connect.view.far) "Playing on another device" else "Play on another phone or computer", true) { nav.show(Sheet.Devices) }
        Way(Ion.settings, "Settings and privacy", "Playback, lyrics, look and what is saved", true) { nav.push(Place(Kind.Settings)) }
        Way(Ion.info, "About LuvLyrics", "Who made it, help and credits", true) { nav.push(Place(Kind.About)) }
    }
    Say("LuvLyrics ${BuildConfig.VERSION_NAME}", type(12, color = Ink.faint), Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
}
@Composable private fun Label(text: String) = Say(text, type(12, FontWeight.SemiBold, Ink.faint), Modifier.padding(start = 16.dp, top = 18.dp, bottom = 4.dp))
@Composable private fun Way(icon: Path, title: String, under: String, solid: Boolean = false, run: () -> Unit) = Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).press(title, RoundedCornerShape(Bend.card), give = .985f, run = run).padding(horizontal = 16.dp, vertical = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    if (solid) Solid(icon, 22.dp) else Icon(icon, 22.dp); Column(Modifier.weight(1f)) { Say(title, type(15, FontWeight.SemiBold, line = 20f), lines = 2); Say(under, Type.meta, lines = 4) }; Icon(Glyph.forward, 14.dp, Ink.faint) }

/** The app's own mark, top right on Stream. It opens the updates, and a dot says there is a newer LuvLyrics. */
@Composable fun Logo(modifier: Modifier = Modifier) { val app = LocalApp.current
    // Looked at only once the app has settled: it costs a launch more than a dot is worth.
    val news by produceState(false, app.started) { if (app.started) { delay(2_500); androidx.compose.runtime.snapshotFlow { app.updates.waiting }.collect { value = it } } }
    val name = if (news) "App updates, a new version is ready" else "App updates"
    Box(modifier.size(Gap.touch).semantics { contentDescription = name }.press(name, CircleShape, give = .92f) { app.nav.show(Sheet.News) }, Alignment.Center) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Color.Black).border(1.dp, Color.White.copy(alpha = .18f), CircleShape), Alignment.Center) { Image(painterResource(R.drawable.logo), null, Modifier.size(24.dp)) }
        if (news) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(10.dp).clip(CircleShape).background(Ink.text).border(2.dp, Ink.ground, CircleShape)) } }

/** What is new, hanging from the app's mark: the version, what it brought and the one button that comes next. Pulled up, it goes back where it came from. */
@OptIn(ExperimentalLayoutApi::class) @Composable fun NewsCard() { val app = LocalApp.current; val nav = app.nav; val moves = LocalMoves.current; val run = rememberCoroutineScope(); val open = nav.sheet == Sheet.News; val k = remember { Animatable(0f) }; val room = LocalLight.current; val far = with(LocalDensity.current) { 220.dp.toPx() }
    LaunchedEffect(open) { k.animateTo(if (open) 1f else 0f, moves.open()) }; if (!open && k.value <= 0f) return
    val drag = rememberDraggableState { by -> run.follow { k.snapTo((k.value + by / far * if (by > 0 && k.value >= 1f) .12f else 1f).coerceIn(0f, 1.06f)) } }; val u = app.updates; val r = u.latest; val newer = u.step != Updates.Step.Idle && u.step != Updates.Step.Checking
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = .62f * k.value.coerceIn(0f, 1f)) }.semantics { contentDescription = "Close" }.pointerInput(Unit) { detectTapGestures { nav.show(null) } }, Alignment.TopEnd) {
        Column(Modifier.padding(top = LocalEdges.current.top + 66.dp, start = 12.dp, end = 12.dp).widthIn(max = 420.dp).fillMaxWidth().graphicsLayer { val x = k.value * (1 - .12f * nav.backing); val s = if (moves.calm) 1f else .82f + .18f * x; scaleX = s; scaleY = s; alpha = (x * 1.5f).coerceIn(0f, 1f); translationY = (x - 1) * 40.dp.toPx(); transformOrigin = TransformOrigin(.93f, 0f) }
            .clip(RoundedCornerShape(Bend.sheet)).background(Ink.raised).drawBehind { val c = room.main; drawRect(Brush.radialGradient(listOf(c.copy(alpha = .26f), Color.Transparent), Offset(size.width * .93f, 0f), size.width * .8f)) }.rim(Bend.sheet).pointerInput(Unit) { detectTapGestures { } }.semantics { paneTitle = "App updates" }
            .draggable(drag, Orientation.Vertical, onDragStopped = { v -> if (v < -700 || (v < 700 && k.value < .72f)) { nav.show(null); launch { k.animateTo(0f, moves.open(), v / far) } } else launch { k.animateTo(1f, moves.open(), v / far) } }).verticalScroll(rememberScrollState(), enabled = LocalDensity.current.fontScale > 1.3f).padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 10.dp)) {
            Say(when { u.step == Updates.Step.Ready -> "Ready to install"; newer -> "There is a newer one"; r == null -> "LuvLyrics ${u.installed}"; else -> "You have the newest" }, type(24, FontWeight.Bold, line = 30f), Modifier.semantics { heading() }, 2)
            Say(if (newer && r != null) "LuvLyrics ${r.version}. This phone has ${u.installed}." else if (r == null) "Look whether there is a newer one." else "LuvLyrics ${u.installed}", Type.meta, Modifier.padding(top = 2.dp), 2)
            r?.notes?.firstOrNull()?.let { n -> Column(Modifier.padding(top = 18.dp), Arrangement.spacedBy(8.dp)) { Say("New in ${n.version}", type(13, FontWeight.SemiBold)); for (x in n.items.take(4)) Say(x, type(14, color = Ink.soft, line = 20f), lines = 3) } }
            if (u.step == Updates.Step.Loading) Box(Modifier.padding(top = 18.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(Color.White.copy(alpha = .14f)).drawBehind { drawRect(Ink.text, size = androidx.compose.ui.geometry.Size(size.width * u.progress.coerceIn(0f, 1f), size.height)) })
            if (u.say.isNotEmpty()) Say(u.say, Type.meta, Modifier.padding(top = 14.dp).semantics { liveRegion = LiveRegionMode.Polite }, 4)
            FlowRow(Modifier.padding(top = 20.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                when (u.step) { Updates.Step.Idle -> Pill("Check now", main = true, enabled = app.online) { u.check() }; Updates.Step.Checking -> Pill("Checking", main = true, enabled = false) { }; Updates.Step.Found -> Pill("Download", main = true, icon = Glyph.download, enabled = app.online) { u.download() }; Updates.Step.Loading -> Pill("Stop") { u.stop() }; Updates.Step.Ready -> Pill("Install", main = true) { u.install() } }
                Pill("All updates") { nav.push(Place(Kind.Updates)) } }
            Box(Modifier.fillMaxWidth().padding(top = 18.dp), Alignment.Center) { Box(Modifier.size(36.dp, 5.dp).clip(CircleShape).background(Color.White.copy(alpha = .3f))) }
        } }
}
