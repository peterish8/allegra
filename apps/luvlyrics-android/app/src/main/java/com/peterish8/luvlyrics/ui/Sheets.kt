package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.clock
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.data.Download
import com.peterish8.luvlyrics.play.PlayService
import com.peterish8.luvlyrics.play.Repeat
import kotlinx.coroutines.launch

@Composable internal fun Body(s: Sheet) { when (s) {
    is Sheet.SongMenu -> SongMenu(s); is Sheet.ListMenu -> ListMenu(s); is Sheet.SaveTo -> SaveTo(s.songs); is Sheet.NewPlaylist -> NewPlaylist(s.then); is Sheet.PlaylistMenu -> PlaylistMenu(s.id); is Sheet.RenamePlaylist -> Rename(s.id, s.name)
    is Sheet.EditSong -> EditSong(s.song); is Sheet.Details -> Details(s.song); is Sheet.Ask -> Ask(s); Sheet.Sleep -> Sleep(); Sheet.Tempo -> Tempo()
    is Sheet.AddSongs -> AddSongs(s.id); is Sheet.SortBy -> SortBy(s); is Sheet.CoverPick -> CoverPick(s.song); is Sheet.Versions -> Versions(s.song); is Sheet.DeleteSong -> DeleteSong(s.song); is Sheet.ListRow -> ListRow(s.index); Sheet.ListSave -> ListSave()
    Sheet.LibraryMore -> LibraryMore(); Sheet.Both -> BothSheet()
    else -> MoreSheets(s)
} }

/** The Library's other places, under the three dots: downloads, this phone's files and hidden songs. */
@Composable private fun LibraryMore() { val app = LocalApp.current; val lib = app.library
    Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        SheetTitle("Library")
        Act(Glyph.download, "Downloads", if (lib.downloaded.isEmpty()) "Songs saved on this phone for offline" else countOf(lib.downloaded.size, "song") + " on this phone") { app.nav.push(Place(Kind.Downloads)) }
        Act(Glyph.phone, "On this phone", "Your music files") { app.nav.push(Place(Kind.Phone)) }
        if (lib.hidden.isNotEmpty()) Act(Glyph.hide, "Hidden songs", countOf(lib.hidden.size, "song")) { app.nav.push(Place(Kind.Hidden)) }
    } }

/** One thing to do. */
@Composable fun Act(icon: Path, text: String, under: String = "", danger: Boolean = false, on: Boolean = false, close: Boolean = true, modifier: Modifier = Modifier, run: () -> Unit) { val nav = LocalApp.current.nav; val c = if (danger) Ink.danger else Ink.text
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp).press(text, give = .985f) { if (close) nav.show(null); run() }.padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { Icon(icon, 21.dp, c, fill = on); Column(Modifier.weight(1f)) { Say(text, Type.row.copy(color = c)); if (under.isNotEmpty()) Say(under, Type.meta, lines = 2) }; if (on && icon !== Glyph.heart && icon !== Glyph.tick) Icon(Glyph.tick, 18.dp) } }
@Composable fun SheetTitle(text: String, under: String = "") = Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { Title(text); if (under.isNotEmpty()) Say(under, Type.meta, Modifier.padding(top = 2.dp), 4) }

/** A field in a sheet. It takes the keyboard when the sheet opens. */
@Composable fun Entry(value: TextFieldValue, onValue: (TextFieldValue) -> Unit, hint: String, focus: Boolean = false, lines: Int = 1, label: Boolean = false, done: () -> Unit = {}) { val ask = remember { FocusRequester() }; if (focus) LaunchedEffect(Unit) { ask.requestFocus() }
    // Filled fields need their name in sight: without it nobody knows which is which.
    if (label) Say(hint, type(12, color = Ink.soft), Modifier.padding(start = 38.dp, top = 6.dp).clearAndSetSemantics { })
    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = if (label) 2.dp else 6.dp, bottom = 6.dp).clip(if (lines == 1) CircleShape else RoundedCornerShape(Bend.card)).background(Ink.control).padding(horizontal = 18.dp, vertical = 14.dp)) { if (value.text.isEmpty()) Say(hint, type(16, color = Ink.faint))
        BasicTextField(value, onValue, Modifier.fillMaxWidth().focusRequester(ask).semantics { contentDescription = hint }, textStyle = type(16), singleLine = lines == 1, maxLines = lines, cursorBrush = SolidColor(Ink.text), keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = if (lines == 1) ImeAction.Done else ImeAction.Default), keyboardActions = KeyboardActions(onDone = { done() })) } }
