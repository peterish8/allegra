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
    is Sheet.SongMenu -> SongMenu(s.song, s.playlist); is Sheet.SaveTo -> SaveTo(s.songs); is Sheet.NewPlaylist -> NewPlaylist(s.then); is Sheet.PlaylistMenu -> PlaylistMenu(s.id); is Sheet.RenamePlaylist -> Rename(s.id, s.name)
    is Sheet.EditSong -> EditSong(s.song); is Sheet.Details -> Details(s.song); is Sheet.Ask -> Ask(s); Sheet.Sleep -> Sleep(); Sheet.Tempo -> Tempo()
    is Sheet.AddSongs -> AddSongs(s.id); is Sheet.SortBy -> SortBy(s); is Sheet.CoverPick -> CoverPick(s.song); is Sheet.Versions -> Versions(s.song); is Sheet.DeleteSong -> DeleteSong(s.song); is Sheet.ListRow -> ListRow(s.index); Sheet.ListSave -> ListSave()
    else -> MoreSheets(s)
} }

/** One thing to do. */
@Composable fun Act(icon: Path, text: String, under: String = "", danger: Boolean = false, on: Boolean = false, close: Boolean = true, modifier: Modifier = Modifier, run: () -> Unit) { val nav = LocalApp.current.nav; val c = if (danger) Ink.danger else Ink.text
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp).press(text, give = .985f) { if (close) nav.show(null); run() }.padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { Icon(icon, 21.dp, c, fill = on); Column(Modifier.weight(1f)) { Say(text, Type.row.copy(color = c)); if (under.isNotEmpty()) Say(under, Type.meta, lines = 2) }; if (on && icon !== Glyph.heart && icon !== Glyph.tick) Icon(Glyph.tick, 18.dp) } }
@Composable fun SheetTitle(text: String, under: String = "") = Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) { Title(text); if (under.isNotEmpty()) Say(under, Type.meta, Modifier.padding(top = 2.dp), 4) }

/** A field in a sheet. It takes the keyboard when the sheet opens. */
@Composable fun Entry(value: TextFieldValue, onValue: (TextFieldValue) -> Unit, hint: String, focus: Boolean = false, lines: Int = 1, done: () -> Unit = {}) { val ask = remember { FocusRequester() }; if (focus) LaunchedEffect(Unit) { ask.requestFocus() }
    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).clip(if (lines == 1) CircleShape else RoundedCornerShape(Bend.card)).background(Ink.control).padding(horizontal = 18.dp, vertical = 14.dp)) { if (value.text.isEmpty()) Say(hint, type(16, color = Ink.faint))
        BasicTextField(value, onValue, Modifier.fillMaxWidth().focusRequester(ask).semantics { contentDescription = hint }, textStyle = type(16), singleLine = lines == 1, maxLines = lines, cursorBrush = SolidColor(Ink.text), keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = if (lines == 1) ImeAction.Done else ImeAction.Default), keyboardActions = KeyboardActions(onDone = { done() })) } }
fun filled(text: String) = TextFieldValue(text, TextRange(text.length))

