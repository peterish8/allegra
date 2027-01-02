package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import com.peterish8.luvlyrics.core.countOf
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
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.live.Refused
import com.peterish8.luvlyrics.share.Links
import com.peterish8.luvlyrics.social.Friends
import com.peterish8.luvlyrics.social.Pal
import com.peterish8.luvlyrics.social.cleanName
import com.peterish8.luvlyrics.social.nameProblem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** One change to friends, with one place for what went wrong. [then] runs only when it worked. */
fun App.friendly(then: () -> Unit = {}, what: suspend Friends.() -> Unit): kotlinx.coroutines.Job = scope.launch {
    try { if (withTimeoutOrNull(15_000) { friends.what(); true } == null) say("That didn’t get through. Try again.") else then() }
    catch (e: Refused) { say(if (e.code == null || e.code == "offline") "That didn’t get through. Try again." else e.message!!) }
}

/** Watches [paths] for as long as this is on screen. */
@Composable fun Needs(vararg paths: String) { val app = LocalApp.current; DisposableEffect(app.account.owner, paths.joinToString()) { val stop = app.friends.need(*paths); onDispose(stop) } }

/** A person: their picture, or a bead of glass with their letter in it, in the colours they chose. It stands still: only the listener's own moves. */
@Composable fun Initial(p: Pal, size: androidx.compose.ui.unit.Dp = Gap.cover) = if (p.picture != null) Cover(p.picture, size, round = true) else Box(Modifier.size(size).frost(size / 2), Alignment.Center) {
    tideOf(p.flow)?.let { FlowWash(it, Modifier.matchParentSize(), false); Box(Modifier.matchParentSize().rim(size / 2)) }; Say(p.displayName.take(1).uppercase(), if (size > Gap.cover) type((size.value * .4f).toInt(), FontWeight.SemiBold) else Type.rowOn) }

/** A person or a few, held together on one pane of glass. */
private fun Modifier.card() = padding(horizontal = 12.dp, vertical = 4.dp).frost()
/** One of [n] rows that share a pane: only the first and the last of them are round. */