fun filled(text: String) = TextFieldValue(text, TextRange(text.length))

/** Out of one playlist. The song stays everywhere else, and the note offers to put it back. */
fun takeOut(app: com.peterish8.luvlyrics.App, playlist: String, s: Song) { val back = app.library.takeFrom(playlist, s); app.say("Removed ${s.name}", back) }

/** Everything about one song. It opens with what the app knows of it, then the five things people do most, one touch each. */
@Composable private fun SongMenu(m: Sheet.SongMenu) {
    val s = m.song; val playlist = m.playlist; val app = LocalApp.current; val p = app.player; val place = p.queue.indexOfFirst { it.id == m.place }; val nav = app.nav; val lib = app.library; val liked = lib.isLiked(s); val here = s.ref in lib.files; val saved = lib.songs.orEmpty().any { it.ref == s.ref }; val pic = remember { Spot() }
    val times by androidx.compose.runtime.produceState(0, s.ref, lib.owner) { value = lib.timesPlayed(s) }; val inside by remember(s.ref) { lib.holding(s) }.collectAsState(emptyList())
    val lists = inside.filter { it != playlist }.mapNotNull { id -> lib.playlists.orEmpty().firstOrNull { it.id == id }?.name }
    val known = listOfNotNull(if (times > 1) "You played this $times times" else if (times == 1) "You played this once" else null, if (lists.isEmpty()) null else "In ${lists.first()}" + if (lists.size > 1) " and ${countOf(lists.size - 1, "more playlist")}" else "").joinToString(" · ")
    Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 10.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { Cover(s.art(500), 72.dp, Modifier.spot(pic), 16.dp, first = s.art(150)); Column(Modifier.weight(1f)) { Title(s.name); Say(s.by, Type.meta, Modifier.padding(top = 2.dp)); if (known.isNotEmpty()) Say(known, type(13, color = Ink.text), Modifier.padding(top = 4.dp), 2) } }
    val coming = if (s.onPhone) null else app.downloads.of(s); val quick = listOfNotNull(
        Quick(if (liked) Ion.heart else Ion.heartLine, if (liked) "Liked" else "Like", if (liked) "Remove from Liked songs" else "Add to Liked songs", liked) { spot -> val undo = lib.toggleLike(s); if (!liked) Flight.light(spot); nav.show(null); app.say(if (liked) "Removed from Liked songs" else "Added to Liked songs", undo) },
        Quick(Glyph.plus, "Playlist", "Add to playlist") { nav.show(Sheet.SaveTo(listOf(s))) },
        Quick(Glyph.skip, "Play next", "Play next") { spot -> nav.show(null); if (place > p.index) p.move(p.queue[place].id, p.index + 1) else p.playNext(listOf(s)); Flight.light(spot); app.say("${s.name} plays next") },
        Quick(Glyph.queue, "Queue", "Add to queue") { spot -> nav.show(null); app.player.addToQueue(listOf(s)); Flight.light(spot); app.say("${s.name} is in the queue") },
        if (s.onPhone) null else if (here) Quick(Glyph.tick, "Downloaded", "Remove download", true) { nav.show(null); app.say("Removed the download", app.downloads.remove(s)) } else if (coming == null) Quick(Glyph.download, "Download", "Download") { nav.show(null); app.downloads.add(listOf(s)); app.say(if (app.online) "Downloading ${s.name}" else "Downloads when you’re back online") }
        else if (coming.state == Download.State.Running || coming.state == Download.State.Queued) Quick(Glyph.pause, if (coming.state == Download.State.Running) "${(coming.progress * 100).toInt()}%" else "In line", "Pause the download") { app.downloads.pause(s.ref) } else Quick(if (coming.state == Download.State.Paused) Glyph.download else Glyph.repeat, if (coming.state == Download.State.Paused) "Resume" else "Try again", if (coming.state == Download.State.Paused) "Resume the download" else "Try the download again") { app.downloads.retry(s.ref) })
    val scroll = rememberScrollState()
    Column(Modifier.veiled { scroll.value.toFloat() }.verticalScroll(scroll)) {
        QuickRow(quick)
        if (playlist != null) Act(Glyph.trash, "Remove from this playlist", lib.playlists.orEmpty().firstOrNull { it.id == playlist }?.name.orEmpty(), true) { takeOut(app, playlist, s) }
        if (m.place != null && place >= 0 && place != p.index) Act(Glyph.trash, "Remove from up next", danger = true) { val x = p.queue[place]; if (x.auto) app.autoplay.drop(s); p.remove(x.id)?.let { app.say("Removed ${s.name}", it) } }
        if (m.recent) Act(Glyph.trash, "Remove from recently played", "Its plays leave your listening stats too", true) { app.say("Removed ${s.name}", lib.forgetPlays(s)) }
        if (coming != null) Act(Glyph.close, "Cancel the download", coming.error.orEmpty()) { app.downloads.cancel(s.ref) }
        if (!s.onPhone) Act(Glyph.radio, "Go to radio", "Songs that go with this one") { app.autoplay.from(s) }
        if (!s.onPhone && s.leadArtist.isNotBlank()) Act(Glyph.person, "Go to artist", s.leadArtist) { nav.push(Place(Kind.Artist, s.leadArtist, s.leadArtist)) }
        if (!s.onPhone) Act(Glyph.disc, "Go to album", s.album.orEmpty()) { nav.show(null); app.openAlbum(s) }
        if (!s.onPhone) Act(Glyph.share, "Share") { app.share.song(s) }
        // The line being sung goes with it. This is also the way for somebody who cannot hold a line.
        if (!s.onPhone && app.friends.there && app.account.signedIn && app.player.song?.ref == s.ref) Act(Glyph.heart, "Leave a moment", "Friends find this second for a day", close = false) {
            val w = app.words.lyrics?.takeIf { app.words.of == s.ref && it.synced }; val second = app.player.position()
            nav.show(Sheet.LeaveMoment(s, second, w?.lines?.getOrNull(w.at(second + app.words.shift + app.settings.lyricsDelay))?.takeIf { !it.rest }?.text)) }
        Act(Glyph.library, if (saved) "Remove from Library" else "Save to Library", on = saved) { app.say(if (saved) "Removed from Library" else "Saved to Library", lib.save(listOf(s), !saved)) }
        if (app.player.ownSong?.ref == s.ref && app.player.outside == null) Act(Glyph.clock, "Speed and pitch", close = false) { nav.show(Sheet.Tempo) }
        if (app.player.song?.ref == s.ref) { Act(Glyph.repeat, "Repeat", when (app.player.repeat) { Repeat.Off -> "Off"; Repeat.All -> "All songs"; Repeat.One -> "This song" }, on = app.player.repeat != Repeat.Off, close = false) { app.player.cycleRepeat() }; Act(Glyph.settings, "Sound and player", "Volume, speed, equalizer, ambient mode", close = false) { nav.show(Sheet.Tools) } }
        // What is done once to a song, if ever, stands behind one row that says what it holds.
        var more by remember { mutableStateOf(false) }; val moves = LocalMoves.current
        // What was opened comes into sight by itself.
        LaunchedEffect(more) { if (more) { val until = android.os.SystemClock.uptimeMillis() + 700; while (android.os.SystemClock.uptimeMillis() < until && !scroll.isScrollInProgress) { androidx.compose.runtime.withFrameNanos { }; scroll.scrollTo(scroll.maxValue) } } }
        val turn by androidx.compose.animation.core.animateFloatAsState(if (more) 180f else 0f, moves.settle(), label = "turn")
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).semantics { stateDescription = if (more) "Open" else "Closed" }.press("Change this song", give = .985f) { more = !more }.padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { Icon(Glyph.edit, 21.dp); Column(Modifier.weight(1f)) { Say("Change this song", Type.row); Say("Name, cover, lyrics, version, file", Type.meta, lines = 2) }; Icon(Glyph.down, 18.dp, Ink.soft, Modifier.graphicsLayer { rotationZ = turn }) }
        androidx.compose.animation.AnimatedVisibility(more, enter = androidx.compose.animation.fadeIn(moves.fade()) + if (moves.calm) androidx.compose.animation.EnterTransition.None else androidx.compose.animation.expandVertically(moves.open(), Alignment.Top), exit = androidx.compose.animation.fadeOut(moves.fade()) + if (moves.calm) androidx.compose.animation.ExitTransition.None else androidx.compose.animation.shrinkVertically(moves.open(), Alignment.Top)) { Column {
            Act(Glyph.edit, "Edit details", close = false) { nav.show(Sheet.EditSong(s)) }
            Act(Glyph.disc, "Change cover", close = false) { nav.show(Sheet.CoverPick(s)) }
            Act(Glyph.words, "Lyrics", "Find others, write or time them", close = false) { nav.show(Sheet.LyricsChoices(s)) }
            if (!s.onPhone) Act(Glyph.repeat, "Find another version", "Another language or recording, in its place", close = false) { nav.show(Sheet.Versions(s)) }
            Act(Glyph.settings, "Song details", close = false) { nav.show(Sheet.Details(s)) }
            if (here || s.onPhone) Act(Glyph.share, "Share the audio file") { shareAudio(app, s) }
            if (lib.hidden.any { it.ref == s.ref }) Act(Glyph.library, "Show this song again") { lib.hide(s, false); app.say("Back in your library") }
            else Act(Glyph.hide, "Hide this song") { lib.hide(s, true); app.say("Hidden from your library") { lib.hide(s, false) } }
            if (canDelete(s, here)) Act(Glyph.trash, "Delete from this phone", danger = true, close = false) { nav.show(Sheet.DeleteSong(s)) }
        } }
    }
}
internal class Quick(val icon: Path, val label: String, val says: String, val on: Boolean = false, val run: (Spot) -> Unit)
/** The things done most, side by side in reach of a thumb. Words under signs need room, so large text gets the same ones as rows. */
@Composable internal fun QuickRow(all: List<Quick>) { val big = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f
    if (!big) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 6.dp)) { for (q in all) QuickKey(q, Modifier.weight(1f)) } else for (q in all) { val spot = remember(q.label) { Spot() }; Act(if (q.icon === Ion.heart || q.icon === Ion.heartLine) Glyph.heart else q.icon, q.says, on = q.on, close = false, modifier = Modifier.spot(spot)) { q.run(spot) } } }