/** Everything about one song. It opens with what the app knows of it, then the five things people do most, one touch each. */
@Composable private fun SongMenu(s: Song, playlist: String?) {
    val app = LocalApp.current; val nav = app.nav; val lib = app.library; val liked = lib.isLiked(s); val here = s.ref in lib.files; val saved = lib.songs.orEmpty().any { it.ref == s.ref }; val pic = remember { Spot() }
    val times by androidx.compose.runtime.produceState(0, s.ref, lib.owner) { value = lib.timesPlayed(s) }; val inside by remember(s.ref) { lib.holding(s) }.collectAsState(emptyList())
    val lists = inside.filter { it != playlist }.mapNotNull { id -> lib.playlists.orEmpty().firstOrNull { it.id == id }?.name }
    val known = listOfNotNull(if (times > 1) "You played this $times times" else if (times == 1) "You played this once" else null, if (lists.isEmpty()) null else "In ${lists.first()}" + if (lists.size > 1) " and ${countOf(lists.size - 1, "more playlist")}" else "").joinToString(" · ")
    Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 10.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { Cover(s.art(500), 72.dp, Modifier.spot(pic), 16.dp, first = s.art(150)); Column(Modifier.weight(1f)) { Title(s.name); Say(s.by, Type.meta, Modifier.padding(top = 2.dp)); if (known.isNotEmpty()) Say(known, type(13, color = Ink.text), Modifier.padding(top = 4.dp), 2) } }
    val coming = if (s.onPhone) null else app.downloads.of(s); val quick = listOfNotNull(
        Quick(if (liked) Ion.heart else Ion.heartLine, if (liked) "Liked" else "Like", if (liked) "Remove from Liked songs" else "Add to Liked songs", liked) { spot -> val undo = lib.toggleLike(s); if (!liked) Flight.light(spot); nav.show(null); app.say(if (liked) "Removed from Liked songs" else "Added to Liked songs", undo) },
        Quick(Glyph.plus, "Playlist", "Add to playlist") { nav.show(Sheet.SaveTo(listOf(s))) },
        Quick(Glyph.skip, "Play next", "Play next") { spot -> nav.show(null); app.player.playNext(listOf(s)); Flight.light(spot); app.say("${s.name} plays next") },
        Quick(Glyph.queue, "Queue", "Add to queue") { spot -> nav.show(null); app.player.addToQueue(listOf(s)); Flight.light(spot); app.say("${s.name} is in the queue") },
        if (s.onPhone) null else if (here) Quick(Glyph.tick, "Downloaded", "Remove download", true) { nav.show(null); app.say("Removed the download", app.downloads.remove(s)) } else if (coming == null) Quick(Glyph.download, "Download", "Download") { nav.show(null); app.downloads.add(listOf(s)); app.say(if (app.online) "Downloading ${s.name}" else "Downloads when you’re back online") }
        else if (coming.state == Download.State.Running || coming.state == Download.State.Queued) Quick(Glyph.pause, if (coming.state == Download.State.Running) "${(coming.progress * 100).toInt()}%" else "In line", "Pause the download") { app.downloads.pause(s.ref) } else Quick(if (coming.state == Download.State.Paused) Glyph.download else Glyph.repeat, if (coming.state == Download.State.Paused) "Resume" else "Try again", if (coming.state == Download.State.Paused) "Resume the download" else "Try the download again") { app.downloads.retry(s.ref) })
    // Words under signs need room. Large text gets the same five as rows.
    val big = androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.3f
    Column(Modifier.verticalScroll(rememberScrollState())) {
        if (!big) Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp).padding(bottom = 6.dp)) { for (q in quick) QuickKey(q, Modifier.weight(1f)) } else for (q in quick) { val spot = remember(q.label) { Spot() }; Act(if (q.icon === Ion.heart || q.icon === Ion.heartLine) Glyph.heart else q.icon, q.says, on = q.on, close = false, modifier = Modifier.spot(spot)) { q.run(spot) } }
        if (playlist != null) Act(Glyph.trash, "Remove from this playlist") { val back = lib.takeFrom(playlist, s); app.say("Removed ${s.name}", back) }
        if (coming != null) Act(Glyph.close, "Cancel the download", coming.error.orEmpty()) { app.downloads.cancel(s.ref) }
        if (!s.onPhone) Act(Glyph.radio, "Go to radio", "Songs that go with this one") { app.autoplay.from(s) }
        if (!s.onPhone && s.leadArtist.isNotBlank()) Act(Glyph.person, "Go to artist", s.leadArtist) { nav.push(Place(Kind.Artist, s.leadArtist, s.leadArtist)) }
        if (s.albumId != null && !s.onPhone) Act(Glyph.disc, "Go to album", s.album.orEmpty()) { nav.push(Place(Kind.Album, s.albumId, s.album.orEmpty())) }
        if (!s.onPhone) Act(Glyph.share, "Share") { app.share.song(s) }
        Act(Glyph.library, if (saved) "Remove from Library" else "Save to Library", on = saved) { app.say(if (saved) "Removed from Library" else "Saved to Library", lib.save(listOf(s), !saved)) }
        if (app.player.ownSong?.ref == s.ref && app.player.outside == null) Act(Glyph.clock, "Speed and pitch", close = false) { nav.show(Sheet.Tempo) }
        if (app.player.song?.ref == s.ref) { Act(Glyph.repeat, "Repeat", when (app.player.repeat) { Repeat.Off -> "Off"; Repeat.All -> "All songs"; Repeat.One -> "This song" }, on = app.player.repeat != Repeat.Off, close = false) { app.player.cycleRepeat() }; Act(Glyph.settings, "Sound and player", "Volume, speed, equalizer, ambient mode") { nav.deck(Deck.Player); PlayerTools.open = true } }
        // What is done once to a song, if ever, stands behind one row that says what it holds.
        var more by remember { mutableStateOf(false) }; val moves = LocalMoves.current; val turn by androidx.compose.animation.core.animateFloatAsState(if (more) 180f else 0f, moves.settle(), label = "turn")
        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).semantics { stateDescription = if (more) "Open" else "Closed" }.press("Change this song", give = .985f) { more = !more }.padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { Icon(Glyph.edit, 21.dp); Column(Modifier.weight(1f)) { Say("Change this song", Type.row); Say("Name, cover, lyrics, version, file", Type.meta, lines = 2) }; Icon(Glyph.down, 18.dp, Ink.soft, Modifier.graphicsLayer { rotationZ = turn }) }
        androidx.compose.animation.AnimatedVisibility(more, enter = androidx.compose.animation.fadeIn(moves.fade()) + if (moves.calm) androidx.compose.animation.EnterTransition.None else androidx.compose.animation.expandVertically(moves.open()), exit = androidx.compose.animation.fadeOut(moves.fade()) + if (moves.calm) androidx.compose.animation.ExitTransition.None else androidx.compose.animation.shrinkVertically(moves.open())) { Column {
            Act(Glyph.edit, "Edit details", close = false) { nav.show(Sheet.EditSong(s)) }
            Act(Glyph.disc, "Change cover", close = false) { nav.show(Sheet.CoverPick(s)) }
            Act(Glyph.words, "Edit lyrics") { nav.push(Place(Kind.LyricsEditor, s.ref, s.name, listOf(s))) }
            if (!s.onPhone) Act(Glyph.repeat, "Find another version", "Another language or recording, in its place", close = false) { nav.show(Sheet.Versions(s)) }
            Act(Glyph.settings, "Song details", close = false) { nav.show(Sheet.Details(s)) }
            if (here || s.onPhone) Act(Glyph.share, "Share the audio file") { shareAudio(app, s) }
            if (lib.hidden.any { it.ref == s.ref }) Act(Glyph.library, "Show this song again") { lib.hide(s, false); app.say("Back in your library") }
            else Act(Glyph.hide, "Hide this song") { lib.hide(s, true); app.say("Hidden from your library") { lib.hide(s, false) } }
            if (canDelete(s, here)) Act(Glyph.trash, "Delete from this phone", danger = true, close = false) { nav.show(Sheet.DeleteSong(s)) }
        } }
    }
}
private class Quick(val icon: Path, val label: String, val says: String, val on: Boolean = false, val run: (Spot) -> Unit)
/** A sign on a round key with its word under it. */
@Composable private fun QuickKey(q: Quick, modifier: Modifier) { val spot = remember { Spot() }; val ion = q.icon === Ion.heart || q.icon === Ion.heartLine
    Column(modifier.press(q.says, RoundedCornerShape(Bend.small), give = .92f) { q.run(spot) }.padding(vertical = 6.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
        Box(Modifier.size(52.dp).spot(spot).clip(CircleShape).background(if (q.on) Ink.text else Ink.control).then(if (q.on) Modifier else Modifier.rim(100.dp)), Alignment.Center) { val c = if (q.on) Ink.ground else Ink.text; if (ion) Solid(q.icon, 22.dp, c) else Icon(q.icon, 22.dp, c) }
        Roll(q.label, type(12, color = Ink.soft)) } }
@Composable private fun SaveTo(songs: List<Song>) { val app = LocalApp.current; val lib = app.library; val nav = app.nav; val one = songs.singleOrNull(); val inside by remember(one) { one?.let(lib::holding) ?: kotlinx.coroutines.flow.flowOf(emptyList()) }.collectAsState(emptyList())
    SheetTitle(if (one != null) "Add to playlist" else "Add ${countOf(songs.size, "song")} to playlist"); Act(Glyph.plus, "New playlist", close = false) { nav.show(Sheet.NewPlaylist(songs)) }
    val missing = songs.filter { !it.onPhone && it.ref !in lib.files && app.downloads.of(it) == null }
    if (missing.isNotEmpty()) Act(Glyph.download, if (one != null) "Download this song" else "Download ${countOf(missing.size, "song")}", close = false) { app.downloads.add(missing); app.say("Downloading") }
    var find by remember { mutableStateOf(TextFieldValue()) }; val all = lib.playlists.orEmpty(); if (all.size > 6) Entry(find, { find = it }, "Find a playlist")
    LazyColumn { items(all.filter { it.name.contains(find.text.trim(), true) }, { it.id }) { p -> val has = p.id in inside
        Line(p.name, countOf(p.songs, "song"), { if (has && one != null) lib.takeFrom(p.id, one) else { lib.addTo(p.id, songs); if (one == null) { nav.show(null); app.say("Added to ${p.name}", Sight(p.id, p.name)) } } }, cover = { PlaylistCover(p.id, p.cover, Gap.cover) }, name = if (has) "Remove from ${p.name}" else "Add to ${p.name}") { Mark(has) } } } }
/** The round tick at the end of a row that can be in or out. */
@Composable fun Mark(on: Boolean) = Box(Modifier.padding(end = 16.dp).size(24.dp).clip(CircleShape).background(if (on) Ink.text else Ink.control).then(if (on) Modifier else Modifier.rim(100.dp)), Alignment.Center) { if (on) Icon(Glyph.tick, 15.dp, Ink.ground) }
@Composable private fun NewPlaylist(then: List<Song>) { val app = LocalApp.current; var name by remember { mutableStateOf(TextFieldValue()) }; val go = { val id = app.library.create(name.text, then); app.nav.show(null); if (then.isEmpty()) app.nav.push(Place(Kind.Playlist, id, name.text.trim().ifEmpty { "New playlist" })) else name.text.trim().ifEmpty { "New playlist" }.let { app.say("Added to $it", Sight(id, it)) } }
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
    if (songs.any { !it.onPhone }) Act(if (it.offline) Glyph.trash else Glyph.download, if (it.offline) "Stop keeping offline" else "Keep offline", if (it.offline) "" else "New songs download by themselves") { lib.keepOffline(id, !it.offline); if (it.offline) { val back = songs.filter { it.ref in lib.files }.map(app.downloads::remove); songs.forEach { app.downloads.cancel(it.ref) }; app.say("${it.name} is no longer kept on this phone") { lib.keepOffline(id, true); back.forEach { undo -> undo() } } } else keepAll(app, songs) }
    if (songs.any { !it.onPhone }) Act(Glyph.share, "Share") { app.share.playlist(it, songs) }
    Act(Glyph.trash, "Delete playlist", "Your songs stay in the Library", true) { val back = lib.delete(id); if (nav.top?.arg == id) nav.back(); app.say("Deleted ${it.name}", back) } } }
