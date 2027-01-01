package com.peterish8.luvlyrics.ui

import com.peterish8.luvlyrics.yt.YTMusic
import com.peterish8.luvlyrics.luvs.credits
import com.peterish8.luvlyrics.data.legit
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.social.Battle
import com.peterish8.luvlyrics.social.Bracket
import com.peterish8.luvlyrics.social.Cup
import com.peterish8.luvlyrics.social.CupLine
import com.peterish8.luvlyrics.social.CupPlan
import com.peterish8.luvlyrics.social.CupRoom
import com.peterish8.luvlyrics.social.Entrant
import com.peterish8.luvlyrics.social.HomeCups
import com.peterish8.luvlyrics.social.WorldCups
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/* ---------- all Cups, and a new one ---------- */

/** Where a Cup on this phone takes its songs from. Only places with enough of them are offered. */
private data class Pot(val id: String, val name: String, val songs: List<Song>)
/** A playlist of eight or more is read only once it is chosen. */
@Composable private fun pots(): List<Pot> { val app = LocalApp.current; val lib = app.library; val d = app.discover
    return remember(lib.recent, lib.liked, lib.songs, d.forYou, d.trending) { listOf(Pot("recent", "What I played", lib.recent), Pot("liked", "Liked songs", lib.liked.orEmpty()), Pot("library", "My library", lib.songs.orEmpty()), Pot("today", "Popular today", d.trending + d.forYou)).map { it.copy(songs = Bracket.fit(it.songs)) }.filter { it.songs.size >= WorldCups.SIZES[0] } } }

/** Every Cup the listener has, and the way to a new one. Without an account, or without a connection, it plays from this phone. */
@Composable fun WorldCupsPage(key: String) {
    val app = LocalApp.current; val cups = remember { WorldCups(app.api) }; val run = rememberCoroutineScope(); var busy by remember { mutableStateOf(false) }
    val account = app.account.signedIn; val a = load("cups:${app.account.owner}") { if (account) cups.list() else emptyList() }; var old by remember(app.account.owner) { mutableStateOf<List<CupLine>?>(null) }
    LaunchedEffect(app.library.owner) { app.cups.open() }
    // Voting happens on another page or on the website, so coming back looks again.
    LaunchedEffect(app.inFront, app.nav.key) { if (app.inFront && a.value != null) a.again() }
    val mine = app.cups.lines(); val all = (mine.filter { it.state != "complete" } + a.value.orEmpty()).sortedByDescending { it.updatedAt }
    fun open(c: Cup) { app.nav.push(Place(Kind.WorldCup, c.id, c.name)) }
    fun go(what: suspend () -> Cup) { if (busy) return; busy = true; run.launch { try { open(what()) } catch (e: ApiProblem) { app.say(e.text) } finally { busy = false } } }
    LazyColumn(Modifier.fillMaxSize(), app.nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Head("Music World Cup") }
        item("new") { if (account && app.online) AccountCup(busy, app) { p -> go { try { cups.make(p) } catch (e: ApiProblem) { drawHere(app, p) ?: throw e } } } else HomeCup(busy) { name, songs, size -> go { app.cups.make(name, songs, size) } } }
        group("go", "Carry on", all.filter { it.state == "playing" }); group("ready", "Ready to play", all.filter { it.state == "ready" })
        if (account && a.value == null) item("wait") { if (a.problem == null) Waiting(3) else Empty("The Cups in your account didn’t load", a.problem, "Try again", run = a.again) }
        val past = old; val done = mine.filter { it.state == "complete" }
        if (past != null || done.isNotEmpty()) { val both = (past.orEmpty() + done).sortedByDescending { it.updatedAt }; if (both.isEmpty()) item("none") { Section("Finished"); Say("Nothing finished yet.", Type.meta, Modifier.padding(horizontal = Gap.gutter)) } else group("done", "Finished", both) }
        if (account) { if (past == null) item("older") { Go("Finished Cups in your account", "The winners so far") { run.launch { try { old = cups.list(true) } catch (e: ApiProblem) { app.say(e.text) } } } }
            else if (past.isNotEmpty() && past.size % 25 == 0) item("more") { Pill("Show older", Modifier.padding(Gap.gutter)) { run.launch { try { val more = cups.list(true, past.last().updatedAt); if (more.isEmpty()) app.say("That’s all of them") else old = past + more } catch (e: ApiProblem) { app.say(e.text) } } } } }
        else item("sign") { Go("Sign in", "To play a Cup on the website and your other phones too") { app.signIn() } }
    }
}
private fun LazyListScope.group(id: String, title: String, all: List<CupLine>) {
    if (all.isEmpty()) return; item(id) { Section(title) }
    items(all, { it.id }) { c -> CupRow(c, Modifier.animateItem()) }
}
/** One Cup: a winner's or an entrant's cover when this phone knows it, and how far it is. */
@Composable private fun CupRow(c: CupLine, modifier: Modifier) { val app = LocalApp.current; val nav = app.nav; val home = HomeCups.isHome(c.id); val kept = if (home) app.cups.all.firstOrNull { it.id == c.id }?.cup() else null
    val under = when { c.state == "complete" -> listOfNotNull(kept?.podium?.firstOrNull()?.let { "${it.song.name} won" }, countOf(c.songs, "song")).joinToString(" · "); c.state == "playing" -> listOfNotNull(c.round, "${c.votes} of ${c.battles} picked").joinToString(" · "); else -> "${countOf(c.songs, "song")} · ${countOf(c.rounds, "round")}" }
    val face = kept?.let { k -> k.podium.firstOrNull() ?: k.current?.sides?.firstOrNull() ?: k.entrants.firstOrNull() }?.song?.art(150).orEmpty(); val remove = { val undo = app.cups.drop(c.id); app.say("Removed ${c.name}", undo) }
    Line(c.name, under, { nav.push(Place(Kind.WorldCup, c.id, c.name)) }, modifier, hold = if (home) remove else null, cover = { Cover(face, Gap.cover, glyph = Glyph.cup) }) { if (home) IconKey(Glyph.close, "Remove ${c.name}", color = Ink.faint, size = 16.dp, onClick = remove) else Icon(Glyph.forward, 16.dp, Ink.faint, Modifier.padding(end = 16.dp)) } }