/** A sign on a round key with its word under it. */
@Composable private fun QuickKey(q: Quick, modifier: Modifier) { val spot = remember { Spot() }; val ion = q.icon === Ion.heart || q.icon === Ion.heartLine
    Column(modifier.press(q.says, RoundedCornerShape(Bend.small), give = .92f) { q.run(spot) }.padding(vertical = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(52.dp).spot(spot).clip(CircleShape).background(if (q.on) Ink.text else Ink.control).then(if (q.on) Modifier else Modifier.rim(100.dp)), Alignment.Center) { val c = if (q.on) Ink.ground else Ink.text; if (ion) Solid(q.icon, 22.dp, c) else Icon(q.icon, 22.dp, c) }
        Roll(q.label, type(12, color = Ink.soft)) } }
/** Where a song lives, and where it could. Adding is one touch: the cover flies into the message, which has Undo. Taking out keeps the list open. */
@Composable private fun SaveTo(songs: List<Song>) { val app = LocalApp.current; val lib = app.library; val nav = app.nav; val one = songs.singleOrNull(); val inside by remember(one) { one?.let(lib::holding) ?: kotlinx.coroutines.flow.flowOf(emptyList()) }.collectAsState(emptyList()); val pic = remember { Spot() }
    Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { songs.firstOrNull()?.let { Cover(it.art(150), 52.dp, Modifier.spot(pic)) }; Column(Modifier.weight(1f)) { Title("Add to playlist"); Say(one?.name ?: countOf(songs.size, "song"), Type.meta, Modifier.padding(top = 2.dp)) } }
    val all = lib.playlists.orEmpty(); var find by remember { mutableStateOf(TextFieldValue()) }; var by by remember { mutableStateOf(com.peterish8.luvlyrics.data.Stand.Recent) }
    LaunchedEffect(Unit) { lib.note("sort:savein")?.optString("by")?.let { n -> com.peterish8.luvlyrics.data.Stand.entries.firstOrNull { it.name == n }?.let { by = it } } }
    // The order is set when the sheet opens: a playlist that just got a song doesn't jump away from the finger.
    val order = remember(by, all.isEmpty(), all.size) { com.peterish8.luvlyrics.data.standing(all, by).map { it.id } }; val shown = order.mapNotNull { id -> all.firstOrNull { it.id == id } }.filter { it.name.contains(find.text.trim(), true) }
    val missing = songs.filter { !it.onPhone && it.ref !in lib.files && app.downloads.of(it) == null }
    LazyColumn {
        item("new") { Act(Glyph.plus, "New playlist", close = false) { nav.show(Sheet.NewPlaylist(songs)) } }
        if (missing.isNotEmpty()) item("get") { Act(Glyph.download, if (one != null) "Keep on this phone" else "Keep ${countOf(missing.size, "song")} on this phone", close = false) { keepAll(app, missing) } }
        if (all.size > 6) item("find") { Entry(find, { find = it }, "Find a playlist") }
        if (all.size > 3) item("order") { Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) { for (o in com.peterish8.luvlyrics.data.Stand.entries) Chip(o.label, by == o) { by = o; lib.note("sort:savein", org.json.JSONObject().put("by", o.name)) } } }
        items(shown, { it.id }) { p -> val has = one != null && p.id in inside
            Line(p.name, "", { if (has) lib.takeFrom(p.id, one!!) else { val from = pic.rect(); val undo = lib.addTo(p.id, songs); nav.show(null); app.say("Added to ${p.name}", Sight(p.id, p.name, from = from, flies = songs.first().art(150)), undo) } }, Modifier.settles(this), below = { Roll(countOf(p.songs, "song"), Type.meta) }, cover = { PlaylistCover(p.id, p.cover, Gap.cover) }, name = if (has) "Remove from ${p.name}" else "Add to ${p.name}") { Mark(has) } }
        if (shown.isEmpty() && all.isNotEmpty()) item("none") { Say("No playlist is called that", Type.meta, Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) } } }
