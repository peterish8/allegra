package com.peterish8.luvlyrics.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.social.Battle
import com.peterish8.luvlyrics.social.Cup
import com.peterish8.luvlyrics.social.CupLine
import com.peterish8.luvlyrics.social.CupPlan
import com.peterish8.luvlyrics.social.Entrant
import com.peterish8.luvlyrics.social.WorldCups
import kotlinx.coroutines.launch

/** Every Cup the listener has, and the way to a new one. */
@Composable fun WorldCupsPage(key: String) {
    val app = LocalApp.current; val cups = remember { WorldCups(app.api) }; val run = rememberCoroutineScope(); var plan by remember { mutableStateOf<CupPlan?>(null) }; var busy by remember { mutableStateOf(false) }
    val a = load("cups:${app.account.owner}") { if (app.account.signedIn) cups.list() else emptyList() }; var old by remember { mutableStateOf<List<CupLine>?>(null) }
    // Voting happens on another page or on the website, so coming back looks again.
    LaunchedEffect(app.inFront, app.nav.key) { if (app.inFront && a.value != null) a.again() }
    LazyColumn(Modifier.fillMaxSize(), app.nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Head("Music World Cup") }
        if (!app.account.signedIn) { item("guest") { Column { CupLight(); Empty("Which song wins?", "Songs meet two at a time until one is left. Sign in so you can carry on from any device.", "Sign in", lit = true) { app.signIn() } } }; return@LazyColumn }
        val p = plan
        if (p == null) item("new") { Column(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(12.dp)) { Say("Songs meet two at a time. You pick, and one is left.", Type.meta, lines = 2); Pill("New Cup", main = true, icon = Glyph.plus) { plan = CupPlan() } } }
        else item("plan") { Planner(p, busy, { plan = it }) { busy = true; run.launch { try { val c = cups.make(p); plan = null; app.nav.push(Place(Kind.WorldCup, c.id, c.name)) } catch (e: ApiProblem) { app.say(e.text) } finally { busy = false } } } }
        val all = a.value
        if (all == null) item("wait") { if (a.problem == null) Waiting(4) else Empty("Your Cups didn’t load", a.problem, "Try again", run = a.again) }
        else { group("go", "Carry on", all.filter { it.state == "playing" }); group("ready", "Ready to play", all.filter { it.state == "ready" }) }
        val past = old
        if (past == null) item("older") { Go("Finished Cups", "The winners so far") { run.launch { try { old = cups.list(true) } catch (e: ApiProblem) { app.say(e.text) } } } }
        else { if (past.isEmpty()) item("none") { Section("Finished"); Say("Nothing finished yet.", Type.meta, Modifier.padding(horizontal = Gap.gutter)) } else group("done", "Finished", past)
            if (past.isNotEmpty() && past.size % 25 == 0) item("more") { Pill("Show older", Modifier.padding(Gap.gutter)) { run.launch { try { val more = cups.list(true, past.last().updatedAt); if (more.isEmpty()) app.say("That’s all of them") else old = past + more } catch (e: ApiProblem) { app.say(e.text) } } } } }
    }
}
private fun LazyListScope.group(id: String, title: String, all: List<CupLine>) {
    if (all.isEmpty()) return; item(id) { Section(title) }
    items(all, { it.id }) { c -> val nav = LocalApp.current.nav; Line(c.name, if (c.state == "playing") listOfNotNull(c.round, "${c.votes} of ${c.battles} picked").joinToString(" · ") else "${countOf(c.songs, "song")} · ${countOf(c.rounds, "round")}", { nav.push(Place(Kind.WorldCup, c.id, c.name)) }) { Icon(Glyph.forward, 16.dp, Ink.faint, Modifier.padding(end = 12.dp)) } }
}

@OptIn(ExperimentalLayoutApi::class) @Composable private fun Planner(p: CupPlan, busy: Boolean, set: (CupPlan) -> Unit, go: () -> Unit) {
    val app = LocalApp.current; var artist by remember { mutableStateOf(TextFieldValue()) }
    Column(Modifier.padding(bottom = 8.dp)) {
        Choice("Songs from", "", WorldCups.POOLS, { it == p.pool }) { set(p.copy(pool = it)) }
        if (p.pool == "playlist") Column(Modifier.padding(horizontal = Gap.gutter)) { val lists = app.library.playlists.orEmpty().filter { it.songs >= 8 }
            if (lists.isEmpty()) Say("You need a playlist with at least 8 songs.", Type.meta, lines = 2) else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { for (l in lists) Chip(l.name, l.id == p.playlist) { set(p.copy(playlist = l.id)) } } }
        Choice("How many", "", WorldCups.SIZES.map { it to "$it songs" }, { it == p.size }) { set(p.copy(size = it)) }
        Entry(artist, { artist = it.copy(it.text.take(100)); set(p.copy(artist = it.text.take(100))) }, "Only this artist (optional)")
        Pill(if (busy) "Picking songs" else "Pick the songs", Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), true, !busy && app.online && (p.pool != "playlist" || p.playlist != null), onClick = go)
    }
}

