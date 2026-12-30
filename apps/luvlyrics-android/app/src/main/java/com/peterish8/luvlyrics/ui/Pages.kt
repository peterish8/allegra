package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.Velocity
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.data.Discover
import com.peterish8.luvlyrics.data.Order
import com.peterish8.luvlyrics.data.found
import com.peterish8.luvlyrics.data.sorted
import kotlinx.coroutines.flow.flowOf
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import com.peterish8.luvlyrics.core.Album
import com.peterish8.luvlyrics.core.ArtistPage
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.data.Playlist

/** "12 songs · 48 min" */
fun lengthOf(songs: Int, seconds: Int): String = listOfNotNull(countOf(songs, "song"), if (seconds < 60) null else if (seconds < 3600) "${seconds / 60} min" else "${seconds / 3600} h ${seconds / 60 % 60} min").joinToString(" · ")

/** Something a page asks for: on its way, here, or a sentence about what went wrong. Asked again when the network returns. */
class Loaded<T>(val value: T? = null, val problem: String? = null, val again: () -> Unit = {})
@Composable fun <T> load(key: String, ask: suspend () -> T): Loaded<T> {
    val app = LocalApp.current; var turn by remember(key) { mutableIntStateOf(0) }; var got by remember(key) { mutableStateOf<T?>(null) }; var bad by remember(key) { mutableStateOf<String?>(null) }
    LaunchedEffect(key, turn, app.online && got == null) { if (got != null && turn == 0) return@LaunchedEffect; bad = null; try { got = ask() } catch (e: ApiProblem) { bad = if (e.offline) "Connect to the internet to see this." else e.text } }
    return Loaded(got, bad) { turn++ }
}

/* ---------- Stream ---------- */

