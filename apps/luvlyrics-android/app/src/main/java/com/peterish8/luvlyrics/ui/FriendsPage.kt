package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Row
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.graphicsLayer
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
import androidx.compose.foundation.shape.CircleShape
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

/** A person: their picture, or a bead of clear glass with their letter in it. */
@Composable fun Initial(p: Pal, size: androidx.compose.ui.unit.Dp = Gap.cover) = if (p.picture != null) Cover(p.picture, size, round = true) else Box(Modifier.size(size).frost(size / 2), Alignment.Center) { Say(p.displayName.take(1).uppercase(), Type.rowOn) }

/** A person or a few, held together on one pane of glass. */
private fun Modifier.card() = padding(horizontal = 12.dp, vertical = 4.dp).frost()

@Composable fun FriendsPage(p: Place, key: String) {
    val app = LocalApp.current; val f = app.friends; val edges = LocalEdges.current; val signedIn = app.account.signedIn
    Needs(Friends.ME)
    val me = f.me
    if (signedIn && me?.name != null) Needs(Friends.LIST, Friends.MINE, Friends.THEIRS, Friends.HEARING)
    var typed by rememberSaveable(key, stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
    var found by remember { mutableStateOf<List<Pal>?>(null) }
    // Search answers a pause in typing, from three letters on.
    LaunchedEffect(typed.text) { val q = cleanName(typed.text); if (q.length < 3) { found = null; return@LaunchedEffect }; delay(450); app.friendly { found = find(q) } }
    LazyColumn(Modifier.fillMaxSize(), app.nav.list(key), PaddingValues(bottom = edges.bottom)) {
        item("head") { Head("Friends") }
        if (!app.online) item("offline") { Notice("You’re offline. Friends needs a connection.") }
        if (!signedIn) item("guest") { Empty("Your people", "Leave a friend the line you’re on, knock when they’re listening, and play it together. You need an account so a friend knows it’s you.", "Sign in", lit = true) { app.signIn() } }
        else if (me == null) item("wait") { if (app.online) Waiting(3, "Getting your friends") }
        else if (me.name == null) item("name") { NameForm() }
        else {
            val c = f.circle; val asked = cleanName(p.arg)
            item("code") { YourCode(me.name, me.displayName) }
            if (asked.isNotEmpty() && asked != me.name && c.friends.none { it.name == asked }) item("arrived") { Line("@$asked", "Somebody shared this name with you", {}, cover = { Initial(Pal(asked, asked)) }) { Pill("Ask", main = true) { app.friendly({ app.say("Asked @$asked") }) { tell("friends:ask", "name" to asked) } } } }
            if (c.asks.isNotEmpty()) { item("asks-head") { Section("Asking to be friends") }
                items(c.asks, { "a:${it.name}" }) { x -> Line(x.displayName, "@${x.name}", { app.nav.show(Sheet.PalMenu(x.name)) }, Modifier.card(), cover = { Initial(x) }) {
                    IconKey(Glyph.tick, "Accept ${x.displayName}") { app.friendly { tell("friends:answer", "name" to x.name, "yes" to true) } }
                    IconKey(Glyph.close, "Not now, ${x.displayName}", color = Ink.soft) { app.friendly { tell("friends:answer", "name" to x.name, "yes" to false) } } } } }
            moments(app)
            // Who is listening comes first, each on a card in their own colour with the one thing to do: knock.
            val live = c.friends.mapNotNull { x -> f.hearing.firstOrNull { it.from.name == x.name && it.until > System.currentTimeMillis() }?.let { x to it.song } }
            if (live.isNotEmpty()) { item("live-head") { Section("Listening now") }
                items(live, { "l:${it.first.name}" }) { (x, song) -> Line(x.displayName, song.name, { app.nav.show(Sheet.PalMenu(x.name)) }, Modifier.card(), cover = { Cover(song.art(150), Gap.cover, round = true) }) {
                    Pill("Knock", Modifier.padding(end = 8.dp), main = true) { app.friendly { knock(x) } } } } }
            val rest = c.friends.filter { x -> live.none { it.first.name == x.name } }
            if (rest.isNotEmpty() || c.friends.isEmpty()) item("friends-head") { Section("Friends") }
            if (c.friends.isEmpty()) item("none") { Say("Find a friend below, or share your name.", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 4.dp), 3) }
            items(rest, { "f:${it.name}" }) { x -> Line(x.displayName, "@${x.name}", { app.nav.show(Sheet.PalMenu(x.name)) }, Modifier.card(), cover = { Initial(x) }) {
                IconKey(Glyph.more, "More for ${x.displayName}", color = Ink.soft) { app.nav.show(Sheet.PalMenu(x.name)) } } }
            item("near") { Box(Modifier.card()) { Go("Nearby", "Find a friend who is beside you") { app.nav.push(Place(Kind.Nearby)) } } }
            item("find-head") { Section("Find a friend") }
            item("find") { Entry(typed, { typed = it }, "Their name") }
            found?.let { all -> if (all.isEmpty()) item("nobody") { Say("Nobody has a name that starts like that.", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 4.dp), 2) }
                items(all, { "s:${it.name}" }) { x -> val state = when { c.friends.any { it.name == x.name } -> "Friends"; c.sent.any { it.name == x.name } -> "Asked"; else -> null }
                    Line(x.displayName, "@${x.name}", {}, cover = { Initial(x) }) { if (state != null) Say(state, Type.meta, Modifier.padding(end = 12.dp)) else Pill("Ask") { app.friendly { tell("friends:ask", "name" to x.name) } } } } }
            if (c.sent.isNotEmpty()) { item("sent-head") { Section("You asked") }
                items(c.sent, { "w:${it.name}" }) { x -> Line(x.displayName, "@${x.name}", {}, cover = { Initial(x) }) { Pill("Take back") { app.friendly { tell("friends:remove", "name" to x.name) } } } } }
            item("show") { Group("Sharing") { Toggle("Friends can see what I’m listening to", "While it’s on, they can see the song and knock", me.showListening) { on -> app.friendly { tell("friends:setShowListening", "on" to on) } } } }
            diary(app, key)
            if (c.blocked.isNotEmpty()) { item("blocked-head") { Section("Blocked") }
                items(c.blocked, { "b:${it.name}" }) { x -> Line(x.displayName, "@${x.name}", {}, cover = { Initial(x) }) { Pill("Unblock") { app.friendly { tell("friends:unblock", "name" to x.name) } } } } }
        }
    }
}

