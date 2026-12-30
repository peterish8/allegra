package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Album
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.data.Download
import com.peterish8.luvlyrics.data.SyncPlan
import com.peterish8.luvlyrics.restore.Spot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** One song in any list. A tap plays it and stays here; a long press opens everything else. */
@Composable fun SongRow(s: Song, modifier: Modifier = Modifier, under: String = s.by, playlist: String? = null, number: Int? = null, end: (@Composable () -> Unit)? = null, play: () -> Unit) {
    val app = LocalApp.current; val now = app.player.song?.ref == s.ref; val lost = SyncPlan.isPlaceholder(s); val away = !app.online && !s.onPhone && s.ref !in app.library.files
    val menu = { app.nav.show(Sheet.SongMenu(s, playlist)) }; val spot = remember { Spot() }
    Line(s.name, if (lost) "No longer in the catalog" else under, { if (lost) app.say("This song isn’t in the catalog any more") else if (now) app.player.toggle() else { if (number == null) Flight.go(s.art(150), spot); play() } }, modifier, now, menu, "${if (now && app.player.playing) "Pause" else "Play"} ${s.name}, ${s.by}", dim = lost || away,
        cover = {
            if (number != null && !now) Box(Modifier.size(28.dp), Alignment.Center) { Say("$number", Type.meta) }
            else Box(Modifier.size(if (number != null) 28.dp else Gap.cover), Alignment.Center) { if (number == null) Cover(s.art(150), Gap.cover, Modifier.spot(spot)); if (now) { if (number == null) Box(Modifier.size(Gap.cover).clip(RoundedCornerShape(6.dp)).background(Ink.ground.copy(alpha = .55f))); Bars(app.player.playing && !app.player.waiting) } }
        }) { val coming = if (s.onPhone) null else app.downloads.of(s)
            if (coming != null) Say(when (coming.state) { Download.State.Failed -> "Didn’t download"; Download.State.Running -> "${(coming.progress * 100).toInt()}%"; else -> "Waiting" }, Type.tiny.copy(color = if (coming.state == Download.State.Failed) Ink.danger else Ink.faint))
            else if (s.ref in app.library.files) Icon(Glyph.download, 15.dp, Ink.faint); if (end != null) end() else IconKey(Glyph.more, "More for ${s.name}", color = Ink.faint, onClick = menu) }
}

/** Three bars on the playing song. They move with the sound and stand still without it. */
@Composable fun Bars(moving: Boolean, size: Dp = 16.dp) {
    val calm = LocalMoves.current.calm; val t = remember { Animatable(0f) }
    LaunchedEffect(moving, calm) { if (moving && !calm) t.animateTo(t.value + 1000f, infiniteRepeatable(tween(1_600_000, easing = LinearEasing), RepeatMode.Restart)) }
    Box(Modifier.size(size).drawBehind {
        val w = this.size.width / 4.6f
        for (i in 0..2) { val h = this.size.height * if (moving) .35f + .6f * kotlin.math.abs(kotlin.math.sin(t.value * (2.1f + i * .55f) + i * 1.3f)) else .35f; drawRoundRect(Ink.text, Offset(i * w * 1.8f, this.size.height - h), Size(w, h), CornerRadius(w / 2)) }
    })
}

/** A heading with an optional way to see the rest. */
@Composable fun Section(text: String, modifier: Modifier = Modifier, more: (() -> Unit)? = null, moreName: String = "See all") =
    Row(modifier.fillMaxWidth().padding(start = Gap.gutter, end = 4.dp, top = 20.dp, bottom = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Title(text, Modifier.weight(1f).padding(vertical = 10.dp)); if (more != null) IconKey(Glyph.forward, "$moreName, $text", color = Ink.soft, onClick = more) }

/** A square card for a shelf. */
@Composable fun Card(title: String, under: String, art: String, size: Dp = 148.dp, round: Boolean = false, glyph: Path = Glyph.disc, hold: (() -> Unit)? = null, to: Place? = null, onClick: () -> Unit = {}) { val lift = rememberLift(); val spot = remember { Spot() }
    Column(Modifier.width(size).press("$title${if (under.isEmpty()) "" else ", $under"}", RoundedCornerShape(12.dp), hold = hold, holdName = "More") { if (to != null) lift.open(to, art) else { Flight.go(art, spot); onClick() } }, Arrangement.spacedBy(2.dp), if (round) Alignment.CenterHorizontally else Alignment.Start) {
        Cover(art, size, Modifier.spot(spot).leaves(lift, to), 10.dp, round, glyph); Spacer(Modifier.height(6.dp)); Say(title, Type.rowOn); if (under.isNotEmpty()) Say(under, Type.meta) } }

@Composable fun SongShelf(songs: List<Song>, from: String, big: Boolean = true) { val app = LocalApp.current
    LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Gap.gutter), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(songs, { it.ref }) { s -> Card(s.name, s.by, s.art(500), if (big) 148.dp else 116.dp, hold = { app.nav.show(Sheet.SongMenu(s)) }) { app.player.play(songs, songs.indexOf(s), from) } } } }