@Composable fun StreamPage(key: String) {
    val app = LocalApp.current; val d = app.discover; val nav = app.nav; val list = nav.list(key); val lib = app.library; val edges = LocalEdges.current
    LaunchedEffect(app.online) { d.load() }; FindAgain(list, key)
    val glow = Glow.of(app.player.song?.art(150)) ?: Color.Transparent
    // Pulling down past the top asks for the page again. The kept one stays until the new one is here.
    val far = with(LocalDensity.current) { 96.dp.toPx() }
    val refresh = { d.load(true); app.say(if (app.online) "Refreshing" else "You’re offline") }
    val pull = remember(d, far) { object : NestedScrollConnection {
        var got = 0f
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset { if (available.y < 0) got = 0f; return Offset.Zero }
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset { if (source == NestedScrollSource.UserInput && available.y > 0) got += available.y; return Offset.Zero }
        override suspend fun onPreFling(available: Velocity): Velocity { if (got > far) refresh(); got = 0f; return Velocity.Zero }
    } }
    LazyColumn(Modifier.fillMaxSize().nestedScroll(pull).semantics { customActions = listOf(CustomAccessibilityAction("Refresh") { refresh(); true }) }.drawBehind { drawRect(Brush.verticalGradient(listOf(glow.copy(alpha = glow.alpha * .20f), Color.Transparent), endY = 420.dp.toPx())) }, list, PaddingValues(bottom = edges.bottom)) {
        item("head", "head") { Row(Modifier.fillMaxWidth().padding(top = edges.top + 4.dp, start = Gap.gutter, end = 4.dp), verticalAlignment = Alignment.CenterVertically) { Title("Stream", Modifier.weight(1f), Type.page); IconKey(Glyph.plus, "Create") { nav.show(Sheet.Create) }; IconKey(Glyph.you, "You and settings") { nav.push(Place(Kind.Profile)) } } }
        // Six places to carry on from, two by two.
        val quick = quick(app.library.playlists.orEmpty(), lib.recent, lib.liked.orEmpty().size)
        items(quick.chunked(2), { "q:${it.first().key}" }, { "quick" }) { pair -> Row(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 4.dp), Arrangement.spacedBy(8.dp)) {
            for (q in pair) Row(Modifier.weight(1f).height(Gap.row).press(q.title, RoundedCornerShape(8.dp), hold = q.song?.let { s -> { nav.show(Sheet.SongMenu(s)) } }) { if (q.song != null) app.player.play(q.song, "Recently played") else nav.push(q.place!!) }.background(Ink.control.copy(alpha = .8f)), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Cover(q.art, Gap.row, corner = 8.dp, glyph = if (q.place?.kind == Kind.Liked) Glyph.heart else Glyph.disc); Say(q.title, type(13, androidx.compose.ui.text.font.FontWeight.SemiBold), Modifier.weight(1f).padding(end = 8.dp), 2) }
            if (pair.size == 1) Box(Modifier.weight(1f)) } }
        item("moods", "moods") { LazyRow(contentPadding = PaddingValues(horizontal = Gap.gutter, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(Discover.MOODS, { it.first }) { (name, ask) -> Chip(name, false) { nav.push(Place(Kind.Mix, ask, name)) } } } }
        if (d.forYou.isNotEmpty()) item("for", "shelf") { Section("Made for you", more = { nav.push(Place(Kind.QuickPicks, "", "Made for you")) }); SongShelf(d.forYou, "Made for you") }
        if (lib.recent.isNotEmpty()) item("recent", "shelf") { Section("Recently played"); SongShelf(lib.recent.take(20), "Recently played", false) }
        if (d.artists.isNotEmpty()) item("artists", "shelf") { Section("Artists for you"); LazyRow(contentPadding = PaddingValues(horizontal = Gap.gutter), horizontalArrangement = Arrangement.spacedBy(14.dp)) { items(d.artists, { it.name }) { a -> Card(a.name, "", a.image.orEmpty(), 104.dp, true) { nav.push(Place(Kind.Artist, a.name, a.name)) } } } }
        if (d.trending.isNotEmpty()) { item("trend", "head") { Section("Popular now", more = { nav.push(Place(Kind.Mix, "", "Popular now", d.trending)) }) }; itemsIndexed(d.trending.take(8), { _, s -> "t:${s.ref}" }, { _, _ -> "song" }) { i, s -> SongRow(s, number = i + 1) { app.player.play(d.trending, i, "Popular now") } } }
        d.cup?.let { (name, songs) -> item("cup", "shelf") { Section(name, more = { nav.push(Place(Kind.Mix, "", name, songs)) }); SongShelf(songs, name) } }
        if (d.more.isNotEmpty()) item("more", "shelf") { Section("Something else"); SongShelf(d.more, "Something else") }
        if (d.trending.isEmpty() && d.forYou.isEmpty()) item("none") { if (d.problem != null) Empty(d.problem!!, "Songs you downloaded still play.", if (lib.downloaded.isEmpty()) "Try again" else "Open downloads") { if (lib.downloaded.isEmpty()) d.load(true) else nav.push(Place(Kind.Downloads)) } else Waiting() }
    }
}
private class Quick(val key: String, val title: String, val art: String, val place: Place? = null, val song: Song? = null)
private fun quick(lists: List<Playlist>, recent: List<Song>, liked: Int): List<Quick> = buildList {
    if (liked > 0) add(Quick("liked", "Liked songs", "", Place(Kind.Liked)))
    lists.sortedByDescending { it.updatedAt }.take(3).forEach { add(Quick("p:${it.id}", it.name, it.cover.orEmpty(), Place(Kind.Playlist, it.id, it.name))) }
    recent.take(6 - size).forEach { add(Quick("s:${it.ref}", it.name, it.art(150), song = it)) }
}

/* ---------- Library ---------- */

private enum class Shelf(val label: String) { Playlists("Playlists"), Songs("Songs"), Artists("Artists"), Albums("Albums") }

/** How a list was last sorted, remembered for this listener. */
@Composable private fun order(list: String, first: Order): Pair<Order, (Order) -> Unit> {
    val app = LocalApp.current; var order by remember(list) { mutableStateOf(first) }
    LaunchedEffect(list, app.account.owner) { order = app.library.note("sort:$list")?.optString("by")?.let { n -> Order.entries.firstOrNull { it.name == n } } ?: first }
    return order to { o -> order = o; app.library.note("sort:$list", JSONObject().put("by", o.name)) }
}

