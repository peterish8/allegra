package com.peterish8.luvlyrics.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateDpAsState
import kotlinx.coroutines.withContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import com.peterish8.luvlyrics.taste.MoodMix
import com.peterish8.luvlyrics.taste.Mood
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.lerp
import androidx.compose.foundation.text.BasicText
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Calendar
import com.peterish8.luvlyrics.social.CupLine
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextAlign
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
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
import com.peterish8.luvlyrics.social.Friends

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

/** A part of Stream, named in the app's own voice: one strong word and the rest quiet. */
/** The same emphasis on the first word for Stream shelves and page titles. */
@Composable internal fun PageHeading(strong: String, rest: String, modifier: Modifier) {
    Say(buildAnnotatedString {
        append(strong)
        if (rest.isNotBlank()) withStyle(SpanStyle(Ink.soft, fontWeight = FontWeight.Normal)) {
            if (rest != "Link" || strong != "Luv") append(" ")
            append(rest)
        }
    }, Type.page, modifier.semantics { heading() }, 2)
}

@Composable fun Chapter(strong: String, rest: String, top: androidx.compose.ui.unit.Dp = 34.dp, more: (() -> Unit)? = null) = Row(Modifier.fillMaxWidth().padding(start = Gap.gutter, end = 4.dp, top = top, bottom = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    PageHeading(strong, rest, Modifier.weight(1f).padding(vertical = 8.dp))
    if (more != null) IconKey(Glyph.forward, "See all, $strong $rest", color = Ink.soft, onClick = more) }

/** The songs of "Jump back in". A tap on one of them never moves it: the row under a finger stays where it is until the page is out of sight. */
@Composable private fun steady(now: List<Song>): List<Song> { var kept by remember { mutableStateOf(now) }; if (kept !== now && kept.take(6).none { it.ref == now.firstOrNull()?.ref }) kept = now; val awake = LocalAwake.current; OnLeave { kept = now }; LaunchedEffect(now) { if (!awake.value) kept = now }; return kept }

/**
 * The line to friends for this page. Who they are and what they hear is asked for only while they have been pulled down
 * ([open]); the rest of the time only your own name is, so the app knows Friends is there.
 */
@Composable private fun HearFriends(open: Boolean) { val app = LocalApp.current; val awake by LocalAwake.current; if (awake && app.inFront) { Needs(Friends.ME); if (open && app.friends.me?.name != null) Needs(Friends.LIST, Friends.HEARING, Friends.THEIRS) } }

@Composable fun StreamPage(key: String) {
    val app = LocalApp.current; val d = app.discover; val nav = app.nav; val list = nav.list(key); val lib = app.library; val edges = LocalEdges.current; val recent = rememberRecentView(); val light = LocalLight.current
    LaunchedEffect(app.online) { d.fill() }; FindAgain(list, key); LaunchedEffect(app.account.signedIn, app.inFront, app.online) { if (app.inFront && app.online) d.lookAtCups(app.account.signedIn) }; LaunchedEffect(app.started, app.account.owner) { if (app.started) app.cups.open() }
    // Pulling down past the top asks for the page again. The kept one stays until the new one is here.
    val far = with(LocalDensity.current) { 96.dp.toPx() }
    val refresh = { d.load(true); app.scope.launch { app.pullRecent() }; if (app.online) app.say("Refreshing", Busy({ d.loading }) { d.problem?.let { After(it, false) } ?: After("Fresh picks are in") }) else app.say("You’re offline") }
    // The page comes along with less and less, and the room's light comes down with it. Past the mark it is caught: a tick, and the words say so.
    var friendsOpen by rememberSaveable { mutableStateOf(false) }
    val pull = rememberPull(list, far, { friendsOpen = true }, refresh); val pulled = pull.by; val caught = pull.caught
    // The pills follow the listening: feelings played from their pages or named in songs, then favourite artists and languages.
    fun ofNow(): List<Pair<String, String>> { val heard = (lib.recent + lib.liked.orEmpty()).distinctBy { it.ref }; val book = app.taste.book
        val named = heard.map { "${it.title} ${it.album.orEmpty()}".lowercase().split(Regex("[^\\p{L}\\p{M}]+")) }
        val weights = com.peterish8.luvlyrics.taste.Mood.entries.associate { m -> m.label to app.taste.moods.weight(m) + named.count { words -> words.any { it in m.words } } }
        val artists = book?.topArtists.orEmpty().filter { it.second >= 3 }.map { it.first }
        return Calendar.getInstance().let { Discover.moods(it.get(Calendar.HOUR_OF_DAY), it.get(Calendar.DAY_OF_WEEK) in setOf(Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY), weights, book?.languages.orEmpty(), artists) } }
    // Worked out on each visit and once when the taste is first known, never while a finger is on the row.
    var moods by remember { mutableStateOf(ofNow()) }; OnShow(app.taste.book == null) { moods = ofNow() }
    // The mood that was touched lights up and stays lit while its page is open, so coming back shows where it came from.
    var asked by rememberSaveable { mutableStateOf("") }; OnShow { if (asked.isNotEmpty()) { delay(700); asked = "" } }
    val songs = steady(remember(lib.recent, app.player.song?.ref) { (listOfNotNull(app.player.song) + lib.recent).distinctBy { it.ref } })
    // Decided once for each visit, when the library is known: the first song somebody plays must not move the page under their finger.
    val first = remember { mutableStateOf<Boolean?>(null) }; OnLeave { if (first.value == true) first.value = null }; if (first.value == null && lib.liked != null && lib.playlists != null) first.value = songs.isEmpty() && lib.playlists.isNullOrEmpty() && lib.liked.isNullOrEmpty(); val new = first.value == true
    val mine = app.started && app.account.signedIn; if (mine) HearFriends(friendsOpen)
    OnLeave { friendsOpen = false }
    val pals = if (mine) app.friends.circle.friends else emptyList()
    // A swipe up puts the friends away; that swipe does only that, so the page does not run on underneath.
    val away = remember { object : NestedScrollConnection { var taken = false
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset { if (available.y >= 0f || !(friendsOpen || taken)) return Offset.Zero; friendsOpen = false; taken = true; return Offset(0f, available.y) }
        override suspend fun onPreFling(available: Velocity): Velocity { if (!taken) return Velocity.Zero; taken = false; return available } } }
    val headTop by animateDpAsState(if (friendsOpen) 0.dp else edges.top, spring(1f, 300f), label = "head")
    Box(Modifier.fillMaxSize().nestedScroll(pull).drawBehind { val by = pulled.value; headerGlow(light.now, if (list.firstVisibleItemIndex > 0) 1e6f else list.firstVisibleItemScrollOffset - by * 1.5f, edges.top.toPx(), light.power * (1 + .5f * (by / far).coerceAtMost(1.2f))) }) {
    val drawn by remember { derivedStateOf { pulled.value > 1f } }; if (drawn) Box(Modifier.fillMaxWidth().padding(top = edges.top).height(48.dp).graphicsLayer { val k = (pulled.value / far - .2f) / .4f; alpha = k.coerceIn(0f, 1f); translationY = pulled.value * .5f - 24.dp.toPx() }, Alignment.Center) { Roll(if (!app.online) "You’re offline" else if (friendsOpen) "Your friends are here" else if (caught) "Hold for friends, let go to refresh" else "Pull for fresh picks", type(13, FontWeight.SemiBold, if (caught) Ink.text else Ink.soft)) }
    LazyColumn(Modifier.fillMaxSize().nestedScroll(away).graphicsLayer { translationY = pulled.value }.semantics { customActions = listOf(CustomAccessibilityAction("Refresh") { refresh(); true }, CustomAccessibilityAction("Show friends") { friendsOpen = true; list.requestScrollToItem(0); true }) }, list, PaddingValues(bottom = edges.bottom)) {
        item("head", "head") { Column { FriendsWall(friendsOpen, pals, app.account.signedIn, edges.top) { friendsOpen = false }; StreamHead(recent, headTop) } }
        item("moods", "moods") { LazyRow(contentPadding = PaddingValues(horizontal = Gap.gutter, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(moods, { it.first }) { (name, ask) -> Chip(name, asked == name) { asked = name; nav.push(Place(Kind.Mix, ask, name)) } } } }
        if (new) item("recent", "first") { Column(Modifier.fillMaxWidth().padding(start = Gap.gutter, end = Gap.gutter, top = 28.dp, bottom = 12.dp).semantics(mergeDescendants = true) { heading() }) { Say("Start", type(44, FontWeight.Bold, line = 46f)); Say("anywhere", type(44, line = 48f)) } }
        else item("recent", "recent") { Column { Chapter("Jump", "back in", top = 14.dp); if (lib.liked == null && songs.size < 6) RecentPlaces() else RecentShelf(recent, songs, lib.playlists.orEmpty(), lib.liked.orEmpty().size) } }
        if (d.forYou.isNotEmpty()) item("for", "shelf") { Chapter("Made", "for you") { nav.push(Place(Kind.QuickPicks, "", "Made for you")) }; if (d.forYou.size >= 6) Mosaic(d.forYou, "Made for you") else SongShelf(d.forYou, "Made for you") }
        listOfNotNull(d.going, app.cups.going).maxByOrNull { it.updatedAt }?.let { c -> item("cup now", "cup now") { CupCard(c, app.cups.all.firstOrNull { it.id == c.id }?.cup()?.current?.sides.orEmpty().map { it.song }, Modifier.padding(horizontal = Gap.gutter).padding(top = 12.dp)) { nav.push(Place(Kind.WorldCup, c.id, c.name)) } } }
        if (d.artists.isNotEmpty()) item("artists", "shelf") { Chapter("Artists", "for you"); LazyRow(contentPadding = PaddingValues(horizontal = Gap.gutter), horizontalArrangement = Arrangement.spacedBy(14.dp)) { items(d.artists, { it.name }) { a -> Card(a.name, "", a.image.orEmpty(), 104.dp, true, hold = { nav.show(Sheet.ListMenu(a.name, "", a.image.orEmpty(), emptyList(), Place(Kind.Artist, a.name, a.name), true)) }, to = Place(Kind.Artist, a.name, a.name)) } } }
        // The window holds up to a dozen. The rows under it are the ones after those, never the same songs again.
        if (d.trending.isNotEmpty()) { val n = d.trending.size; val from = when { n < 5 -> 0; n < 10 -> n; else -> minOf(12, n - 5) }; val window = from > 0; item("trend", "head") { Chapter("Popular", "now") { nav.push(Place(Kind.Mix, "", "Popular now", d.trending)) }; if (window) FlowCard(remember(d.trending) { d.trending.take(from) }, "Popular now", Modifier.padding(horizontal = Gap.gutter).padding(bottom = 8.dp)) }
            itemsIndexed(d.trending.drop(from).take(5), { _, s -> "t:${s.ref}" }, { _, _ -> "song" }) { i, s -> SongRow(s) { app.player.play(d.trending, from + i, "Popular now") } } }
        d.cup?.let { (name, songs) -> item("cup", "shelf") { Chapter(name.substringBefore(' '), name.substringAfter(' ', "")) { nav.push(Place(Kind.Mix, "", name, songs)) }; SongShelf(songs, name) } }
        if (d.more.isNotEmpty()) item("more", "shelf") { Chapter("Something", "else"); SongShelf(d.more, "Something else") }
        // The end of the page has an answer for somebody who found nothing on the way down.
        if (d.forYou.size >= 6) item("end", "end") { Column(Modifier.padding(start = Gap.gutter, end = Gap.gutter, top = 72.dp, bottom = 40.dp)) { Say("Can’t", type(44, FontWeight.Bold, line = 46f)); Say("decide?", type(44, line = 48f)); val from = remember { Spot() }
            Pill("Play something for me", Modifier.padding(top = 20.dp).spot(from), icon = Glyph.shuffle) { val s = d.forYou.filter { it.ref != app.player.song?.ref }.random(); Flight.go(s.art(150), from); app.player.play(d.forYou, d.forYou.indexOf(s), "Made for you", shuffled = true) } } }
        if (d.trending.isEmpty() && d.forYou.isEmpty()) item("none") { if (d.problem != null) Empty(d.problem!!, "Songs you downloaded still play.", if (lib.downloaded.isEmpty()) "Try again" else "Open downloads") { if (lib.downloaded.isEmpty()) d.load(true) else nav.push(Place(Kind.Downloads)) } else Column { Chapter("Made", "for you"); MosaicPlaces("Getting today’s music") } }
    }
    }
}

/** A record half out of its sleeve. */
internal val Shelved = PathParser().parsePathString("M3.5 5h11v14h-11ZM14.5 6a6 6 0 0 1 0 12M17 12v.01").toPath()

/**
 * The top of Stream: you, songs or playlists, and the app's mark. Where the words are too large for one line,
 * the switch takes a line of its own instead of pushing something off the screen.
 */
@Composable private fun StreamHead(recent: RecentView, top: androidx.compose.ui.unit.Dp) {
    val wide = LocalSpace.current.page.value.toInt(); val two = 200 + 100 * LocalDensity.current.fontScale > wide
    Column(Modifier.fillMaxWidth().padding(top = top + 8.dp, start = 8.dp, end = 12.dp)) {
        Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) { Me(); if (!two) RecentSwitch(recent, Modifier.padding(start = 4.dp)); Box(Modifier.weight(1f)); Logo() }
        if (two) RecentSwitch(recent, Modifier.padding(start = 8.dp, bottom = 4.dp))
    }
}

/** A World Cup that is not over: the two that meet next lean into each other, and a ring says how far it is. One touch goes back into it. */
@Composable private fun CupCard(c: CupLine, sides: List<Song>, modifier: Modifier, open: () -> Unit) { val part = if (c.battles > 0) c.votes / c.battles.toFloat() else 0f; val light = LocalLight.current; val next = sides.takeIf { it.size == 2 }
    Row(modifier.fillMaxWidth().press("Carry on with ${c.name}, ${c.votes} of ${c.battles} picked${next?.let { ". Next: ${it[0].name} or ${it[1].name}" }.orEmpty()}", RoundedCornerShape(Bend.sheet), give = .98f, run = open).background(Ink.card).rim(Bend.sheet).padding(horizontal = 18.dp, vertical = 16.dp), Arrangement.spacedBy(18.dp), Alignment.CenterVertically) {
        if (next != null) Box(Modifier.size(96.dp, 64.dp)) { for (i in 0..1) Cover(next[i].art(150), 56.dp, Modifier.align(if (i == 0) Alignment.CenterStart else Alignment.CenterEnd).graphicsLayer { rotationZ = if (i == 0) -7f else 7f }) }
        else Box(Modifier.size(52.dp).drawBehind { val w = 3.dp.toPx(); drawCircle(Color.White.copy(alpha = .12f), style = Stroke(w)); drawArc(light.main, -90f, 360f * part, false, style = Stroke(w, cap = StrokeCap.Round)) }, Alignment.Center) { Solid(Ion.trophy, 22.dp) }
        Column(Modifier.weight(1f)) { Say(if (next != null) "Which one stays?" else c.name, type(17, FontWeight.Bold, line = 22f), lines = 2); Say(listOfNotNull(if (next != null) c.name else c.round, "${c.votes} of ${c.battles} picked").joinToString(" · "), Type.meta, lines = 2)
            if (next != null) Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(3.dp).drawBehind { val r = androidx.compose.ui.geometry.CornerRadius(size.height); drawRoundRect(Color.White.copy(alpha = .14f), cornerRadius = r); drawRoundRect(light.main, size = androidx.compose.ui.geometry.Size(size.width * part, size.height), cornerRadius = r) }) }
        Icon(Glyph.forward, 18.dp, Ink.soft) } }

