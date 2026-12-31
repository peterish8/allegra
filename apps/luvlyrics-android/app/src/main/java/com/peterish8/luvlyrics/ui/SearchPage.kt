package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Words
import com.peterish8.luvlyrics.data.Discover
import com.peterish8.luvlyrics.search.Live
import com.peterish8.luvlyrics.search.Scope
import com.peterish8.luvlyrics.search.SearchSession
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.data.PhoneMusic
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * Search. At rest it is a page to discover from, with the field as its centrepiece. A tap on the field moves that same field up
 * and quietens it; the page behind turns into recents, then into answers. Every step runs backwards from wherever it is.
 */
@Composable fun SearchPage(key: String) {
    val app = LocalApp.current; val s = app.search; val moves = LocalMoves.current; val edges = LocalEdges.current; val focus = LocalFocusManager.current
    val p = remember { Animatable(if (s.open) 1f else 0f) }
    LaunchedEffect(s.open) { p.animateTo(if (s.open) 1f else 0f, moves.open()); }
    // Files on the phone are read when the field is first used, if the listener has already let the app see them.
    LaunchedEffect(s.open) { if (s.open) s.phone = PhoneMusic(app).songs() }
    // Discovery lies under the answers, so closing the field uncovers it exactly where it was.
    Box(Modifier.fillMaxSize()) {
        if (p.value < 1f || !s.open) Box(Modifier.graphicsLayer { alpha = 1 - p.value.coerceIn(0f, 1f); translationY = -p.value * 28.dp.toPx() }) { DiscoverPage(key) }
        if (s.open || p.value > 0f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = p.value.coerceIn(0f, 1f); translationY = (1 - p.value) * 20.dp.toPx() }.background(Ink.ground).padding(top = edges.top + 64.dp)) {
            if (s.query.isBlank()) Recents(s) else Answers(s, "$key#answers") }
        Field(s, { p.value }, Modifier.padding(top = edges.top)) { focus.clearFocus(); s.close() }
    }
}

/** The one search field. [open] runs from its place on the page (0) to its place while typing (1). */
@Composable private fun Field(s: SearchSession, open: () -> Float, modifier: Modifier, close: () -> Unit) {
    val focus = LocalFocusManager.current; val ask = remember { FocusRequester() }; val app = LocalApp.current
    val k = open().coerceIn(0f, 1f); val prediction = s.prediction?.takeIf { s.field.selection.end == s.query.length }
    Box(modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 8.dp, top = 8.dp).height(56.dp).graphicsLayer { alpha = 1 - k * 1.6f; translationY = -k * 20.dp.toPx() }, verticalAlignment = Alignment.CenterVertically) { if (k < .6f) { Me(); Title("Search", Modifier.padding(start = 4.dp), Type.page) } }
        Row(Modifier.offset { androidx.compose.ui.unit.IntOffset(0, ((1 - k) * 66.dp.toPx() + 6.dp.toPx()).toInt()) }.fillMaxWidth().padding(start = Gap.gutter - 8.dp * k, end = Gap.gutter - 12.dp * k), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).height(56.dp - 6.dp * k).clip(CircleShape).drawBehind { drawRect(lerp(Ink.control, Ink.raised, k)) }.padding(start = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Glyph.search, 21.dp, Ink.soft)
                Box(Modifier.weight(1f).padding(horizontal = 12.dp), Alignment.CenterStart) {
                    if (s.query.isEmpty()) Say("Songs, artists, albums", type(16, color = Ink.faint), Modifier.clearAndSetSemantics { })
                    // The rest of the predicted search, after what is typed. The typed letters keep the listener's own spelling.
                    else if (prediction != null) { val rest = rest(s.query, prediction); if (rest != null) androidx.compose.foundation.text.BasicText(androidx.compose.ui.text.buildAnnotatedString { withStyle(androidx.compose.ui.text.SpanStyle(color = androidx.compose.ui.graphics.Color.Transparent)) { append(s.query) }; withStyle(androidx.compose.ui.text.SpanStyle(color = Ink.faint)) { append(rest) } }, Modifier.clearAndSetSemantics { }, type(16), maxLines = 1) }
                    BasicTextField(s.field, s::type, Modifier.fillMaxWidth().focusRequester(ask).onFocusChanged { if (it.isFocused) s.activate() }.semantics { contentDescription = "Search songs, artists and albums" }, textStyle = type(16), singleLine = true, cursorBrush = SolidColor(Ink.text),
                        keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { s.submit(); app.library.searched(s.query); focus.clearFocus() }))
                }
                if (prediction != null) IconKey(Glyph.run, "Search for $prediction") { s.run(prediction); app.library.searched(prediction); focus.clearFocus() }
                if (s.query.isEmpty() && !s.open) IconKey(Glyph.scan, "Scan a code") { app.nav.push(Place(Kind.Scan)) }
                if (s.query.isNotEmpty()) IconKey(Glyph.close, "Clear", size = 18.dp, color = Ink.soft) { s.clear(); ask.requestFocus() }
                else if (app.settings.voiceButton) IconKey(Glyph.mic, "Ask Allegra") { focus.clearFocus(); app.nav.show(Sheet.Voice) }
            }
            if (k > .01f) Box(Modifier.size(width = 76.dp * k, height = Gap.touch).graphicsLayer { alpha = k }.press("Leave search", run = close), Alignment.Center) { Say("Cancel", type(15, FontWeight.SemiBold)) }
        }
    }
}
/** The letters [whole] adds after [typed], or null when they do not line up letter for letter. */
private fun rest(typed: String, whole: String): String? = if (whole.startsWith(typed, ignoreCase = true)) whole.substring(typed.length) else null

