package com.peterish8.luvlyrics.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import kotlinx.coroutines.delay
import androidx.compose.ui.layout.layout
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.SideEffect
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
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
    // Back closes the field first, unless something lies over this page.
    val awake by LocalAwake.current; OnLeave { focus.clearFocus() }
    fun leave() { focus.clearFocus(); s.close(); app.nav.errand?.let { s.narrow(Scope.All); app.nav.open(it) } }
    BackHandler(awake && s.open && app.nav.sheet == null && app.nav.deck == Deck.Closed && app.nav.stack.isEmpty()) { leave() }
    LaunchedEffect(s.open) { p.animateTo(if (s.open) 1f else 0f, moves.open()); }
    // Files on the phone are read when the field is first used, if the listener has already let the app see them.
    LaunchedEffect(s.open) { if (s.open) s.phone = PhoneMusic(app).songs() }
    // Discovery lies under the answers, so closing the field uncovers it exactly where it was. One goes before the other comes, so their words never cross.
    Box(Modifier.fillMaxSize()) {
        if (p.value < 1f || !s.open) Box(Modifier.graphicsLayer { alpha = 1 - (p.value * 2.2f).coerceIn(0f, 1f); translationY = -p.value * 28.dp.toPx() }) { DiscoverPage(key) }
        if (s.open || p.value > 0f) Box(Modifier.fillMaxSize().graphicsLayer { alpha = ((p.value - .35f) / .65f).coerceIn(0f, 1f); translationY = (1 - p.value) * 20.dp.toPx() }.background(Ink.ground).padding(top = edges.top + 64.dp), Alignment.TopCenter) {
            Box(Modifier.widthIn(max = if (LocalSpace.current.two) androidx.compose.ui.unit.Dp.Unspecified else READ).fillMaxSize()) { if (s.query.isBlank()) Recents(s) else Answers(s, "$key#answers") } }
        val list = app.nav.list(key); val far = with(androidx.compose.ui.platform.LocalDensity.current) { TITLE.toPx() }
        Field(s, { p.value }, { if (list.firstVisibleItemIndex > 0) far else list.firstVisibleItemScrollOffset.toFloat().coerceAtMost(far) }, edges.top, ::leave)
    }
}

/**
 * The one search field. [open] runs from its place on the page (0) to its place while typing (1). It is read while placing and
 * drawing only, so the field moves without being built again. While an answer is on its way a light runs along its lower edge.
 * As the page scrolls the title leaves with it by [risen] and the field stays at the top, on a ground of its own.
 */