@Composable private fun EditSong(s: Song) { val app = LocalApp.current; var t by remember { mutableStateOf(filled(s.title)) }; var a by remember { mutableStateOf(filled(s.artist)) }; var l by remember { mutableStateOf(filled(s.album.orEmpty())) }
    SheetTitle("Edit details", "Changes how this song is named on this phone."); Entry(t, { t = it }, "Title"); Entry(a, { a = it }, "Artist"); Entry(l, { l = it }, "Album")
    Pill("Save", Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth(), true) { app.library.save(listOf(s)); app.library.rename(s, t.text, a.text, l.text); app.nav.show(null) } }
@Composable private fun Details(s: Song) { val app = LocalApp.current; SheetTitle(s.name, s.artist)
    val rows = listOfNotNull(s.album?.let { "Album" to it }, "Length" to clock(s.duration), s.language?.let { "Language" to it.replaceFirstChar(Char::uppercase) }, "Plays from" to if (s.onPhone) "This phone" else if (s.ref in app.library.files) "Downloaded" else s.ref.substringBefore(':').replaceFirstChar(Char::uppercase), PlayService.version(s.ref)?.let { "Quality" to "$it kbps" }, app.autoplay.why[s.ref]?.let { "Why it’s here" to it })
    for ((k, v) in rows) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 9.dp), Arrangement.spacedBy(16.dp)) { Say(k, Type.row.copy(color = Ink.soft), Modifier.weight(.4f)); Say(v, Type.row, Modifier.weight(.6f), 3) } }