/** One Cup, from the draw to the podium. */
@Composable fun WorldCupPage(p: Place, key: String) {
    val app = LocalApp.current; val nav = app.nav; val cups = remember { WorldCups(app.api) }; val run = rememberCoroutineScope()
    val a = load("cup:${p.arg}") { cups.get(p.arg) }; var changed by remember(p.arg) { mutableStateOf<Cup?>(null) }; var busy by remember { mutableStateOf(false) }; var swap by remember { mutableStateOf<Entrant?>(null) }; var tree by remember { mutableStateOf(false) }
    val c = listOfNotNull(changed, a.value).maxByOrNull { it.revision }
    // The same Cup may be open on the website: what is there now wins over what this page remembers.
    LaunchedEffect(app.inFront) { if (app.inFront && a.value != null) a.again() }
    fun act(what: suspend (Cup) -> Cup) { val now = c ?: return; if (busy) return; busy = true; run.launch { try { changed = what(now); swap = null } catch (e: ApiProblem) { app.say(e.text); if (e.code == 409) runCatching { changed = cups.get(now.id) } } finally { busy = false } } }

    LazyColumn(Modifier.fillMaxSize(), nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Head(c?.name ?: p.title) }
        if (c == null) { item("wait") { if (a.problem == null) Waiting(6) else Empty("This Cup didn’t load", a.problem, "Try again", run = a.again) }; return@LazyColumn }
        if (c.ready) {
            item("ready") { Column(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(12.dp)) { Say(listOfNotNull(c.about.ifEmpty { null }, "${countOf(c.entrants.size, "song")}, ${countOf(c.rounds, "round")}").joinToString("\n"), Type.meta, lines = 4)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Start", main = true, enabled = !busy, icon = Glyph.play) { act { cups.act(it, "start") } }; if (c.quick) Pill("Shuffle the draw", enabled = !busy, icon = Glyph.shuffle) { act { cups.act(it, "reshuffle") } } } } }
            val out = swap; if (out != null) item("swap") { Swap(out, c, { swap = null }) { into -> act { cups.replace(it, out, into) } } }
            items(c.entrants, { "s:${it.id}" }) { e -> SongRow(e.song, Modifier.animateItem(), end = if (c.quick) ({ IconKey(Glyph.edit, "Swap ${e.song.name} for another song", size = 18.dp, color = Ink.faint) { swap = e } }) else null) { app.player.play(e.song, c.name) } }
        }
        val b = c.current
        if (c.playing && b != null) item("battle") { Arena(b, c, busy) { e -> act { cups.vote(it, b, e) } } }
        if (c.done) {
            item("won") { Section("Your top three") }
            items(c.podium.withIndex().toList(), { "w:${it.value.id}" }) { (i, e) -> SongRow(e.song, under = "${listOf("Winner", "Second", "Third").getOrElse(i) { "" }} · ${e.song.by}", number = i + 1) { app.player.play(c.podium.map { it.song }, i, c.name) } }
            item("save") { Column { Section("Keep it as a playlist"); Row(Modifier.padding(horizontal = Gap.gutter), Arrangement.spacedBy(8.dp)) { for (n in listOfNotNull(4, if (c.entrants.size > 8) 8 else null, null)) Pill(if (n == null) "All songs" else "Top $n", enabled = !busy) { busy = true; run.launch { try { val name = cups.save(c, n); app.sync.kick(); app.say("Saved $name to your playlists") } catch (e: ApiProblem) { app.say(e.text) } finally { busy = false } } } } } }
        }
        if (!c.ready) item("tools") { Row(Modifier.padding(horizontal = Gap.gutter, vertical = 16.dp), Arrangement.spacedBy(8.dp)) {
            if (c.votes > 0) Pill("Undo", enabled = !busy) { act { cups.act(it, "undo") } }; Pill(if (tree) "Hide picks" else "All picks") { tree = !tree }
            Pill("Start over", enabled = !busy) { nav.show(Sheet.Ask("Start this Cup over?", "Your picks in it are cleared.", "Start over") { act { cups.act(it, "restart") } }) } } }
        if (tree) items(c.battles, { "b:${it.id}" }) { x -> Line(x.sides.joinToString(" or ") { it.song.name }, listOfNotNull(x.round, x.sides.firstOrNull { it.id == x.winner }?.let { "You picked ${it.song.name}" }).joinToString(" · "), {}) }
    }
}

/** Two songs, one choice. A cover plays its song; the button under it picks it. */
@Composable private fun Arena(b: Battle, c: Cup, busy: Boolean, pick: (Entrant) -> Unit) {
    val app = LocalApp.current; val moves = LocalMoves.current
    Column(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp).semantics(true) { liveRegion = LiveRegionMode.Polite }) { Title(b.round); Say(if (b.count == 1) "${c.votes} of ${c.total} picked" else "${b.number} of ${b.count} in this round · ${c.votes} of ${c.total} picked", Type.meta) }
        AnimatedContent(b, contentKey = { it.id }, label = "battle", transitionSpec = { if (moves.calm) ContentTransform(fadeIn(moves.fade()), fadeOut(moves.fade()), sizeTransform = null) else ContentTransform(fadeIn(moves.fade()) + scaleIn(moves.open(), .94f), fadeOut(moves.fade()) + scaleOut(moves.open(), 1.03f), sizeTransform = null) }) { x ->
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 12.dp)) {
                val side = ((maxWidth - 16.dp) / 2).coerceAtMost(260.dp)
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp, androidx.compose.ui.Alignment.CenterHorizontally)) { for (e in x.sides) Column(Modifier.weight(1f, false), Arrangement.spacedBy(10.dp)) {
                    val on = app.player.song?.ref == e.song.ref && app.player.playing
                    Column(Modifier.press("${if (on) "Pause" else "Play"} ${e.song.name}", RoundedCornerShape(12.dp)) { if (app.player.song?.ref == e.song.ref) app.player.toggle() else app.player.play(e.song, c.name) }, Arrangement.spacedBy(8.dp)) {
                        Cover(e.song.art(500), side, corner = 12.dp); Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) { Icon(if (on) Glyph.pause else Glyph.play, 14.dp, if (on) Ink.text else Ink.soft); Say(e.song.name, Type.rowOn) }; Say(e.song.by, Type.meta) }
                    Pill("Pick", Modifier.fillMaxWidth().semantics { }, true, !busy) { pick(e) }
                } }
            }
        }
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