@Composable private fun Field(s: SearchSession, open: () -> Float, risen: () -> Float, top: androidx.compose.ui.unit.Dp, close: () -> Unit) {
    val focus = LocalFocusManager.current; val ask = remember { FocusRequester() }; val app = LocalApp.current; val at by rememberUpdatedState(open); val up by rememberUpdatedState(risen); val far = with(androidx.compose.ui.platform.LocalDensity.current) { TITLE.toPx() }; val head by remember(far) { derivedStateOf { at() < .6f && up() < far * .8f } }; val leaving by remember { derivedStateOf { at() > .5f } }
    val prediction = s.prediction?.takeIf { s.field.selection.end == s.query.length }
    LaunchedEffect(s.summoned) { if (s.summoned) { ask.requestFocus(); s.summoned = false } }
    Box(Modifier.fillMaxWidth().drawBehind { val k = (up() / far).coerceIn(0f, 1f) * (1 - at().coerceIn(0f, 1f)); if (k > 0f) { val foot = top.toPx() + 62.dp.toPx(); drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(.78f to Ink.ground, 1f to androidx.compose.ui.graphics.Color.Transparent, endY = foot + 22.dp.toPx()), size = androidx.compose.ui.geometry.Size(size.width, foot + 22.dp.toPx()), alpha = k) } }.padding(top = top)) {
        if (head) Row(Modifier.padding(start = 8.dp, top = 8.dp).height(56.dp).graphicsLayer { val k = at(); val gone = up(); alpha = (1 - (k * 1.6f).coerceAtMost(1f)) * (1 - (gone / (far * .7f)).coerceIn(0f, 1f)); translationY = -k * 20.dp.toPx() - gone }, verticalAlignment = Alignment.CenterVertically) { Me(); Title("Search", Modifier.padding(start = 4.dp), Type.page) }
        val on = s.query.isEmpty()
        // On a wide page it stands at the start under the title, and goes to the middle over the answers.
        Row(Modifier.layout { m, c -> val k = at().coerceIn(0f, 1f); val edge = (Gap.gutter - 6.dp * k).roundToPx(); val wide = minOf(c.maxWidth, READ.roundToPx()); val side = edge + ((c.maxWidth - wide) / 2 * k).toInt(); val tall = (56.dp - 6.dp * k).roundToPx(); val p = m.measure(androidx.compose.ui.unit.Constraints.fixed(wide - edge * 2, tall)); layout(c.maxWidth, tall) { p.place(side, ((1 - k) * (far - up()) + 6.dp.toPx()).toInt()) } }
            .clip(CircleShape).drawBehind { drawRect(lerp(Ink.control, Ink.raised, at().coerceIn(0f, 1f))) }.asking(s.live == Live.Asking).rim(100.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            // The sign at the front says what the field does: it looks, and once it is open it leads back.
            Box(Modifier.size(Gap.touch), Alignment.Center) { Icon(Glyph.search, 21.dp, Ink.soft, Modifier.graphicsLayer { alpha = 1 - (at() * 2).coerceIn(0f, 1f) }); if (leaving) IconKey(Glyph.chevron, "Leave search", Modifier.graphicsLayer { val k = (at() * 2 - 1).coerceIn(0f, 1f); alpha = k; translationX = (1 - k) * 8.dp.toPx() }, onClick = close) }
            Box(Modifier.weight(1f).padding(end = 12.dp), Alignment.CenterStart) {
                if (on) Say("Songs, artists, albums", type(16, color = Ink.faint), Modifier.clearAndSetSemantics { })
                // The rest of the predicted search, after what is typed. The typed letters keep the listener's own spelling.
                else if (prediction != null) { val rest = rest(s.query, prediction); if (rest != null) androidx.compose.foundation.text.BasicText(androidx.compose.ui.text.buildAnnotatedString { withStyle(androidx.compose.ui.text.SpanStyle(color = androidx.compose.ui.graphics.Color.Transparent)) { append(s.query) }; withStyle(androidx.compose.ui.text.SpanStyle(color = Ink.faint)) { append(rest) } }, Modifier.clearAndSetSemantics { }, type(16), maxLines = 1) }
                BasicTextField(s.field, s::type, Modifier.fillMaxWidth().focusRequester(ask).onFocusChanged { if (it.isFocused) s.activate() }.semantics { contentDescription = "Search songs, artists and albums" }, textStyle = type(16), singleLine = true, cursorBrush = SolidColor(Ink.text),
                    keyboardOptions = KeyboardOptions(KeyboardCapitalization.None, autoCorrectEnabled = false, imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { s.submit(); app.library.searched(s.query); focus.clearFocus() }))
            }
            if (prediction != null) IconKey(Glyph.run, "Search for $prediction") { s.run(prediction); app.library.searched(prediction); focus.clearFocus() }
            if (on && !s.open) IconKey(Glyph.scan, "Scan a code or a cover") { app.nav.push(Place(Kind.Scan)) }
            if (!on) IconKey(Glyph.close, "Clear", size = 18.dp, color = Ink.soft) { s.clear(); ask.requestFocus() }
            else if (app.settings.voiceButton) MicKey { focus.clearFocus() }
        }
    }
}
/** The height of the title over the field, which is how far the field has to go to reach the top. */
private val TITLE = 66.dp
/** The widest a list of answers grows before it stands in the middle of a tablet. */
private val READ = 840.dp
/** The wait, on the field itself: a light in the colour of the song that plays runs along the lower edge. An answer that is quick never shows it. With less motion it stands still. */
@Composable private fun Modifier.asking(on: Boolean): Modifier {
    val calm = LocalMoves.current.calm; val room = LocalLight.current; val lit = remember { Animatable(0f) }; val run = remember { Animatable(0f) }
    LaunchedEffect(on) { if (on) { delay(180); lit.animateTo(1f, spring(1f, 300f)) } else lit.animateTo(0f, spring(1f, 500f)) }
    LaunchedEffect(on, calm) { if (on && !calm) { delay(180); while (true) { run.snapTo(0f); run.animateTo(1f, tween(1_300, easing = FastOutSlowInEasing)) } } }
    return drawBehind { val k = lit.value; if (k <= .01f) return@drawBehind; val c = room.main; val r = size.width * .34f; val x = if (calm) size.width / 2 else -r + run.value * (size.width + 2 * r)
        withTransform({ scale(1f, .16f, androidx.compose.ui.geometry.Offset(x, size.height)) }) { drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(0f to c.copy(alpha = .85f * k), .4f to c.copy(alpha = .30f * k), 1f to androidx.compose.ui.graphics.Color.Transparent, center = androidx.compose.ui.geometry.Offset(x, size.height), radius = r), r, androidx.compose.ui.geometry.Offset(x, size.height)) } }
}
/** The letters [whole] adds after [typed], or null when they do not line up letter for letter. */
private fun rest(typed: String, whole: String): String? = if (whole.startsWith(typed, ignoreCase = true)) whole.substring(typed.length) else null

