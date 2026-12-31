package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.countOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val DAY = 86_400_000L

/**
 * What More opens: tiles of different sizes resting on the bar, each with a small piece of what stands behind it. They come out of
 * the More button one just after another and go back into it. Everything drawn is what the phone already has; nothing is fetched.
 */
@Composable fun MoreCard(foot: androidx.compose.ui.unit.Dp) {
    val app = LocalApp.current; val nav = app.nav; val open = nav.sheet == Sheet.Create; val moves = LocalMoves.current
    val k = remember { Animatable(0f) }; val each = remember { List(7) { Animatable(0f) } }
    LaunchedEffect(open) { launch { k.animateTo(if (open) 1f else 0f, moves.open()) }
        each.forEachIndexed { i, a -> launch { if (!moves.calm) delay(if (open) i * 34L else (each.size - 1 - i) * 18L); a.animateTo(if (open) 1f else 0f, if (open) moves.release() else moves.settle()) } } }
    val gone by remember { derivedStateOf { k.value == 0f && each.all { it.value == 0f } } }
    if (!open && gone) return
    val large = LocalDensity.current.fontScale >= 1.3f
    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = .66f * k.value.coerceIn(0f, 1f)) }.pointerInput(Unit) { detectTapGestures { nav.show(null) } }, Alignment.BottomCenter) {
        BoxWithConstraints(Modifier.fillMaxSize(), Alignment.BottomCenter) {
            val screen = constraints.maxWidth.toFloat(); val tall = constraints.maxHeight.toFloat(); val d = LocalDensity.current
            // Where the More button is: the last of the four places, along the bar or down the rail. On a rail the card opens beside it.
            val space = LocalSpace.current; val rail = space.rail; val low = if (rail) Alignment.BottomStart else Alignment.BottomCenter
            val bar = with(d) { minOf(screen, 520.dp.toPx()) }; val more = with(d) { if (rail) Offset(space.side.toPx() / 2, tall / 2 + (Gap.nav + RailGap).toPx() * 1.5f) else Offset((screen - bar) / 2 + bar * .875f, tall - (foot + Gap.nav / 2).toPx()) }
            val spots = remember { Array(7) { Offset.Zero } }
            if (open) Needs(com.peterish8.luvlyrics.social.Friends.ME)
            fun out(i: Int) = Modifier.onPlaced { spots[i] = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f) }.graphicsLayer {
                val x = each[i].value; alpha = (x * 1.6f).coerceIn(0f, 1f)
                if (!moves.calm && spots[i] != Offset.Zero) { val away = 1 - x; translationX = (more.x - spots[i].x) * away; translationY = (more.y - spots[i].y) * away; val s = .2f + .8f * x; scaleX = s; scaleY = s } }
            Box(Modifier.fillMaxWidth().align(low).verticalScroll(rememberScrollState()).padding(start = 12.dp + space.side, end = 12.dp, top = LocalEdges.current.top + 8.dp, bottom = foot + space.bar + 12.dp), low) {
                Column(Modifier.widthIn(max = 496.dp).fillMaxWidth()
                    .drawBehind { val r = CornerRadius(Bend.sheet.toPx()); val a = k.value.coerceIn(0f, 1f); drawRoundRect(Ink.raised, cornerRadius = r, alpha = a); drawRoundRect(Color.White, cornerRadius = r, alpha = .09f * a, style = Stroke(1.dp.toPx())) }
                    .pointerInput(Unit) { detectTapGestures { } }.semantics { paneTitle = "More" }.padding(10.dp), Arrangement.spacedBy(8.dp)) {
                    Title("More", Modifier.padding(horizontal = 8.dp, vertical = 4.dp).graphicsLayer { alpha = k.value.coerceIn(0f, 1f) }, type(19, FontWeight.Bold, line = 25f))
                    val luvs: @Composable (Modifier) -> Unit = { m -> LuvsTile(app, large, m) { nav.open(Tab.Luvs) } }
                    val stats: @Composable (Modifier) -> Unit = { m -> StatsTile(app, open, large, m) { nav.push(Place(Kind.Stats)) } }
                    val list: @Composable (Modifier) -> Unit = { m -> ListTile(app, large, m) { nav.show(Sheet.NewPlaylist()) } }
                    val blend: @Composable (Modifier) -> Unit = { m -> BlendTile(app, open, large, m) { nav.push(Place(Kind.Blends)) } }
                    val link: @Composable (Modifier) -> Unit = { m -> LinkTile(app, large, m) { nav.push(Place(Kind.LuvLink)) } }
                    val cup: @Composable (Modifier) -> Unit = { m -> CupTile(app, open, large, m) { nav.push(Place(Kind.WorldCup)) } }
                    if (large) { luvs(out(0)); stats(out(1)); list(out(2)); blend(out(3)); link(out(4)); cup(out(5)) }
                    else {
                        Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) { luvs(Modifier.weight(1f).fillMaxHeight().then(out(0))); Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) { stats(out(1)); list(out(2)) } }
                        Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(8.dp)) { blend(Modifier.weight(1f).fillMaxHeight().then(out(3))); link(Modifier.weight(1f).fillMaxHeight().then(out(4))) }
                        cup(out(5))
                    }
                    if (app.friends.there) Tile("Friends", "Moments, knocks and who is near", true, out(6), { nav.push(Place(Kind.Friends)) }) { Icon(Glyph.person, 28.dp) }
                }
            }
        }
    }
}

