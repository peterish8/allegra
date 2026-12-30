package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.echo.EchoRoom
import com.peterish8.luvlyrics.echo.Link
import com.peterish8.luvlyrics.echo.Role

/** The Echo room: start one or join by code; inside, the code to share, who is listening, and the host's controls. */
@Composable fun EchoPage(key: String) {
    val app = LocalApp.current; val echo = app.echo; val room = echo.room
    LaunchedEffect(Unit) { echo.start() }
    LazyColumn(Modifier.fillMaxSize(), app.nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Head("Echo room") }
        if (room == null) item("lobby") { Lobby(echo) }
        else {
            item("stage") { val song = app.player.ownSong.takeIf { room.track != null }; val t = room.track
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) { RoomStage(song, room.playing, room.users.map { Seat(if (it.id == echo.userId) "You" else it.name, if (it.id == room.hostId) "Host" else "", it.connected, it.id in echo.buffering) }, "${countOf(room.users.size, "listener")}. ${if (t == null) "Nothing is playing" else "${if (room.playing) "Playing" else "Paused on"} ${t.title}"}")
                    Title(t?.title ?: "Play something", Modifier.padding(start = 32.dp, end = 32.dp, top = 12.dp), Type.page.copy(textAlign = TextAlign.Center)); Say(if (t != null) t.artist else if (echo.canControl) "Any song you play goes to everyone here." else "The host picks the first song.", Type.meta.copy(textAlign = TextAlign.Center), Modifier.padding(start = 32.dp, end = 32.dp, top = 4.dp, bottom = 14.dp), 2) } }
            item("code") { CodeCard(echo, room.code) }
            if (echo.role == Role.Host) item("plain") { Say("Friends on LuvLyrics hear every song. The Echo Music app may not find songs that start here.", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 4.dp), 4) }
            if (echo.role == Role.Host && echo.requests.isNotEmpty()) {
                item("wants") { Section("Wants to join") }
                items(echo.requests, { "r:${it.userId}" }) { r ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 4.dp)) {
                        Say(r.name, Type.rowOn)
                        Buttons { Pill("Let in", main = true) { echo.approve(r.userId) }; Pill("Decline") { echo.decline(r.userId) }; Pill("Block") { echo.block(r.name) } }
                    }
                }
            }
            if (echo.role == Role.Host && echo.suggestions.isNotEmpty()) {
                item("ideas") { Section("Suggestions") }
                items(echo.suggestions, { "s:${it.id}" }) { s ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 4.dp)) {
                        Say(s.track.title, Type.rowOn); Say("${s.track.artist} · from ${s.from}", Type.meta)
                        Buttons { Pill("Play next", main = true) { echo.take(s.id) }; Pill("Skip") { echo.skip(s.id) } }
                    }
                }
            }
            item("who") { Section("Listening · ${room.users.size}") }
            items(room.users, { "u:${it.id}" }) { u ->
                val manage = echo.role == Role.Host && u.id != echo.userId; var open by remember(u.id) { mutableStateOf(false) }
                Column {
                    Line(if (u.id == echo.userId) "${u.name} (you)" else u.name,
                        listOfNotNull(if (u.id == room.hostId) "Host" else null, if (u.id in echo.buffering) "Loading" else null, if (!u.connected) "Away" else null).joinToString(" · "),
                        { if (manage) open = !open }, dim = !u.connected, name = if (manage) "Manage ${u.name}" else u.name, cover = { Box(Modifier.size(40.dp).clip(CircleShape).background(Ink.control), Alignment.Center) { Say(u.name.take(1).uppercase(), Type.rowOn) } }) {
                        if (manage) Icon(if (open) Glyph.down else Glyph.forward, 16.dp, Ink.faint, Modifier.padding(end = 14.dp)) }
                    if (open && manage) Box(Modifier.padding(horizontal = Gap.gutter)) { Buttons { Pill("Make host") { echo.makeHost(u.id); open = false }; Pill("Remove") { echo.remove(u.id); open = false } } }
                }
            }
            item("foot") {
                Box(Modifier.padding(horizontal = Gap.gutter, vertical = 16.dp)) { Buttons {
                    if (echo.role != Role.Host) Pill("Resync", icon = Glyph.repeat) { echo.resync() }
                    Pill(if (echo.role == Role.Host) "End room" else "Leave room") { echo.leave() }
                } }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class) @Composable private fun Buttons(body: @Composable () -> Unit) = FlowRow(Modifier.padding(vertical = 6.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { body() }

@Composable private fun Lobby(echo: EchoRoom) {
    val app = LocalApp.current
    // The saved name arrives a moment after the page does.
    var name by remember(echo.name) { mutableStateOf(filled(echo.name)) }
    var code by remember { mutableStateOf(filled(app.nav.top?.arg.orEmpty().uppercase())) }
    val ready = name.text.isNotBlank(); val side = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
    Column(Modifier.fillMaxWidth()) {
        val asked = echo.asked
        if (asked != null || echo.opening) {
            TogetherLight(); Empty(if (asked != null) "Asked to join $asked" else "Opening your room", if (asked != null) "The host has to let you in. You can go on listening while you wait." else "One moment.", "Cancel") { echo.leave() }
            return@Column
        }
        TogetherLight(); Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) { Title("Listen with anyone", style = Type.page.copy(textAlign = TextAlign.Center)); Say("The same song at the same moment. No account, only a name.", Type.meta.copy(textAlign = TextAlign.Center), Modifier.padding(bottom = 8.dp), 3) }
        if (!app.online) Notice("You’re offline. Rooms need a connection.") else if (echo.link == Link.Error) Notice("Couldn’t reach the room server. Try again in a moment.")
        Entry(name, { name = it.copy(text = it.text.take(32)) }, "Your name, so the others know who it is")
        Pill("Start a room", side.fillMaxWidth(), main = true, enabled = ready && app.online, icon = Glyph.radio) { echo.create(name.text) }
        Say("Or join one", Type.meta, side)
        Entry(code, { v -> val clean = v.text.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }.take(12); code = if (clean == v.text) v else filled(clean) }, "Room code") { if (ready && app.online && code.text.length >= 4) echo.join(code.text, name.text) }
        Pill("Join", side.fillMaxWidth(), enabled = ready && app.online && code.text.length >= 4) { echo.join(code.text, name.text) }
        if (echo.link == Link.Connecting) Say("Connecting", Type.meta, side)
        Toggle("Let people in without asking", "When you host, join requests are approved at once", echo.autoApprove) { echo.changeAutoApprove(it) }
        Toggle("Match the host’s volume", "As a host, yours is sent to the room", echo.hostVolume) { echo.changeHostVolume(it) }
        Toggle("Resync after reconnecting", "", echo.smartResync) { echo.changeSmartResync(it) }
        if (echo.blocked.isNotEmpty()) {
            Section("Blocked")
            for (who in echo.blocked) Line(who, "", { }) { Pill("Unblock", Modifier.padding(end = 12.dp)) { echo.unblock(who) } }
        }
    }
}