/** The field is open and empty: what they really searched, then what they might want. */
@Composable private fun Recents(s: SearchSession) {
    val app = LocalApp.current; val edges = LocalEdges.current; val focus = LocalFocusManager.current; val past = app.library.searches; val more = app.discover.suggestions
    val go = { text: String -> s.run(text); app.library.searched(text); focus.clearFocus() }
    LazyColumn(contentPadding = PaddingValues(bottom = edges.bottom)) {
        if (past.isNotEmpty()) item("head", "head") { Row(Modifier.fillMaxWidth().padding(start = Gap.gutter, end = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Title("Recent searches", Modifier.padding(vertical = 8.dp))
            Box(Modifier.height(Gap.touch).press("Clear recent searches") { app.nav.show(Sheet.Ask("Clear recent searches?", "They’re removed from this phone. Your music and playlists stay.", "Clear") { app.library.forgetSearches() }) }.padding(horizontal = 12.dp), Alignment.Center) { Say("Clear", Type.meta) } } }
        items(past.take(10), { "r:${it.key}" }, { "recent" }) { r -> Row(Modifier.animateItem(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).height(Gap.touch).press("Search for ${r.text}", give = .985f) { go(r.text) }.padding(start = Gap.gutter), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Icon(Glyph.clock, 19.dp, Ink.faint); Say(r.text, Type.row) }
            IconKey(Glyph.close, "Remove ${r.text}", size = 16.dp, color = Ink.faint) { app.library.forgetSearch(r.key) } } }
        val fresh = more.filter { m -> past.none { it.key == Words.key(m.text) } }.take(8)
        if (fresh.isNotEmpty()) item("maybe", "head") { Section("You might like") }
        items(fresh, { "s:${it.text}" }, { "maybe" }) { m -> Row(Modifier.fillMaxWidth().height(Gap.row).press("Search for ${m.text}", give = .985f) { go(m.text) }.padding(start = Gap.gutter, end = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Cover(m.art, 40.dp, round = m.artist); Column(Modifier.weight(1f)) { Say(m.text, Type.row); Say(m.why, Type.meta) }; Icon(Glyph.run, 18.dp, Ink.faint) } }
        if (past.isEmpty() && fresh.isEmpty()) item("hint") { Empty("Find something to play", "Type a song, a singer or a film. A few letters are enough.") }
    }
}

/** Answers. They sharpen as they arrive and never slide away from under a finger. */
@Composable private fun Answers(s: SearchSession, key: String) {
    val app = LocalApp.current; val edges = LocalEdges.current; val focus = LocalFocusManager.current; val list = app.nav.list(key); val nav = app.nav
    FindAgain(list, key)
    LaunchedEffect(s) { snapshotFlow { s.query to s.filter }.drop(1).collect { list.scrollToItem(0) } }
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) focus.clearFocus() }
    val keep = { app.library.searched(s.query) }
    val songs = if (s.filter == Scope.Library) s.own else s.songs
    val mine = if (s.filter == Scope.All) s.own.filter { o -> songs.take(3).none { it.ref == o.ref } }.take(3) else emptyList()
    val artists = remember(songs, s.query) { artistsIn(songs, s.query) }
    val play = { song: Song, from: List<Song> -> keep(); app.player.play(from, from.indexOf(song), "Search: ${s.query.trim()}") }
    val lists = if (s.filter == Scope.Library) Words.of(s.query).let { q -> app.library.playlists.orEmpty().filter { Words.match(Words.of(it.name), q) } } else emptyList()
    var page by remember(s.query) { mutableIntStateOf(0) }; var paging by remember(s.query) { mutableStateOf(false) }; var ended by remember(s.query) { mutableStateOf(false) }
    fun older() {
        val q = s.query; paging = true
        app.scope.launch { try { val rows = app.api.search(q, 30, page + 1); page++; val had = s.songs.size; s.more(q, rows); ended = rows.isEmpty() || s.songs.size == had } catch (e: ApiProblem) { app.say(e.text) } finally { paging = false } }
    }
    Column {
        LazyRow(contentPadding = PaddingValues(horizontal = Gap.gutter), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp)) { items(Scope.entries) { Chip(it.label, s.filter == it) { s.narrow(it) } } }
        LazyColumn(Modifier.fillMaxSize().pointerInput(s) { awaitEachGesture { awaitFirstDown(false, PointerEventPass.Initial); s.touch(true); do { val e = awaitPointerEvent(PointerEventPass.Final) } while (e.changes.any { it.pressed }); s.touch(false) } }, list, PaddingValues(bottom = edges.bottom)) {
            if (s.live == Live.Offline || s.live == Live.Failed) item("state", "state") { Row(Modifier.fillMaxWidth().padding(start = Gap.gutter, end = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Icon(Glyph.offline, 18.dp, Ink.soft); Say(if (s.live == Live.Offline) (if (songs.isEmpty() && mine.isEmpty()) "You’re offline" else "You’re offline. These are saved answers.") else "Search isn’t answering right now", Type.meta, Modifier.weight(1f), 2)
                Box(Modifier.height(Gap.touch).press("Try again") { s.retry() }.padding(horizontal = 12.dp), Alignment.Center) { Say("Try again", type(13, FontWeight.SemiBold)) } } }
            if (s.filter == Scope.All || s.filter == Scope.Artists) items(if (s.filter == Scope.All) artists.take(1) else artists, { "a:$it" }, { "artist" }) { name -> val lift = rememberLift(); val to = Place(Kind.Artist, name, name); val face = app.discover.face(name).orEmpty(); Line(name, "Artist", { keep(); lift.open(to, face) }, cover = { Cover(face, Gap.cover, Modifier.leaves(lift, to), round = true) }) { Icon(Glyph.forward, 18.dp, Ink.faint, Modifier.padding(end = 14.dp)) } }
            if (mine.isNotEmpty()) { item("mine", "head") { Section("In your library") }; items(mine, { "m:${it.ref}" }, { "song" }) { x -> SongRow(x) { play(x, mine) } } }
            if (s.filter == Scope.All || s.filter == Scope.Songs || s.filter == Scope.Library) {
                if (mine.isNotEmpty() && songs.isNotEmpty()) item("songs", "head") { Section("Songs") }
                items(songs, { "s:${it.ref}" }, { "song" }) { x -> SongRow(x, Modifier.animateItem(fadeInSpec = null, fadeOutSpec = null, placementSpec = null)) { play(x, listOf(x)) } }
            }
            items(lists, { "p:${it.id}" }, { "playlist" }) { x -> val lift = rememberLift(); val to = Place(Kind.Playlist, x.id, x.name); Line(x.name, countOf(x.songs, "song"), { keep(); lift.open(to, x.cover.orEmpty()) }, cover = { PlaylistCover(x.id, x.cover, Gap.cover, modifier = Modifier.leaves(lift, to)) }) { Icon(Glyph.forward, 18.dp, Ink.faint, Modifier.padding(end = 14.dp)) } }
            if (s.filter == Scope.Songs && s.live == Live.Done && songs.size >= 20 && !ended) item("more") { Box(Modifier.fillMaxWidth().padding(8.dp), Alignment.Center) { Pill(if (paging) "Loading" else "More songs", enabled = !paging) { older() } } }
            if (s.filter == Scope.All && s.albums.isNotEmpty()) item("albums", "shelf") { Section("Albums", more = { s.narrow(Scope.Albums) }); AlbumShelf(s.albums) }
            if (s.filter == Scope.Albums) items(s.albums, { "l:${it.id}" }, { "album" }) { a -> val lift = rememberLift(); val to = Place(Kind.Album, a.id, a.name); Line(a.name, listOfNotNull("Album", a.artist.ifBlank { null }, a.year).joinToString(" · "), { keep(); lift.open(to, a.artwork) }, cover = { Cover(a.artwork, Gap.cover, Modifier.leaves(lift, to)) }) { Icon(Glyph.forward, 18.dp, Ink.faint, Modifier.padding(end = 14.dp)) } }
            val none = when (s.filter) { Scope.Albums -> s.albums.isEmpty(); Scope.Artists -> artists.isEmpty(); else -> songs.isEmpty() && mine.isEmpty() && lists.isEmpty() }
            if (none) item("none") { when {
                s.live == Live.Asking -> Waiting()
                s.filter == Scope.Library -> Empty("Not in your library", "Nothing you saved matches “${s.query.trim()}”.", "Search everywhere") { s.narrow(Scope.All) }
                s.live == Live.Done && Words.letters(s.query) >= SearchSession.MIN_LETTERS -> Empty("Nothing for “${s.query.trim()}”", "Check the spelling, or try the singer or the film.")
            } }
        }
    }
}

