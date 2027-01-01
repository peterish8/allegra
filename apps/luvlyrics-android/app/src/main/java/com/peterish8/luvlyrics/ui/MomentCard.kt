package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.social.Friends
import com.peterish8.luvlyrics.social.Left
import com.peterish8.luvlyrics.social.Reply
import com.peterish8.luvlyrics.social.STICKERS
import com.peterish8.luvlyrics.social.Theirs

/** A friend's moments on the Friends page, and the listener's own. */
fun LazyListScope.moments(app: App) {
    val f = app.friends; val now = System.currentTimeMillis()
    val live = f.moments.filter { it.moment.endsAt > now }
    if (live.isNotEmpty()) { item("moments-head") { Section("Moments") }
        items(live, { "m:${it.moment.id}" }) { x -> MomentCard(x, { openMoment(app, x) }) { app.nav.show(Sheet.PalMenu(x.from.name, x.moment.id)) } } }
    f.mine?.takeIf { it.moment.endsAt > now }?.let { mine -> item("mine-head") { Section("Your moment") }
        item("mine") { LeftCard(mine, { app.player.play(mine.moment.song, "Your moment"); app.player.seek(mine.moment.startSec.toFloat()); app.nav.deck(Deck.Lyrics) }, { s -> app.player.play(s, "Sent back"); app.nav.deck(Deck.Player) }) { app.friendly { tell("moments:remove", "id" to mine.moment.id) } } } }
}

/** The song from that second, with the line lit by the words page itself. */
fun openMoment(app: App, x: Theirs) { app.friends.opened = x; app.player.play(x.moment.song, "A moment from ${x.from.displayName}"); app.player.seek(x.moment.startSec.toFloat()); app.nav.deck(Deck.Lyrics) }

@Composable fun MomentCard(x: Theirs, play: () -> Unit, more: () -> Unit) {
    Column(Modifier.padding(horizontal = Gap.gutter, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(Bend.card)).background(Ink.card).rim(Bend.card).padding(14.dp), Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(x.moment.song.art(150), Gap.cover)
            Column(Modifier.weight(1f)) { Say(x.from.displayName, Type.rowOn, lines = 2); Say("${x.moment.song.name} · ${x.moment.song.by}", Type.meta, lines = 2) }
            IconKey(Glyph.more, "More about ${x.from.displayName}’s moment", color = Ink.soft, onClick = more)
        }
        x.moment.line?.let { Say(it, Type.row, lines = 4) }
        x.moment.words?.let { Say(it, Type.meta, lines = 3) }
        Pill(if (x.mine == null) "Play from that line" else "Play again", icon = Glyph.play, onClick = play)
    }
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
    else Say("${r.emoji.orEmpty()}  ${r.from.displayName}", Type.row, lines = 2)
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
@OptIn(ExperimentalLayoutApi::class) @Composable fun ReplyCard(x: Theirs, send: (String) -> Unit, song: () -> Unit, close: () -> Unit, modifier: Modifier = Modifier) {
    Column(modifier.padding(12.dp).fillMaxWidth().clip(RoundedCornerShape(Bend.sheet)).background(Ink.raised).rim(Bend.sheet).padding(12.dp), Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { Say("From ${x.from.displayName}", Type.rowOn, lines = 2); (x.moment.words ?: x.moment.line)?.let { Say(it, Type.meta, lines = 3) } }; IconKey(Glyph.close, "Close", color = Ink.soft, onClick = close) }
        FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { for ((emoji, name) in STICKERS) Box(Modifier.size(52.dp).semantics { contentDescription = name; if (x.mine == emoji) stateDescription = "Sent" }.press(if (x.mine == emoji) "$name, sent" else name, CircleShape, give = .86f) { send(emoji) }.background(if (x.mine == emoji) Ink.pressed else Ink.control), Alignment.Center) { Say(emoji, type(24)) } }
        Pill("Send a song back", icon = Glyph.share, onClick = song)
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