@Composable fun LibraryPage(key: String) {
    val app = LocalApp.current; val lib = app.library; val nav = app.nav; val edges = LocalEdges.current; var shelf by rememberSaveable { mutableStateOf(Shelf.Playlists) }; val (order, sortBy) = order("songs", Order.Recent)
    val list = nav.list("$key#${shelf.name}"); FindAgain(list, "$key#${shelf.name}")
    Column {
        Row(Modifier.fillMaxWidth().padding(top = edges.top + 4.dp, start = Gap.gutter, end = 4.dp), verticalAlignment = Alignment.CenterVertically) { Title("Library", Modifier.weight(1f), Type.page); IconKey(Glyph.search, "Search your library") { app.search.narrow(com.peterish8.luvlyrics.search.Scope.Library); app.search.activate(); nav.open(Tab.Search) }; IconKey(Glyph.plus, "Create") { nav.show(Sheet.Create) } }
        LazyRow(contentPadding = PaddingValues(horizontal = Gap.gutter), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) { items(Shelf.entries) { Chip(it.label, shelf == it) { shelf = it } } }
        LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = edges.bottom)) {
            when (shelf) {
                Shelf.Playlists -> {
                    item("liked", "fixed") { Line("Liked songs", lib.liked?.let { countOf(it.size, "song") } ?: "", { nav.push(Place(Kind.Liked)) }, cover = { Cover("", Gap.cover, glyph = Glyph.heart) }) }
                    item("down", "fixed") { Line("Downloads", countOf(lib.downloaded.size, "song"), { nav.push(Place(Kind.Downloads)) }, cover = { Cover("", Gap.cover, glyph = Glyph.download) }) }
                    item("phone", "fixed") { Line("On this phone", "Music files you already have", { nav.push(Place(Kind.Phone)) }, cover = { Cover("", Gap.cover, glyph = Glyph.library) }) }
                    if (lib.hidden.isNotEmpty()) item("hidden", "fixed") { Line("Hidden songs", countOf(lib.hidden.size, "song"), { nav.push(Place(Kind.Hidden)) }, cover = { Cover("", Gap.cover, glyph = Glyph.hide) }) }
                    val all = lib.playlists
                    if (all == null || (all.isEmpty() && app.account.signedIn && !app.sync.arrived)) item("wait") { Waiting(3) }
                    else if (all.isEmpty()) item("none") { Empty("No playlists yet", "Make one for a mood, a trip or a person.", "New playlist") { nav.show(Sheet.NewPlaylist()) } }
                    else items(all, { it.id }, { "playlist" }) { p -> Line(p.name, lengthOf(p.songs, p.seconds), { nav.push(Place(Kind.Playlist, p.id, p.name)) }, Modifier.animateItem(), hold = { nav.show(Sheet.PlaylistMenu(p.id)) }, cover = { PlaylistCover(p.id, p.cover, Gap.cover) }) { if (p.offline) Icon(Glyph.download, 15.dp, Ink.faint); IconKey(Glyph.more, "More for ${p.name}", color = Ink.faint) { nav.show(Sheet.PlaylistMenu(p.id)) } } }
                }
                Shelf.Songs -> { val all = lib.songs?.let { sorted(it, order) }
                    if (all == null) item("wait") { Waiting() } else if (all.isEmpty()) item("none") { Empty("No songs saved", "Save a song from its menu, or add music that’s already on this phone.", "Add from this phone") { nav.push(Place(Kind.Phone)) } }
                    else { item("order", "head") { Row(Modifier.padding(horizontal = Gap.gutter, vertical = 4.dp), Arrangement.spacedBy(8.dp)) { Pill("Play", main = true, icon = Glyph.play) { app.player.play(all, 0, "Your songs") }; Pill(order.label, icon = Glyph.settings) { nav.show(Sheet.SortBy(listOf(Order.Recent, Order.Title, Order.Artist), order, sortBy)) } } }
                        items(all, { it.ref }, { "song" }) { s -> SongRow(s, Modifier.animateItem()) { app.player.play(all, all.indexOf(s), "Your songs") } } } }
                Shelf.Artists -> { val names = (lib.follows.map { it.name to it.image } + (lib.songs.orEmpty() + lib.liked.orEmpty()).filter { it.leadArtist.isNotBlank() }.groupBy { it.leadArtist }.map { it.key to app.discover.face(it.key) }).distinctBy { it.first.lowercase() }
                    if (names.isEmpty()) item("none") { Empty("No artists yet", "Follow an artist, or like a few songs, and they show up here.") } else items(names, { it.first }, { "artist" }) { (name, image) -> Line(name, if (lib.follows.any { it.name.equals(name, true) }) "Following" else "Artist", { nav.push(Place(Kind.Artist, name, name)) }, cover = { Cover(image ?: app.discover.face(name).orEmpty(), Gap.cover, round = true) }) } }
                Shelf.Albums -> { val albums = (lib.songs.orEmpty() + lib.liked.orEmpty()).filter { !it.album.isNullOrBlank() }.distinctBy { it.ref }.groupBy { it.album!! }.entries.sortedBy { it.key.lowercase() }
                    if (albums.isEmpty()) item("none") { Empty("No albums yet", "Albums of the songs you save and like show up here.") } else items(albums, { it.key }, { "album" }) { (name, songs) -> Line(name, "${songs.first().by} · ${countOf(songs.size, "song")}", { nav.push(songs.firstNotNullOfOrNull { it.albumId }?.let { Place(Kind.Album, it, name) } ?: Place(Kind.Mix, "", name, songs)) }, cover = { Cover(songs.first().art(150), Gap.cover) }) } }
            }
        }
    }
}