@Composable fun FriendsPage(p: Place, key: String) {
    val app = LocalApp.current; val f = app.friends; val edges = LocalEdges.current; val signedIn = app.account.signedIn
    Needs(Friends.ME)
    val me = f.me
    if (signedIn && me?.name != null) Needs(Friends.LIST, Friends.MINE, Friends.THEIRS, Friends.HEARING)
    var view by rememberSaveable(key) { mutableStateOf(if (p.arg.isEmpty()) "Friends" else "Add friends") }
    var typed by rememberSaveable(key, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var found by remember { mutableStateOf<List<Pal>?>(null) }
    // Songs and notes run out without the server saying so.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }; LaunchedEffect(f.hearing, f.moments) { while (true) { now = System.currentTimeMillis(); delay(5_000) } }
    // Search answers a pause in typing, from three letters on.
    LaunchedEffect(typed.text) { val q = cleanName(typed.text); if (q.length < 3) { found = null; return@LaunchedEffect }; delay(450); app.friendly { found = find(q) } }
    LazyColumn(Modifier.fillMaxSize(), app.nav.list(key), PaddingValues(bottom = edges.bottom)) {
        item("head") { Head("Friends") }
        if (!app.online) item("offline") { Notice("You’re offline. Friends needs a connection.") }
        if (!signedIn) item("guest") { Empty("Your people", "Leave a friend the line you’re on, ask to join them, and play it together. You need an account so a friend knows it’s you.", "Sign in", lit = true) { app.signIn() } }
        else if (me == null) item("wait") { if (app.online) Waiting(3, "Getting your friends") }
        else if (me.name == null) item("name") { NameForm() }
        else {
            val c = f.circle; val asked = cleanName(p.arg)
            val all = f.inOrder(c.friends, now)
            item("navigation") {
                LazyRow(contentPadding = PaddingValues(horizontal = Gap.gutter, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("Friends", "Add friends", "Sharing")) { tab ->
                        Pill(tab, main = tab == view) { view = tab }
                    }
                }
            }
            if (view == "Friends") {
                val active = all.filter { f.songOf(it, now) != null || f.noteOf(it, now) != null }
                if (active.isNotEmpty()) item("faces") { FriendRecords(active, now) }
            }
            if (view != "Sharing") {
            if (asked.isNotEmpty() && asked != me.name && c.friends.none { it.name == asked } && c.sent.none { it.name == asked } && c.asks.none { it.name == asked }) item("arrived") { Invitation(Pal(asked, "@$asked"), "Their code brought you here. Send them a request.", "Connect", Modifier.padding(horizontal = 12.dp, vertical = 6.dp), { app.friendly({ app.say("Asked @$asked") }) { tell("friends:ask", "name" to asked) } }) }
            if (c.asks.isNotEmpty()) { item("asks-head") { Section("Asking to be friends") }
                items(c.asks, { "a:${it.name}" }) { x -> Invitation(x, "@${x.name} wants to be friends", "Accept", Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    { app.friendly { tell("friends:answer", "name" to x.name, "yes" to true) } }, "Not now", { app.friendly { tell("friends:answer", "name" to x.name, "yes" to false) } }) { app.nav.show(Sheet.PalMenu(x.name)) } } }
            }
            if (view == "Friends") {
            item("friends-head") { Section(if (all.isEmpty()) "Friends" else "Everyone") }
            if (all.isEmpty()) item("none") { Go("Add a friend", "Find them by name or nearby") { view = "Add friends" } }
            itemsIndexed(all, { _, x -> "f:${x.name}" }) { _, x -> FriendRow(x, now, Modifier.animateItem().card()) }
            moments(app)
            item("together-head") { Section("Listen together") }
            item("hub") { Box(Modifier.card()) { Go("LuvLink", "Open your rooms") { app.nav.push(Place(Kind.LuvLink)) } } }
            }
            if (view == "Add friends") {
            item("code-head") { Section("Your code") }
            item("code") { YourCode(me.name, me.displayName) }
            item("find-head") { Section("Find a friend") }
            item("near") { Box(Modifier.card()) { Go("Nearby", "Find a friend who is beside you") { app.nav.push(Place(Kind.Nearby)) } } }
            item("find") { Entry(typed, { typed = it }, "Their name") }
            found?.let { all -> if (all.isEmpty()) item("nobody") { Say("Nobody has a name that starts like that.", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 4.dp), 2) }
                items(all, { "s:${it.name}" }) { x -> val state = when { c.friends.any { it.name == x.name } -> "Friends"; c.sent.any { it.name == x.name } -> "Asked"; else -> null }
                    Line(x.displayName, "@${x.name}", {}, cover = { Initial(x) }) { if (state != null) Say(state, Type.meta, Modifier.padding(end = 12.dp)) else Pill("Ask") { app.friendly { tell("friends:ask", "name" to x.name) } } } } }
            if (c.sent.isNotEmpty()) { item("sent-head") { Section("You asked") }
                items(c.sent, { "w:${it.name}" }) { x -> Line(x.displayName, "@${x.name}", {}, cover = { Initial(x) }) { Pill("Take back") { app.friendly { tell("friends:remove", "name" to x.name) } } } } }
            }
            if (view == "Sharing") {
            item("show") { Group("Sharing") { Toggle("Friends can see what I’m listening to", "They see the song. They can ask to join either way", me.showListening) { on -> app.friendly { tell("friends:setShowListening", "on" to on) } } } }
            diary(app, key)
            if (c.blocked.isNotEmpty()) { item("blocked-head") { Section("Blocked") }
                items(c.blocked, { "b:${it.name}" }) { x -> Line(x.displayName, "@${x.name}", {}, cover = { Initial(x) }) { Pill("Unblock") { app.friendly { tell("friends:unblock", "name" to x.name) } } } } }
            }
        }
    }
}

/** A friend as a row: their face with what is new on it, and that in words. Their card grows out of the face. */
@Composable private fun FriendRow(p: Pal, now: Long, modifier: Modifier) { val app = LocalApp.current; val f = app.friends; val spot = remember { Spot() }; val song = f.songOf(p, now); val note = f.noteOf(p, now)
    val under = if (song != null) "Listening to ${song.name}" else if (note != null) note.moment.words ?: note.moment.line?.let { "“$it”" } ?: "Left you ${note.moment.song.name}" else "@${p.name}"
    Line(p.displayName, under, { app.nav.show(Sheet.Pal(p.name, spot.rect())) }, modifier, name = f.says(p, now), cover = { FriendFace(p, 52.dp, song, note, Modifier.spot(spot)) }) { if (song != null) Box(Modifier.padding(end = 14.dp)) { Bars(true) } else Pill("Room", Modifier.padding(end = 10.dp)) { app.nav.push(Place(Kind.LuvLink, "@${p.name}")) } }
}