@Composable private fun Ask(s: Sheet.Ask) { val nav = LocalApp.current.nav; SheetTitle(s.title, s.text); Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp)) { Pill("Cancel", Modifier.weight(1f)) { nav.show(null) }; Pill(s.yes, Modifier.weight(1f), true) { nav.show(null); s.run() } } }
@Composable private fun Sleep() { val app = LocalApp.current; val p = app.player; SheetTitle("Sleep timer", if (p.sleepLeft > 0) "${clock((p.sleepLeft / 1000).toInt())} left" else "The music fades out and pauses.")
    for (m in listOf(10, 15, 30, 45, 60)) Act(Glyph.moon, "$m minutes") { p.sleepIn(m); app.say("Pausing in $m minutes") }; Act(Glyph.moon, "End of this song", on = p.pauseAtEnd) { p.sleepAtEnd() }; if (p.sleepLeft > 0 || p.pauseAtEnd) Act(Glyph.close, "Turn off") { p.cancelSleep() } }
@Composable private fun Tempo() { val app = LocalApp.current; val p = app.player; SheetTitle("Speed and pitch", "Slowed and sped-up versions of any song.")
    for ((name, t, k) in listOf(Triple("Normal", 1f, 1f), Triple("Slowed", .85f, .85f), Triple("Slower, same pitch", .85f, 1f), Triple("Faster, same pitch", 1.15f, 1f), Triple("Sped up", 1.2f, 1.2f))) Act(Glyph.clock, name, if (t == 1f) "" else "${(t * 100).toInt()}% speed", on = p.speed == t && p.pitch == k) { p.changeTempo(t, k) } }
