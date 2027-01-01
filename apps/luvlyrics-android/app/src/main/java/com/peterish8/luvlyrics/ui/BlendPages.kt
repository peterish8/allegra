package com.peterish8.luvlyrics.ui

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.social.Blend
import com.peterish8.luvlyrics.social.BlendDetail
import com.peterish8.luvlyrics.social.BlendText
import com.peterish8.luvlyrics.social.Blends
import com.peterish8.luvlyrics.social.Member
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val centred get() = Type.meta.copy(textAlign = TextAlign.Center)

@Composable private fun rememberBlends(): Blends = LocalApp.current.blends

/** Initials on a disc. Never a photo. */
@Composable private fun Disc(m: Member, size: Dp) =
    Box(Modifier.size(size).clip(CircleShape).background(Ink.control).border(2.dp, Ink.ground, CircleShape).semantics(true) { contentDescription = m.name }, Alignment.Center) {
        Say(m.initials, type((size.value * .34f).toInt(), androidx.compose.ui.text.font.FontWeight.Bold))
    }
@Composable private fun Discs(members: List<Member>, size: Dp = 32.dp) = Row(horizontalArrangement = Arrangement.spacedBy(-(size / 4))) { for (m in members) Disc(m, size) }

/** Asked before making or joining a Blend. "Not now" changes nothing. */
@Composable private fun Consent(yes: String, busy: Boolean, problem: String?, confirm: () -> Unit, cancel: () -> Unit) =
    Column(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(Bend.card)).background(Ink.card).rim(Bend.card).padding(20.dp), Arrangement.spacedBy(10.dp)) {
        Title(BlendText.CONSENT_TITLE); Say(BlendText.CONSENT, Type.meta, lines = 12)
        Pill(if (busy) "One moment" else yes, Modifier.fillMaxWidth(), true, !busy, onClick = confirm)
        Pill("Not now", Modifier.fillMaxWidth(), onClick = cancel)
        if (problem != null) Say(problem, Type.meta.copy(color = Ink.danger), Modifier.semantics { liveRegion = LiveRegionMode.Polite }, 4)
    }

private fun words(e: ApiProblem) = if (e.offline) "Connect to the internet and try again." else e.text

@Composable private fun SignIn(title: String, text: String) {
    val app = LocalApp.current
    Column { BlendLight(); Empty(title, app.account.problem ?: text, if (app.account.busy) "Signing in" else "Sign in", lit = true) { app.signIn() } }
}

@Composable fun BlendsPage(key: String) {
    val app = LocalApp.current; val blends = rememberBlends(); val run = rememberCoroutineScope(); val owner = app.account.owner
    var asking by remember(owner) { mutableStateOf(false) }; var busy by remember(owner) { mutableStateOf(false) }; var failed by remember(owner) { mutableStateOf<String?>(null) }
    val signedIn = app.account.signedIn
    val loaded = load("blends:$owner") { if (signedIn) blends.list() else emptyList<Blend>() }
    // What they were last time is there at once; the answer takes its place.
    var last by remember(owner) { mutableStateOf(blends.lastList()) }; LaunchedEffect(owner) { if (signedIn) { blends.open(); last = blends.lastList() } }
    val all = loaded.value ?: last; LaunchedEffect(loaded.value) { loaded.value?.let { blends.ahead(it) } }
    val create: () -> Unit = {
        busy = true; failed = null
        run.launch {
            try {
                val made = blends.create(); asking = false
                app.nav.push(Place(Kind.Blend, made.id, made.name))
                // The app's scope: this page has just left.
                app.scope.launch { invite(app, blends, made.id) }
            } catch (e: ApiProblem) { failed = words(e) } finally { busy = false }
        }
    }
    LazyColumn(Modifier.fillMaxSize(), app.nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Head("Blends") }
        if (!signedIn) item("out") { SignIn(BlendText.CONSENT_TITLE, BlendText.SIGN_IN) }
        else {
            item("new") {
                if (asking) Consent("Make the Blend", busy, failed, create) { asking = false; failed = null }
                else Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { if (all.isNullOrEmpty()) { BlendLight(); Title("Blend your taste with a friend", Modifier.padding(horizontal = 32.dp), Type.page.copy(textAlign = TextAlign.Center)); Say("One playlist from both of you. It’s new every day.", centred, Modifier.padding(start = 32.dp, end = 32.dp, top = 6.dp, bottom = 8.dp), 3) }; Pill("Create a Blend", Modifier.padding(vertical = 8.dp), true, app.online, Glyph.plus) { asking = true }; if (!app.online) Say("You’re offline. Making one needs a connection.", centred, lines = 2) }
            }
            if (all == null) item("wait") { if (loaded.problem == null) Waiting(3) else Empty("This didn’t load", loaded.problem, "Try again", run = loaded.again) }
            else items(all, { it.id }) { b ->
                Line(b.name, if (b.count < 2) "Waiting for a friend" else if (b.today) "Updated today" else "Opens fresh today", { app.nav.push(Place(Kind.Blend, b.id, b.name)) }, cover = { Discs(b.members.take(3)) }) {
                    Icon(Glyph.forward, 18.dp, Ink.faint, Modifier.padding(end = 14.dp)) }
            }
        }
    }
}

