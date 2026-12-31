package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.ui.draw.clip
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
fun App.friendly(then: () -> Unit = {}, what: suspend Friends.() -> Unit) { scope.launch {
    try { if (withTimeoutOrNull(15_000) { friends.what(); true } == null) say("That didn’t get through. Try again.") else then() }
    catch (e: Refused) { say(if (e.code == null || e.code == "offline") "That didn’t get through. Try again." else e.message!!) }
} }

/** Watches [paths] for as long as this is on screen. */
@Composable fun Needs(vararg paths: String) { val app = LocalApp.current; DisposableEffect(app.account.owner, paths.joinToString()) { val stop = app.friends.need(*paths); onDispose(stop) } }

@Composable fun Initial(p: Pal, size: androidx.compose.ui.unit.Dp = Gap.cover) = Box(Modifier.size(size).clip(CircleShape).background(Ink.control), Alignment.Center) { Say(p.displayName.take(1).uppercase(), Type.rowOn) }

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
                items(c.asks, { "a:${it.name}" }) { x -> Line(x.displayName, "@${x.name}", { app.nav.show(Sheet.PalMenu(x.name)) }, cover = { Initial(x) }) {
                    IconKey(Glyph.tick, "Accept ${x.displayName}") { app.friendly { tell("friends:answer", "name" to x.name, "yes" to true) } }
                    IconKey(Glyph.close, "Not now, ${x.displayName}", color = Ink.soft) { app.friendly { tell("friends:answer", "name" to x.name, "yes" to false) } } } } }
            moments(app)
            item("friends-head") { Section("Friends") }
            if (c.friends.isEmpty()) item("none") { Say("Nobody yet. Find a friend by their name, or send them yours.", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 4.dp), 3) }
            items(c.friends, { "f:${it.name}" }) { x -> val on = f.hearing.firstOrNull { it.from.name == x.name && it.until > System.currentTimeMillis() }
                Line(x.displayName, on?.let { "Listening to ${it.song.name}" } ?: "@${x.name}", { app.nav.show(Sheet.PalMenu(x.name)) }, cover = { Initial(x) }) {
                    if (on != null) Pill("Knock") { app.friendly { knock(x) } }
                    IconKey(Glyph.more, "More for ${x.displayName}", color = Ink.soft) { app.nav.show(Sheet.PalMenu(x.name)) } } }
            item("near") { Go("Nearby", "Find a friend who is beside you") { app.nav.push(Place(Kind.Nearby)) } }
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
@Composable fun FriendRecords(pals: List<Pal>) {
    val app = LocalApp.current; val f = app.friends; val calm = LocalMoves.current.calm
    LazyRow(contentPadding = PaddingValues(horizontal = Gap.gutter, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(pals, { it.name }) { p ->
            val on = f.hearing.firstOrNull { it.from.name == p.name && it.until > System.currentTimeMillis() }
            val turn = remember { Animatable(0f) }
            LaunchedEffect(on != null, calm, app.inFront) { if (on != null && !calm && app.inFront) turn.animateTo(turn.value + 360f, infiniteRepeatable(tween(9_000, easing = LinearEasing))) }
            val said = if (on != null) "${p.displayName} is listening to ${on.song.name}. Knock" else p.displayName
            Column(Modifier.widthIn(min = 64.dp, max = 88.dp).semantics(mergeDescendants = true) { contentDescription = said }.press(said, RoundedCornerShape(Bend.small), give = .94f) { if (on != null) app.friendly { knock(p) } else app.nav.push(Place(Kind.Friends)) }, Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                Box(Modifier.size(56.dp).graphicsLayer { rotationZ = turn.value % 360f }.then(if (on != null) Modifier.border(1.5.dp, Ink.soft, CircleShape) else Modifier).padding(3.dp)) {
                    if (on != null) Cover(on.song.art(150), 50.dp, round = true) else Initial(p, 50.dp) }
                Say(p.displayName, Type.meta)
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
    Column(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
        Say("Your name", Type.meta); Say("@$name", type(30, androidx.compose.ui.text.font.FontWeight.Bold), lines = 2)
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