/** The field is open and empty: what they really searched, then what they might want. */
@Composable private fun Recents(s: SearchSession) {
    val app = LocalApp.current; val edges = LocalEdges.current; val focus = LocalFocusManager.current; val past = app.library.searches; val more = app.discover.suggestions
    val go = { text: String -> s.run(text); app.library.searched(text); focus.clearFocus() }
    LazyColumn(contentPadding = PaddingValues(bottom = edges.bottom)) {
        if (past.isNotEmpty()) item("head", "head") { Row(Modifier.fillMaxWidth().padding(start = Gap.gutter, end = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Title("Recent searches", Modifier.padding(vertical = 8.dp))
            Box(Modifier.height(Gap.touch).press("Clear recent searches") { app.say("Recent searches cleared", app.library.forgetSearches()) }.padding(horizontal = 12.dp), Alignment.Center) { Say("Clear", Type.meta) } } }
        items(past.take(10), { "r:${it.key}" }, { "recent" }) { r -> Row(Modifier.animateItem(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).height(Gap.touch).press("Search for ${r.text}", give = .985f) { go(r.text) }.padding(start = Gap.gutter), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Icon(Glyph.clock, 19.dp, Ink.faint); Say(r.text, Type.row) }
            IconKey(Glyph.close, "Remove ${r.text}", size = 16.dp, color = Ink.faint) { app.say("Removed ${r.text}", app.library.forgetSearch(r.key)) } } }
        val fresh = more.filter { m -> past.none { it.key == Words.key(m.text) } }.take(8)
        if (fresh.isNotEmpty()) item("maybe", "head") { Section("You might like") }
        items(fresh, { "s:${it.text}" }, { "maybe" }) { m -> Row(Modifier.fillMaxWidth().height(Gap.row).press("Search for ${m.text}", give = .985f) { go(m.text) }.padding(start = Gap.gutter, end = 14.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            Cover(m.art, 40.dp, round = m.artist); Column(Modifier.weight(1f)) { Say(m.text, Type.row); Say(m.why, Type.meta) }; Icon(Glyph.run, 18.dp, Ink.faint) } }
        if (past.isEmpty() && fresh.isEmpty()) item("hint") { Empty("Find something to play", "Type a song, a singer or a film. A few letters are enough.") }
    }
}

/** Answers. What the listener already has comes first, with the letter that finds it. What the catalog knows arrives under that, so nothing on screen is pushed away. */
@Composable private fun Answers(s: SearchSession, key: String) {
    val app = LocalApp.current; val edges = LocalEdges.current; val focus = LocalFocusManager.current; val list = app.nav.list(key); val nav = app.nav; val q = s.query.trim()
    FindAgain(list, key)
    LaunchedEffect(s) { snapshotFlow { s.query to s.filter }.drop(1).collect { list.scrollToItem(0) } }
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) focus.clearFocus() }
    val keep = { app.library.searched(s.query) }; val all = s.filter == Scope.All; val mineOnly = s.filter == Scope.Library
    val songs = if (mineOnly) s.own else s.songs
    val lists = if (all) s.ownLists.take(2) else if (mineOnly) s.ownLists else emptyList(); val ownArtists = when (s.filter) { Scope.All -> s.ownArtists.take(1); Scope.Artists, Scope.Library -> s.ownArtists; else -> emptyList() }; val ownAlbums = when (s.filter) { Scope.All -> s.ownAlbums.filter { Words.key(it.name).startsWith(Words.key(q)) }.take(1); Scope.Albums, Scope.Library -> s.ownAlbums; else -> emptyList() }
    val mine = if (all) s.own.take(4) else emptyList(); val had = mine.mapTo(HashSet()) { it.ref }; val rest = if (all) songs.filter { it.ref !in had } else songs
    val artists = remember(songs, s.query, ownArtists) { if (mineOnly) emptyList() else artistsIn(songs, s.query).filter { a -> ownArtists.none { Words.key(it.name) == Words.key(a) } } }.let { if (all) it.take(1) else it }; val albums = s.albums.filter { a -> ownAlbums.none { it.id == a.id } }
    val play = { song: Song, from: List<Song> -> keep(); app.player.play(from, from.indexOf(song), "Search: $q") }
    var page by remember(s.query) { mutableIntStateOf(0) }; var paging by remember(s.query) { mutableStateOf(false) }; var ended by remember(s.query) { mutableStateOf(false) }
    fun older() {
        val asked = s.query; paging = true
        app.scope.launch { try { val rows = app.api.search(asked, 30, page + 1); page++; val before = s.songs.size; s.more(asked, rows); ended = rows.isEmpty() || s.songs.size == before } catch (e: ApiProblem) { app.say(e.text) } finally { paging = false } }
    }
    // A list keeps its first row in sight. Here the top is what counts: when an answer puts something better above, that is shown.
    val was = remember { arrayOfNulls<Any>(1) }; val now = listOf(songs, s.own, s.live == Live.Offline || s.live == Live.Failed); SideEffect { if (was[0] != now) { if (was[0] != null && list.firstVisibleItemIndex == 0 && list.firstVisibleItemScrollOffset == 0) list.requestScrollToItem(0); was[0] = now } }
    val nothing = when (s.filter) { Scope.Albums -> albums.isEmpty() && ownAlbums.isEmpty(); Scope.Artists -> artists.isEmpty() && ownArtists.isEmpty(); else -> songs.isEmpty() && s.own.isEmpty() && lists.isEmpty() && ownArtists.isEmpty() && ownAlbums.isEmpty() }
    val opens = lists.isNotEmpty() || ownArtists.isNotEmpty() || ownAlbums.isNotEmpty() || artists.isNotEmpty() || albums.isNotEmpty(); val two = all && LocalSpace.current.two && opens && (mine.isNotEmpty() || rest.isNotEmpty())
    Column {
        val chips = androidx.compose.foundation.lazy.rememberLazyListState(); val calm = LocalMoves.current.calm; LaunchedEffect(s.filter) { chips.show(s.filter.ordinal, calm) }
        LazyRow(state = chips, contentPadding = PaddingValues(horizontal = Gap.gutter), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 6.dp).selectableGroup()) { items(Scope.entries) { Chip(it.label, s.filter == it) { s.narrow(it) } } }
        LazyColumn(Modifier.fillMaxSize().veiled(list).pointerInput(s) { awaitEachGesture { awaitFirstDown(false, PointerEventPass.Initial); s.touch(true); do { val e = awaitPointerEvent(PointerEventPass.Final) } while (e.changes.any { it.pressed }); s.touch(false) } }, list, PaddingValues(top = 4.dp, bottom = edges.bottom)) {
            val here = Modifier
            if (s.live == Live.Offline || s.live == Live.Failed && !nothing) item("state", "state") { Row(here.arrives(this).fillMaxWidth().padding(start = Gap.gutter, end = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Icon(Glyph.offline, 18.dp, Ink.soft); Say(if (s.live == Live.Offline) (if (nothing) "You’re offline" else if (songs.isEmpty()) "You’re offline. This is what you have here." else "You’re offline. These are saved answers.") else if (songs.isEmpty()) "Search isn’t answering. This is what you have here." else "Search isn’t answering. These are saved answers.", Type.meta, Modifier.weight(1f), 2)
                Box(Modifier.height(Gap.touch).press("Try again") { s.retry() }.padding(horizontal = 12.dp), Alignment.Center) { Say("Try again", type(13, FontWeight.SemiBold)) } } }
            // A wide page has the songs on the left and everything that opens on the right, so neither is a scroll away from the other.
            if (two) item("both", "both") { Row(here.arrives(this).fillMaxWidth()) {
                Column(Modifier.weight(1.15f)) {
                    if (mine.isNotEmpty()) Section("In your library", tight = true); for (x in mine) androidx.compose.runtime.key("m:${x.ref}") { SongRow(x, seek = q) { play(x, listOf(x)) } }
                    if (rest.isNotEmpty()) Section(if (mine.isEmpty()) "Best matches" else "Everywhere", tight = mine.isEmpty()); for (x in rest) androidx.compose.runtime.key("s:${x.ref}") { SongRow(x, seek = q, add = true) { play(x, listOf(x)) } } }
                Column(Modifier.weight(1f)) {
                    val singers = ownArtists.map { it.name to it.image } + artists.map { it to null }
                    if (singers.isNotEmpty()) Section(if (singers.size == 1) "Artist" else "Artists", tight = true)
                    for ((name, image) in singers) { val face = image ?: app.discover.face(name).orEmpty(); Way(lit(name, q), name, "Artist", Place(Kind.Artist, name, name), face, Modifier, keep) { m -> Cover(face, Gap.cover, m, round = true) } }
                    if (lists.isNotEmpty()) Section("Your playlists", tight = singers.isEmpty())
                    for (x in lists) Way(lit(x.name, q), x.name, "Playlist · ${countOf(x.songs, "song")}", Place(Kind.Playlist, x.id, x.name), x.cover.orEmpty(), Modifier, keep) { m -> PlaylistCover(x.id, x.cover, Gap.cover, modifier = m) }
                    if (ownAlbums.isNotEmpty() || albums.isNotEmpty()) Section("Albums", tight = singers.isEmpty() && lists.isEmpty(), more = { s.narrow(Scope.Albums) })
                    for (a in ownAlbums) { val art = a.art(150); Way(lit(a.name, q), a.name, "Album · ${a.by}", a.id?.let { Place(Kind.Album, it, a.name) } ?: Place(Kind.Mix, "", a.name, a.songs), art, Modifier, keep) { m -> Cover(art, Gap.cover, m) } }
                    for (a in albums.take(8)) Way(lit(a.name, q), a.name, listOfNotNull("Album", a.artist.ifBlank { null }, a.year).joinToString(" · "), Place(Kind.Album, a.id, a.name), a.artwork, Modifier, keep) { m -> Cover(a.artwork, Gap.cover, m) } } } }
            else {
            if (all && (mine.isNotEmpty() || lists.isNotEmpty() || ownArtists.isNotEmpty() || ownAlbums.isNotEmpty())) item("mine", "head") { Section("In your library", tight = true) }
            items(lists, { "p:${it.id}" }, { "playlist" }) { x -> val to = Place(Kind.Playlist, x.id, x.name); Way(lit(x.name, q), x.name, "Playlist · ${countOf(x.songs, "song")}", to, x.cover.orEmpty(), here.arrives(this), keep) { m -> PlaylistCover(x.id, x.cover, Gap.cover, modifier = m) } }
            items(ownArtists, { "oa:${it.name}" }, { "artist" }) { a -> val face = a.image ?: app.discover.face(a.name).orEmpty(); Way(lit(a.name, q), a.name, listOfNotNull(if (a.follows) "Following" else "Artist", if (a.songs > 0) countOf(a.songs, "song") + " here" else null).joinToString(" · "), Place(Kind.Artist, a.name, a.name), face, here.arrives(this), keep) { m -> Cover(face, Gap.cover, m, round = true) } }
            items(ownAlbums, { "ol:${it.id ?: it.name}" }, { "album" }) { a -> val art = a.art(150); Way(lit(a.name, q), a.name, "Album · ${a.by}", a.id?.let { Place(Kind.Album, it, a.name) } ?: Place(Kind.Mix, "", a.name, a.songs), art, here.arrives(this), keep) { m -> Cover(art, Gap.cover, m) } }
            items(mine, { "m:${it.ref}" }, { "song" }) { x -> SongRow(x, here.arrives(this), seek = q) { play(x, listOf(x)) } }
            if (all && (rest.isNotEmpty() || artists.isNotEmpty())) item("songs", "head") { val alone = mine.isEmpty() && lists.isEmpty() && ownArtists.isEmpty() && ownAlbums.isEmpty(); Section(if (alone) "Best matches" else "Everywhere", tight = alone) }
            items(artists, { "a:$it" }, { "artist" }) { name -> val face = app.discover.face(name).orEmpty(); Way(lit(name, q), name, "Artist", Place(Kind.Artist, name, name), face, here.arrives(this), keep) { m -> Cover(face, Gap.cover, m, round = true) } }
            if (all || s.filter == Scope.Songs || mineOnly) items(rest, { "s:${it.ref}" }, { "song" }) { x -> SongRow(x, here.arrives(this), seek = q, add = true) { play(x, listOf(x)) } }
            if (s.filter == Scope.Songs && s.live == Live.Done && songs.size >= 20 && !ended) item("more") { Box(Modifier.fillMaxWidth().padding(8.dp), Alignment.Center) { Pill(if (paging) "Loading" else "More songs", enabled = !paging) { older() } } }
            if (all && albums.isNotEmpty()) item("albums", "shelf") { Column(here.arrives(this)) { Section("Albums", more = { s.narrow(Scope.Albums) }); AlbumShelf(albums) } }
            if (s.filter == Scope.Albums) items(albums, { "l:${it.id}" }, { "album" }) { a -> Way(lit(a.name, q), a.name, listOfNotNull("Album", a.artist.ifBlank { null }, a.year).joinToString(" · "), Place(Kind.Album, a.id, a.name), a.artwork, here.arrives(this), keep) { m -> Cover(a.artwork, Gap.cover, m) } }
            }
            if (nothing) item("none") { when {
                s.live == Live.Asking -> Soon { Waiting() }
                mineOnly -> Empty("Not in your library", "Nothing you saved matches “$q”.", "Search everywhere") { s.narrow(Scope.All) }
                Words.letters(q) < SearchSession.MIN_LETTERS -> Say("One more letter, and answers come.", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 12.dp), 2)
                s.live == Live.Offline -> Empty("Nothing saved for “$q”", if (app.library.downloaded.isEmpty()) "Try again when you’re back online." else "What you downloaded still plays.", if (app.library.downloaded.isEmpty()) null else "Open downloads") { app.nav.push(Place(Kind.Downloads)) }
                s.live == Live.Failed -> Empty("Search isn’t answering", s.problem, "Try again") { s.retry() }
                s.live == Live.Done -> Empty("Nothing for “$q”", "Check the spelling, or try the singer or the film.")
            } }
        }
    }
}
/** A row that opens a page: an artist, an album, a playlist. Its picture is the one that travels. */
@Composable private fun Way(title: androidx.compose.ui.text.AnnotatedString, name: String, under: String, to: Place, art: String, modifier: Modifier, keep: () -> Unit, cover: @Composable (Modifier) -> Unit) { val lift = rememberLift()
    Line(name, under, { keep(); lift.open(to, art) }, modifier, name = "$name, $under", shown = title, cover = { cover(Modifier.leaves(lift, to)) }) { Icon(Glyph.forward, 18.dp, Ink.faint, Modifier.padding(end = 14.dp)) } }