/**
 * Friends on Stream, as small round records. One that is listening turns slowly, and a touch knocks. With less motion it
 * carries a ring instead. A row that is scrolled away is not composed, so nothing turns off screen.
 */
@Composable fun FriendRecords(pals: List<Pal>, live: Set<String>) {
    val app = LocalApp.current; val f = app.friends; val calm = LocalMoves.current.calm
    val row = rememberLazyListState()
    // Whoever starts listening moves to the front, where they are seen without a swipe.
    LaunchedEffect(live, pals.firstOrNull()?.name) { if (!row.isScrollInProgress) row.scrollToItem(0) }
    LazyRow(Modifier.fadeEnd(start = { row.canScrollBackward }) { row.canScrollForward }, row, PaddingValues(horizontal = Gap.gutter, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(pals, { it.name }) { p ->
            val on = if (p.name in live) f.hearing.firstOrNull { it.from.name == p.name } else null
            val turn = remember { Animatable(0f) }
            OnShow(on != null, calm, app.inFront) { if (on != null && !calm && app.inFront) turn.animateTo(turn.value + 360f, infiniteRepeatable(tween(9_000, easing = LinearEasing))) }
            val said = if (on != null) "${p.displayName} is listening to ${on.song.name}. Knock" else p.displayName
            Column(Modifier.width(68.dp).semantics(mergeDescendants = true) { contentDescription = said }.press(said, RoundedCornerShape(Bend.small), give = .94f) { if (on != null) app.friendly { knock(p) } else app.nav.push(Place(Kind.Friends)) }, Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                Box(Modifier.size(56.dp).graphicsLayer { rotationZ = if (on != null) turn.value % 360f else 0f }.then(if (on != null) Modifier.border(1.5.dp, LocalLight.current.main, CircleShape) else Modifier).padding(3.dp)) {
                    if (on != null) Cover(on.song.art(150), 50.dp, round = true) else Initial(p, 50.dp) }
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
        Act(Glyph.close, "Block", "They can’t find you, ask you or knock", danger = true) { app.friendly({ app.say("Blocked @$name") }) { tell("friends:block", "name" to name) } }
        for ((reason, words) in listOf("abuse" to "Abuse or harassment", "illegal" to "Something illegal", "copyright" to "Copyright", "other" to "Something else"))
            Act(Glyph.more, "Report: $words", if (moment == null) "" else "About this moment", danger = true) { app.friendly({ app.say("Reported. Thank you.") }) {
                if (moment != null) tell("moments:report", "id" to moment, "reason" to reason) else tell("friends:report", "name" to name, "reason" to reason) } }
    }
}
