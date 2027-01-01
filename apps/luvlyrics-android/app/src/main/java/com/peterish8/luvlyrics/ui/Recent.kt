package com.peterish8.luvlyrics.ui

import androidx.compose.ui.layout.onPlaced
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.data.Playlist
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/** Songs (0) or playlists (1). One number moves the switch in the header and the shelf below it, so they are always at the same place. */
class RecentView(val at: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>, private val keep: (Boolean) -> Unit) { val lists get() = at.targetValue >= .5f; fun keep(on: Boolean) = keep.invoke(on) }
@Composable fun rememberRecentView(): RecentView { val saved = rememberSaveable { booleanArrayOf(false) }; val at = remember { Animatable(if (saved[0]) 1f else 0f) }; return remember { RecentView(at) { saved[0] = it } } }

/** The two words are as wide as they need to be, at any text size, and the white pill takes the width of the one it stands on. */
@Composable fun RecentSwitch(v: RecentView, modifier: Modifier = Modifier) { val moves = LocalMoves.current; val run = rememberCoroutineScope(); val at = remember { mutableStateListOf(0f, 0f, 1f, 1f) }; val pad = with(LocalDensity.current) { 3.dp.toPx() }
    // The white pill follows a finger from one word to the other and settles on the nearer one.
    val drag = rememberDraggableState { by -> run.follow { v.at.snapTo((v.at.value + by / ((at[1] + at[3]) / 2).coerceAtLeast(1f)).coerceIn(0f, 1f)) } }
    Row(modifier.heightIn(min = 40.dp).height(IntrinsicSize.Min).clip(CircleShape).background(Color.White.copy(alpha = .08f)).border(1.dp, Color.White.copy(alpha = .10f), CircleShape).selectableGroup()
        .draggable(drag, Orientation.Horizontal, onDragStopped = { x -> val to = if (abs(x) > 500) x > 0 else v.at.value >= .5f; v.keep(to); v.at.animateTo(if (to) 1f else 0f, moves.open()) })
        .drawBehind { val k = v.at.value; val x = at[1] * k; val w = at[1] + (at[3] - at[1]) * k; drawRoundRect(Ink.text, Offset(pad + x, pad), Size(w, size.height - 2 * pad), CornerRadius(size.height / 2)) }.padding(3.dp)) {
        for ((i, name) in listOf("Songs", "Playlists").withIndex()) Box(Modifier.fillMaxHeight().onPlaced { at[i * 2] = 0f; at[i * 2 + 1] = it.size.width.toFloat() }.semantics { selected = v.lists == (i == 1) }.press("Recent ${name.lowercase()}", CircleShape, give = .96f, role = Role.RadioButton) { v.keep(i == 1); run.launch { v.at.animateTo(i.toFloat(), moves.open()) } }.padding(horizontal = 16.dp), Alignment.Center) {
            BasicText(name, style = type(13, FontWeight.SemiBold, line = 19f), color = { lerp(Ink.ground, Ink.soft, abs(v.at.value - i).coerceIn(0f, 1f)) }, maxLines = 1) }
    } }