/** One tile: a picture and two short lines. With large text the picture stands beside the words, one tile to a row. */
@Composable private fun Tile(title: String, under: String, large: Boolean, modifier: Modifier, run: () -> Unit, art: @Composable () -> Unit) {
    val look = modifier.fillMaxWidth().press(title, RoundedCornerShape(Bend.card), give = .96f, run = run).background(Ink.control).rim(Bend.card).padding(12.dp)
    val words: @Composable () -> Unit = { Column { Say(title, type(15, FontWeight.SemiBold, line = 20f), lines = 3); Say(under, Type.meta, lines = 4) } }
    if (large) Row(look, Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Box(Modifier.size(64.dp).clearAndSetSemantics { }, Alignment.Center) { art() }; Box(Modifier.weight(1f)) { words() } }
    // From the top, so the pictures of two tiles side by side stand level however many lines their words take.
    else Column(look, Arrangement.spacedBy(8.dp)) { Box(Modifier.height(40.dp).fillMaxWidth().clearAndSetSemantics { }, Alignment.CenterStart) { art() }; words() }
}

/** Luvs: the cover of the next preview, large. Before there is one, three covers picked for the listener, and without those a small stack of blank cards. */
@Composable private fun LuvsTile(app: App, large: Boolean, modifier: Modifier, run: () -> Unit) {
    val lane = app.luvs.lane; val next = lane?.let { it.songs.getOrNull(it.at + 1) ?: it.songs.getOrNull(it.at) }; val picked = if (next != null) emptyList() else app.discover.forYou.filter { it.artwork.isNotEmpty() }.distinctBy { it.artwork }.take(3)
    val title = "Luvs"; val under = next?.let { "Next: ${it.name}" } ?: "Songs picked for you"
    val art: @Composable (Modifier) -> Unit = { m -> if (next != null) BoxWithConstraints(m) { Cover(next.art(500), maxWidth, corner = 14.dp) }
        else if (picked.size == 3) BoxWithConstraints(m, Alignment.Center) { val w = maxWidth; for (i in 2 downTo 0) Cover(picked[i].art(500), w * .62f, Modifier.graphicsLayer { rotationZ = (i * 11 - 8).toFloat(); translationX = (i - 1) * w.toPx() * .13f; shadowElevation = 6.dp.toPx(); shape = RoundedCornerShape(12.dp) }, 12.dp) }
        else Box(m.drawBehind { val w = size.width * .5f; val h = size.height * .66f; val x = (size.width - w) / 2; val y = (size.height - h) / 2; val r = CornerRadius(10.dp.toPx())
            for (i in 2 downTo 0) { val o = i * size.width * .09f; drawRoundRect(Color.White.copy(alpha = .16f - i * .045f), Offset(x + o - size.width * .08f, y - o * .4f), androidx.compose.ui.geometry.Size(w, h), r) }
            val s = size.width * .26f; glyph(Glyph.heart, Offset(x - size.width * .08f + (w - s) / 2, y + (h - s) / 2), s, Ink.text) }) }
    if (large) Tile(title, under, true, modifier, run) { art(Modifier.size(64.dp)) }
    else Column(modifier.press(title, RoundedCornerShape(Bend.card), give = .96f, run = run).background(Ink.control).rim(Bend.card).padding(8.dp), Arrangement.SpaceBetween) {
        art(Modifier.fillMaxWidth().aspectRatio(1f).clearAndSetSemantics { })
        Column(Modifier.padding(start = 4.dp, top = 8.dp, bottom = 2.dp)) { Say(title, type(15, FontWeight.SemiBold, line = 20f)); Say(under, Type.meta) } }
}