/** The playlist's own picture, or its first song's. */
@Composable fun PlaylistCover(id: String, cover: String?, size: androidx.compose.ui.unit.Dp, corner: androidx.compose.ui.unit.Dp = Bend.small, modifier: Modifier = Modifier) { val app = LocalApp.current
    if (!cover.isNullOrEmpty()) Cover(cover, size, modifier, corner) else { val songs by remember(id) { app.library.songsOf(id) }.collectAsState(emptyList()); Cover(songs.firstOrNull()?.art(if (size > 100.dp) 500 else 150).orEmpty(), size, modifier, corner) } }

/* ---------- pages inside a tab ---------- */

@Composable fun PlacePage(p: Place, key: String) {
    val app = LocalApp.current; val lib = app.library
    when (p.kind) {
        Kind.Artist -> ArtistScreen(p, key)
        Kind.Releases -> ReleasesScreen(p, key)
        Kind.Album -> { val a = load("l:${p.arg}") { app.api.album(p.arg) }; Songs(key, a.value?.name ?: p.title, a.value?.let { listOfNotNull(it.artist.ifBlank { null }, it.year).joinToString(" · ") }.orEmpty(), a.value?.artwork.orEmpty(), a.value?.songs, a.problem, a.again, numbered = true) }
        Kind.Playlist -> { val it by remember(p.arg) { lib.playlist(p.arg) }.collectAsState(null); val songs by remember(p.arg) { lib.songsOf(p.arg) }.collectAsState(null)
            // What somebody wrote about the list is behind the small "i", so the head stays name and count.
            val told = it?.description?.takeIf(String::isNotBlank)
            val about: (@Composable () -> Unit)? = if (told == null) null else ({ val list = app.nav.list(key)
                InfoButton("About this playlist", it?.name ?: p.title, told, listOfNotNull(songs?.let { s -> lengthOf(s.size, s.sumOf { x -> x.duration }) }, it?.updatedAt?.takeIf { at -> at > 0 }?.let { at -> "Last changed ${SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(at))}" }), { list.isScrollInProgress }) })
            Songs(key, it?.name ?: p.title, "", it?.cover ?: songs?.firstOrNull()?.art(500).orEmpty(), songs, playlist = p.arg, empty = "Pick songs from your library or search everywhere.", menu = { app.nav.show(Sheet.PlaylistMenu(p.arg)) }, about = about) }
        Kind.Liked -> Songs(key, "Liked songs", "", lib.liked?.firstOrNull()?.art(500).orEmpty(), lib.liked, empty = "Tap the heart on a song and it lands here.")
        Kind.Mix, Kind.QuickPicks -> if (p.kind == Kind.QuickPicks) Songs(key, "Made for you", "Picked from what you play", app.discover.forYou.firstOrNull()?.art(500).orEmpty(), app.discover.forYou, fresh = { app.discover.load(true); app.say("Looking for new ones", Busy({ app.discover.loading }) { app.discover.problem?.let { After(it, false) } ?: After("Fresh picks are in") }) }, extra = { saveMix(app, "Made for you", app.discover.forYou) })
            else if (p.arg.isEmpty()) Songs(key, p.title, "", p.songs.firstOrNull()?.art(500).orEmpty(), p.songs, extra = { saveMix(app, p.title, p.songs) })
            else MoodScreen(p, key)
        Kind.Records -> RecordsPage(p, key)
        Kind.Hidden -> Songs(key, "Hidden songs", "These stay out of your library", "", lib.hidden, end = { s -> Pill("Show again", Modifier.padding(end = 12.dp)) { lib.hide(s, false); app.say("${s.name} is back in your library") { lib.hide(s, true) } } }, empty = "Songs you hide are kept here, so you can bring them back.")
        else -> MorePages(p, key)
    }
}
/** A feeling, filled from this listener's own plays and likes, with a few new songs in their languages. It still works from their own music when the catalog doesn't answer. */
private suspend fun moodSongs(app: App, m: Mood, turn: Int): List<Song> {
    val played = app.library.history(180); val liked = app.library.liked.orEmpty()
    var failed: ApiProblem? = null
    val found = coroutineScope { MoodMix.asks(m, MoodMix.languages(app.settings.languages, played), played, liked).map { q -> async { try { app.api.search(q, 20) } catch (e: ApiProblem) { failed = e; emptyList() } } }.awaitAll() }
    val out = withContext(Dispatchers.Default) { MoodMix.of(m, played, liked, found, app.taste.moods, turn, System.currentTimeMillis() / 86_400_000L) }
    if (out.isEmpty()) failed?.let { throw it }
    return out
}
/** A mood as a hand of cards. Asked again it looks further: the same feeling in the listener's other languages, and what was shown before goes to the end. */
@Composable private fun MoodScreen(p: Place, key: String) { val app = LocalApp.current; var turn by rememberSaveable(key) { mutableIntStateOf(0) }; val seen = remember(key) { mutableStateOf<List<Song>?>(null) }
    val a = load("m:${p.arg}:$turn") { val new = Mood.entries.firstOrNull { it.label == p.title }?.let { moodSongs(app, it, turn) } ?: app.api.search(Discover.ask(p.arg, turn, app.settings.languages), 40); val old = seen.value.orEmpty().map { it.ref }.toSet(); val (known, fresh) = new.partition { it.ref in old }; if (turn > 0) app.say(if (fresh.isEmpty()) "Nothing new for this right now" else "${countOf(fresh.size, "new song")} for ${p.title.lowercase()}"); fresh + known }
    LaunchedEffect(a.value) { a.value?.let { seen.value = it } }; val songs = a.value ?: seen.value
    Songs(key, p.title, "", songs?.firstOrNull()?.art(500).orEmpty(), songs, a.problem, a.again, empty = "No songs for this right now. Try another mood.", fresh = { if (app.online) turn++ else app.say("You’re offline") }, extra = { saveMix(app, p.title, songs.orEmpty()) }) }
