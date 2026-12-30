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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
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
import kotlinx.coroutines.launch

/** The one sheet. It rises over a page that stays where it was, follows the finger down, and turns back if let go early. */
@Composable fun SheetHost() {
    val app = LocalApp.current; val nav = app.nav; val moves = LocalMoves.current; val run = rememberCoroutineScope(); var shown by remember { mutableStateOf(nav.sheet) }; val p = remember { Animatable(0f) }; var tall by remember { mutableFloatStateOf(1200f) }
    LaunchedEffect(nav.sheet) { if (nav.sheet != null) { shown = nav.sheet; p.animateTo(1f, moves.open()) } else { p.animateTo(0f, moves.open()); shown = null } }
    val s = shown ?: return; val drag = rememberDraggableState { by -> run.launch { p.snapTo((p.value - by / tall).coerceIn(0f, 1f)) } }
    Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = .6f * p.value.coerceIn(0f, 1f)) }.semantics { contentDescription = "Close" }.pointerInput(Unit) { detectTapGestures { nav.show(null) } })
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().imePadding().onSizeChanged { tall = it.height.toFloat().coerceAtLeast(1f) }.graphicsLayer { translationY = (1 - p.value) * tall }.clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)).background(Ink.raised)
            .draggable(drag, Orientation.Vertical, onDragStopped = { v -> if (v > 800 || (v > -800 && p.value < .7f)) nav.show(null) else launch { p.animateTo(1f, moves.open(), -v / tall) } }).semantics { paneTitle = "Menu" }.navigationBarsPadding()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), Alignment.Center) { Box(Modifier.size(36.dp, 4.dp).clip(CircleShape).background(Color.White.copy(alpha = .28f))) }
            Column(Modifier.heightIn(max = 620.dp).padding(bottom = 12.dp)) { Body(s) }
        }
    }
}

@Composable private fun Body(s: Sheet) { when (s) {
    is Sheet.SongMenu -> SongMenu(s.song, s.playlist); is Sheet.SaveTo -> SaveTo(s.songs); is Sheet.NewPlaylist -> NewPlaylist(s.then); is Sheet.PlaylistMenu -> PlaylistMenu(s.id); is Sheet.RenamePlaylist -> Rename(s.id, s.name)
    is Sheet.EditSong -> EditSong(s.song); is Sheet.Details -> Details(s.song); is Sheet.Ask -> Ask(s); Sheet.Create -> Create(); Sheet.Sleep -> Sleep(); Sheet.Tempo -> Tempo()
    is Sheet.AddSongs -> AddSongs(s.id); is Sheet.SortBy -> SortBy(s); is Sheet.CoverPick -> CoverPick(s.song); is Sheet.Versions -> Versions(s.song); is Sheet.DeleteSong -> DeleteSong(s.song); is Sheet.ListRow -> ListRow(s.index); Sheet.ListSave -> ListSave()
    else -> MoreSheets(s)
} }

/** One thing to do. */
@Composable fun Act(icon: Path, text: String, under: String = "", danger: Boolean = false, on: Boolean = false, close: Boolean = true, run: () -> Unit) { val nav = LocalApp.current.nav; val c = if (danger) Ink.danger else Ink.text
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).press(text, give = .985f) { if (close) nav.show(null); run() }.padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { Icon(icon, 21.dp, c, fill = on); Column(Modifier.weight(1f)) { Say(text, Type.row.copy(color = c)); if (under.isNotEmpty()) Say(under, Type.meta, lines = 2) }; if (on && icon !== Glyph.heart) Icon(Glyph.tick, 18.dp) } }
@Composable fun SheetTitle(text: String, under: String = "") = Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { Title(text); if (under.isNotEmpty()) Say(under, Type.meta, Modifier.padding(top = 2.dp), 4) }

/** A field in a sheet. It takes the keyboard when the sheet opens. */
@Composable fun Entry(value: TextFieldValue, onValue: (TextFieldValue) -> Unit, hint: String, focus: Boolean = false, lines: Int = 1, done: () -> Unit = {}) { val ask = remember { FocusRequester() }; if (focus) LaunchedEffect(Unit) { ask.requestFocus() }
    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(Ink.control).padding(horizontal = 14.dp, vertical = 14.dp)) { if (value.text.isEmpty()) Say(hint, type(16, color = Ink.faint))
        BasicTextField(value, onValue, Modifier.fillMaxWidth().focusRequester(ask).semantics { contentDescription = hint }, textStyle = type(16), singleLine = lines == 1, maxLines = lines, cursorBrush = SolidColor(Ink.text), keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = if (lines == 1) ImeAction.Done else ImeAction.Default), keyboardActions = KeyboardActions(onDone = { done() })) } }
