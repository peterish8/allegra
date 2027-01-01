package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.live.CODE
import com.peterish8.luvlyrics.live.LinkRoom
import com.peterish8.luvlyrics.live.Person
import com.peterish8.luvlyrics.live.codeIn

/** Listening together. Before a room: start one or type a code. Inside: who is here, what is next, and one way out. */
@Composable fun LuvLinkPage(p: Place, key: String) {
    val app = LocalApp.current; val r = app.room; val edges = LocalEdges.current
    LazyColumn(Modifier.fillMaxSize(), app.nav.list(key), PaddingValues(bottom = edges.bottom)) {
        item("head") { Head("LuvLink") { if (r.on && r.invite != null) IconKey(Glyph.share, "Share the invite") { invite(app.nav, r) } } }
        r.problem?.let { item("problem") { Notice(it) } }
        if (r.on && r.room != null && !app.online) item("offline") { Notice("You’re offline. The room goes on, and this phone joins in again when you’re back.") }
        if (!app.account.signedIn) item("guest") { TogetherLight(); Empty("Listen together", "The same song at the same second, wherever you both are. You need an account so the room knows who is there.", "Sign in", lit = true) { app.signIn() } }
        else if (!r.on) { item("door") { Door(p.arg) }; item("echo") { Go("Echo rooms", "The older kind, for friends who haven’t updated") { app.nav.push(Place(Kind.Echo)) } } }
        else if (r.room == null) item("wait") { TogetherLight(); Empty("Opening the room", if (app.online) "One moment." else "You’re offline. It opens when you’re back.", "Leave it") { r.leave() } }
        else inside(app.nav, r)
    }
}

private fun invite(nav: Nav, r: LinkRoom) { r.invite?.let { nav.show(Sheet.Share("My LuvLink", "Join my LuvLink", it)) } }

@OptIn(ExperimentalLayoutApi::class) @Composable private fun Door(arrived: String) {
    val app = LocalApp.current; val r = app.room; var code by remember(arrived) { mutableStateOf(filled(arrived.uppercase())) }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
        TogetherLight(); Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { Title(if (arrived.isEmpty()) "Listen together" else "You’re invited", style = Type.page.copy(textAlign = TextAlign.Center)); Say("The same song at the same second, on everyone’s own phone or through one speaker.", Type.meta.copy(textAlign = TextAlign.Center), Modifier.padding(bottom = 8.dp), 3) }
        if (!app.online) Notice("You’re offline. Rooms need a connection.")
        if (r.left != null) Column(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(10.dp)) { Say("You were in a LuvLink when the app closed.", Type.row, lines = 2); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Go back in", main = true, enabled = app.online) { r.rejoin() }; Pill("Leave it") { r.forgetLeft() } } }
        else if (arrived.isEmpty()) Box(Modifier.fillMaxWidth(), Alignment.Center) { Pill(if (r.busy) "One moment" else "Start a LuvLink", Modifier.padding(vertical = 8.dp), true, !r.busy && app.online) { r.create() } }
        Section("Join with a code"); Entry(code, { val c = codeIn(it.text); code = if (c.length == it.text.length) it.copy(c) else filled(c) }, "Invite code or link") { if (code.text.length == CODE && !r.busy && app.online) r.join(code.text) }
        Pill(if (r.busy && code.text.length == CODE) "Joining" else "Join", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), code.text.length == CODE, code.text.length == CODE &&!r.busy && app.online) { r.join(code.text) }
    }
}