/** The playlist's own picture, or its first song's. */
@Composable fun PlaylistCover(id: String, cover: String?, size: androidx.compose.ui.unit.Dp, corner: androidx.compose.ui.unit.Dp = 6.dp) { val app = LocalApp.current
    if (!cover.isNullOrEmpty()) Cover(cover, size, corner = corner) else { val songs by remember(id) { app.library.songsOf(id) }.collectAsState(emptyList()); Cover(songs.firstOrNull()?.art(if (size > 100.dp) 500 else 150).orEmpty(), size, corner = corner) } }

/* ---------- pages inside a tab ---------- */

@Composable fun PlacePage(p: Place, key: String) {
    val app = LocalApp.current; val lib = app.library
    when (p.kind) {
        Kind.Artist -> ArtistScreen(p, key)
        Kind.Releases -> { val a = load("a:${p.arg}") { app.api.artist(p.arg) }; Column { Head(p.title); if (a.value != null) LazyColumn(contentPadding = PaddingValues(bottom = LocalEdges.current.bottom)) { items(a.value.albums, { it.id }) { AlbumLine(it) } } else Wait(a.problem, a.again) } }
        Kind.Album -> { val a = load("l:${p.arg}") { app.api.album(p.arg) }; Songs(key, a.value?.name ?: p.title, a.value?.let { listOfNotNull(it.artist.ifBlank { null }, it.year).joinToString(" · ") }.orEmpty(), a.value?.artwork.orEmpty(), a.value?.songs, a.problem, a.again, numbered = true) }
        Kind.Playlist -> { val it by remember(p.arg) { lib.playlist(p.arg) }.collectAsState(null); val songs by remember(p.arg) { lib.songsOf(p.arg) }.collectAsState(null)
            Songs(key, it?.name ?: p.title, it?.description.orEmpty(), it?.cover ?: songs?.firstOrNull()?.art(500).orEmpty(), songs, playlist = p.arg, empty = "Pick songs from your library or search everywhere.", menu = { app.nav.show(Sheet.PlaylistMenu(p.arg)) }) }
        Kind.Liked -> Songs(key, "Liked songs", "", lib.liked?.firstOrNull()?.art(500).orEmpty(), lib.liked, empty = "Tap the heart on a song and it lands here.")
        Kind.Mix, Kind.QuickPicks -> if (p.kind == Kind.QuickPicks) Songs(key, "Made for you", "Picked from what you play", app.discover.forYou.firstOrNull()?.art(500).orEmpty(), app.discover.forYou, extra = { saveMix(app, "Made for you", app.discover.forYou) })
            else if (p.arg.isEmpty()) Songs(key, p.title, "", p.songs.firstOrNull()?.art(500).orEmpty(), p.songs, extra = { saveMix(app, p.title, p.songs) })
            else { val a = load("m:${p.arg}") { app.api.search(p.arg, 40) }; Songs(key, p.title, "", a.value?.firstOrNull()?.art(500).orEmpty(), a.value, a.problem, a.again, extra = { saveMix(app, p.title, a.value.orEmpty()) }) }
        Kind.Hidden -> Songs(key, "Hidden songs", "These stay out of your library", "", lib.hidden, empty = "Songs you hide are kept here, so you can bring them back.")
        else -> MorePages(p, key)
    }
}
/** A mix changes from day to day; this keeps today's as a playlist. */
private fun LazyListScope.saveMix(app: App, title: String, songs: List<Song>) { if (songs.isNotEmpty()) item("keep") { Box(Modifier.fillMaxWidth().padding(Gap.gutter)) { Pill("Save as playlist", icon = Glyph.plus) {
    val name = "$title · ${SimpleDateFormat("d MMM", Locale.getDefault()).format(Date())}"; val id = app.library.create(name, songs); app.nav.push(Place(Kind.Playlist, id, name)); app.say("Saved to your playlists") } } } }