/** Singers the answers agree on, closest to the typed name first. */
private fun artistsIn(songs: List<Song>, query: String): List<String> {
    val wanted = Words.of(query); if (wanted.isEmpty()) return emptyList()
    return songs.flatMap { it.artist.split(", ") }.filter { it.isNotBlank() }.groupingBy { it }.eachCount().filterKeys { Words.match(Words.of(it), wanted) }.entries.sortedByDescending { it.value }.map { it.key }.take(8)
}

/* ---------- discovery ---------- */

@Composable private fun DiscoverPage(key: String) {
    val app = LocalApp.current; val d = app.discover; val edges = LocalEdges.current; val nav = app.nav; val list = nav.list(key)
    LaunchedEffect(app.online) { d.load() }; FindAgain(list, key)
    LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = edges.top + 136.dp, bottom = edges.bottom)) {
        val pick = d.feature
        if (pick != null) item("feature", "feature") { Feature(pick) }
        if (app.library.recent.isNotEmpty()) item("recent", "shelf") { Section("Back to these"); SongShelf(app.library.recent.take(12), "Recently played", false) }
        if (d.artists.isNotEmpty()) item("artists", "shelf") { Section("Artists for you"); LazyRow(contentPadding = PaddingValues(horizontal = Gap.gutter), horizontalArrangement = Arrangement.spacedBy(14.dp)) { items(d.artists, { it.name }) { a -> Card(a.name, "", a.image.orEmpty(), 92.dp, true, to = Place(Kind.Artist, a.name, a.name)) } } }
        item("kinds", "head") { Section("Pick a mood") }
        items(Discover.MOODS.chunked(2), { it.first().first }, { "mood" }) { pair -> Row(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 5.dp), Arrangement.spacedBy(10.dp)) { for ((name, ask) in pair) Mood(name, d.cover(name), Modifier.weight(1f), Place(Kind.Mix, ask, name)); if (pair.size == 1) Spacer(Modifier.weight(1f)) } }
    }
}