/** The round tick at the end of a row that can be in or out. */
@Composable fun Mark(on: Boolean, modifier: Modifier = Modifier.padding(end = 16.dp)) { val moves = LocalMoves.current; val k by androidx.compose.animation.core.animateFloatAsState(if (on) 1f else 0f, moves.settle(), label = "mark")
    Box(modifier.size(24.dp).clip(CircleShape).background(Ink.control).rim(100.dp), Alignment.Center) { Box(Modifier.matchParentSize().graphicsLayer { val s = .4f + .6f * k; scaleX = s; scaleY = s; alpha = k.coerceIn(0f, 1f) }.clip(CircleShape).background(Ink.text), Alignment.Center) { Icon(Glyph.tick, 15.dp, Ink.ground) } } }
@Composable private fun NewPlaylist(then: List<Song>) { val app = LocalApp.current; var name by remember { mutableStateOf(TextFieldValue()) }; val go = { val id = app.library.create(name.text, then); app.nav.show(null); if (then.isEmpty()) app.nav.push(Place(Kind.Playlist, id, name.text.trim().ifEmpty { "New playlist" })) else name.text.trim().ifEmpty { "New playlist" }.let { app.say("Added to $it", Sight(id, it)) } }
    SheetTitle("New playlist"); Entry(name, { name = it }, "Name", true, done = go); Pill("Create", Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth(), true, onClick = go) }
