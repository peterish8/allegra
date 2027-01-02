package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.social.Friends
import com.peterish8.luvlyrics.social.Left
import com.peterish8.luvlyrics.social.Reply
import com.peterish8.luvlyrics.social.Theirs
import kotlinx.coroutines.launch

/** The listener's own moment on the Friends page. A friend's stands on their face and opens in their card, see PalHost. */
fun LazyListScope.moments(app: App) {
    val f = app.friends; val now = System.currentTimeMillis()
    f.mine?.takeIf { it.moment.endsAt > now }?.let { mine -> item("mine-head") { Section("Your moment") }
        item("mine") { LeftCard(mine, { app.player.play(mine.moment.song, "Your moment"); app.player.seek(mine.moment.startSec.toFloat()); app.nav.deck(Deck.Lyrics) }, { s -> app.player.play(s, "Sent back"); app.nav.deck(Deck.Player) }) { app.friendly { tell("moments:remove", "id" to mine.moment.id) } } } }
}

/** One of the listener's own moments, with what friends answered. */
@Composable private fun LeftCard(x: Left, play: () -> Unit, song: (Song) -> Unit, delete: () -> Unit) {
    Column(Modifier.padding(horizontal = Gap.gutter, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(Bend.card)).background(Ink.card).rim(Bend.card).padding(14.dp), Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(x.moment.song.art(150), Gap.cover)
            Column(Modifier.weight(1f)) { Say(x.moment.song.name, Type.rowOn, lines = 2); x.moment.line?.let { Say(it, Type.meta, lines = 2) } }
            IconKey(Glyph.play, "Play ${x.moment.song.name} from that line", onClick = play)
            IconKey(Glyph.trash, "Delete this moment", color = Ink.soft, onClick = delete)
        }
        x.moment.words?.let { Say(it, Type.meta, lines = 3) }
        for (r in x.replies) ReplyRow(r, song)
    }
}

@Composable private fun ReplyRow(r: Reply, song: (Song) -> Unit) {
    if (r.song != null) Line(r.song.name, "Sent back by ${r.from.displayName}", { song(r.song) }, cover = { Cover(r.song.art(150), Gap.cover) })
    else Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) { Initial(r.from, 32.dp); Say(r.from.displayName, Type.row, Modifier.weight(1f), 2); Say(r.emoji.orEmpty(), type(20)) }
}

/** Ten past moments at a time. Only the listener sees these. */
fun LazyListScope.diary(app: App, key: String) = item("diary") { Diary(app, key) }

@Composable private fun Diary(app: App, key: String) {
    var open by remember(key) { mutableStateOf(false) }
    if (!open) return Go("Your diary", "Moments you left before. Only you see them") { open = true }
    val pages = remember { mutableStateMapOf<Long, Pair<List<Left>, Boolean>>() }; val asked = remember { mutableStateListOf(Long.MAX_VALUE) }
    for (before in asked) DisposableEffect(before, app.account.owner) { val stop = app.friends.diary(before.takeIf { it != Long.MAX_VALUE }) { items, more -> pages[before] = items to more }; onDispose(stop) }
    Column {
        Section("Your diary")
        val all = asked.flatMap { pages[it]?.first.orEmpty() }
        if (pages.isNotEmpty() && all.isEmpty()) Say("Nothing here yet.", Type.meta, Modifier.padding(horizontal = Gap.gutter))
        for (x in all) LeftCard(x, { app.player.play(x.moment.song, "Your diary"); app.player.seek(x.moment.startSec.toFloat()); app.nav.deck(Deck.Lyrics) }, { s -> app.player.play(s, "Sent back"); app.nav.deck(Deck.Player) }) { app.friendly { tell("moments:remove", "id" to x.moment.id) } }
        if (pages[asked.last()]?.second == true) Pill("Older", Modifier.padding(horizontal = Gap.gutter)) { all.lastOrNull()?.let { asked.add(it.moment.createdAt) } }
    }
}

/** Keeping one line for friends to find. */
@Composable fun LeaveSheet(song: Song, second: Float, line: String?) {
    val app = LocalApp.current; var words by remember { mutableStateOf(TextFieldValue()) }
    Needs(Friends.ME)
    val named = app.friends.me?.name != null
    val leave = { if (named) app.friendly({ app.nav.show(null); app.say("Left for your friends for a day") }) { leave(song, second, line, words.text) } }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        Row(Modifier.padding(horizontal = Gap.gutter), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Cover(song.art(150), Gap.cover); Column(Modifier.weight(1f)) { Say(song.name, Type.rowOn, lines = 2); Say(song.by, Type.meta) } }
        line?.let { Say(it, Type.section, Modifier.padding(horizontal = Gap.gutter), 4) }
        if (!named) { Say("Choose your name first.", Type.meta, Modifier.padding(horizontal = Gap.gutter), 2); Pill("Open Friends", Modifier.padding(Gap.gutter), true) { app.nav.push(Place(Kind.Friends)) } }
        else {
            Entry(words, { words = if (it.text.length <= 60) it else words }, "A few words, if you like") { leave() }
            Pill("Leave", Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), true) { leave() }
        }
    }
}

/** What can be said back, while the friend's song is the one on. */
@Composable fun ReplyCard(x: Theirs, send: (String) -> Unit, song: () -> Unit, close: () -> Unit, modifier: Modifier = Modifier) { val calm = LocalMoves.current.calm; val run = rememberCoroutineScope(); val toss = remember { Toss() }; val home = remember { arrayOf(Offset.Zero) }
    Box(modifier.padding(12.dp).onGloballyPositioned { home[0] = it.positionInRoot() }) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Bend.sheet)).background(Ink.raised).rim(Bend.sheet).padding(14.dp), Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) { Box(Modifier.graphicsLayer { val s = 1 + .16f * kotlin.math.sin(kotlin.math.PI.toFloat() * toss.ring.value); scaleX = s; scaleY = s }) { Initial(x.from) }
                Column(Modifier.weight(1f)) { Say("From ${x.from.displayName}", Type.rowOn, lines = 2); (x.moment.words ?: x.moment.line)?.let { Say(it, Type.meta, lines = 3) } }; IconKey(Glyph.close, "Close", color = Ink.soft, onClick = close) }
            Stickers(x.mine) { emoji, at -> run.launch { toss.send(emoji, at, calm) }; send(emoji) }
            Pill("Send a song back", Modifier.fillMaxWidth(), icon = Glyph.share, onClick = song)
        }
        val face = with(LocalDensity.current) { (14.dp + Gap.cover / 2).toPx() }
        toss.Flying({ home[0] }, Offset(face, face))
    }
}

/** Songs this phone already knows, to answer a moment with. */
@Composable fun SongBackSheet(id: String) {
    val app = LocalApp.current
    val songs = remember { (listOfNotNull(app.player.song) + app.library.recent + app.library.liked.orEmpty()).filter { !it.onPhone && it.ref != app.friends.opened?.moment?.song?.ref }.distinctBy { it.ref }.take(30) }
    Column {
        Title("Send a song back", Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp))
        if (songs.isEmpty()) Say("Play or like a song first, then it shows here.", Type.meta, Modifier.padding(Gap.gutter), 3)
        for (s in songs) Line(s.name, s.by, { app.friendly({ app.nav.show(null); app.say("Sent") }) { tell("moments:react", "id" to id, "song" to s.snapshot()) } }, cover = { Cover(s.art(150), Gap.cover) })
    }
}
