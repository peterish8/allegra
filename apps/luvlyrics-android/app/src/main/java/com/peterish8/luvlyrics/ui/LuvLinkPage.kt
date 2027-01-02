package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.social.Pal
import com.peterish8.luvlyrics.live.CODE
import com.peterish8.luvlyrics.live.LinkRoom
import com.peterish8.luvlyrics.live.Person
import com.peterish8.luvlyrics.live.codeIn

/** Listening together. Before a room: start one or type a code. Inside: who is here and what is next, with the way out always in sight at the top. */
@Composable fun LuvLinkPage(p: Place, key: String) {
    val app = LocalApp.current; val r = app.room; val edges = LocalEdges.current; val list = app.nav.list(key); var tools by rememberSaveable(key) { mutableStateOf(false) }
    var queueOpen by rememberSaveable(r.room?.id) { mutableStateOf(false) }
    val friend = p.arg.takeIf { it.startsWith("@") }?.drop(1)
    val inspect = p.arg.removePrefix("#").takeIf { p.arg.startsWith("#") }.orEmpty()
    val shelf = app.account.signedIn && !r.on && (p.arg.isEmpty() || friend != null || inspect.isNotEmpty()) && r.left == null
    val rooms = if (shelf) roomList() else null
    var preview by rememberSaveable(key, inspect) { mutableStateOf(inspect) }
    val selected = rooms?.find { it.id == preview }
    val light = Glow.light(r.anchor?.song?.art(480))
    val tint = selected?.let { roomColours[it.colour] }
    val base = tint ?: light?.main ?: if (r.on) roomColours[2] else Color.Transparent
    val accent = light?.other ?: base
    var creating by rememberSaveable(key, friend) { mutableStateOf(friend != null) }
    // A room being looked at or made is one step in: Back, on screen or on the phone, returns to the shelf first.
    val inward: (() -> Unit)? = if (shelf && (selected != null || creating)) ({ preview = ""; creating = false }) else null
    androidx.activity.compose.BackHandler(inward != null && app.nav.sheet == null) { inward?.invoke() }
    Column(Modifier.fillMaxSize().roomLight(base, accent)) {
    Head("LuvLink", back = inward) { if (r.on) { if (r.room?.privateRoom != true && r.invite != null) IconKey(Glyph.share, "Share the invite") { invite(app.nav, r) }; Quiet(if (r.hosting) "End" else "Leave") { leave(app.nav, r) } } }
    LazyColumn(Modifier.fillMaxWidth().weight(1f).veiled(list), list, PaddingValues(bottom = edges.bottom)) {
        r.problem?.let { item("problem") { Notice(it) } }
        if (r.on && r.room != null && !app.online) item("offline") { Notice("You’re offline. The room goes on, and this phone joins in again when you’re back.") }
        if (!app.account.signedIn) item("guest") { TogetherLight(); Empty("Listen together", "The same song at the same second, wherever you both are. You need an account so the room knows who is there.", "Sign in", lit = true) { app.signIn() } }
        else if (!r.on) {
            if (shelf) {
                item("rooms") { RoomMotion { RoomShelf(friend, creating, { creating = it }, rooms, selected, { preview = it }) {
                    Door("")
                    Go("Echo rooms", "For friends on older versions") { app.nav.push(Place(Kind.Echo)) }
                } } }
            } else item("door") { Door(p.arg) }
        }
        else if (r.room == null) item("wait") { TogetherLight(); Empty("Opening the room", if (app.online) "One moment." else "You’re offline. It opens when you’re back.", "Leave it") { r.leave() } }
        else inside(app, r, tools, queueOpen, { queueOpen = !queueOpen }) { tools = !tools }
    } }
}

/** The way out of a room: plain words, so it never competes with what is playing. */
@Composable private fun Quiet(text: String, run: () -> Unit) = Box(Modifier.defaultMinSize(minWidth = Gap.touch, minHeight = Gap.touch).press(text, CircleShape, run = run).padding(horizontal = 16.dp), Alignment.Center) { Say(text, type(15, FontWeight.SemiBold, Ink.soft)) }

/** Ending it for other people is asked once; leaving alone is not. */
private fun leave(nav: Nav, r: LinkRoom) { if (r.hosting && r.people.size > 1) nav.show(Sheet.Ask("End the LuvLink?", "It stops for everyone. Your music carries on here.", "End it") { r.leave() }) else r.leave() }
internal fun invite(nav: Nav, r: LinkRoom) { r.invite?.let { nav.show(Sheet.Share("My LuvLink", "Join my LuvLink", it)) } }