fun filled(text: String) = TextFieldValue(text, TextRange(text.length))

@Composable private fun SongMenu(s: Song, playlist: String?) {
    val app = LocalApp.current; val nav = app.nav; val lib = app.library; val liked = lib.isLiked(s); val here = s.ref in lib.files; val saved = lib.songs.orEmpty().any { it.ref == s.ref }
    Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Cover(s.art(150), 52.dp); Column(Modifier.weight(1f)) { Say(s.name, Type.section); Say(s.by, Type.meta) } }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Act(Glyph.heart, if (liked) "Remove from Liked songs" else "Add to Liked songs", on = liked) { lib.toggleLike(s) }
        Act(Glyph.plus, "Add to playlist", close = false) { nav.show(Sheet.SaveTo(listOf(s))) }
        if (playlist != null) Act(Glyph.trash, "Remove from this playlist") { val back = lib.takeFrom(playlist, s); app.say("Removed ${s.name}", back) }
        Act(Glyph.queue, "Play next") { app.player.playNext(listOf(s)); app.say("Playing next") }
        Act(Glyph.queue, "Add to queue") { app.player.addToQueue(listOf(s)); app.say("Added to queue") }
        if (!s.onPhone) Act(Glyph.radio, "Go to radio") { app.autoplay.from(s) }
        val coming = if (s.onPhone) null else app.downloads.of(s)
        if (coming != null) { if (coming.state == Download.State.Failed) Act(Glyph.repeat, "Try the download again", coming.error.orEmpty()) { app.downloads.retry(s.ref) }; Act(Glyph.close, "Stop this download") { app.downloads.cancel(s.ref) } }
        else if (!s.onPhone) Act(if (here) Glyph.trash else Glyph.download, if (here) "Remove download" else "Download") { if (here) app.downloads.remove(s) else app.downloads.add(listOf(s)) }
        if (here || s.onPhone) Act(Glyph.share, "Share the audio file") { shareAudio(app, s) }
        Act(Glyph.library, if (saved) "Remove from Library" else "Save to Library", on = saved) { lib.save(listOf(s), !saved); app.say(if (saved) "Removed from Library" else "Saved to Library") { lib.save(listOf(s), saved) } }
        if (!s.onPhone && s.leadArtist.isNotBlank()) Act(Glyph.person, "Go to artist", s.leadArtist) { nav.push(Place(Kind.Artist, s.leadArtist, s.leadArtist)) }
        if (s.albumId != null && !s.onPhone) Act(Glyph.disc, "Go to album", s.album.orEmpty()) { nav.push(Place(Kind.Album, s.albumId, s.album.orEmpty())) }
        if (app.player.ownSong?.ref == s.ref && app.player.outside == null) Act(Glyph.clock, "Speed and pitch", close = false) { nav.show(Sheet.Tempo) }
        Act(Glyph.words, "Edit lyrics") { nav.push(Place(Kind.LyricsEditor, s.ref, s.name, listOf(s))) }
        if (!s.onPhone) Act(Glyph.share, "Share") { app.share.song(s) }
        Act(Glyph.edit, "Edit details", close = false) { nav.show(Sheet.EditSong(s)) }
        Act(Glyph.disc, "Change cover", close = false) { nav.show(Sheet.CoverPick(s)) }
        if (!s.onPhone) Act(Glyph.repeat, "Find another version", "Another language or recording, in its place", close = false) { nav.show(Sheet.Versions(s)) }
        if (lib.hidden.any { it.ref == s.ref }) Act(Glyph.library, "Show this song again") { lib.hide(s, false); app.say("Back in your library") }
        else Act(Glyph.hide, "Hide this song") { lib.hide(s, true); app.say("Hidden from your library") { lib.hide(s, false) } }
        Act(Glyph.settings, "Song details", close = false) { nav.show(Sheet.Details(s)) }
        if (canDelete(s, here)) Act(Glyph.trash, "Delete from this phone", danger = true, close = false) { nav.show(Sheet.DeleteSong(s)) }
    }
}
@Composable private fun SaveTo(songs: List<Song>) { val app = LocalApp.current; val lib = app.library; val nav = app.nav; val one = songs.singleOrNull(); val inside by remember(one) { one?.let(lib::holding) ?: kotlinx.coroutines.flow.flowOf(emptyList()) }.collectAsState(emptyList())
    SheetTitle(if (one != null) "Add to playlist" else "Add ${countOf(songs.size, "song")} to playlist"); Act(Glyph.plus, "New playlist", close = false) { nav.show(Sheet.NewPlaylist(songs)) }
    val missing = songs.filter { !it.onPhone && it.ref !in lib.files && app.downloads.of(it) == null }
    if (missing.isNotEmpty()) Act(Glyph.download, if (one != null) "Download this song" else "Download ${countOf(missing.size, "song")}", close = false) { app.downloads.add(missing); app.say("Downloading") }
    var find by remember { mutableStateOf(TextFieldValue()) }; val all = lib.playlists.orEmpty(); if (all.size > 6) Entry(find, { find = it }, "Find a playlist")
    LazyColumn { items(all.filter { it.name.contains(find.text.trim(), true) }, { it.id }) { p -> val has = p.id in inside
        Line(p.name, countOf(p.songs, "song"), { if (has && one != null) lib.takeFrom(p.id, one) else { lib.addTo(p.id, songs); if (one == null) { nav.show(null); app.say("Added to ${p.name}") } } }, cover = { PlaylistCover(p.id, p.cover, Gap.cover) }, name = if (has) "Remove from ${p.name}" else "Add to ${p.name}") { Mark(has) } } } }