/** Up to six of each, side by side on one track. A swipe moves the track and the switch together, and the shelf takes the height of what it shows. */
@Composable fun RecentShelf(v: RecentView, songs: List<Song>, lists: List<Playlist>, liked: Int) {
    val app = LocalApp.current; val moves = LocalMoves.current; val run = rememberCoroutineScope(); val wide = remember { floatArrayOf(1f) }
    val drag = rememberDraggableState { by -> run.follow { v.at.snapTo((v.at.value - by / wide[0]).coerceIn(0f, 1f)) } }
    Layout({
        Tiles(if (songs.isEmpty()) if (app.account.signedIn) "Songs you play on any device show up here." else "Songs you play show up here. Sign in to see your other devices’ too." else null, Modifier.graphicsLayer { alpha = 1 - v.at.value }, songs.take(6).map { s -> { m -> val spot = remember { Spot() }; Tile(s.name, m, app.player.song?.ref == s.ref, { app.nav.show(Sheet.SongMenu(s, recent = true)) }, { if (app.player.song?.ref == s.ref) app.player.toggle() else { Flight.go(s.art(150), spot); app.player.play(songs, songs.indexOf(s), "Recently played") } }) { Cover(s.art(150), 48.dp, Modifier.spot(spot)) } } })
        val own = (if (liked > 0) listOf(null) else emptyList()) + lists.sortedByDescending { it.updatedAt }.take(if (liked > 0) 5 else 6)
        Tiles(if (own.isEmpty()) "Playlists you make or change will show up here." else null, Modifier.graphicsLayer { alpha = v.at.value }, own.map { l -> { m -> val lift = rememberLift(); val to = if (l == null) Place(Kind.Liked) else Place(Kind.Playlist, l.id, l.name)
            Tile(l?.name ?: "Liked songs", m, false, l?.let { { app.nav.show(Sheet.PlaylistMenu(it.id)) } }, { lift.open(to, l?.cover.orEmpty()) }, l?.let { if (it.songs == 0) "Empty" else countOf(it.songs, "song") } ?: countOf(liked, "song")) { if (l == null) LikedCover(48.dp, Modifier.leaves(lift, to)) else PlaylistCover(l.id, l.cover, 48.dp, modifier = Modifier.leaves(lift, to)) } } })
    }, Modifier.fillMaxWidth().clipToBounds().draggable(drag, Orientation.Horizontal, onDragStopped = { x -> val to = if (abs(x) > 500) x < 0 else v.at.value >= .5f; v.keep(to); v.at.animateTo(if (to) 1f else 0f, moves.open(), -x / wide[0]) })) { m, c ->
        wide[0] = c.maxWidth.toFloat().coerceAtLeast(1f); val two = m.map { it.measure(c.copy(minHeight = 0)) }; val k = v.at.value
        layout(c.maxWidth, (two[0].height + (two[1].height - two[0].height) * k).roundToInt()) { two[0].place((-k * c.maxWidth).roundToInt(), 0); if (k > 0f) two[1].place(((1 - k) * c.maxWidth).roundToInt(), 0) }
    }
}
/** The places of "Jump back in" while the library is still being read, so nothing below moves when it is there. */
@Composable fun RecentPlaces() { val across = tilesAcross(); Box(Modifier.fillMaxWidth().height(64.dp * (6 / across)).padding(horizontal = 16.dp).drawBehind { val gap = 8.dp.toPx(); val w = (size.width - gap * (across - 1)) / across
    for (i in 0 until 6) drawRoundRect(Color.White, Offset((i % across) * (w + gap), (i / across) * 64.dp.toPx() + 4.dp.toPx()), Size(w, 56.dp.toPx()), CornerRadius(16.dp.toPx()), alpha = .035f) }) }
/** One to a row once the listener's text is large, so a name keeps room to be read. A tablet has room for a third. */
@Composable private fun tilesAcross() = (if (LocalDensity.current.fontScale >= 1.3f) 1 else 2) + if (LocalSpace.current.page >= 840.dp) 1 else 0
@Composable private fun Tiles(empty: String?, modifier: Modifier, tiles: List<@Composable (Modifier) -> Unit>) = Column(modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
    if (empty != null) Say(empty, Type.meta, Modifier.padding(horizontal = 4.dp, vertical = 12.dp), 2)
    val across = tilesAcross()
    for (row in tiles.chunked(across)) Row { for (t in row) t(Modifier.weight(1f).padding(4.dp)); repeat(across - row.size) { Box(Modifier.weight(1f)) } } }
@Composable private fun Tile(title: String, modifier: Modifier, on: Boolean, hold: (() -> Unit)?, run: () -> Unit, under: String = "", cover: @Composable () -> Unit) =
    Row(modifier.heightIn(min = 56.dp).press(if (under.isEmpty()) "${if (on && LocalApp.current.player.playing) "Pause" else "Play"} $title" else "$title, $under", RoundedCornerShape(16.dp), hold = hold, holdName = "More", run = run).background(if (on) Color.White.copy(alpha = .10f) else Color.White.copy(alpha = .05f)).padding(4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Box(contentAlignment = Alignment.Center) { cover(); val k by animateFloatAsState(if (on) 1f else 0f, LocalMoves.current.settle(), label = "on"); if (k > 0f) { Box(Modifier.matchParentSize().graphicsLayer { alpha = k }.clip(RoundedCornerShape(Bend.small)).background(Color.Black.copy(alpha = .55f)), Alignment.Center) { val p = LocalApp.current.player; Bars(p.playing && !p.waiting) } } }
        Column(Modifier.weight(1f).padding(end = 4.dp)) { BasicText(title, style = type(13, FontWeight.SemiBold, line = 17f), maxLines = if (under.isEmpty()) 2 else 1, overflow = TextOverflow.Ellipsis); if (under.isNotEmpty()) Say(under, type(12, color = Ink.soft, line = 16f)) } }