/** The page's one big gesture: three covers laid over each other in the light of the first. */
@Composable private fun Feature(f: Discover.Feature) {
    val app = LocalApp.current; val glow = Glow.of(f.songs.first().art(150)) ?: Ink.control
    val lift = rememberLift(); val to = Place(Kind.Mix, "", f.title, f.songs)
    Box(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 8.dp).height(196.dp).press("${f.title}. ${f.why}", RoundedCornerShape(Bend.card), give = .985f) { lift.open(to, f.songs.first().art(500)) }
        .drawBehind { drawRect(lerp(Ink.raised, glow, .34f)); drawRect(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(Ink.ground.copy(alpha = .55f), androidx.compose.ui.graphics.Color.Transparent))) }) {
        Box(Modifier.align(Alignment.CenterEnd).padding(end = 18.dp).size(168.dp)) {
            f.songs.drop(1).take(2).reversed().forEachIndexed { i, s -> val n = if (f.songs.size > 2) 1 - i else 0; Box(Modifier.align(Alignment.Center).graphicsLayer { rotationZ = if (n == 1) -11f else 8f; translationX = (if (n == 1) -34 else 22).dp.toPx(); translationY = (if (n == 1) 6 else -10).dp.toPx() }) { Cover(s.art(500), 118.dp, corner = 18.dp) } }
            Box(Modifier.align(Alignment.Center).graphicsLayer { rotationZ = -2f }) { Cover(f.songs.first().art(500), 128.dp, Modifier.leaves(lift, to), 10.dp) }
        }
        Column(Modifier.align(Alignment.BottomStart).padding(16.dp).fillMaxWidth(.46f)) { Say(f.title, type(22, FontWeight.Bold), lines = 3); Say(f.why, type(13, color = Ink.text.copy(alpha = .75f)), Modifier.padding(top = 4.dp), 2) }
    }
}
@Composable private fun Mood(name: String, art: String, modifier: Modifier, to: Place) { val lift = rememberLift(); Row(modifier.height(56.dp).press(name, CircleShape) { lift.open(to, art) }.background(androidx.compose.ui.graphics.Color.White.copy(alpha = .09f)).padding(6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Cover(art, 44.dp, Modifier.leaves(lift, to), round = true, glyph = Glyph.disc); Say(name, Type.rowOn, Modifier.weight(1f).padding(end = 10.dp)) } }