/** The round tick at the end of a row that can be in or out. */
@Composable fun Mark(on: Boolean) = Box(Modifier.padding(end = 16.dp).size(24.dp).clip(CircleShape).background(if (on) Ink.text else Ink.control), Alignment.Center) { if (on) Icon(Glyph.tick, 15.dp, Ink.ground) }
@Composable private fun NewPlaylist(then: List<Song>) { val app = LocalApp.current; var name by remember { mutableStateOf(TextFieldValue()) }; val go = { val id = app.library.create(name.text, then); app.nav.show(null); if (then.isEmpty()) app.nav.push(Place(Kind.Playlist, id, name.text.trim().ifEmpty { "New playlist" })) else app.say("Added to ${name.text.trim().ifEmpty { "New playlist" }}") }
    SheetTitle("New playlist"); Entry(name, { name = it }, "Name", true, done = go); Pill("Create", Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth(), true, onClick = go) }
@Composable private fun Rename(id: String, was: String) { val app = LocalApp.current; var name by remember { mutableStateOf(filled(was)) }; val it by remember(id) { app.library.playlist(id) }.collectAsState(null); var about by remember(it?.id) { mutableStateOf(filled(it?.description.orEmpty())) }
    val go = { app.library.renamePlaylist(id, name.text, about.text.trim().ifEmpty { null }); app.nav.show(null) }; SheetTitle("Edit playlist"); Entry(name, { name = it }, "Name", true); Entry(about, { v -> about = v }, "Description", lines = 3); Pill("Save", Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth(), true, onClick = go) }
@Composable private fun PlaylistMenu(id: String) { val app = LocalApp.current; val lib = app.library; val nav = app.nav; val p by remember(id) { lib.playlist(id) }.collectAsState(null); val songs by remember(id) { lib.songsOf(id) }.collectAsState(emptyList())
    val photo = photoPicker { path -> lib.playlistCover(id, path); nav.show(null) }; val it = p ?: return
    SheetTitle(it.name, lengthOf(it.songs, it.seconds))
    // Eight things to do don't fit a short screen.
    Column(Modifier.verticalScroll(rememberScrollState())) {
    Act(Glyph.plus, "Add songs", close = false) { nav.show(Sheet.AddSongs(id)) }
    if (songs.isNotEmpty()) { Act(Glyph.queue, "Play next") { app.player.playNext(songs); app.say("Playing next") }; Act(Glyph.queue, "Add to queue") { app.player.addToQueue(songs); app.say("Added to queue") } }
    Act(Glyph.edit, "Edit name and description", close = false) { nav.show(Sheet.RenamePlaylist(id, it.name)) }
    Act(Glyph.disc, "Choose a cover from photos", close = false) { photo() }
    if (!it.cover.isNullOrEmpty()) Act(Glyph.back, "Use the songs’ covers") { lib.playlistCover(id, null) }
    if (songs.any { !it.onPhone }) Act(if (it.offline) Glyph.trash else Glyph.download, if (it.offline) "Stop keeping offline" else "Keep offline", if (it.offline) "" else "New songs download by themselves") { lib.keepOffline(id, !it.offline); if (it.offline) songs.forEach(app.downloads::remove) else app.downloads.add(songs) }
    if (songs.any { !it.onPhone }) Act(Glyph.share, "Share") { app.share.playlist(it, songs) }
    Act(Glyph.trash, "Delete playlist", "Your songs stay in the Library", true) { val back = lib.delete(id); if (nav.top?.arg == id) nav.back(); app.say("Deleted ${it.name}", back) } } }