@Composable private fun Rename(id: String, was: String) { val app = LocalApp.current; var name by remember { mutableStateOf(filled(was)) }; val it by remember(id) { app.library.playlist(id) }.collectAsState(null); var about by remember(it?.id) { mutableStateOf(filled(it?.description.orEmpty())) }
    val go = { val undo = app.library.renamePlaylist(id, name.text, about.text.trim().ifEmpty { null }); app.nav.show(null); app.say("Saved", undo) }; SheetTitle("Edit playlist"); Entry(name, { name = it }, "Name", true, label = true, done = go); Entry(about, { v -> about = v }, "Description", lines = 3, label = true); Pill("Save", Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth(), true, onClick = go) }
@Composable private fun PlaylistMenu(id: String) { val app = LocalApp.current; val lib = app.library; val nav = app.nav; val p by remember(id) { lib.playlist(id) }.collectAsState(null); val songs by remember(id) { lib.songsOf(id) }.collectAsState(emptyList())
    val it = p ?: return; val photo = photoPicker { path -> nav.show(null); app.say("Cover changed", Sight(id, it.name), lib.playlistCover(id, path)) }; val web = songs.any { !it.onPhone }
    Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 10.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { PlaylistCover(id, it.cover, 72.dp, 16.dp); Column(Modifier.weight(1f)) { Title(it.name); Say(lengthOf(it.songs, it.seconds), Type.meta, Modifier.padding(top = 2.dp)) } }
    val pinned = app.settings.pinned; val isPinned = id in pinned
    val quick = listOfNotNull(Quick(Glyph.plus, "Add songs", "Add songs") { nav.show(Sheet.AddSongs(id)) },
        Quick(if (isPinned) Glyph.tick else Glyph.pin, if (isPinned) "Unpin" else "Pin", if (isPinned) "Take it off the top of Library" else "Show next to Liked songs", isPinned) { spot ->
            nav.show(null)
            if (isPinned) { app.settings.pinned(pinned - id); app.say("${it.name} unpinned") }
            else if (pinned.size >= 4) app.say("Up to 4 playlists can be pinned")
            else { app.settings.pinned(pinned + id); Flight.light(spot); app.say("${it.name} pinned next to Liked songs") }
        },
        if (songs.isEmpty()) null else Quick(Glyph.skip, "Play next", "Play next") { spot -> nav.show(null); app.player.playNext(songs); Flight.light(spot); app.say("${it.name} plays next") }, if (songs.isEmpty()) null else Quick(Glyph.queue, "Queue", "Add to queue") { spot -> nav.show(null); app.player.addToQueue(songs); Flight.light(spot); app.say("${it.name} is in the queue") },
        if (!web) null else Quick(if (it.offline) Glyph.tick else Glyph.download, if (it.offline) "Kept" else "Keep", if (it.offline) "Stop keeping offline" else "Keep offline", it.offline) { _ -> nav.show(null); lib.keepOffline(id, !it.offline)
            if (it.offline) { val back = songs.filter { it.ref in lib.files }.map(app.downloads::remove); songs.forEach { app.downloads.cancel(it.ref) }; app.say("${it.name} is no longer kept on this phone") { lib.keepOffline(id, true); back.forEach { undo -> undo() } } } else keepAll(app, songs) },
        if (!web) null else Quick(Glyph.share, "Share", "Share") { _ -> nav.show(null); app.share.playlist(it, songs) })
    Column(Modifier.verticalScroll(rememberScrollState())) {
    QuickRow(quick)
    if (songs.isNotEmpty() && nav.top?.arg == id) Act(Glyph.tick, "Select songs", "Remove, queue or copy several at once") { nav.choosing = nav.key }
    if (songs.isNotEmpty()) { Act(Glyph.library, "Add all to another playlist", close = false) { nav.show(Sheet.SaveTo(songs)) }
        Act(Glyph.disc, "Make a copy") { val name = "${it.name} copy"; val new = lib.create(name, songs, it.description); app.say("Made $name", Sight(new, name)) } }
    Act(Glyph.edit, "Edit name and description", close = false) { nav.show(Sheet.RenamePlaylist(id, it.name)) }
    Act(Glyph.disc, "Choose a cover from photos", close = false) { photo() }
    if (!it.cover.isNullOrEmpty()) Act(Glyph.back, "Use the songs’ covers") { app.say("Shows its songs’ covers again", lib.playlistCover(id, null)) }
    Act(Glyph.trash, "Delete playlist", "Your songs stay in the Library", true) { val back = lib.delete(id); if (nav.top?.arg == id) nav.back(); app.say("Deleted ${it.name}", back) } } }
