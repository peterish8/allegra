package com.peterish8.luvlyrics.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.data.Order
import com.peterish8.luvlyrics.data.sorted
import com.peterish8.luvlyrics.search.Scope
import org.json.JSONObject

/** How a list was last sorted, remembered for this listener. */
@Composable internal fun order(list: String, first: Order): Pair<Order, (Order) -> Unit> {
    val app = LocalApp.current; var order by remember(list) { mutableStateOf(first) }
    LaunchedEffect(list, app.account.owner) { order = app.library.note("sort:$list")?.optString("by")?.let { n -> Order.entries.firstOrNull { it.name == n } } ?: first }
    return order to { o -> order = o; app.library.note("sort:$list", JSONObject().put("by", o.name)) }
}

private enum class Shelf(val label: String) { Playlists("Playlists"), Songs("Songs"), Artists("Artists"), Albums("Albums") }

/** One thing that is kept: a playlist, an artist, an album. The grid and the list are two ways to show the same ones. */
private class Kept(val key: String, val title: String, val under: String, val to: Place, val art: String = "", val round: Boolean = false, val offline: Boolean = false, val menu: Sheet? = null, val cover: @Composable (Dp, Modifier) -> Unit)

/** Everything the listener keeps, as covers they know by sight. A swipe goes from one shelf to the next. */
@Composable fun LibraryPage(key: String) {
    val app = LocalApp.current; val lib = app.library; val nav = app.nav; val edges = LocalEdges.current; val moves = LocalMoves.current; var shelf by rememberSaveable { mutableStateOf(Shelf.Playlists) }; val light = Glow.light(app.player.song?.art(150))
    fun step(by: Int) { Shelf.entries.getOrNull(shelf.ordinal + by)?.let { shelf = it } }
    Column(Modifier.fillMaxSize().drawBehind { headerGlow(light, 0f, edges.top.toPx()) }.pointerInput(Unit) { var far = 0f; detectHorizontalDragGestures({ far = 0f }, { if (far < -56.dp.toPx()) step(1) else if (far > 56.dp.toPx()) step(-1) }) { _, by -> far += by } }) {
        Row(Modifier.fillMaxWidth().padding(top = edges.top + 8.dp, start = 8.dp, end = 4.dp).height(56.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) { Me(); Title("Library", Modifier.weight(1f), Type.page)
            IconKey(Glyph.search, "Search your library") { app.search.narrow(Scope.Library); app.search.activate(); nav.open(Tab.Search) }; IconKey(Glyph.plus, "New playlist") { nav.show(Sheet.NewPlaylist()) } }
        LazyRow(contentPadding = PaddingValues(horizontal = Gap.gutter), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) { items(Shelf.entries) { Chip(it.label, shelf == it) { shelf = it } } }
        AnimatedContent(shelf, Modifier.fillMaxSize(), { val d = if (targetState.ordinal > initialState.ordinal) 1 else -1; if (moves.calm) ContentTransform(fadeIn(moves.fade()), fadeOut(moves.fade()), sizeTransform = null)
            else ContentTransform(fadeIn(moves.fade()) + slideInHorizontally(moves.open()) { it / 5 * d }, fadeOut(moves.fade()) + slideOutHorizontally(moves.open()) { -it / 5 * d }, sizeTransform = null) }, label = "shelf") { now -> Shelves(app, now, "$key#${now.name}") }
    }
}

@Composable private fun Shelves(app: App, shelf: Shelf, key: String) {
    val lib = app.library; val nav = app.nav; val list = nav.list(key); val (order, sortBy) = order("songs", Order.Recent); FindAgain(list, key)
    // Three across, as wide as they go. Larger text gets two, so the names stay names.
    val across = if (LocalDensity.current.fontScale >= 1.3f) 2 else maxOf(3, LocalConfiguration.current.screenWidthDp / 170); val size = ((LocalConfiguration.current.screenWidthDp - 32 - 12 * (across - 1)) / across.toFloat()).dp
    LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = LocalEdges.current.bottom)) {
        when (shelf) {
            Shelf.Playlists -> { val all = lib.playlists; val waiting = all == null || (all.isEmpty() && app.account.signedIn && !app.sync.arrived)
                val fixed = listOfNotNull(
                    Kept("liked", "Liked songs", lib.liked?.let { countOf(it.size, "song") }.orEmpty(), Place(Kind.Liked)) { s, m -> LikedCover(s, m) }, Kept("down", "Downloads", countOf(lib.downloaded.size, "song"), Place(Kind.Downloads)) { s, m -> Sign(Glyph.download, s, m) },
                    Kept("phone", "On this phone", "Your music files", Place(Kind.Phone)) { s, m -> Sign(Glyph.phone, s, m) }, if (lib.hidden.isEmpty()) null else Kept("hidden", "Hidden songs", countOf(lib.hidden.size, "song"), Place(Kind.Hidden)) { s, m -> Sign(Glyph.hide, s, m) })
                kept(app, "Recently changed", fixed + all.orEmpty().sortedByDescending { it.updatedAt }.map { p -> Kept(p.id, p.name, countOf(p.songs, "song"), Place(Kind.Playlist, p.id, p.name), p.cover.orEmpty(), offline = p.offline, menu = Sheet.PlaylistMenu(p.id)) { s, m -> PlaylistCover(p.id, p.cover, s, modifier = m) } }, across, size)
                if (waiting) item("wait") { Waiting(3) } else if (all.isNullOrEmpty()) item("none") { Empty("No playlists yet", "Make one for a mood, a trip or a person.", "New playlist") { nav.show(Sheet.NewPlaylist()) } } }
            Shelf.Songs -> { val all = lib.songs?.let { sorted(it, order) }
                if (all == null) item("wait") { Waiting() } else if (all.isEmpty()) item("none") { Empty("No songs saved", "Save a song from its menu, or add music that’s already on this phone.", "Add from this phone") { nav.push(Place(Kind.Phone)) } }
                else { item("order", "head") { Row(Modifier.padding(horizontal = Gap.gutter, vertical = 4.dp), Arrangement.spacedBy(8.dp)) { Pill("Play", main = true, icon = Glyph.play) { app.player.play(all, 0, "Your songs") }; Pill(order.label, icon = Glyph.settings) { nav.show(Sheet.SortBy(listOf(Order.Recent, Order.Title, Order.Artist), order, sortBy)) }; Pill("Records", icon = Glyph.disc) { nav.push(Place(Kind.Records, "library", "Your songs", all.take(60))) } } }
                    items(all, { it.ref }, { "song" }) { s -> SongRow(s, Modifier.animateItem()) { app.player.play(all, all.indexOf(s), "Your songs") } } } }
            Shelf.Artists -> { val names = (lib.follows.map { it.name to it.image } + (lib.songs.orEmpty() + lib.liked.orEmpty()).filter { it.leadArtist.isNotBlank() }.groupBy { it.leadArtist }.map { it.key to null }).distinctBy { it.first.lowercase() }
                if (names.isEmpty()) item("none") { Empty("No artists yet", "Follow an artist, or like a few songs, and they show up here.") }
                else kept(app, countOf(names.size, "artist"), names.map { (name, image) -> val face = image ?: app.discover.face(name).orEmpty(); Kept(name, name, if (lib.follows.any { it.name.equals(name, true) }) "Following" else "Artist", Place(Kind.Artist, name, name), face, true) { s, m -> Cover(face, s, m, round = true) } }, across, size) }
            Shelf.Albums -> { val albums = (lib.songs.orEmpty() + lib.liked.orEmpty()).filter { !it.album.isNullOrBlank() }.distinctBy { it.ref }.groupBy { it.album!! }.entries.sortedBy { it.key.lowercase() }
                if (albums.isEmpty()) item("none") { Empty("No albums yet", "Albums of the songs you save and like show up here.") }
                else kept(app, countOf(albums.size, "album"), albums.map { (name, songs) -> val art = songs.first().art(500); Kept(name, name, songs.first().by, songs.firstNotNullOfOrNull { it.albumId }?.let { Place(Kind.Album, it, name) } ?: Place(Kind.Mix, "", name, songs), art) { s, m -> Cover(art, s, m, 8.dp) } }, across, size) }
        }
    }
}