/**
 * Everything an artist released, newest first, with the years as the picture. There is no filter for albums and singles: the
 * catalog's answer puts both in one list and does not say which is which.
 */
@Composable private fun ReleasesScreen(p: Place, key: String) { val app = LocalApp.current; val list = app.nav.list(key); val a = load("a:${p.arg}") { app.api.artist(p.arg) }; val light = LocalLight.current; val edges = LocalEdges.current; val calm = LocalMoves.current.calm; FindAgain(list, key)
    val years = remember(a.value) { a.value?.albums.orEmpty().groupBy { it.year.orEmpty() }.toSortedMap(compareByDescending { it.toIntOrNull() ?: 0 }) }; val came = rememberArrival(key, a.value != null); val wide = LocalSpace.current.page.value.toInt(); val across = if (LocalDensity.current.fontScale >= 1.6f && wide < 500) 1 else maxOf(2, wide / 200); val size = ((wide - 32 - 14 * (across - 1)) / across.toFloat()).dp
    LazyColumn(Modifier.fillMaxSize().drawBehind { headerGlow(light.now, if (list.firstVisibleItemIndex > 0) 1e6f else list.firstVisibleItemScrollOffset.toFloat(), edges.top.toPx(), light.power) }, list, PaddingValues(bottom = edges.bottom)) {
        item("head") { Column { Head(""); Column(Modifier.padding(horizontal = Gap.gutter).padding(bottom = 8.dp).semantics(mergeDescendants = true) { heading() }) { Say("Albums", type(44, FontWeight.Bold, line = 48f)); Say("by ${p.arg}", type(24, color = Ink.soft, line = 30f), lines = 2) } } }
        if (a.value == null) item("wait") { Wait(a.problem, a.again) } else if (years.isEmpty()) item("none") { Empty("No albums here yet", "The catalog has songs by ${p.arg}, but no albums.") }
        var row = 0
        for ((year, all) in years) { item("y:$year") { BasicText(year.ifEmpty { "Earlier" }, style = type(if (year.isEmpty()) 28 else 60, line = 64f), color = { lerp(light.main, Color.White, .25f) }, modifier = Modifier.padding(start = Gap.gutter, top = 28.dp, bottom = 10.dp).semantics { heading() }) }
            items(all.chunked(across), { "r:${it.first().id}" }) { r -> val at = remember { row++ }; Row(Modifier.arrives(came, at, calm).padding(horizontal = Gap.gutter).padding(bottom = 18.dp), Arrangement.spacedBy(14.dp)) { for (x in r) Card(x.name, x.artist, x.artwork, size, to = Place(Kind.Album, x.id, x.name)) } } }
    } }