@Composable fun AlbumShelf(albums: List<Album>) { val app = LocalApp.current
    LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Gap.gutter), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(albums, { it.id }) { a -> Card(a.name, listOfNotNull(a.year, a.artist.ifBlank { null }).joinToString(" · "), a.artwork, to = Place(Kind.Album, a.id, a.name)) } } }

/** Rows that are on their way: the same shape as what comes, so nothing jumps when it does. */
@Composable fun Waiting(rows: Int = 6) = Column { repeat(rows) { i ->
    Row(Modifier.height(Gap.row).padding(horizontal = Gap.gutter, vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Box(Modifier.size(Gap.cover).clip(RoundedCornerShape(6.dp)).background(Ink.raised))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { Box(Modifier.width((170 - i * 13).dp).height(12.dp).clip(RoundedCornerShape(4.dp)).background(Ink.raised)); Box(Modifier.width(96.dp).height(10.dp).clip(RoundedCornerShape(4.dp)).background(Ink.raised)) }
    } } }

/** Nothing here, or it failed: what happened and the one thing to do about it. */
@Composable fun Empty(title: String, text: String, action: String? = null, modifier: Modifier = Modifier, run: () -> Unit = {}) =
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Title(title); Say(text, Type.meta.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), lines = 4); if (action != null) Pill(action, Modifier.padding(top = 10.dp), onClick = run) }

/** The page's own head: back, a title, and room for one or two actions. */
@Composable fun Head(title: String, modifier: Modifier = Modifier, big: Boolean = false, end: @Composable () -> Unit = {}) { val nav = LocalApp.current.nav
    Row(modifier.fillMaxWidth().padding(top = LocalEdges.current.top + 4.dp, start = if (nav.stack.isEmpty()) Gap.gutter else 4.dp, end = 4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        if (nav.stack.isNotEmpty()) IconKey(Glyph.chevron, "Back") { nav.back() }; Title(title, Modifier.weight(1f).padding(vertical = 8.dp), if (big || nav.stack.isEmpty()) Type.page else Type.section); end() } }

/** Puts a list back on the row it was left at, even when rows above it have come or gone since. */
@Composable fun FindAgain(list: LazyListState, key: String) { val nav = LocalApp.current.nav
    LaunchedEffect(key) {
        val spot: Spot = nav.anchor(key) ?: return@LaunchedEffect; val name = spot.key ?: return@LaunchedEffect
        snapshotFlow { list.layoutInfo.totalItemsCount }.first { it > spot.index }
        if (list.isScrollInProgress) return@LaunchedEffect
        list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == name }?.let { if (it.index != list.firstVisibleItemIndex) list.scrollToItem(it.index, spot.offset) }
    } }

/** A short message above the bar, with Undo when something was taken away. It leaves by itself. */
data class Note(val id: Int, val text: String, val undo: (() -> Unit)? = null)
@Composable fun Notes(foot: Dp) {
    val app = LocalApp.current; val moves = LocalMoves.current; val note = app.note; var shown by remember { mutableStateOf(note) }; val p = remember { Animatable(0f) }
    LaunchedEffect(app.player.say) { app.player.say?.let { app.say(it); app.player.say = null } }
    LaunchedEffect(note) { if (note != null) { shown = note; p.animateTo(1f, moves.settle()); delay(if (note.undo != null) 6_000 else 3_500); app.unsay(note.id) } else { p.animateTo(0f, moves.settle()); shown = null } }
    val n = shown ?: return
    Box(Modifier.fillMaxSize().padding(bottom = foot + Gap.nav + (if (app.player.song != null && app.nav.deck == Deck.Closed) Gap.mini + 16.dp else 0.dp) + 12.dp, start = 12.dp, end = 12.dp), Alignment.BottomCenter) {
        Row(Modifier.widthIn(max = 520.dp).fillMaxWidth().graphicsLayer { alpha = p.value.coerceIn(0f, 1f); translationY = (1 - p.value) * 16.dp.toPx() }.clip(RoundedCornerShape(12.dp)).background(Ink.pressed).padding(start = 16.dp, end = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Say(n.text, Type.row, Modifier.weight(1f).padding(vertical = 14.dp), 3)
            if (n.undo != null) Box(Modifier.height(Gap.touch).press("Undo") { n.undo.invoke(); app.unsay(n.id) }.padding(horizontal = 14.dp), Alignment.Center) { Say("Undo", Type.action) }
        }
    }
}