@Composable private fun EditSong(s: Song) { val app = LocalApp.current; var t by remember { mutableStateOf(filled(s.title)) }; var a by remember { mutableStateOf(filled(s.artist)) }; var l by remember { mutableStateOf(filled(s.album.orEmpty())) }
    SheetTitle("Edit details", "Changes how this song is named on this phone."); Entry(t, { t = it }, "Title"); Entry(a, { a = it }, "Artist"); Entry(l, { l = it }, "Album")
    Pill("Save", Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth(), true) { app.library.save(listOf(s)); app.library.rename(s, t.text, a.text, l.text); app.nav.show(null) } }
@Composable private fun Details(s: Song) { val app = LocalApp.current; SheetTitle(s.name, s.artist)
    val rows = listOfNotNull(s.album?.let { "Album" to it }, "Length" to clock(s.duration), s.language?.let { "Language" to it.replaceFirstChar(Char::uppercase) }, "Plays from" to if (s.onPhone) "This phone" else if (s.ref in app.library.files) "Downloaded" else s.ref.substringBefore(':').replaceFirstChar(Char::uppercase), PlayService.version(s.ref)?.let { "Quality" to "$it kbps" }, app.autoplay.why[s.ref]?.let { "Why it’s here" to it })
    for ((k, v) in rows) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 9.dp), Arrangement.spacedBy(16.dp)) { Say(k, Type.row.copy(color = Ink.soft), Modifier.weight(.4f)); Say(v, Type.row, Modifier.weight(.6f), 3) } }
@Composable private fun Ask(s: Sheet.Ask) { val nav = LocalApp.current.nav; SheetTitle(s.title, s.text); Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp)) { Pill("Cancel", Modifier.weight(1f)) { nav.show(null) }; Pill(s.yes, Modifier.weight(1f), true) { nav.show(null); s.run() } } }
@Composable private fun Create() { val nav = LocalApp.current.nav; SheetTitle("Create")
    Act(Glyph.plus, "Playlist", "A new list of your own", close = false) { nav.show(Sheet.NewPlaylist()) }; Act(Glyph.heart, "Blend", "One list from two people’s taste") { nav.push(Place(Kind.Blends)) }; Act(Glyph.link, "LuvLink", "Listen together, in time") { nav.push(Place(Kind.LuvLink)) }; Act(Glyph.cup, "Music World Cup", "Two songs at a time, until one wins") { nav.push(Place(Kind.WorldCup)) }; Act(Glyph.download, "Import a playlist", "From a link or a file") { nav.push(Place(Kind.Import)) }; Act(Glyph.scan, "Scan a code", "Open a song or playlist someone shared") { nav.push(Place(Kind.Scan)) } }
@Composable private fun Sleep() { val app = LocalApp.current; val p = app.player; SheetTitle("Sleep timer", if (p.sleepLeft > 0) "${clock((p.sleepLeft / 1000).toInt())} left" else "The music fades out and pauses.")
    for (m in listOf(10, 15, 30, 45, 60)) Act(Glyph.moon, "$m minutes") { p.sleepIn(m); app.say("Pausing in $m minutes") }; Act(Glyph.moon, "End of this song", on = p.pauseAtEnd) { p.sleepAtEnd() }; if (p.sleepLeft > 0 || p.pauseAtEnd) Act(Glyph.close, "Turn off") { p.cancelSleep() } }
@Composable private fun Tempo() { val app = LocalApp.current; val p = app.player; SheetTitle("Speed and pitch", "Slowed and sped-up versions of any song.")
    for ((name, t, k) in listOf(Triple("Normal", 1f, 1f), Triple("Slowed", .85f, .85f), Triple("Slower, same pitch", .85f, 1f), Triple("Faster, same pitch", 1.15f, 1f), Triple("Sped up", 1.2f, 1.2f))) Act(Glyph.clock, name, if (t == 1f) "" else "${(t * 100).toInt()}% speed", on = p.speed == t && p.pitch == k) { p.changeTempo(t, k) } }