@OptIn(ExperimentalLayoutApi::class) @Composable private fun Door(arrived: String) {
    val app = LocalApp.current; val r = app.room; var code by remember(arrived) { mutableStateOf(filled(arrived.uppercase())) }
    var joining by rememberSaveable(arrived) { mutableStateOf(arrived.isNotEmpty()) }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
        if (arrived.isNotEmpty()) {
            TogetherLight()
            Title("You’re invited", Modifier.fillMaxWidth(), Type.page.copy(textAlign = TextAlign.Center))
        }
        if (!app.online) Notice("You’re offline. Rooms need a connection.")
        if (r.left != null) Column(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(10.dp)) { Say("You were in a LuvLink when the app closed.", Type.row, lines = 2); FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Go back in", main = true, enabled = app.online) { r.rejoin() }; Pill("Leave it") { r.forgetLeft() } } }
        else if (arrived.isEmpty()) {
            Section("Just this time")
            Row(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Start a LuvLink", Modifier.weight(1f), enabled = !r.busy && app.online) { r.create() }
                Pill("Join with a code", Modifier.weight(1f)) { joining = !joining }
            }
        }
        if (!joining) return@Column
        Entry(code, { val c = codeIn(it.text); code = if (c.length == it.text.length) it.copy(c) else filled(c) }, "Invite code or link") { if (code.text.length == CODE && !r.busy && app.online) r.join(code.text) }
        Pill(if (r.busy && code.text.length == CODE) "Joining" else "Join", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), code.text.length == CODE, code.text.length == CODE &&!r.busy && app.online) { r.join(code.text) }
    }
}

/** What plays and what to do about it, the switch for this phone's sound, then what comes next and who is here. What is set once lies folded at the end. */
private fun androidx.compose.foundation.lazy.LazyListScope.inside(app: App, r: LinkRoom, tools: Boolean, queueOpen: Boolean, toggleQueue: () -> Unit, fold: () -> Unit) {
    val room = r.room ?: return; val nav = app.nav
    item("stage") { val song = r.anchor?.song
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val name = r.title
            if (name != null) Title(name, Modifier.padding(horizontal = 32.dp), Type.page.copy(textAlign = TextAlign.Center))
            Say(if (room.people < 2) "Just you" else "Listening together", if (name != null) Type.meta else Type.rowOn)
            Row(Modifier.padding(vertical = 16.dp), horizontalArrangement = Arrangement.spacedBy((-10).dp)) {
                r.people.take(5).forEach { person ->
                    Initial(Pal(person.id, if (person.id == app.account.owner) "You" else person.name, flow = person.flow), 62.dp)
                }
            }
            if (song != null) {
                val queue = r.entries
                val tracks = remember(song, queue) { listOf(song) + queue.map { it.song } }
                // Cut at the sides only: a raised card and the tilted ones behind it need the room above and below.
                val side = handSide()
                Box(Modifier.fillMaxWidth().clipToBounds().padding(top = side * .14f, bottom = side * .22f), contentAlignment = Alignment.Center) {
                    Hand("room:${room.id}:${song.ref}", song.art(480), song.art(480), tracks,
                        side, { 0f }, shadow = false) { picked ->
                        if (!r.controls) app.say("The host controls playback.")
                        else if (picked.ref == song.ref) app.player.toggle()
                        else queue.firstOrNull { it.song == picked || it.song.ref == picked.ref }?.let { r.play(it) }
                    }
                }
            }
            Title(song?.name ?: if (room.privateRoom && room.people < 2) "Waiting for your friend" else "Play something", Modifier.padding(start = 32.dp, end = 32.dp, top = 12.dp), Type.page.copy(textAlign = TextAlign.Center)); Say(if (room.privateRoom && room.people < 2) "They can open this room from LuvLink." else if (song != null) song.by else if (r.controls) "Any song you play goes to everyone here." else "The host picks the first song.", Type.meta.copy(textAlign = TextAlign.Center), Modifier.padding(start = 32.dp, end = 32.dp, top = 4.dp, bottom = 14.dp), 2) } }
    if (r.anchor?.song != null && r.controls) item("keys") { RoomKeys(app) }
    // Nobody else is here yet, so the code is what matters most.
    if (!room.privateRoom && r.people.size < 2) item("code") { CodeSlab(nav, r) }
    if (!room.speaker) item("remote") { Slab { Toggle("Remote only", if (r.quiet) "No sound from this phone" else "Turn on for no sound from this phone", r.quiet) { r.listenHere(!it) } } }
    item("next-head") {
        Line("Up next", if (r.entries.isEmpty()) "Nothing queued" else countOf(r.entries.size, "song"), toggleQueue,
            Modifier.semantics { stateDescription = if (queueOpen) "Open" else "Closed" }) {
            Icon(if (queueOpen) Glyph.down else Glyph.forward, 16.dp, Ink.faint, Modifier.padding(end = 14.dp))
        }
    }
    if (queueOpen) {
        if (r.entries.isEmpty()) item("next-none") { Say("Play or queue any song in the app and it goes to the room.", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 4.dp), 2) }
        itemsIndexed(r.entries, { _, e -> "e:${e.id}" }) { _, e -> SongRow(e.song, Modifier.animateItem(), under = "${e.song.by} · from ${e.by}", end = { val p = LocalApp.current.player; if (r.controls) IconKey(Glyph.close, "Remove ${e.song.name}", size = 16.dp, color = Ink.faint) { p.upcoming.getOrNull(r.entries.indexOf(e))?.let { p.remove(it.id) } } }) { if (r.controls) { toggleQueue(); r.play(e) } else app.say("The host controls playback.") } }
    }
    item("people-head") { Section(countOf(r.people.size, "person").replace("persons", "people")) }
    items(r.people, { "p:${it.id}" }) { p -> Someone(p, r, room.speaker, room.leader, r.hosting) }
    item("picks") { Picks(r) }
    r.picks?.let { all -> items(all, { "k:${it.song.ref}" }) { k -> val app = LocalApp.current; SongRow(k.song, under = "${k.song.by} · ${if (k.shared) "The room likes this" else if (k.mine) "Picked for you" else "Picked for someone here"}", end = { if (r.controls) IconKey(Glyph.plus, "Add ${k.song.name}") { app.player.addToQueue(listOf(k.song)) } }) { app.player.addToQueue(listOf(k.song)) } } }
    item("tools") { Line("Room settings", if (room.speaker) "One phone plays for everyone" else "Everyone hears it on their own phone", fold, Modifier.padding(horizontal = 12.dp, vertical = 8.dp).frost().semantics { stateDescription = if (tools) "Open" else "Closed" }) { Icon(if (tools) Glyph.down else Glyph.forward, 16.dp, Ink.faint, Modifier.padding(end = 14.dp)) } }
    if (tools) { if (!room.privateRoom && r.people.size > 1) item("code") { CodeSlab(nav, r) }
        if (r.hosting) item("how") { Choice("Sound", if (room.speaker) "One phone plays, everyone else is a remote" else "Everyone hears it on their own phone", listOf(false to "Everyone’s phone", true to "One speaker"), { it == room.speaker }) { if (it != room.speaker) r.speaker(it) } }
        if (!room.speaker && !r.quiet) item("late") { LateRow() } }
}