internal suspend fun invite(app: App, blends: Blends, id: String) {
    try { app.nav.show(Sheet.Share("Blend with me on Allegra", "Anyone with this link can join. It works for 7 days.", blends.invite(id))) }
    catch (e: ApiProblem) { app.say(words(e)) }
}

@Composable fun BlendPage(p: Place, key: String) {
    val app = LocalApp.current; val blends = rememberBlends(); val owner = app.account.owner; val signedIn = app.account.signedIn
    var detail by remember(owner, p.arg) { mutableStateOf(if (signedIn) blends.last(p.arg) else null) }; var problem by remember(owner, p.arg) { mutableStateOf<String?>(null) }
    var gone by remember(owner, p.arg) { mutableStateOf(false) }; var turn by remember { mutableStateOf(0) }
    var filter by rememberSaveable(owner) { mutableStateOf<String?>(null) }; var reveal by remember(owner, p.arg) { mutableStateOf(false) }
    LaunchedEffect(owner, p.arg, turn, app.online) {
        if (!signedIn) return@LaunchedEffect
        // Building a new day takes the server seconds. Until then the page is what it was when it was last open.
        if (detail == null) { blends.open(); detail = blends.last(p.arg) }
        // While another member's build is in flight the server sends the old one, so look again a few times.
        val waits = ArrayDeque(listOf(4_000L, 8_000L, 15_000L))
        while (true) {
            try {
                val d = blends.get(p.arg)
                // It opens an empty page and never covers songs that are already being read.
                if (d.ready && firstLook(app, owner, d) && detail == null) reveal = true
                detail = d; problem = null; gone = false
                if (!d.stale || d.members.size < 2) break
            } catch (e: ApiProblem) { gone = e.code == 404; problem = words(e); break }
            delay(waits.removeFirstOrNull() ?: break)
        }
    }
    val d = detail?.takeUnless { gone }
    var story by remember(owner, p.arg) { mutableStateOf(false) }; var seen by rememberSaveable(p.arg) { mutableStateOf(false) }; LaunchedEffect(d != null) { if (d != null) { delay(1_500); seen = true } }
    Box(Modifier.fillMaxSize()) {
        val tracks = remember(d, filter) { d?.tracks?.filter { t -> filter?.let { it in t.of } ?: true }.orEmpty() }
        val songs = remember(tracks) { tracks.map { it.song } }
        LazyColumn(Modifier.fillMaxSize(), app.nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
            item("head") { Head(d?.name ?: p.title.ifEmpty { "Blend" }) { if (signedIn) IconKey(Glyph.repeat, "Refresh Blend") { turn++ } } }
            if (!signedIn) item("out") { SignIn("Blend", "Sign in to see this Blend.") }
            else if (d == null) item("wait") { if (problem == null) Waiting() else Empty(if (gone) "No Blend here" else "This didn’t load", problem.orEmpty(), if (gone) "See your Blends" else "Try again") { if (!gone) turn++ else if (app.nav.stack.any { it.kind == Kind.Blends }) app.nav.back() else app.nav.push(Place(Kind.Blends)) } }
            else {
                item("top") {
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                        // Alone in it, the picture of what it will be; together, how far the two lights reach into each other.
                        if (d.members.size < 2) BlendLight() else TasteLight(d.members.map { it.initials to if (it.isYou) "You" else it.name }, d.match, Glow.light(songs.firstOrNull()?.art(150)), again = seen)
                        Title(if (d.members.size < 2) "Waiting for your friend" else d.members.sortedByDescending { it.isYou }.map { if (it.isYou) "You" else it.name }.let { if (it.size == 2) it.joinToString(" and ") else it.dropLast(1).joinToString(", ") + " and " + it.last() }, Modifier.padding(horizontal = Gap.gutter), Type.page.copy(textAlign = TextAlign.Center))
                        Say(if (d.members.size < 2) "Send the link. The first songs arrive when they join." else listOfNotNull(d.match?.let { if (d.members.size > 2) "$it% group match" else "$it% taste match" }, if (d.lowConfidence) BlendText.LOW else null,
                            if (d.ready) countOf(d.tracks.size, "song") else null, if (!d.stale && d.summary.today) "Updated today" else null).joinToString(" · "), centred, Modifier.padding(horizontal = 32.dp), 3)
                        if (d.ready) Strip(Modifier.padding(vertical = 4.dp)) {
                            Pill("Play", main = true, enabled = songs.isNotEmpty(), icon = Glyph.play) { app.player.play(songs, 0, d.name) }
                            IconKey(Glyph.shuffle, "Shuffle", enabled = songs.isNotEmpty()) { app.player.play(songs, songs.indices.random(), d.name, shuffled = true) }
                            IconKey(Glyph.share, "Invite a friend") { app.scope.launch { invite(app, blends, d.id) } }
                        } else Pill("Invite a friend", main = true, icon = Glyph.share) { app.scope.launch { invite(app, blends, d.id) } }
                        d.change?.let { Say(BlendText.change(it, d.tracks), centred, Modifier.padding(horizontal = 32.dp), 3) }
                        if (d.ready && d.tracks.isNotEmpty()) Pill("Watch the story") { story = true }
                        if (problem != null) Say("Couldn’t refresh just now. $problem", centred, lines = 3)
                        else if (d.stale && d.members.size >= 2) Say("Your Blend is waiting to refresh.", centred, lines = 2)
                        for (m in d.members) if (!m.learning) Say(if (m.isYou) "Your picks come from likes and playlists." else "${m.name}'s picks come from likes and playlists.", centred, lines = 3)
                    }
                }
                if (d.members.size >= 2 && !d.enough) item("few") { Empty("Still filling up", BlendText.NOT_ENOUGH) }
                else if (d.members.size >= 2) {
                    item("who") { LazyRow(contentPadding = PaddingValues(horizontal = Gap.gutter), horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                        item { Chip("Everyone", filter == null) { filter = null } }
                        items(d.members, { it.id }) { m -> Chip(if (m.isYou) "You" else m.name, filter == m.id) { filter = m.id } } } }
                    itemsIndexed(tracks, { _, t -> t.song.ref }) { i, t -> SongRow(t.song, under = "${t.song.by} · ${BlendText.from(t, d.members)}") { app.player.play(songs, i, d.name) } }
                }
                item("leave") { Box(Modifier.fillMaxWidth().padding(top = 24.dp), Alignment.Center) {
                    Pill("Leave this Blend") { app.nav.show(Sheet.Ask("Leave ${d.name}?", "You’ll stop seeing it, and it refreshes without your songs.", "Leave") {
                        app.scope.launch { try { blends.leave(d.id); if (app.nav.top?.key == p.key) app.nav.back() } catch (e: ApiProblem) { app.say(words(e)) } } }) } } }
            }
        }
        if (reveal && d != null) Reveal(d) { reveal = false }
        // The story tells the whole Blend, whoever the list is filtered to.
        if (story && d != null && d.ready) BlendStory(d, remember(d) { d.tracks.map { it.song } }) { story = false }
    }
}