@Composable private fun Wait(problem: String?, again: () -> Unit) { if (problem == null) Waiting() else Empty("This didn’t load", problem, "Try again", run = again) }
@Composable private fun AlbumLine(a: Album) { val nav = LocalApp.current.nav; Line(a.name, listOfNotNull(a.year, a.artist.ifBlank { null }).joinToString(" · "), { nav.push(Place(Kind.Album, a.id, a.name)) }, cover = { Cover(a.artwork, Gap.cover) }) { Icon(Glyph.forward, 18.dp, Ink.faint, Modifier.padding(end = 14.dp)) } }

/** A list of songs with a head: an album, a playlist, a mix. The cover's own light runs down behind it into the page. */
@Composable fun Songs(key: String, title: String, under: String, art: String, songs: List<Song>?, problem: String? = null, again: () -> Unit = {}, numbered: Boolean = false, playlist: String? = null, empty: String = "There’s nothing here yet.", menu: (() -> Unit)? = null, extra: LazyListScope.() -> Unit = {}) {
    val app = LocalApp.current; val list = app.nav.list(key); val edges = LocalEdges.current; val glow = Glow.of(art.replace("500x500", "150x150").ifEmpty { null }) ?: Ink.raised; FindAgain(list, key)
    val (order, sortBy) = order(playlist ?: key, Order.Custom)
    val added by remember(playlist) { playlist?.let(app.library::addedIn) ?: flowOf(emptyMap()) }.collectAsState(emptyMap())
    var finding by rememberSaveable(key) { mutableStateOf(false) }; var typed by rememberSaveable(key, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    // While a row is being moved, the list on screen is this one.
    var moving by remember { mutableStateOf<Pair<List<Song>, String>?>(null) }; val shown = moving?.first ?: songs?.let { if (playlist == null) it else sorted(it, order, added) }
    val rows = shown?.let { if (finding) found(it, typed.text) else it }
    // A row can only be dragged while the whole list is in the listener's own order.
    val drag = playlist != null && order == Order.Custom && !finding
    LazyColumn(Modifier.fillMaxSize().drawBehind { val y = -(if (list.firstVisibleItemIndex > 0) 900f else list.firstVisibleItemScrollOffset.toFloat()); drawRect(Brush.verticalGradient(listOf(glow.copy(alpha = .38f), Color.Transparent), startY = y, endY = y + 460.dp.toPx())) }, list, PaddingValues(bottom = edges.bottom)) {
        item("head", "head") { Column {
            Row(Modifier.fillMaxWidth().padding(top = edges.top + 4.dp, start = 4.dp, end = 4.dp)) { IconKey(Glyph.chevron, "Back") { app.nav.back() }; Box(Modifier.weight(1f)); if (!songs.isNullOrEmpty() && (playlist != null || songs.size > 8)) IconKey(if (finding) Glyph.close else Glyph.search, if (finding) "Close search" else "Find in this list") { finding = !finding; typed = TextFieldValue() }; if (menu != null) IconKey(Glyph.more, "More for $title", onClick = menu) }
            if (finding) Entry(typed, { typed = it }, "Find in this list", true)
            if (art.isNotEmpty()) Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), Alignment.Center) { Cover(art, 196.dp, corner = 12.dp) }
            Column(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(4.dp)) { Title(title, style = Type.page); if (under.isNotEmpty()) Say(under, type(15, color = Ink.soft), lines = 3); if (!shown.isNullOrEmpty()) Say(lengthOf(shown.size, shown.sumOf { it.duration }), Type.meta) }
            if (!shown.isNullOrEmpty()) Row(Modifier.padding(horizontal = Gap.gutter, vertical = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                val here = app.player.from == title && app.player.playing; Pill(if (here) "Pause" else "Play", main = true, icon = if (here) Glyph.pause else Glyph.play) { if (app.player.from == title && app.player.song != null) app.player.toggle() else app.player.play(shown, 0, title) }
                Pill("Shuffle", icon = Glyph.shuffle) { app.player.play(shown, shown.indices.random(), title, shuffled = true) }
                DownloadAll(shown, playlist)
            }
            if (playlist != null && !songs.isNullOrEmpty()) Row(Modifier.padding(horizontal = Gap.gutter), Arrangement.spacedBy(8.dp)) { Pill("Add songs", icon = Glyph.plus) { app.nav.show(Sheet.AddSongs(playlist)) }; Pill(order.label, icon = Glyph.settings) { app.nav.show(Sheet.SortBy(Order.entries, order, sortBy)) } } } }
        if (rows == null || shown == null) item("wait") { Wait(problem, again) } else if (shown.isEmpty()) item("none") { Empty("Nothing here yet", empty, if (playlist != null) "Add songs" else null) { playlist?.let { app.nav.show(Sheet.AddSongs(it)) } } }
        else if (rows.isEmpty()) item("nomatch") { Empty("Not in this list", "Nothing here matches “${typed.text.trim()}”.") }
        else itemsIndexed(rows, { _, s -> s.ref }, { _, _ -> "song" }) { i, s ->
            SongRow(s, if (moving?.second == s.ref) Modifier else Modifier.animateItem(), playlist = playlist, number = if (numbered) i + 1 else null, end = if (!drag) null else ({ Grip(s, shown, { l -> moving = l to s.ref }, { moving?.let { m -> app.library.reorder(playlist!!, m.first.map { it.ref }) } }) }), play = { app.player.play(shown, shown.indexOf(s), title) }) }
        extra()
        // Once the saved order arrives, the list is the library's again.
    }
    LaunchedEffect(songs) { moving = null }
}
/** The handle that moves a row. It works after a short hold, so a scroll that starts on it stays a scroll. */
@Composable private fun Grip(s: Song, all: List<Song>, move: (List<Song>) -> Unit, drop: () -> Unit) { val now = androidx.compose.runtime.rememberUpdatedState(all); val app = LocalApp.current
    Row { IconKey(Glyph.more, "More for ${s.name}", color = Ink.faint) { app.nav.show(Sheet.SongMenu(s)) }
        Box(Modifier.padding(end = 4.dp).height(Gap.touch).reorder(s.ref, { by -> val l = now.value; val at = l.indexOfFirst { it.ref == s.ref }; val to = (at + by).coerceIn(0, l.lastIndex); if (at >= 0 && to != at) move(l.toMutableList().apply { add(to, removeAt(at)) }); to != at }, drop).padding(horizontal = 6.dp), Alignment.Center) { Icon(Glyph.grip, 20.dp, Ink.faint) } } }

