package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.vector.PathParser
import com.peterish8.luvlyrics.data.LibraryView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.snapping.SnapLayoutInfoProvider
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.data.albumsOf
import com.peterish8.luvlyrics.data.artistsOf
import kotlinx.coroutines.launch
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

/** Everything the listener keeps, as covers they know by sight. The shelves lie side by side: the finger pulls the next one in. */
@Composable fun LibraryPage(key: String) {
    val app = LocalApp.current; val nav = app.nav; val edges = LocalEdges.current; val moves = LocalMoves.current; val light = LocalLight.current; val run = rememberCoroutineScope()
    val pages = rememberLazyListState(Shelf.entries.indexOfFirst { it.label == app.settings.libraryShelf }.coerceAtLeast(0)); val chips = rememberLazyListState()
    // The nearer shelf is the lit one, so the light changes under the finger and not after it.
    val now by remember { derivedStateOf { pages.firstVisibleItemIndex + if (pages.firstVisibleItemScrollOffset * 2 > pages.layoutInfo.viewportSize.width.coerceAtLeast(1)) 1 else 0 } }
    fun go(to: Int) { run.launch { if (moves.calm) pages.scrollToItem(to) else pages.animateScrollBy((to - pages.firstVisibleItemIndex) * pages.layoutInfo.viewportSize.width.toFloat() - pages.firstVisibleItemScrollOffset, moves.open()) } }
    LaunchedEffect(now) { chips.show(now, moves.calm) }
    // Library tapped while it is open: to the top of this shelf, and from there to the playlists.
    val seen = remember { intArrayOf(nav.again) }; val awake = LocalAwake.current
    LaunchedEffect(nav.again) { if (seen[0] == nav.again) return@LaunchedEffect; seen[0] = nav.again; if (!awake.value) return@LaunchedEffect; val list = nav.list("$key#${Shelf.entries[now].name}")
        if (list.canScrollBackward) { if (moves.calm) list.scrollToItem(0) else list.animateScrollToItem(0) } else if (now != 0) go(0) }
    Column(Modifier.fillMaxSize().drawBehind { headerGlow(light.now, 0f, edges.top.toPx(), light.power) }) {
        Row(Modifier.fillMaxWidth().padding(top = edges.top + 8.dp, start = 8.dp, end = 4.dp).height(56.dp), Arrangement.spacedBy(0.dp), Alignment.CenterVertically) { Me(); Title("Library", Modifier.weight(1f).padding(start = 4.dp), Type.page)
            IconKey(Glyph.more, "More in Library") { nav.show(Sheet.LibraryMore) }
            IconKey(Glyph.search, "Search your library") { app.search.narrow(Scope.Library); nav.open(Tab.Search); nav.errand = Tab.Library; app.search.summon() }; IconKey(Glyph.plus, "New playlist") { nav.show(Sheet.NewPlaylist()) } }
        // Your records stand at the end of the shelves, where large words cannot push them or the title off the page.
        Row(Modifier.fillMaxWidth().padding(top = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            LazyRow(state = chips, contentPadding = PaddingValues(start = Gap.gutter, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f).fadeEnd(start = { chips.canScrollBackward }) { chips.canScrollForward }.selectableGroup()) {
                items(Shelf.entries) { Chip(it.label, now == it.ordinal) { go(it.ordinal) } } }
            IconKey(Shelved, "Your records") { nav.push(Place(Kind.Records)) } }
        // A row that stops at one shelf at a time. Not a pager: covers cannot find their way home into one when a page closes.
        val one = remember(pages) { val by = SnapLayoutInfoProvider(pages, SnapPosition.Start); object : SnapLayoutInfoProvider by by { override fun calculateApproachOffset(velocity: Float, decayOffset: Float) = 0f } }
        LazyRow(Modifier.fillMaxSize(), pages, flingBehavior = rememberSnapFlingBehavior(one)) { items(Shelf.entries, { it.name }) { Box(Modifier.fillParentMaxSize()) { Shelves(app, it, "$key#${it.name}") } } }
    }
}

@Composable private fun Shelves(app: App, shelf: Shelf, key: String) {
    val lib = app.library; val nav = app.nav; val list = nav.list(key); val (order, sortBy) = order("songs", Order.Recent); FindAgain(list, key)
    // A tablet has room for more covers across. Rows of songs stop before they are too long to follow.
    val space = LocalSpace.current; val wide = space.page.value.toInt(); val view = app.settings.libraryView; val across = libraryColumns(view, LocalDensity.current.fontScale, wide); val size = ((wide - 32 - 12 * (across - 1)) / across.toFloat()).dp
    val spare = if (space.tablet && (shelf == Shelf.Songs || view == LibraryView.List)) (space.page - 840.dp).coerceAtLeast(0.dp) else 0.dp
    // Only the songs that play with no internet, when asked.
    var downloaded by rememberSaveable { mutableStateOf(false) }; val onlyDown = downloaded && lib.downloaded.isNotEmpty()
    // Nothing kept yet. It is decided once per visit, so the first heart doesn't take the other two songs away.
    val bare = lib.playlists?.isEmpty() == true && lib.songs?.isEmpty() == true && lib.liked?.isEmpty() == true && !(app.account.signedIn && !app.sync.arrived); var began by remember { mutableStateOf(false) }; if (bare && !began) began = true; val starting = began && lib.playlists.isNullOrEmpty() && lib.liked.orEmpty().size <= 3
    val start = if (!starting) emptyList() else remember(app.discover.forYou, app.discover.trending) { (app.discover.forYou + app.discover.trending).distinctBy { it.ref }.filter { it.artwork.isNotEmpty() }.distinctBy { it.leadArtist }.take(3) }; if (starting) LaunchedEffect(app.online) { app.discover.load() }
    val all = remember(lib.songs, lib.liked) { (lib.songs.orEmpty() + lib.liked.orEmpty()).distinctBy { it.ref } }
    LazyColumn(Modifier.fillMaxSize().veiled(list), list, PaddingValues(end = spare, bottom = LocalEdges.current.bottom)) {
        when (shelf) {
            Shelf.Playlists -> { val mine = lib.playlists; val waiting = mine == null || (mine.isEmpty() && app.account.signedIn && !app.sync.arrived)
                val pins = app.settings.pinned
                val rows = mine.orEmpty()
                val pinned = pins.mapNotNull { id -> rows.firstOrNull { it.id == id } }
                val rest = rows.filter { it.id !in pins }.sortedByDescending { it.updatedAt }
                // Liked songs are a cover like the others, and always the first one.
                val liked = Kept("liked", "Liked songs", lib.liked?.let { countOf(it.size, "song") }.orEmpty(), Place(Kind.Liked), menu = lib.liked?.takeIf { it.isNotEmpty() }?.let { Sheet.ListMenu("Liked songs", "", it.first().art(500), it, Place(Kind.Liked)) }) { s, m -> LikedCover(s, m) }
                kept(app, if (pinned.isNotEmpty() || rest.isEmpty()) "Pinned" else "Recently changed", listOf(liked) +
                    pinned.map { p -> Kept(p.id, p.name, countOf(p.songs, "song") + " · Pinned", Place(Kind.Playlist, p.id, p.name), p.cover.orEmpty(), offline = p.offline, menu = Sheet.PlaylistMenu(p.id)) { s, m -> PlaylistCover(p.id, p.cover, s, modifier = m) } }
                        + rest.map { p -> Kept(p.id, p.name, countOf(p.songs, "song"), Place(Kind.Playlist, p.id, p.name), p.cover.orEmpty(), offline = p.offline, menu = Sheet.PlaylistMenu(p.id)) { s, m -> PlaylistCover(p.id, p.cover, s, modifier = m) } }, across, size)
                if (waiting) item("wait") { Soon { Waiting(3) } } else if (starting) starters(app, start, across, size) else if (mine.isNullOrEmpty()) item("none") { Empty("No playlists yet", "Make one for a mood, a trip or a person.", "New playlist") { nav.show(Sheet.NewPlaylist()) } } }
            Shelf.Songs -> { val songs = (if (onlyDown) lib.downloaded else lib.songs)?.let { sorted(it, order) }
                if (songs == null) item("wait") { Soon { Waiting() } } else if (songs.isEmpty()) { if (starting) starters(app, start, across, size); item("none") { Empty("No songs saved", "Save a song from its menu, or add music that’s already on this phone.", "Add from this phone") { nav.push(Place(Kind.Phone)) } } }
                else { item("how", "how") { Row(Modifier.fillMaxWidth().padding(start = Gap.gutter, end = 8.dp), verticalAlignment = Alignment.CenterVertically) { Roll(countOf(songs.size, "song"), type(13, FontWeight.SemiBold), Modifier.weight(1f))
                        Row(Modifier.height(Gap.touch).press("Sort, ${order.label}", CircleShape) { nav.show(Sheet.SortBy(listOf(Order.Recent, Order.Title, Order.Artist), order, sortBy)) }.padding(horizontal = 8.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) { Roll(order.label, type(13, FontWeight.SemiBold, Ink.soft)); Icon(Glyph.settings, 18.dp, Ink.soft) } } }
                    item("play", "play") { Strip(Modifier.padding(start = Gap.gutter, bottom = 8.dp)) { val here = app.player.from == "Your songs" && app.player.playing; Pill(if (here) "Pause" else "Play", main = true, icon = if (here) Glyph.pause else Glyph.play) { if (here) app.player.toggle() else app.player.play(songs, 0, "Your songs") }
                        IconKey(Glyph.shuffle, "Shuffle your songs") { app.player.play(songs, songs.indices.random(), "Your songs", true) }; IconKey(Glyph.disc, "Your songs as records") { nav.push(Place(Kind.Records, "library", "Your songs", songs.take(60))) }
                        if (lib.downloaded.isNotEmpty()) Chip("Downloaded", onlyDown) { downloaded = !onlyDown } } }
                    items(songs, { it.ref }, { "song" }) { s -> SongRow(s, Modifier.settles(this)) { app.player.play(songs, songs.indexOf(s), "Your songs") } } } }
            Shelf.Artists -> { val artists = artistsOf(all, lib.follows.map { it.name to it.image })
                if (artists.isEmpty()) item("none") { Empty("No artists yet", "Follow an artist, or like a few songs, and they show up here.") }
                else kept(app, countOf(artists.size, "artist"), artists.map { a -> val face = a.image ?: app.discover.face(a.name).orEmpty(); Kept(a.name, a.name, if (a.follows) "Following" else countOf(a.songs, "song"), Place(Kind.Artist, a.name, a.name), face, true, menu = Sheet.ListMenu(a.name, "", face, emptyList(), Place(Kind.Artist, a.name, a.name), true)) { s, m -> Cover(face, s, m, round = true) } }, across, size) }
            Shelf.Albums -> { val albums = albumsOf(all)
                if (albums.isEmpty()) item("none") { Empty("No albums yet", "Albums of the songs you save and like show up here.") }
                else kept(app, countOf(albums.size, "album"), albums.map { a -> val art = a.art(500); Kept(a.id ?: "n:${a.name}", a.name, a.by, a.id?.let { Place(Kind.Album, it, a.name) } ?: Place(Kind.Mix, "", a.name, a.songs), art, menu = Sheet.ListMenu(a.name, a.by, art, a.songs, a.id?.let { Place(Kind.Album, it, a.name) } ?: Place(Kind.Mix, "", a.name, a.songs), a.id != null)) { s, m -> Cover(art, s, m, 8.dp) } }, across, size) }
        }
    }
}

/** An empty Library is not a dead end: three songs to hear and keep right here, laid out like the library they start. */
private fun LazyListScope.starters(app: App, songs: List<Song>, across: Int, size: Dp) {
    if (songs.isEmpty()) return item("start0") { if (app.online) Soon { Waiting(3) } else Empty("Nothing kept yet", "Connect to the internet and a few songs to start with appear here.") }
    item("start", "head") { Section("Three to start with"); Say("Touch a cover to hear it. The heart keeps it.", Type.meta, Modifier.padding(start = Gap.gutter, end = Gap.gutter, bottom = 12.dp), 3) }
    items(songs.chunked(across), { "start:${it.first().ref}" }, { "start" }) { r -> Row(Modifier.padding(horizontal = Gap.gutter).padding(bottom = 18.dp), Arrangement.spacedBy(12.dp)) { for (s in r) Starter(app, s, songs, size) } }
}
@Composable private fun Starter(app: App, s: Song, all: List<Song>, size: Dp) { val spot = remember { com.peterish8.luvlyrics.ui.Spot() }; val on = app.library.isLiked(s); val now = app.player.song?.ref == s.ref
    Box(Modifier.width(size)) { Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Box(Modifier.press("${if (now && app.player.playing) "Pause" else "Play"} ${s.name}, ${s.by}", RoundedCornerShape(Bend.card), hold = { app.nav.show(Sheet.SongMenu(s)) }, holdName = "More") { if (now) app.player.toggle() else { Flight.go(s.art(150), spot); app.player.play(all, all.indexOf(s), "Three to start with") } }, Alignment.Center) {
            Cover(s.art(500), size, Modifier.spot(spot), Bend.card); if (now) { Box(Modifier.matchParentSize().background(Ink.ground.copy(alpha = .4f))); Bars(app.player.playing && !app.player.waiting, 24.dp) } }
        Say(s.name, type(14, FontWeight.SemiBold, line = 18f), Modifier.padding(top = 8.dp), 2); Say(s.by, type(12, color = Ink.soft)) }
        // The heart lies on the picture, in the corner a thumb reaches first.
        Box(Modifier.padding(top = size - Gap.touch).padding(start = size - Gap.touch).size(Gap.touch).semantics { contentDescription = if (on) "Remove ${s.name} from Liked songs" else "Add ${s.name} to Liked songs"; if (on) stateDescription = "Liked" }.press(if (on) "Remove" else "Add", CircleShape, give = .86f) { app.library.toggleLike(s) }, Alignment.Center) {
            Box(Modifier.size(36.dp).clip(CircleShape).background(Ink.ground.copy(alpha = .62f)), Alignment.Center) { Beat(on) { Solid(if (on) Ion.heart else Ion.heartLine, 20.dp) } } } } }

/** How many covers stand side by side. Large text takes one away, so the names stay names; wide screens fit more. */
fun libraryColumns(view: LibraryView, fontScale: Float, wide: Int): Int = when (view) {
    LibraryView.Two -> if (fontScale >= 1.8f && wide < 400) 1 else maxOf(2, wide / 220)
    LibraryView.Three -> if (fontScale >= 1.3f) 2 else maxOf(3, wide / 170)
    LibraryView.List -> 1 }

/** Nine small squares: the sign of the three-column view. */
private val Nine = PathParser().parsePathString("M4 4h4v4H4ZM10 4h4v4h-4ZM16 4h4v4h-4ZM4 10h4v4H4ZM10 10h4v4h-4ZM16 10h4v4h-4ZM4 16h4v4H4ZM10 16h4v4h-4ZM16 16h4v4h-4Z").toPath()

/** A small quiet door beside the filters: a sign and a word, with no pill of its own. */
@Composable private fun Aside(icon: Path, name: String, says: String, run: () -> Unit) = Row(Modifier.defaultMinSize(minHeight = Gap.touch).semantics { contentDescription = "$name, $says" }.press(name, CircleShape, run = run).padding(end = 18.dp, start = 2.dp), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
    Icon(icon, 16.dp, Ink.soft); Say(name, type(13, FontWeight.SemiBold, Ink.soft)) }

/** [all] as two or three covers side by side or as rows, whichever the listener chose, under a line that says what order they are in. */
private fun LazyListScope.kept(app: App, says: String, all: List<Kept>, across: Int, size: Dp) { val view = app.settings.libraryView
    item("how", "how") { Row(Modifier.fillMaxWidth().padding(start = Gap.gutter, end = 4.dp), verticalAlignment = Alignment.CenterVertically) { Roll(says, type(13, FontWeight.SemiBold), Modifier.weight(1f))
        // The sign shows the view that is on; a touch goes to the next one.
        val next = LibraryView.entries[(view.ordinal + 1) % LibraryView.entries.size]
        IconKey(when (view) { LibraryView.Two -> Glyph.grid; LibraryView.Three -> Nine; LibraryView.List -> Glyph.rows }, "Show as ${next.said}", size = 20.dp, state = "Showing ${view.said}") { app.settings.libraryView(next) } } }
    // The key carries the view, so changing it fades the old layout into the new one.
    if (view != LibraryView.List) items(all.chunked(across), { r -> "${view.name}:${r.first().key}" }, { "tiles" }) { r -> Row(Modifier.settles(this).padding(horizontal = Gap.gutter).padding(bottom = 18.dp), Arrangement.spacedBy(12.dp)) { for (k in r) Tile(app, k, size) } }
    else items(all, { "${view.name}:${it.key}" }, { "row" }) { k -> val lift = rememberLift("library:${k.key}"); Line(k.title, k.under, { lift.open(k.to, k.art) }, Modifier.settles(this), hold = k.menu?.let { m -> { app.nav.show(m) } }, cover = { k.cover(Gap.cover, Modifier.leaves(lift, k.to)) }) {
        if (k.offline) Icon(Glyph.download, 15.dp, Ink.faint); k.menu?.let { m -> IconKey(Glyph.more, "More for ${k.title}", color = Ink.faint) { app.nav.show(m) } } } }
}
@Composable private fun Tile(app: App, k: Kept, size: Dp) { val lift = rememberLift("library:${k.key}")
    Column(Modifier.width(size).press("${k.title}, ${k.under}", Bend.tile, hold = k.menu?.let { m -> { app.nav.show(m) } }, holdName = "More") { lift.open(k.to, k.art) }, Arrangement.spacedBy(2.dp), if (k.round) Alignment.CenterHorizontally else Alignment.Start) {
        k.cover(size, Modifier.leaves(lift, k.to)); Say(k.title, type(14, FontWeight.SemiBold, line = 18f, align = if (k.round) TextAlign.Center else TextAlign.Start), Modifier.padding(top = 8.dp), 2)
        Row(verticalAlignment = Alignment.CenterVertically) { if (k.offline) Icon(Glyph.download, 12.dp, Ink.soft, Modifier.padding(end = 4.dp)); Roll(k.under, type(12, color = Ink.soft)) } } }

private val LibraryView.said get() = when (this) { LibraryView.Two -> "two columns"; LibraryView.Three -> "three columns"; LibraryView.List -> "a list" }
/** Liked songs have no cover of their own: a window of moving light, here and at the top of their page. */
@Composable fun LikedCover(size: Dp, modifier: Modifier = Modifier) = Box(modifier.size(size).clip(RoundedCornerShape(if (size > 60.dp) Bend.card else Bend.small)), Alignment.Center) {
    LikedWash(Modifier.matchParentSize(), fade = false, small = size <= 90.dp); Icon(Glyph.heart, size * .36f, Color.White, fill = true) }