/** Listening stats: the last seven days as a small curve. A quiet flat line until something has been heard. */
@Composable private fun StatsTile(app: App, open: Boolean, large: Boolean, modifier: Modifier, run: () -> Unit) {
    val days by produceState(FloatArray(7), open) { if (open && app.started) { val now = System.currentTimeMillis(); val v = FloatArray(7)
        for (p in app.library.plays(7)) v[6 - ((now - p.startedAt) / DAY).toInt().coerceIn(0, 6)] += (p.heardSec / 60).toFloat(); value = v } }
    val week = days.sum().toInt(); val line = LocalLight.current
    Tile("Listening stats", if (week <= 0) "Your top songs and artists" else "${if (week >= 60) "${week / 60} h ${week % 60} min" else "$week min"} this week", large, modifier, run) {
        Box(Modifier.fillMaxSize().drawBehind { val most = maxOf(days.max(), 1f); val pad = 4.dp.toPx(); val w = size.width - 2 * pad; val h = size.height - 2 * pad
            val at = List(7) { Offset(pad + w * it / 6, pad + h * (1 - days[it] / most * .92f)) }
            val path = Path().apply { moveTo(at[0].x, at[0].y); for (i in 1..6) { val m = (at[i - 1].x + at[i].x) / 2; cubicTo(m, at[i - 1].y, m, at[i].y, at[i].x, at[i].y) } }
            val c = if (week > 0) line.main else Ink.faint
            // Filled under, so an even week still reads as a week of listening and not as a stray line.
            if (week > 0) drawPath(Path().apply { addPath(path); lineTo(at[6].x, size.height); lineTo(at[0].x, size.height); close() }, c.copy(alpha = .14f))
            drawPath(path, c,style = Stroke(2.dp.toPx(), cap = StrokeCap.Round)); drawCircle(c, 3.dp.toPx(), at[6]) }) }
}

/** Playlist: the covers of the newest three, fanned like sleeves. */
@Composable private fun ListTile(app: App, large: Boolean, modifier: Modifier, run: () -> Unit) {
    val all = app.library.playlists.orEmpty(); val shown = all.take(3)
    Tile("Playlist", if (all.isEmpty()) "Make your first one" else "${countOf(all.size, "playlist")}, make another", large, modifier, run) {
        Box(Modifier.size(64.dp, 40.dp)) {
            if (shown.isEmpty()) Box(Modifier.size(38.dp).border(1.dp, Color.White.copy(alpha = .22f), RoundedCornerShape(10.dp)), Alignment.Center) { Icon(Glyph.plus, 18.dp, Ink.soft) }
            else for (i in shown.indices.reversed()) Box(Modifier.offset(x = (i * 13).dp).graphicsLayer { rotationZ = i * 6f }) { PlaylistCover(shown[i].id, shown[i].cover, 38.dp) }
        } }
}