@Composable private fun DownloadAll(songs: List<Song>, playlist: String?) { val app = LocalApp.current; val left = songs.filter { !it.onPhone && it.ref !in app.library.files }
    if (songs.any { !it.onPhone }) IconKey(if (left.isEmpty()) Glyph.tick else Glyph.download, if (left.isEmpty()) "Downloaded" else "Download ${countOf(left.size, "song")}", enabled = left.isNotEmpty()) { app.downloads.add(left); if (playlist != null) app.library.keepOffline(playlist, true) } }

@Composable private fun ArtistScreen(p: Place, key: String) {
    val app = LocalApp.current; val a = load("a:${p.arg}") { app.api.artist(p.arg) }; val it: ArtistPage? = a.value; val follows = app.library.follows.any { f -> f.name.equals(p.arg, true) }
    val face = it?.image ?: app.discover.face(p.arg).orEmpty(); val list = app.nav.list(key); val edges = LocalEdges.current; val glow = Glow.of(face.ifEmpty { null }) ?: Ink.raised; FindAgain(list, key)
    LazyColumn(Modifier.fillMaxSize().drawBehind { val y = -(if (list.firstVisibleItemIndex > 0) 900f else list.firstVisibleItemScrollOffset.toFloat()); drawRect(Brush.verticalGradient(listOf(glow.copy(alpha = .38f), Color.Transparent), startY = y, endY = y + 440.dp.toPx())) }, list, PaddingValues(bottom = edges.bottom)) {
        item("head") { Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(top = edges.top + 4.dp, start = 4.dp)) { IconKey(Glyph.chevron, "Back") { app.nav.back() } }
            Cover(face, 168.dp, round = true); Title(p.title.ifEmpty { p.arg }, Modifier.padding(top = 14.dp, start = Gap.gutter, end = Gap.gutter), Type.page)
            it?.followers?.let { n -> Say("${compact(n)} followers", Type.meta, Modifier.padding(top = 2.dp)) }
            Row(Modifier.padding(vertical = 12.dp), Arrangement.spacedBy(8.dp)) { Pill("Play", main = true, enabled = !it?.songs.isNullOrEmpty(), icon = Glyph.play) { app.player.play(it!!.songs, 0, p.arg) }; Pill(if (follows) "Following" else "Follow", icon = if (follows) Glyph.tick else Glyph.plus) { app.library.toggleFollow(p.arg, face.ifEmpty { null }) }
                val top = it?.songs.orEmpty()
                IconKey(Glyph.shuffle, "Shuffle ${p.arg}", enabled = top.isNotEmpty()) { app.player.play(top, top.indices.random(), p.arg, shuffled = true) }
                IconKey(Glyph.radio, "Start radio from ${p.arg}", enabled = top.isNotEmpty()) { app.autoplay.from(top.first()) } } } }
        if (it == null) item("wait") { Wait(a.problem, a.again) } else {
            if (it.songs.isNotEmpty()) { item("top", "head") { Section("Popular", more = { app.nav.push(Place(Kind.Mix, "", "Popular by ${p.arg}", it.songs)) }) }; itemsIndexed(it.songs.take(8), { _, s -> s.ref }, { _, _ -> "song" }) { i, s -> SongRow(s, under = s.album ?: s.by, number = i + 1) { app.player.play(it.songs, i, p.arg) } } }
            if (it.albums.isNotEmpty()) item("albums") { Section("Albums", more = { app.nav.push(Place(Kind.Releases, p.arg, "Albums by ${p.arg}")) }); AlbumShelf(it.albums.take(12)) }
            if (it.similar.isNotEmpty()) item("similar") { Section("Fans also like"); LazyRow(contentPadding = PaddingValues(horizontal = Gap.gutter), horizontalArrangement = Arrangement.spacedBy(14.dp)) { items(it.similar, { f -> f.name }) { f -> Card(f.name, "", f.image.orEmpty(), 104.dp, true) { app.nav.push(Place(Kind.Artist, f.name, f.name)) } } } }
            if (!it.bio.isNullOrBlank()) item("bio") { Section("About"); Say(it.bio, type(15, color = Ink.soft, line = 22f), Modifier.padding(horizontal = Gap.gutter), 12) }
        }
    }
}
fun compact(n: Long): String = when { n >= 1_000_000 -> "%.1fM".format(n / 1_000_000.0).replace(".0M", "M"); n >= 1_000 -> "%.1fK".format(n / 1_000.0).replace(".0K", "K"); else -> "$n" }