/** Back, play and next for the whole room. */
@Composable private fun RoomKeys(app: App) { val p = app.player
    Row(Modifier.fillMaxWidth().padding(bottom = 14.dp), Arrangement.spacedBy(20.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { IconKey(Glyph.back, "Back", size = 26.dp, fill = true) { p.back() }
        Box(Modifier.size(64.dp).semantics { contentDescription = if (p.playing) "Pause" else "Play" }.press(if (p.playing) "Pause" else "Play", CircleShape, give = .9f) { p.toggle() }.background(Ink.text), Alignment.Center) { Icon(if (p.playing) Glyph.pause else Glyph.play, 26.dp, Ink.ground, fill = !p.playing) }
        IconKey(Glyph.skip, "Next", size = 26.dp, fill = true) { p.next() } }
}

@OptIn(ExperimentalLayoutApi::class) @Composable private fun CodeSlab(nav: Nav, r: LinkRoom) = Column(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp).fillMaxWidth().frost().padding(18.dp), Arrangement.spacedBy(10.dp)) {
    Say("Invite code", Type.meta); Say(r.code ?: if (r.hosting) "No code. Nobody new can join." else "Ask the host for the code", if (r.code != null) type(30, FontWeight.Bold) else Type.row, lines = 2)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { if (r.code != null) Pill("Share", main = true, icon = Glyph.share) { invite(nav, r) }; if (r.hosting) { Pill("New code", enabled = !r.busy) { r.newCode() }; if (r.code != null) Pill("Stop invites", enabled = !r.busy) { r.closeDoor() } } }
}

@Composable private fun Someone(p: Person, r: LinkRoom, speaker: Boolean, leader: String, hosting: Boolean) {
    val app = LocalApp.current; val you = p.id == app.account.owner; val plays = speaker && p.id == leader
    val what = listOfNotNull(if (p.host) "Host" else null, when { plays -> "The speaker"; speaker || !p.listens || you && r.quiet -> "Remote"; else -> "Listening" }, if (p.id in r.present || you) null else "Away").joinToString(" · ")
    Line(if (you) "${p.name} (you)" else p.name, what, { if (hosting && speaker && !plays) r.makeSpeaker(p) }, name = if (hosting && speaker && !plays) "Make ${p.name} the speaker" else p.name, cover = { if (you) OwnFace(40.dp) else Initial(Pal(p.id, p.name, flow = p.flow), 40.dp) }) {
        if (hosting && !p.host) Chip("Can control", p.controls, Modifier.padding(end = 8.dp).semantics { contentDescription = "${p.name} can control the music" }) { r.allow(p, !p.controls) }
    }
}

@Composable private fun Picks(r: LinkRoom) {
    val app = LocalApp.current; DisposableEffect(r.room?.id) { val stop = r.watchPicks(); onDispose { stop() } }
    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().frost().padding(vertical = 8.dp)) {
        Section("Picks for this room", tight = true)
        Toggle("Use my taste here", if (app.settings.learning) "Helps choose songs for the room. Nobody sees your history." else "Turn suggestions on in settings first", r.me?.suggests == true, app.settings.learning && !r.busy) { r.suggest(it) }
        Pill("Find new picks", Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 6.dp), enabled = !r.busy) { r.freshPicks() }
        if (r.picks?.isEmpty() == true) Say("No picks yet. Everyone who turns this on makes them better.", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 4.dp), 2)
    }
}