/** A mix changes from day to day; this keeps today's as a playlist. */
private fun LazyListScope.saveMix(app: App, title: String, songs: List<Song>) { if (songs.isNotEmpty()) item("keep") { Box(Modifier.fillMaxWidth().padding(Gap.gutter)) { Pill("Save as playlist", icon = Glyph.plus) {
    val name = "$title · ${SimpleDateFormat("d MMM", Locale.getDefault()).format(Date())}"; val id = app.library.create(name, songs); app.nav.push(Place(Kind.Playlist, id, name)); app.say("Saved to your playlists") } } } }
@Composable private fun Wait(problem: String?, again: () -> Unit) { if (problem == null) Waiting() else Empty("This didn’t load", problem, "Try again", run = again) }

/** A list of songs with a head: an album, a playlist, a mix. The cover's own light runs down behind it into the page. */
@Composable fun Songs(key: String, title: String, under: String, art: String, songs: List<Song>?, problem: String? = null, again: () -> Unit = {}, numbered: Boolean = false, playlist: String? = null, empty: String = "There’s nothing here yet.", menu: (() -> Unit)? = null, fresh: (() -> Unit)? = null, about: (@Composable () -> Unit)? = null, end: (@Composable (Song) -> Unit)? = null, extra: LazyListScope.() -> Unit = {}) {
    val app = LocalApp.current; val list = app.nav.list(key); val edges = LocalEdges.current; FindAgain(list, key); val opensLiked = key.substringAfter('/').startsWith("Liked"); val came = rememberArrival(key, songs != null, opensLiked); val calm = LocalMoves.current.calm; val reveal = rememberReveal(key, opensLiked)
    val (order, sortBy) = order(playlist ?: key, Order.Custom)
    val added by remember(playlist) { playlist?.let(app.library::addedIn) ?: flowOf(emptyMap()) }.collectAsState(emptyMap())
    var finding by rememberSaveable(key) { mutableStateOf(false) }; var typed by rememberSaveable(key, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    // While a row is being moved, the list on screen is this one.
    val carry = rememberCarry(list); var moving by remember { mutableStateOf<Pair<List<Song>, String>?>(null) }; val shown = moving?.first ?: songs?.let { if (playlist == null) it else sorted(it, order, added) }
    val rows = shown?.let { if (finding) found(it, typed.text) else it }
    // The one row that shows its button. It goes back as soon as the list moves.
    val aside = remember(key) { mutableStateOf<String?>(null) }; LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress) aside.value = null }
    // Several songs at once. Back, or leaving the page, puts the ticks away.
    val nav = app.nav; val choosing = nav.choosing == key; var chosen by remember(key) { mutableStateOf(emptySet<String>()) }; val leave = { nav.choosing = null; chosen = emptySet() }
    androidx.activity.compose.BackHandler(choosing && nav.sheet == null && nav.deck == Deck.Closed) { leave() }; androidx.compose.runtime.DisposableEffect(key) { onDispose { if (nav.choosing == key) nav.choosing = null } }
    // A row can only be dragged while the whole list is in the listener's own order.
    val drag = playlist != null && order == Order.Custom && !finding && !choosing
    // The picture's place is there before its address is, so the one that opened this page has somewhere to land.
    val page = key.substringAfter('/'); val liked = page.startsWith("Liked"); val from = app.nav.lifted[page]?.art.orEmpty(); val pic = art.ifEmpty { from }
    // A wide tablet keeps the cover and what can be done with the list in a column of their own, with the songs beside it.
    val beside = LocalSpace.current.two; val light = LocalLight.current
    val lines = listOf(under, if (shown.isNullOrEmpty()) "" else lengthOf(shown.size, shown.sumOf { it.duration })); val glyph = if (liked) Glyph.heart else Glyph.disc
    // An album is one picture. A playlist or a mix is many, so it opens as a hand of its covers.
    val hand = if (liked || numbered) null else shown.orEmpty(); val waiting = shown == null && problem == null && !liked
    val play = { s: Song -> shown?.let { app.player.play(it, it.indexOf(s).coerceAtLeast(0), title) }; Unit }
    // The buttons keep their place too. They wake up with the songs.
    val keys: @Composable (Modifier) -> Unit = { m ->
        if (shown == null && problem == null && playlist == null) Strip(m) { Pill("Play", main = true, enabled = false, icon = Glyph.play) { }; IconKey(Glyph.shuffle, "Shuffle", enabled = false) { }; IconKey(Glyph.download, "Download", enabled = false) { }; if (fresh != null) IconKey(Glyph.again, "Find other songs", enabled = false) { } }
        if (!shown.isNullOrEmpty()) Strip(m) {
            val here = app.player.from == title && app.player.playing; Pill(if (here) "Pause" else "Play", main = true, icon = if (here) Glyph.pause else Glyph.play) { if (app.player.from == title && app.player.song != null) app.player.toggle() else app.player.play(shown, 0, title) }
            IconKey(Glyph.shuffle, "Shuffle") { app.player.play(shown, shown.indices.random(), title, shuffled = true) }
            DownloadAll(shown, playlist)
            if (fresh != null) IconKey(Glyph.again, "Find other songs", onClick = fresh)
            if (playlist != null) { IconKey(Glyph.plus, "Add songs") { app.nav.show(Sheet.AddSongs(playlist)) }; IconKey(Glyph.settings, "Sort, ${order.label}") { app.nav.show(Sheet.SortBy(Order.entries, order, sortBy)) } }
        }
    }
    val songRows: LazyListScope.() -> Unit = {
        if (rows == null || shown == null) item("wait") { Wait(problem, again) } else if (shown.isEmpty()) item("none") { Empty("Nothing here yet", empty, if (playlist != null) "Add songs" else null) { playlist?.let { app.nav.show(Sheet.AddSongs(it)) } } }
        else if (rows.isEmpty()) item("nomatch") { Empty("Not in this list", "Nothing here matches “${typed.text.trim()}”.") }
        else itemsIndexed(rows, { _, s -> s.ref }, { _, _ -> "song" }) { i, s ->
            val pick = if (choosing) s.ref in chosen else null; Swept(s.ref, aside, (if (moving?.second == s.ref) Modifier else Modifier.settles(this)).carried(carry, s.ref).arrives(came, i, calm),
                if (choosing) null else if (playlist != null) Away("Remove ${s.name} from this playlist") { takeOut(app, playlist, s) } else if (liked) Away("Remove ${s.name} from Liked songs") { app.say("Removed from Liked songs", app.library.toggleLike(s)) } else null,
                if (choosing || com.peterish8.luvlyrics.data.SyncPlan.isPlaceholder(s)) null else ({ app.player.addToQueue(listOf(s)); app.say("${s.name} is in the queue") })) {
            SongRow(s, playlist = playlist, number = if (numbered) i + 1 else null, pick = pick, end = if (end != null) ({ end(s) }) else if (!drag) null else ({ Grip(s, playlist!!, shown, carry, { l -> moving = l to s.ref }, { moving?.let { m -> app.library.reorder(playlist, m.first.map { it.ref }) } }) }), play = { if (pick != null) chosen = if (pick) chosen - s.ref else chosen + s.ref else app.player.play(shown, shown.indexOf(s), title) }) } }
        extra()
    }
    androidx.compose.runtime.CompositionLocalProvider(LocalReveal provides reveal) {
    Box(Modifier.fillMaxSize().then(if (beside) Modifier.drawBehind { headerGlow(light.now, 0f, edges.top.toPx(), light.power) } else Modifier)) {
    if (beside) Row(Modifier.fillMaxSize().padding(top = edges.top + 56.dp)) {
        Column(Modifier.width(340.dp).fillMaxHeight().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 12.dp, bottom = edges.bottom), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
            Cover340(page, pic, from.ifEmpty { pic }, hand, waiting, glyph, liked, play)
            Say(title, Type.hero.copy(textAlign = TextAlign.Center), Modifier.revealed(1).semantics { heading() }, 3)
            for (l in lines) if (l.isNotEmpty()) Say(l, type(14, color = Ink.soft).copy(textAlign = TextAlign.Center), lines = 2)
            about?.invoke()
            keys(Modifier.revealed(2))
        }
        Box(Modifier.weight(1f).fillMaxHeight()) { Column(Modifier.widthIn(max = 840.dp).fillMaxSize()) {
            if (finding) Entry(typed, { typed = it }, "Find in this list", true)
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, PaddingValues(bottom = edges.bottom)) { songRows() }
        } }
    } else LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = edges.bottom)) {
        item("head", "head") { Column {
            Hero(page, pic, from.ifEmpty { pic }, title, lines, list, glyph, liked, hand = hand, waiting = waiting, about = about, play = play)
            if (finding) Entry(typed, { typed = it }, "Find in this list", true)
            keys(Modifier.align(Alignment.CenterHorizontally).revealed(2).padding(vertical = 8.dp))
        } }
        songRows()
    }
    if (choosing) ChooseBar(shown.orEmpty().filter { it.ref in chosen }, rows.orEmpty(), { chosen = it }, playlist, liked, leave) else HeroBar(title, pic.isNotEmpty() || liked, list, beside) {
        if (!songs.isNullOrEmpty() && (playlist != null || songs.size > 8)) IconKey(if (finding) Glyph.close else Glyph.search, if (finding) "Close search" else "Find in this list") { finding = !finding; typed = TextFieldValue() }
        val more = menu ?: if (songs.isNullOrEmpty() || end != null) null else ({ nav.show(Sheet.ListMenu(title, under, pic, songs, nav.top ?: Place(Kind.Mix, "", title, songs))) })
        if (more != null) IconKey(Glyph.more, "More for $title", onClick = more) }
    }
    // Once the saved order arrives, the list is the library's again.
    LaunchedEffect(songs) { moving = null }
    }
}
/** What can be done with the songs that are ticked. It stands where the page's own buttons were. */
@Composable private fun ChooseBar(picked: List<Song>, all: List<Song>, choose: (Set<String>) -> Unit, playlist: String?, liked: Boolean, leave: () -> Unit) { val app = LocalApp.current; val any = picked.isNotEmpty(); val some = countOf(picked.size, "song")
    Row(Modifier.fillMaxWidth().background(Color.Black).padding(top = LocalEdges.current.top, start = 4.dp, end = 4.dp).height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        IconKey(Glyph.close, "Stop selecting", onClick = leave)
        val whole = all.isNotEmpty() && all.all { a -> picked.any { it.ref == a.ref } }
        Column(Modifier.weight(1f).press(if (whole) "Select none" else "Select all", RoundedCornerShape(Bend.small)) { choose(if (whole) emptySet() else all.mapTo(HashSet()) { it.ref }) }.padding(horizontal = 4.dp, vertical = 4.dp)) { Roll(if (any) "${picked.size} selected" else "Tap songs", type(15, FontWeight.SemiBold)); Say(if (whole) "Select none" else "Select all", type(12, color = Ink.soft)) }
        IconKey(Glyph.queue, "Add to queue", enabled = any) { app.player.addToQueue(picked); app.say("$some in the queue"); leave() }
        IconKey(Glyph.plus, "Add to playlist", enabled = any) { leave(); app.nav.show(Sheet.SaveTo(picked)) }
        IconKey(Glyph.download, "Download", enabled = any) { keepAll(app, picked); leave() }
        if (playlist != null || liked) IconKey(Glyph.trash, if (playlist != null) "Remove from this playlist" else "Remove from Liked songs", enabled = any, color = if (any) Ink.danger else Ink.text) {
            val back = if (playlist != null) app.library.takeFrom(playlist, picked) else { val each = picked.map { app.library.toggleLike(it) }; { each.asReversed().forEach { it() } } }
            app.say("Removed $some", back); leave() } } }