/** True once for each listener, Blend and day's build. */
private fun firstLook(app: App, owner: String, d: BlendDetail): Boolean {
    val box = app.getSharedPreferences("blends", Context.MODE_PRIVATE); val key = "$owner:${d.id}:${d.summary.builtFor}"
    if (box.getBoolean(key, false)) return false
    box.edit().putBoolean(key, true).apply(); return true
}

/**
 * The first look at a day's Blend: the members come together, then the match, then the songs. About four seconds, a tap ends it,
 * and it covers only the page, so the player stays in reach. With reduced motion the finished card waits for the tap.
 */
@Composable private fun Reveal(d: BlendDetail, done: () -> Unit) {
    val moves = LocalMoves.current
    val faces = remember { Animatable(if (moves.calm) 1f else 0f) }; val figure = remember { Animatable(if (moves.calm) 1f else 0f) }; val songs = remember { Animatable(if (moves.calm) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (moves.calm) return@LaunchedEffect
        launch { faces.animateTo(1f, moves.open()) }; delay(800)
        launch { figure.animateTo(1f, moves.settle()) }; delay(900)
        launch { songs.animateTo(1f, moves.open()) }; delay(2500)
        done()
    }
    Column(Modifier.fillMaxSize().background(Ink.ground).pointerInput(Unit) { detectTapGestures { done() } }
        .semantics(true) { contentDescription = "${d.name}. Skip to the songs"; onClick("Skip") { done(); true } }
        .padding(bottom = LocalEdges.current.bottom), Arrangement.spacedBy(20.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Box(Modifier.graphicsLayer { alpha = faces.value.coerceIn(0f, 1f) }) { TasteLight(d.members.map { it.initials to if (it.isYou) "You" else it.name }, d.match, Glow.light(d.tracks.firstOrNull()?.song?.art(150))) }
        Column(Modifier.padding(horizontal = 32.dp).graphicsLayer { alpha = figure.value.coerceIn(0f, 1f); translationY = (1 - figure.value) * 16.dp.toPx() }, Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
            Title(d.name, style = Type.hero.copy(textAlign = TextAlign.Center)); if (d.match != null) Say(if (d.members.size > 2) "group match" else "taste match", Type.row.copy(color = Ink.soft))
        }
        Row(Modifier.graphicsLayer { alpha = songs.value.coerceIn(0f, 1f); translationY = (1 - songs.value) * 24.dp.toPx() }, Arrangement.spacedBy(8.dp)) {
            for (t in d.tracks.take(3)) Cover(t.song.art(500), 84.dp, corner = Bend.small, first = t.song.art(150))
        }
        Say("Tap to skip", Type.meta)
    }
}

@Composable fun BlendJoinPage(p: Place) {
    val app = LocalApp.current; val blends = rememberBlends(); val run = rememberCoroutineScope(); val owner = app.account.owner
    var asking by remember(owner) { mutableStateOf(false) }; var busy by remember(owner) { mutableStateOf(false) }; var failed by remember(owner) { mutableStateOf<String?>(null) }
    val loaded = load("invite:${p.arg}") { blends.preview(p.arg) }; val invite = loaded.value
    val join: () -> Unit = {
        busy = true; failed = null
        run.launch {
            try {
                val joined = blends.accept(p.arg)
                // Back from the Blend should not land on a used invite.
                if (app.nav.top?.key == p.key && app.nav.sheet == null && app.nav.deck == Deck.Closed) app.nav.back()
                app.nav.push(Place(Kind.Blend, joined.id, joined.name))
            } catch (e: ApiProblem) { failed = words(e) } finally { busy = false }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = LocalEdges.current.bottom)) {
        Head("Blend with a friend")
        if (invite == null) { if (loaded.problem == null) Waiting(2) else Empty("This invite didn’t open", loaded.problem, "Try again", run = loaded.again) }
        else {
            // Their light is already there; the other one is waiting for the listener.
            val short = { n: String -> n.split(' ').filter { it.isNotEmpty() }.take(2).joinToString("") { it.take(1).uppercase() } }
            TasteLight(listOf((app.account.name?.let(short) ?: "You") to "You", short(invite.inviter) to invite.inviter), null, LocalLight.current.now)
            if (invite.full) Empty(BlendText.FULL, "${invite.inviter}’s Blend has no room for another person. You can make one of your own.", "Your Blends", lit = true) { app.nav.push(Place(Kind.Blends)) }
            else { Title("Blend with ${invite.inviter}?", Modifier.fillMaxWidth().padding(horizontal = 32.dp), Type.page.copy(textAlign = TextAlign.Center))
                Say(if (app.account.signedIn) "One playlist made from both your tastes. It’s new every day." else "One playlist made from both your tastes. Sign in to join, so ${invite.inviter} knows it’s you.", centred, Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 6.dp, bottom = 12.dp), 5)
                if (!app.account.signedIn) { app.account.problem?.let { Say(it, centred.copy(color = Ink.danger), Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 6.dp), 4) }; Box(Modifier.fillMaxWidth(), Alignment.Center) { Pill(if (app.account.busy) "Signing in" else "Sign in", main = true) { app.signIn() } } }
                else if (asking) Consent("Join the Blend", busy, failed, join) { asking = false; failed = null }
                else { Box(Modifier.fillMaxWidth(), Alignment.Center) { Pill("Join", main = true) { asking = true } }; app.account.name?.let { Say("You join as $it", centred, Modifier.fillMaxWidth().padding(top = 10.dp)) } } }
        }
    }
}