/** Friends on Stream, as small round faces. A touch or a long press opens that friend right there, and nobody else. */
@Composable fun FriendRecords(pals: List<Pal>, now: Long) {
    val app = LocalApp.current; val f = app.friends; val calm = LocalMoves.current.calm
    val row = rememberLazyListState()
    // Whoever has something new moves to the front, where they are seen without a swipe.
    LaunchedEffect(pals.firstOrNull()?.name) { if (!row.isScrollInProgress) row.scrollToItem(0) }
    LazyRow(Modifier.fadeEnd(start = { row.canScrollBackward }) { row.canScrollForward }, row, PaddingValues(horizontal = Gap.gutter, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(pals, { it.name }) { p ->
            val said = f.says(p, now); val spot = remember { Spot() }; val open = { app.nav.show(Sheet.Pal(p.name, spot.rect())) }
            Column(Modifier.animateItem().width(68.dp).semantics(mergeDescendants = true) { contentDescription = said }.press(said, RoundedCornerShape(Bend.small), give = .94f, hold = open, holdName = "Open", run = open), Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                FriendFace(p, 58.dp, f.songOf(p, now), f.noteOf(p, now), Modifier.spot(spot))
                // A long name goes slowly round, so all of it is read.
                Say(p.displayName, Type.meta, if (calm) Modifier else Modifier.basicMarquee(iterations = Int.MAX_VALUE, repeatDelayMillis = 1_200, initialDelayMillis = 900))
            }
        }
    }
}

/** The first time: a name, and that they are old enough. */
@Composable fun NameForm() {
    val app = LocalApp.current; var typed by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }; var adult by rememberSaveable { mutableStateOf(false) }
    val wrong = nameProblem(typed.text)
    val claim = { if (wrong == null && adult) app.friendly { tell("friends:claim", "name" to cleanName(typed.text), "displayName" to app.account.name, "adult" to true) } }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        Title("Choose your name", Modifier.padding(horizontal = Gap.gutter), Type.page)
        Say("Friends find you by it. People who search for it also see your account’s name.", Type.meta, Modifier.padding(horizontal = Gap.gutter), 4)
        Entry(typed, { typed = it }, "Your name") { claim() }
        if (typed.text.isNotEmpty() && wrong != null) Say(wrong, Type.meta, Modifier.padding(horizontal = Gap.gutter).semantics { liveRegion = LiveRegionMode.Polite }, 3)
        Toggle("I am 16 or older", "Friends is only for people who are 16 or over", adult) { adult = it }
        Pill("Take this name", Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), true, wrong == null && adult) { claim() }
    }
}

@OptIn(ExperimentalLayoutApi::class) @Composable private fun YourCode(name: String, shown: String) { val app = LocalApp.current
    Column(Modifier.fillMaxWidth().card().padding(16.dp), Arrangement.spacedBy(12.dp)) {
        QrCode(Links.friend(name), "QR code for @$name. Any camera can scan it to add you.", Modifier.align(Alignment.CenterHorizontally).widthIn(max = 240.dp))
        Say("Scan it with any camera to add me", Type.meta.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), Modifier.fillMaxWidth(), 2)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { OwnFace(40.dp)
            Column(Modifier.weight(1f)) { Say("@$name", type(24, androidx.compose.ui.text.font.FontWeight.Bold, line = 30f), lines = 2); Say("Your name. Share it to be found", Type.meta, lines = 2) } }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill("Share", main = true, icon = Glyph.share) { app.nav.show(Sheet.Share(shown, "Be my friend on LuvLyrics, I’m @$name", Links.friend(name))) }
            Pill("Copy", icon = Glyph.link) { app.share.copy(Links.friend(name)) } }
    }
}

/** What can be done about one person: end it, block them, or report them or what they left. */
@Composable fun PalSheet(name: String, moment: String?) { val app = LocalApp.current; val f = app.friends
    Column {
        Title("@$name", Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp))
        if (f.circle.friends.any { it.name == name }) Act(Glyph.close, "Remove friend", "You can ask again later") { app.friendly { tell("friends:remove", "name" to name) } }
        Act(Glyph.close, "Block", "They can’t find you or ask you anything", danger = true) { app.friendly({ app.say("Blocked @$name") }) { tell("friends:block", "name" to name) } }
        for ((reason, words) in listOf("abuse" to "Abuse or harassment", "illegal" to "Something illegal", "copyright" to "Copyright", "other" to "Something else"))
            Act(Glyph.more, "Report: $words", if (moment == null) "" else "About this moment", danger = true) { app.friendly({ app.say("Reported. Thank you.") }) {
                if (moment != null) tell("moments:report", "id" to moment, "reason" to reason) else tell("friends:report", "name" to name, "reason" to reason) } }
    }
}