@OptIn(ExperimentalLayoutApi::class) private fun androidx.compose.foundation.lazy.LazyListScope.inside(nav: Nav, r: LinkRoom) {
    val room = r.room ?: return
    item("stage") { val app = LocalApp.current; val song = r.anchor?.song; val seats = r.people.map { p -> Seat(if (p.id == app.account.owner) "You" else p.name, if (room.speaker && p.id == room.leader) "Speaker" else if (p.host) "Host" else "", p.id in r.present || p.id == app.account.owner) }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { RoomStage(song, r.anchor?.playing == true, seats, "${countOf(r.people.size, "person").replace("persons", "people")} in the room. ${if (song == null) "Nothing is playing" else "${if (r.anchor?.playing == true) "Playing" else "Paused on"} ${song.name}"}")
            Title(song?.name ?: "Play something", Modifier.padding(start = 32.dp, end = 32.dp, top = 12.dp), Type.page.copy(textAlign = TextAlign.Center)); Say(if (song != null) song.by else if (r.controls) "Any song you play goes to everyone here." else "The host picks the first song.", Type.meta.copy(textAlign = TextAlign.Center), Modifier.padding(start = 32.dp, end = 32.dp, top = 4.dp, bottom = 14.dp), 2) } }
    item("code") { Column(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(Bend.card)).background(Ink.card).rim(Bend.card).padding(18.dp), Arrangement.spacedBy(10.dp)) {
        Say("Invite code", Type.meta); Say(r.code ?: if (r.hosting) "No code. Nobody new can join." else "Ask the host for the code", if (r.code != null) type(30, FontWeight.Bold) else Type.row, lines = 2)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { if (r.code != null) Pill("Share", main = true, icon = Glyph.share) { invite(nav, r) }; if (r.hosting) { Pill("New code", enabled = !r.busy) { r.newCode() }; if (r.code != null) Pill("Stop invites", enabled = !r.busy) { r.closeDoor() } } } } }
    item("how") { Group("Where it plays") {
        if (r.hosting) Choice("Sound", if (room.speaker) "One phone plays, everyone else is a remote" else "Everyone hears it on their own phone", listOf(false to "Everyone’s phone", true to "One speaker"), { it == room.speaker }) { if (it != room.speaker) r.speaker(it) }
        else Say(if (room.speaker) "Through one speaker" else "On everyone’s own phone", Type.row, Modifier.padding(horizontal = Gap.gutter))
        if (!room.speaker) r.me?.let { me -> Toggle("Play on this phone", "Off makes this phone only a remote", me.listens, !r.busy) { r.listenHere(it) } } } }
    item("people-head") { Section(countOf(r.people.size, "person").replace("persons", "people")) }
    items(r.people, { "p:${it.id}" }) { p -> Someone(p, r, room.speaker, room.leader, r.hosting) }
    item("next-head") { Section(if (r.entries.isEmpty()) "Nothing lined up" else "Up next") }
    if (r.entries.isEmpty()) item("next-none") { Say("Play or queue any song in the app and it goes to the room.", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 4.dp), 2) }
    itemsIndexed(r.entries, { _, e -> "e:${e.id}" }) { _, e -> SongRow(e.song, Modifier.animateItem(), under = "${e.song.by} · from ${e.by}", end = { val p = LocalApp.current.player; if (r.controls) IconKey(Glyph.close, "Remove ${e.song.name}", size = 16.dp, color = Ink.faint) { p.upcoming.getOrNull(r.entries.indexOf(e))?.let { p.remove(it.id) } } }) { val p = nav; r.play(e); p.deck(Deck.Player) } }
    item("picks") { Picks(r) }
    r.picks?.let { all -> items(all, { "k:${it.song.ref}" }) { k -> val app = LocalApp.current; SongRow(k.song, under = "${k.song.by} · ${if (k.shared) "The room likes this" else if (k.mine) "Picked for you" else "Picked for someone here"}", end = { if (r.controls) IconKey(Glyph.plus, "Add ${k.song.name}") { app.player.addToQueue(listOf(k.song)) } }) { app.player.addToQueue(listOf(k.song)) } } }
    item("out") { Pill(if (r.hosting) "End the LuvLink" else "Leave", Modifier.padding(horizontal = Gap.gutter, vertical = 20.dp).fillMaxWidth()) { if (r.hosting && r.people.size > 1) nav.show(Sheet.Ask("End the LuvLink?", "It stops for everyone. Your music carries on here.", "End it") { r.leave() }) else r.leave() } }
}

@Composable private fun Someone(p: Person, r: LinkRoom, speaker: Boolean, leader: String, hosting: Boolean) {
    val app = LocalApp.current; val you = p.id == app.account.owner; val plays = speaker && p.id == leader
    val what = listOfNotNull(if (p.host) "Host" else null, when { plays -> "The speaker"; speaker || !p.listens -> "Remote"; else -> "Listening" }, if (p.id in r.present || you) null else "Away").joinToString(" · ")
    Line(if (you) "${p.name} (you)" else p.name, what, { if (hosting && speaker && !plays) r.makeSpeaker(p) }, name = if (hosting && speaker && !plays) "Make ${p.name} the speaker" else p.name, cover = { Box(Modifier.size(40.dp).clip(CircleShape).background(Ink.control), Alignment.Center) { Say(p.name.take(1).uppercase(), Type.rowOn) } }) {
        if (hosting && !p.host) Chip("Can control", p.controls, Modifier.padding(end = 8.dp).semantics { contentDescription = "${p.name} can control the music" }) { r.allow(p, !p.controls) }
    }
}

@Composable private fun Picks(r: LinkRoom) {
    val app = LocalApp.current; DisposableEffect(r.room?.id) { val stop = r.watchPicks(); onDispose { stop() } }
    Group("Picks for this room") {
        Toggle("Use my taste here", if (app.settings.learning) "Helps choose songs for the room. Nobody sees your history." else "Turn suggestions on in settings first", r.me?.suggests == true, app.settings.learning && !r.busy) { r.suggest(it) }
        Pill("Find new picks", Modifier.padding(horizontal = Gap.gutter, vertical = 6.dp), enabled = !r.busy) { r.freshPicks() }
        if (r.picks?.isEmpty() == true) Say("No picks yet. Everyone who turns this on makes them better.", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 4.dp), 2)
    }
}