@Composable private fun EditSong(s: Song) { val app = LocalApp.current; var t by remember { mutableStateOf(filled(s.title)) }; var a by remember { mutableStateOf(filled(s.artist)) }; var l by remember { mutableStateOf(filled(s.album.orEmpty())) }
    SheetTitle("Edit details", "Changes how this song is named on this phone."); Entry(t, { t = it }, "Title", label = true); Entry(a, { a = it }, "Artist", label = true); Entry(l, { l = it }, "Album", label = true)
    Pill("Save", Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth(), true) { val undo = app.library.rename(s, t.text, a.text, l.text); app.nav.show(null); app.say("Saved", undo) } }
@Composable private fun Details(s: Song) { val app = LocalApp.current; SheetTitle(s.name, s.artist)
    val rows = listOfNotNull(s.album?.let { "Album" to it }, "Length" to clock(s.duration), s.language?.let { "Language" to it.replaceFirstChar(Char::uppercase) }, "Plays from" to if (s.onPhone) "This phone" else if (s.ref in app.library.files) "Downloaded" else s.ref.substringBefore(':').replaceFirstChar(Char::uppercase), PlayService.version(s.ref)?.let { "Quality" to "$it kbps" }, app.autoplay.why[s.ref]?.let { "Why it’s here" to it })
    for ((k, v) in rows) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 9.dp), Arrangement.spacedBy(16.dp)) { Say(k, Type.row.copy(color = Ink.soft), Modifier.weight(.4f)); Say(v, Type.row, Modifier.weight(.6f), 3) } }