/** The handle that moves a row. It works after a short hold, so a scroll that starts on it stays a scroll. */
@Composable private fun Grip(s: Song, playlist: String, all: List<Song>, carry: Carry, move: (List<Song>) -> Unit, drop: () -> Unit) { val now = androidx.compose.runtime.rememberUpdatedState(all); val app = LocalApp.current
    Row { IconKey(Glyph.more, "More for ${s.name}", color = Ink.faint) { app.nav.show(Sheet.SongMenu(s, playlist)) }
        Box(Modifier.padding(end = 4.dp).height(Gap.touch).handle(carry, s.ref, s.name, { by -> val l = now.value; val at = l.indexOfFirst { it.ref == s.ref }; val to = (at + by).coerceIn(0, l.lastIndex); if (at >= 0 && to != at) move(l.toMutableList().apply { add(to, removeAt(at)) }); to != at }, drop).padding(horizontal = 6.dp), Alignment.Center) { Icon(Glyph.grip, 20.dp, Ink.faint) } } }

@Composable private fun DownloadAll(songs: List<Song>, playlist: String?) { val app = LocalApp.current; val left = songs.filter { !it.onPhone && it.ref !in app.library.files }
    if (songs.any { !it.onPhone }) IconKey(if (left.isEmpty()) Glyph.tick else Glyph.download, if (left.isEmpty()) "Downloaded" else "Download ${countOf(left.size, "song")}", enabled = left.isNotEmpty()) { keepAll(app, left); if (playlist != null) app.library.keepOffline(playlist, true) } }