/** Singers the answers agree on, closest to the typed name first. */
private fun artistsIn(songs: List<Song>, query: String): List<String> {
    val wanted = Words.of(query); if (wanted.isEmpty()) return emptyList()
    return songs.flatMap { it.artist.split(", ") }.filter { it.isNotBlank() }.groupingBy { it }.eachCount().filterKeys { Words.match(Words.of(it), wanted) }.entries.sortedByDescending { it.value }.map { it.key }.take(8)
}

/* ---------- discovery ---------- */

@Composable private fun DiscoverPage(key: String) {
    val app = LocalApp.current; val d = app.discover; val edges = LocalEdges.current; val nav = app.nav; val list = nav.list(key)
    LaunchedEffect(app.online) { d.fill() }; FindAgain(list, key); val space = LocalSpace.current; val across = if (space.tablet) (space.page / 260.dp).toInt().coerceIn(2, 4) else 2
    LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(top = edges.top + 136.dp, bottom = edges.bottom)) {
        val pick = d.feature
        // The same row as the ones under it. Its arrow opens the whole list as a page.
        if (pick != null) item("feature", "shelf") { Chapter(pick.title.substringBefore(' '), pick.title.substringAfter(' '), 4.dp) { nav.push(Place(Kind.Mix, "", pick.title, pick.songs)) }; SongShelf(pick.songs.take(12), pick.title, false) }
        if (app.library.recent.isNotEmpty()) item("recent", "shelf") { Chapter("Back", "to these", if (pick == null) 4.dp else 28.dp); SongShelf(app.library.recent.take(12), "Recently played", false, recent = true) }
        if (d.artists.isNotEmpty()) item("artists", "shelf") { Chapter("Artists", "for you", 28.dp); LazyRow(contentPadding = PaddingValues(horizontal = Gap.gutter), horizontalArrangement = Arrangement.spacedBy(14.dp)) { items(d.artists, { it.name }) { a -> Card(a.name, "", a.image.orEmpty(), 92.dp, true, to = Place(Kind.Artist, a.name, a.name)) } } }
        item("kinds", "head") { Chapter("Pick", "a mood", 28.dp) }
        items(Discover.MOODS.chunked(across), { it.first().first }, { "mood" }) { few -> Row(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 5.dp), Arrangement.spacedBy(10.dp)) { for ((name, ask) in few) Mood(name, d.cover(name), Modifier.weight(1f), Place(Kind.Mix, ask, name)); repeat(across - few.size) { Spacer(Modifier.weight(1f)) } } }
    }
}

@Composable private fun Mood(name: String, art: String, modifier: Modifier, to: Place) { val lift = rememberLift(); Row(modifier.height(56.dp).press(name, CircleShape) { lift.open(to, art) }.background(androidx.compose.ui.graphics.Color.White.copy(alpha = .09f)).padding(6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
    Cover(art, 44.dp, Modifier.leaves(lift, to), round = true, glyph = Glyph.disc); Say(name, Type.rowOn, Modifier.weight(1f).padding(end = 10.dp)) } }