@Composable private fun Ask(s: Sheet.Ask) { val nav = LocalApp.current.nav; SheetTitle(s.title, s.text); Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp)) { Pill("Cancel", Modifier.weight(1f)) { nav.show(null) }; Pill(s.yes, Modifier.weight(1f), true) { nav.show(null); s.run() } } }
@Composable private fun Sleep() { val app = LocalApp.current; val p = app.player; SheetTitle("Sleep timer", if (p.sleepLeft > 0) "${clock((p.sleepLeft / 1000).toInt())} left" else "The light goes down, the music fades out and pauses.")
    for (m in listOf(10, 15, 30, 45, 60)) Act(Glyph.moon, "$m minutes") { p.sleepIn(m); app.say("Pausing in $m minutes") }; Act(Glyph.moon, "End of this song", on = p.pauseAtEnd) { p.sleepAtEnd() }; if (p.sleepLeft > 0 || p.pauseAtEnd) Act(Glyph.close, "Turn off") { p.cancelSleep() } }
@Composable private fun Tempo() { val app = LocalApp.current; val p = app.player; SheetTitle("Speed and pitch", "Slowed and sped-up versions of any song.")
    for ((name, t, k) in listOf(Triple("Normal", 1f, 1f), Triple("Slowed", .85f, .85f), Triple("Slower, same pitch", .85f, 1f), Triple("Faster, same pitch", 1.15f, 1f), Triple("Sped up", 1.2f, 1.2f))) Act(Glyph.clock, name, if (t == 1f) "" else "${(t * 100).toInt()}% speed", on = p.speed == t && p.pitch == k) { p.changeTempo(t, k) } }