@Composable private fun Alike(a: ArtistPage) = LazyRow(contentPadding = PaddingValues(horizontal = Gap.gutter), horizontalArrangement = Arrangement.spacedBy(14.dp)) { items(a.similar, { f -> f.name }) { f -> Card(f.name, "", f.image.orEmpty(), 104.dp, true, to = Place(Kind.Artist, f.name, f.name)) } }
@Composable private fun ArtistScreen(p: Place, key: String) { val two = LocalSpace.current.two
    val app = LocalApp.current; val a = load("a:${p.arg}") { app.api.artist(p.arg) }; val it: ArtistPage? = a.value; val follows = app.library.follows.any { f -> f.name.equals(p.arg, true) }
    val face = it?.image?.ifEmpty { null } ?: app.discover.face(p.arg) ?: app.nav.lifted[p.key]?.art.orEmpty(); val list = app.nav.list(key); val edges = LocalEdges.current; FindAgain(list, key)
    // Until the face is here the room's own light stands at the top, so the page is never an empty black.
    val light = LocalLight.current; Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize().drawBehind { headerGlow(light.now, if (list.firstVisibleItemIndex > 0) 1e6f else list.firstVisibleItemScrollOffset.toFloat(), edges.top.toPx(), light.power) }, list, PaddingValues(bottom = edges.bottom)) {
        item("head") { Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Hero(p.key, face, app.nav.lifted[p.key]?.art?.ifEmpty { null } ?: face, p.title.ifEmpty { p.arg }, listOf(it?.followers?.let { n -> "${compact(n)} followers" }.orEmpty()), list, Glyph.person, waiting = it == null && a.problem == null)
            Strip(Modifier.padding(vertical = 10.dp)) { Pill("Play", main = true, enabled = !it?.songs.isNullOrEmpty(), icon = Glyph.play) { app.player.play(it!!.songs, 0, p.arg) }; Pill(if (follows) "Following" else "Follow", icon = if (follows) Glyph.tick else Glyph.plus) { app.library.toggleFollow(p.arg, face.ifEmpty { null }) }
                val top = it?.songs.orEmpty()
                IconKey(Glyph.shuffle, "Shuffle ${p.arg}", enabled = top.isNotEmpty()) { app.player.play(top, top.indices.random(), p.arg, shuffled = true) }
                IconKey(Glyph.radio, "Start radio from ${p.arg}", enabled = top.isNotEmpty()) { app.autoplay.from(top.first()) } } } }
        if (it == null) item("wait") { Wait(a.problem, a.again) }
        // A wide page shows the songs and the rest of them next to each other.
        else if (two) item("both") { Row(Modifier.fillMaxWidth()) {
            if (it.songs.isNotEmpty()) Column(Modifier.weight(1f)) { Section("Popular", more = { app.nav.push(Place(Kind.Mix, "", "Popular by ${p.arg}", it.songs)) }); it.songs.take(8).forEachIndexed { i, s -> SongRow(s, under = s.album ?: s.by) { app.player.play(it.songs, i, p.arg) } } }
            Column(Modifier.weight(1f)) {
                if (it.albums.isNotEmpty()) { Section("Albums", more = { app.nav.push(Place(Kind.Releases, p.arg, "Albums by ${p.arg}")) }); AlbumShelf(it.albums.take(12)) }
                if (it.similar.isNotEmpty()) { Section("Fans also like"); Alike(it) }
                if (!it.bio.isNullOrBlank()) { Section("About"); Say(it.bio, type(15, color = Ink.soft, line = 22f), Modifier.padding(horizontal = Gap.gutter), 12) } } } }
        else {
            if (it.songs.isNotEmpty()) { item("top", "head") { Section("Popular", more = { app.nav.push(Place(Kind.Mix, "", "Popular by ${p.arg}", it.songs)) }) }; itemsIndexed(it.songs.take(8), { _, s -> s.ref }, { _, _ -> "song" }) { i, s -> SongRow(s, under = s.album ?: s.by) { app.player.play(it.songs, i, p.arg) } } }
            if (it.albums.isNotEmpty()) item("albums") { Section("Albums", more = { app.nav.push(Place(Kind.Releases, p.arg, "Albums by ${p.arg}")) }); AlbumShelf(it.albums.take(12)) }
            if (it.similar.isNotEmpty()) item("similar") { Section("Fans also like"); Alike(it) }
            if (!it.bio.isNullOrBlank()) item("bio") { Section("About"); Say(it.bio, type(15, color = Ink.soft, line = 22f), Modifier.padding(horizontal = Gap.gutter), 12) }
        }
    }
    HeroBar(p.title.ifEmpty { p.arg }, face.isNotEmpty(), list)
    }
}
fun compact(n: Long): String = when { n >= 1_000_000 -> "%.1fM".format(n / 1_000_000.0).replace(".0M", "M"); n >= 1_000 -> "%.1fK".format(n / 1_000.0).replace(".0K", "K"); else -> "$n" }