/** [all] as covers side by side or as rows, whichever the listener chose, under a line that says what order they are in. */
private fun LazyListScope.kept(app: App, says: String, all: List<Kept>, across: Int, size: Dp) { val grid = app.settings.libraryGrid
    item("how", "how") { Row(Modifier.fillMaxWidth().padding(start = Gap.gutter, end = 4.dp), verticalAlignment = Alignment.CenterVertically) { Say(says, type(13, androidx.compose.ui.text.font.FontWeight.SemiBold), Modifier.weight(1f)); IconKey(if (grid) Glyph.rows else Glyph.grid, if (grid) "Show as a list" else "Show as a grid", size = 20.dp) { app.settings.libraryGrid(!grid) } } }
    if (grid) items(all.chunked(across), { r -> r.first().key }, { "tiles" }) { r -> Row(Modifier.animateItem().padding(horizontal = Gap.gutter).padding(bottom = 18.dp), Arrangement.spacedBy(12.dp)) { for (k in r) Tile(app, k, size) } }
    else items(all, { it.key }, { "row" }) { k -> val lift = rememberLift(); Line(k.title, k.under, { lift.open(k.to, k.art) }, Modifier.animateItem(), hold = k.menu?.let { m -> { app.nav.show(m) } }, cover = { k.cover(Gap.cover, Modifier.leaves(lift, k.to)) }) {
        if (k.offline) Icon(Glyph.download, 15.dp, Ink.faint); k.menu?.let { m -> IconKey(Glyph.more, "More for ${k.title}", color = Ink.faint) { app.nav.show(m) } } } }
}
@Composable private fun Tile(app: App, k: Kept, size: Dp) { val lift = rememberLift()
    Column(Modifier.width(size).press("${k.title}, ${k.under}", Bend.tile, hold = k.menu?.let { m -> { app.nav.show(m) } }, holdName = "More") { lift.open(k.to, k.art) }, Arrangement.spacedBy(2.dp), if (k.round) Alignment.CenterHorizontally else Alignment.Start) {
        k.cover(size, Modifier.leaves(lift, k.to)); Say(k.title, type(14, androidx.compose.ui.text.font.FontWeight.SemiBold), Modifier.padding(top = 8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) { if (k.offline) Icon(Glyph.download, 12.dp, Ink.soft, Modifier.padding(end = 4.dp)); Say(k.under, type(12, color = Ink.soft)) } } }

/** A shelf that has no picture: its sign on the app's grey. */
@Composable private fun Sign(icon: Path, size: Dp, modifier: Modifier) = Box(modifier.size(size).clip(RoundedCornerShape(if (size > 60.dp) Bend.card else Bend.small)).background(Ink.control), Alignment.Center) { Icon(icon, size * .34f, Ink.soft) }
/** Liked songs are always the green ones, here and at the top of their page. */
@Composable fun LikedCover(size: Dp, modifier: Modifier = Modifier) = Box(modifier.size(size).clip(RoundedCornerShape(if (size > 60.dp) Bend.card else Bend.small)).drawBehind { drawRect(Brush.linearGradient(listOf(Color(0xFF2F8058), Color(0xFF1C5C3D), Color(0xFF0F3424)), Offset.Zero, Offset(this.size.width, this.size.height))) }, Alignment.Center) { Icon(Glyph.heart, size * .36f, Color.White, fill = true) }