/** People as their initials, overlapping. Empty places are rings with a plus. */
@Composable private fun Faces(names: List<String>) = Row(horizontalArrangement = Arrangement.spacedBy((-8).dp)) {
    val places = names.take(3) + List((2 - names.size).coerceAtLeast(0)) { "" }
    for (n in places) Box(Modifier.size(36.dp).clip(CircleShape).background(if (n.isEmpty()) Ink.control else Ink.pressed).border(1.5.dp, if (n.isEmpty()) Color.White.copy(alpha = .25f) else Ink.control, CircleShape), Alignment.Center) {
        if (n.isEmpty()) Icon(Glyph.plus, 14.dp, Ink.soft) else { val d = LocalDensity.current; androidx.compose.runtime.CompositionLocalProvider(LocalDensity provides androidx.compose.ui.unit.Density(d.density, 1f)) { Say(n.take(2).uppercase(), type(13, FontWeight.SemiBold)) } } }
}

private fun initials(name: String) = name.trim().split(' ').filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1) }

@Composable private fun BlendTile(app: App, open: Boolean, large: Boolean, modifier: Modifier, run: () -> Unit) {
    val first by produceState<com.peterish8.luvlyrics.social.Blend?>(null, open) { if (open && app.started && app.account.signedIn) { app.blends.open(); value = app.blends.lastList()?.firstOrNull { it.members.size >= 2 } } }
    val others = first?.members.orEmpty().sortedByDescending { it.isYou }
    Tile("Blend", others.firstOrNull { !it.isYou }?.let { "With ${it.name}" } ?: "Mix your taste with a friend’s", large, modifier, run) {
        Faces(if (others.isNotEmpty()) others.map { it.initials } else listOfNotNull(app.account.name?.takeIf { app.account.signedIn }?.let(::initials))) }
}

@Composable private fun LinkTile(app: App, large: Boolean, modifier: Modifier, run: () -> Unit) {
    val on = app.room.on; val people = if (on) app.room.people else emptyList()
    Tile("LuvLink", if (people.isNotEmpty()) "${if (people.size == 1) "1 person" else "${people.size} people"} listening" else "Listen together in sync", large, modifier, run) {
        Faces(if (people.isNotEmpty()) people.map { initials(it.name) } else listOfNotNull(app.account.name?.takeIf { app.account.signedIn }?.let(::initials))) }
}

/** The World Cup: two covers facing each other. The match waiting for a pick, or two the listener knows. */
@Composable private fun CupTile(app: App, open: Boolean, large: Boolean, modifier: Modifier, run: () -> Unit) {
    LaunchedEffect(open) { if (open && app.started) app.cups.open() }
    val going = app.cups.going; val match = going?.let { g -> app.cups.all.firstOrNull { it.id == g.id }?.cup()?.current?.sides?.map { it.song } }
    val pair: List<Song> = match ?: (app.library.liked.orEmpty() + app.library.recent).distinctBy { it.artwork }.filter { it.artwork.isNotEmpty() }.take(2)
    val under = if (going != null) "${going.round ?: "Your Cup"}, ${going.votes} of ${going.battles} picked" else "Pick a winner, one matchup at a time"
    val face: @Composable (Int, androidx.compose.ui.unit.Dp) -> Unit = { i, s -> Box(Modifier.graphicsLayer { rotationY = if (i == 0) 34f else -34f; cameraDistance = 9f * density }) { Cover(pair.getOrNull(i)?.art(150).orEmpty(), s, corner = 8.dp) } }
    val title = "Music World Cup"
    if (large) Tile(title, under, true, modifier, run) { Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) { face(0, 30.dp); face(1, 30.dp) } }
    else Row(modifier.fillMaxWidth().heightIn(min = 76.dp).press(title, RoundedCornerShape(Bend.card), give = .98f, run = run).background(Ink.control).rim(Bend.card).padding(12.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Say(title, type(15, FontWeight.SemiBold, line = 20f), lines = 2); Say(under, Type.meta, lines = 2) }
        Row(Modifier.clearAndSetSemantics { }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { face(0, 50.dp); Say("vs", type(12, FontWeight.SemiBold, Ink.soft)); face(1, 50.dp) } }
}