@Composable private fun CodeCard(echo: EchoRoom, code: String) {
    val app = LocalApp.current; val room = echo.room ?: return
    val status = when (echo.link) {
        Link.Connected -> if (echo.role == Role.Host) "You’re hosting" else "Following ${room.users.firstOrNull { it.id == room.hostId }?.name ?: "the host"}"
        Link.Reconnecting -> "Reconnecting"; Link.Connecting -> "Connecting"
        else -> if (echo.role == Role.Host) "Offline" else "Offline. Tap resync to try again."
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 8.dp).clip(RoundedCornerShape(Bend.card)).background(Ink.card).rim(Bend.card).padding(start = 18.dp, top = 12.dp, bottom = 12.dp, end = 4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Say("Room code", Type.meta); Say(code, type(30, FontWeight.Bold)); Say("$status · ${countOf(room.users.size, "listener")}", Type.meta, lines = 2) }
        IconKey(Glyph.link, "Copy room code") { app.share.copy(code); app.say("Room code copied") }
        IconKey(Glyph.share, "Share room code") { app.share.text("Echo room", "Listen with me on LuvLyrics or Echo Music. Room code $code\nlyricflow://together?code=$code") }
    }
}

/** A host's waiting join request, over whatever page is open but the room's own, which lists it. Mount it once, above the pages. */
@Composable fun EchoRequest() {
    val app = LocalApp.current; val echo = app.echo; if (app.nav.top?.kind == Kind.Echo && app.nav.deck == Deck.Closed) return
    val r = echo.requests.firstOrNull()?.takeIf { echo.role == Role.Host } ?: return
    Column(Modifier.fillMaxWidth().padding(top = LocalEdges.current.top + 10.dp, start = 12.dp, end = 12.dp).clip(RoundedCornerShape(Bend.card)).background(Ink.raised).rim(Bend.card).padding(16.dp)) {
        Say("${r.name} wants to listen along", Type.rowOn, lines = 2)
        Buttons { Pill("Let in", main = true) { echo.approve(r.userId) }; Pill("Decline") { echo.decline(r.userId) } }
    }
}