@Composable private fun Which(text: String, songs: List<Song>, start: String, ready: Boolean, busy: Boolean, go: () -> Unit) = Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
    CupPreview(songs); Column(Modifier.padding(horizontal = 32.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { Title("Which song wins?", style = Type.page.copy(textAlign = TextAlign.Center)); Say(text, Type.meta.copy(textAlign = TextAlign.Center), lines = 4) }
    Pill(if (busy) "Drawing the songs" else start, Modifier.padding(top = 16.dp, bottom = 8.dp), true, ready && !busy, Glyph.play, go) }

/** A Cup on this phone: one touch starts it with what was played last; the chips below change what it is made from. */
@OptIn(ExperimentalLayoutApi::class) @Composable private fun HomeCup(busy: Boolean, go: (String, List<Song>, Int) -> Unit) { val app = LocalApp.current; val own = pots(); val lists = app.library.playlists.orEmpty().filter { it.songs >= WorldCups.SIZES[0] }
    var from by rememberSaveable { mutableStateOf("") }; var size by rememberSaveable { mutableStateOf(8) }; var read by remember { mutableStateOf<Pot?>(null) }
    LaunchedEffect(from, app.library.playlists) { val l = lists.firstOrNull { "list:${it.id}" == from } ?: return@LaunchedEffect; read = Pot(from, l.name, Bracket.fit(app.library.songsOf(l.id).first())) }
    val pot = own.firstOrNull { it.id == from } ?: read?.takeIf { it.id == from } ?: own.firstOrNull().takeIf { !from.startsWith("list:") }; val fits = Bracket.sizes(pot?.songs?.size ?: 0); val n = fits.lastOrNull { it <= size } ?: 8
    if (own.isEmpty()) { val waits = app.online && app.discover.trending.isEmpty(); Empty("Which song wins?", if (waits) "Finding songs for the first Cup." else "A Cup needs eight songs. Play or like a few and it starts here.", if (waits) null else "Find songs", lit = true) { app.nav.open(Tab.Search) }; return }
    Which("Songs meet two at a time. Pick the one you love more, until one is left.", pot?.songs.orEmpty(), "Start with $n songs", fits.isNotEmpty(), busy) { pot?.let { go(it.name, it.songs, n) } }
    Choice("Songs from", "", own.map { it.id to it.name } + lists.map { "list:${it.id}" to it.name }, { it == (pot?.id ?: from) }) { from = it }
    if (fits.size > 1) Choice("How many", "", fits.map { it to "$it songs" }, { it == n }) { size = it }
}

/** The same draw from what this phone knows, for when the server has no songs to give. Null when the phone has too few as well. */
private suspend fun drawHere(app: App, p: CupPlan): Cup? {
    val lib = app.library; val d = app.discover
    val known = when (p.pool) {
        "liked" -> lib.liked.orEmpty(); "library" -> lib.songs.orEmpty(); "history" -> lib.recent
        "playlist" -> p.playlist?.let { lib.songsOf(it).first() }.orEmpty()
        else -> lib.liked.orEmpty() + lib.recent + lib.songs.orEmpty() + d.forYou + d.trending
    }
    val artist = p.artist.trim()
    val songs = if (artist.isEmpty()) known else {
        val found = try { legit(artist, YTMusic.searchSongs(artist, 40)) } catch (_: java.io.IOException) { emptyList() }
        (found + known).filter { credits(it.artist, artist) }
    }
    if (Bracket.fit(songs).size < p.size) return null
    return app.cups.make(if (artist.isEmpty()) "Quick Cup" else "$artist Cup", songs, p.size)
}

/** A Cup kept in the account. The server picks the songs, from more places than this phone knows. */
@OptIn(ExperimentalLayoutApi::class) @Composable private fun AccountCup(busy: Boolean, app: App, go: (CupPlan) -> Unit) { var p by remember { mutableStateOf(CupPlan()) }; var artist by remember { mutableStateOf(TextFieldValue()) }; val own = pots()
    Which("Songs meet two at a time. Pick the one you love more, until one is left.", own.firstOrNull()?.songs.orEmpty(), "Start with ${p.size} songs", p.pool != "playlist" || p.playlist != null, busy) { go(p) }
    Column(Modifier.padding(bottom = 8.dp)) {
        Choice("Songs from", "", WorldCups.POOLS, { it == p.pool }) { p = p.copy(pool = it) }
        if (p.pool == "playlist") Column(Modifier.padding(horizontal = Gap.gutter)) { val lists = app.library.playlists.orEmpty().filter { it.songs >= 8 }
            if (lists.isEmpty()) Say("You need a playlist with at least 8 songs.", Type.meta, lines = 2) else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { for (l in lists) Chip(l.name, l.id == p.playlist) { p = p.copy(playlist = l.id) } } }
        Choice("How many", "", WorldCups.SIZES.map { it to "$it songs" }, { it == p.size }) { p = p.copy(size = it) }
        Entry(artist, { artist = it.copy(it.text.take(100)); p = p.copy(artist = it.text.take(100)) }, "Only this artist (optional)")
    }
}

/* ---------- one Cup ---------- */

/** One Cup, from the draw to the winner. */
@OptIn(ExperimentalLayoutApi::class) @Composable fun WorldCupPage(p: Place, key: String) {
    val app = LocalApp.current; val nav = app.nav; val home = HomeCups.isHome(p.arg); val cups: CupRoom = remember(p.arg) { if (home) app.cups else WorldCups(app.api) }; val run = rememberCoroutineScope(); val list = nav.list(key)
    val a = load("cup:${p.arg}") { cups.get(p.arg) }; var known by remember(p.arg) { mutableStateOf<Cup?>(null) }; var busy by remember { mutableStateOf(false) }; var swap by remember { mutableStateOf<Entrant?>(null) }; var tree by rememberSaveable { mutableStateOf(false) }
    // Picks that are on their way. The page is already past them; the server gets them one after another.
    val sent = remember(p.arg) { mutableStateListOf<Pair<Battle, Entrant>>() }; val said = listOfNotNull(known, a.value).maxByOrNull { it.revision }; val c = remember(said, sent.size) { said?.let { s -> sent.fold(s) { x, (b, e) -> if (x.current?.id == b.id) Bracket.after(x, b, e) else x } } }
    var decided by remember(p.arg) { mutableStateOf(false) }; val ear = rememberEar()
    // The same Cup may be open on the website: what is there now wins over what this page remembers.
    LaunchedEffect(app.inFront) { if (app.inFront && a.value != null && !home) a.again() }
    fun act(what: suspend (Cup) -> Cup) { val now = said ?: return; if (busy || sent.isNotEmpty()) return; busy = true; run.launch { try { known = what(now); swap = null } catch (e: ApiProblem) { app.say(e.text); if (e.code == 409) runCatching { known = cups.get(now.id) } } finally { busy = false } } }
    fun pick(b: Battle, e: Entrant) { if (c != null && c.votes + 1 >= c.total) decided = true; sent += b to e; if (busy) return; busy = true
        run.launch { try { while (sent.isNotEmpty()) { val (x, w) = sent.first(); val now = listOfNotNull(known, a.value).maxBy { it.revision }; known = cups.vote(now, x, w); sent.removeAt(0) } }
            catch (x: ApiProblem) { sent.clear(); decided = false; app.say(if (x.offline) "That pick didn’t get through. Connect and pick again." else x.text); runCatching { known = cups.get(p.arg) } } finally { busy = false } } }
    val best = remember(c?.podium) { c?.let(Bracket::ranked).orEmpty() }; val light = Glow.light((c?.podium?.firstOrNull() ?: c?.battles?.lastOrNull { it.winner != null }?.let { b -> b.sides.firstOrNull { it.id == b.winner } })?.song?.art(150)) ?: Glow.Light(androidx.compose.ui.graphics.Color(0xFF9A9A9A), androidx.compose.ui.graphics.Color(0xFF6E6E6E))
    LaunchedEffect(c?.done) { if (c?.done == true && decided) list.scrollToItem(0) }

    LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Head(c?.name ?: p.title) }
        if (c == null) { item("wait") { if (a.problem == null) Waiting(6) else Empty("This Cup didn’t load", a.problem, "Try again", run = a.again) }; return@LazyColumn }
        if (c.ready) {
            item("ready") { Column(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(12.dp)) { Say(listOfNotNull(c.about.ifEmpty { null }, "${countOf(c.entrants.size, "song")}, ${countOf(c.rounds, "round")}. Swap any you don’t want.").joinToString("\n"), Type.meta, lines = 4); CupTree(c, light)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Start", main = true, enabled = !busy, icon = Glyph.play) { act { cups.act(it, "start") } }; if (c.quick) Pill("Shuffle the draw", enabled = !busy, icon = Glyph.shuffle) { act { cups.act(it, "reshuffle") } } } } }
            val out = swap; if (out != null) item("swap") { Swap(out, c, { swap = null }) { into -> act { cups.replace(it, out, into) } } }
            items(c.entrants, { "s:${it.id}" }) { e -> SongRow(e.song, Modifier.animateItem(), end = if (c.quick) ({ IconKey(Glyph.edit, "Swap ${e.song.name} for another song", size = 18.dp, color = Ink.faint) { swap = e } }) else null) { app.player.play(e.song, c.name) } }
        }
        if (c.playing) item("battle") { val b = c.current; val low = LocalConfiguration.current.screenHeightDp < 480
            val top: @Composable () -> Unit = { Column(Modifier.padding(horizontal = Gap.gutter).semantics(true) { liveRegion = LiveRegionMode.Polite }, horizontalAlignment = Alignment.CenterHorizontally) { Title(b?.round.orEmpty(), style = Type.page.copy(textAlign = TextAlign.Center)); Say(if (b == null || b.count == 1) "${c.votes} of ${c.total} picked" else "${b.number} of ${b.count} · ${c.votes} of ${c.total} picked", Type.meta) }; CupTree(c, light, Modifier.padding(horizontal = 12.dp)) }
            // A phone on its side has no height to spare: the tree stands beside the two songs.
            if (low) Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(.8f), horizontalAlignment = Alignment.CenterHorizontally) { top() }; Arena(c, ear, Modifier.weight(1f), 104.dp, ::pick) } else Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { top(); Arena(c, ear, pick = ::pick) } }
        if (c.done) {
            item("won") { Champion(c, decided) { i -> app.player.play(best.map { it.song }, i, c.name) } }
            item("then") { val n = if (best.size > 8) 8 else best.size; FlowRow(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(8.dp)) {
                Pill("Play the top $n", main = true, icon = Glyph.play) { app.player.play(best.take(n).map { it.song }, 0, c.name) }
                Pill("Save as playlist", enabled = !busy, icon = Glyph.plus) { busy = true; run.launch { try { val name = cups.save(c, if (n < best.size) n else null); app.sync.kick(); app.say("Saved $name to your playlists") } catch (e: ApiProblem) { app.say(e.text) } finally { busy = false } } } } }
            item("path") { CupTree(c, light, Modifier.padding(horizontal = 12.dp)) }
            items(best.withIndex().toList(), { "w:${it.value.id}" }) { (i, e) -> SongRow(e.song, number = i + 1) { app.player.play(best.map { it.song }, i, c.name) } }
        }
        if (!c.ready) item("tools") { FlowRow(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 14.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(8.dp)) { val free = !busy && sent.isEmpty()
            if (c.votes > 0) Pill("Undo", enabled = free) { decided = false; act { cups.act(it, "undo") } }; if (c.votes > 0) Pill(if (tree) "Hide picks" else "All picks") { tree = !tree }
            if (c.votes == 0) Pill("Change the songs", enabled = free) { act { cups.act(it, "restart") } } else Pill("Start over", enabled = free) { nav.show(Sheet.Ask("Start this Cup over?", "Your picks in it are cleared.", "Start over") { decided = false; act { cups.act(it, "restart") } }) } } }
        if (tree) items(c.battles.filter { b -> b.sides.any { it.id == b.winner } }.reversed(), { "b:${it.id}" }) { x -> val won = x.sides.first { it.id == x.winner }; val lost = x.sides.first { it.id != x.winner }; Line(won.song.name, "${x.round} · beat ${lost.song.name}", { app.player.play(won.song, c.name) }, name = "Play ${won.song.name}", cover = { Cover(won.song.art(150), Gap.cover) }) }
    }
}

/** Finds a song to take [out]'s place. */
@Composable private fun Swap(out: Entrant, c: Cup, close: () -> Unit, take: (Song) -> Unit) {
    val app = LocalApp.current; val run = rememberCoroutineScope(); var q by remember(out.id) { mutableStateOf(TextFieldValue()) }; var found by remember(out.id) { mutableStateOf<List<Song>?>(null) }
    Column(Modifier.fillMaxWidth()) {
        Section("Instead of ${out.song.name}"); Entry(q, { q = it }, "Find a song", true) { if (q.text.isNotBlank()) run.launch { found = try { app.api.search(q.text.trim(), 12).filter { s -> c.entrants.none { it.song.ref == s.ref } }.take(6) } catch (e: ApiProblem) { app.say(e.text); null } } }
        found?.let { all -> if (all.isEmpty()) Say("Nothing found for that.", Type.meta, Modifier.padding(horizontal = Gap.gutter)) else for (s in all) Line(s.name, s.by, { take(s) }, cover = { Cover(s.art(150), Gap.cover) }) }
        Pill("Keep it", Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp)) { close() }
    }
}
