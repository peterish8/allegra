package com.peterish8.luvlyrics.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.BuildConfig
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.data.Settings
import com.peterish8.luvlyrics.play.PlayService
import com.peterish8.luvlyrics.play.QualityChoice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException

/* ---------- the parts ---------- */

/** On or off, with the whole row as the target. */
@Composable fun Toggle(text: String, under: String, on: Boolean, enabled: Boolean = true, set: (Boolean) -> Unit) = Row(Modifier.fillMaxWidth().toggleable(on, enabled = enabled, role = Role.Switch, onValueChange = set).heightIn(min = Gap.row).padding(horizontal = Gap.gutter, vertical = 10.dp).graphicsLayer { alpha = if (enabled) 1f else .45f }, Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
    Column(Modifier.weight(1f)) { Say(text, Type.row, lines = 2); if (under.isNotEmpty()) Say(under, Type.meta, Modifier.padding(top = 2.dp), 3) }
    val moves = LocalMoves.current; val x by animateFloatAsState(if (on) 1f else 0f, moves.settle(), label = "switch")
    Box(Modifier.size(46.dp, 28.dp).drawBehind { drawRoundRect(if (on) Ink.text else Ink.control, cornerRadius = CornerRadius(size.height / 2)); val r = size.height / 2 - 4.dp.toPx(); drawCircle(if (on) Ink.ground else Ink.faint, r, Offset(size.height / 2 + (size.width - size.height) * x, size.height / 2)) })
}
@Composable fun Tick(on: Boolean) = Box(Modifier.size(24.dp).clip(RoundedCornerShape(6.dp)).then(if (on) Modifier.background(Ink.text) else Modifier.border(1.5.dp, Ink.faint, RoundedCornerShape(6.dp))), Alignment.Center) { if (on) Icon(Glyph.tick, 18.dp, Ink.ground) }
@OptIn(ExperimentalLayoutApi::class) @Composable fun <T> Choice(text: String, under: String, all: List<Pair<T, String>>, on: (T) -> Boolean, set: (T) -> Unit) = Column(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 10.dp)) {
    Say(text, Type.row); if (under.isNotEmpty()) Say(under, Type.meta, Modifier.padding(top = 2.dp), 3); FlowRow(Modifier.padding(top = 10.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { for ((v, n) in all) Chip(n, on(v)) { set(v) } } }
/** A line between two ends. Dragging shows at once and saves when let go. */
@Composable fun Slide(name: String, value: Float, left: String, right: String, words: (Float) -> String, set: (Float) -> Unit) {
    var held by remember { mutableFloatStateOf(-1f) }; val now = if (held >= 0) held else value
    Column(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 4.dp)) {
        Box(Modifier.fillMaxWidth().height(Gap.touch).semantics { contentDescription = name; stateDescription = words(now); progressBarRangeInfo = ProgressBarRangeInfo(now, 0f..1f, 9); setProgress { set(it.coerceIn(0f, 1f)); true } }
            .pointerInput(Unit) { detectTapGestures { set((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(Unit) { detectHorizontalDragGestures({ held = (it.x / size.width).coerceIn(0f, 1f) }, { if (held >= 0) set(held); held = -1f }, { held = -1f }) { c, _ -> held = (c.position.x / size.width).coerceIn(0f, 1f) } }
            .drawBehind { val h = 4.dp.toPx(); val y = size.height / 2; drawRoundRect(Ink.control, Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2)); drawRoundRect(Ink.text, Offset(0f, y - h / 2), Size(size.width * now, h), CornerRadius(h / 2)); drawCircle(Ink.text, 9.dp.toPx(), Offset((size.width * now).coerceIn(9.dp.toPx(), size.width - 9.dp.toPx()), y)) })
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Say(left, Type.meta); Say(words(now), Type.meta.copy(color = Ink.text)); Say(right, Type.meta) } }
}
/** A way deeper in. */
@Composable fun Go(text: String, under: String, run: () -> Unit) = Line(text, under, run) { Icon(Glyph.forward, 16.dp, Ink.faint, Modifier.padding(end = 12.dp)) }
@Composable fun Group(title: String, body: @Composable ColumnScope.() -> Unit) = Column(Modifier.padding(bottom = 8.dp)) { Section(title); body() }
private fun name(l: String) = l.replaceFirstChar(Char::uppercase)

/* ---------- pages ---------- */

/** The listener: who they are here, and the way to everything that is about them. */
@Composable fun ProfilePage(key: String) {
    val app = LocalApp.current; val nav = app.nav; val run = app.scope; val a = app.account
    LazyColumn(Modifier.fillMaxSize(), nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Head(if (a.signedIn) a.name ?: "You" else "You") { IconKey(Glyph.settings, "Settings") { nav.push(Place(Kind.Settings)) } } }
        if (!a.signedIn) item("in") { Column(Modifier.padding(Gap.gutter), Arrangement.spacedBy(12.dp)) { Say("Sign in to keep your likes and playlists, and to listen with friends. Everything on this phone comes along.", Type.meta, lines = 3); Pill("Sign in with Google", main = true) { app.signIn() } } }
        item("rows") { Column {
            Go("Your listening", "Minutes, top artists and songs") { nav.push(Place(Kind.Stats)) }; Go("Suggestions and privacy", if (app.settings.learning) "Learning from what you play" else "Learning is off") { nav.push(Place(Kind.Privacy)) }
            Go("Blends", "One list from two people’s taste") { nav.push(Place(Kind.Blends)) }; Go("LuvLink", "Listen together, in time") { nav.push(Place(Kind.LuvLink)) }; Go("Music World Cup", "Two songs at a time, until one wins") { nav.push(Place(Kind.WorldCup)) }; Go("Bring your music in", "From Spotify, a file or the old app") { nav.push(Place(Kind.Import)) }; Go("Downloads", countOf(app.library.downloaded.size, "song")) { nav.push(Place(Kind.Downloads)) }; Go("Devices", "Play somewhere else") { nav.show(Sheet.Devices) }; Go("Settings", "Sound, playing, lyrics, voice") { nav.push(Place(Kind.Settings)) }; Go("About", "Report a problem") { nav.push(Place(Kind.About)) }; Go("Updates", "Version ${BuildConfig.VERSION_NAME}") { nav.push(Place(Kind.Updates)) } } }
        if (app.joining != null) item("join") { Go("Choose how your music joins your account", "Nothing syncs until you do") { nav.show(Sheet.Join) } }
        if (a.signedIn) item("out") { Column(Modifier.padding(Gap.gutter), Arrangement.spacedBy(12.dp)) { Say(app.sync.problem ?: if (app.sync.syncing) "Syncing" else "Your library is in sync", Type.meta, lines = 2)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("Sync now", enabled = app.online && !app.sync.syncing) { app.sync.kick() }; Pill("Sign out") { nav.show(Sheet.Ask("Sign out?", "Your likes and playlists stay in your account and leave this phone. Downloads and settings stay here.", "Sign out") { run.launch { app.signOut(); app.say("Signed out") } }) } } } }
    }
}

@Composable fun SettingsPage(key: String) {
    val app = LocalApp.current; val s = app.settings; val run = app.scope; val nav = app.nav
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) { app.folder.use(uri); run.launch { val n = app.folder.copyAll(app.library.downloaded, app.library.files); app.say(if (n > 0) "Copied ${countOf(n, "song")} to the folder" else "New downloads are copied there") } } }
    var emptied by remember { mutableStateOf(0) }; val held by produceState(0L, emptied) { value = withContext(Dispatchers.IO) { runCatching { PlayService.cacheBytes(app) }.getOrDefault(0L) } }
    LazyColumn(Modifier.fillMaxSize(), nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Head("Settings") }
        // The numbers are the places of the groups below, in the order they are written.
        item("jump") { LazyRow(contentPadding = PaddingValues(horizontal = Gap.gutter), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items(listOf("Sound" to 2, "Playing" to 3, "Lyrics" to 4, "Voice" to 5, "Shortcuts" to 6, "More" to 9)) { (label, at) -> Chip(label, false) { run.launch(app.uiClock) { nav.list(key).animateScrollToItem(at) } } } } }
        item("sound") { Group("Sound and data") {
            Choice("Streaming quality", if (s.quality == QualityChoice.Auto) "Follows your connection. A change comes with the next song." else "The next song uses this.", QualityChoice.entries.map { it to it.label }, { it == s.quality }) { s.quality(it) }
            Choice("Download quality", "", QualityChoice.entries.filter { it != QualityChoice.Auto }.map { it to it.label }, { it == s.downloadQuality }) { s.downloadQuality(it) }
            Toggle("Download on Wi-Fi only", "Downloads wait when you’re on mobile data", s.wifiOnly) { s.wifiOnly(it) }
            Choice("Keep recent songs", "Songs you play stay here for a while, so hearing them again uses no data. ${sizeOf(held)} used. A new size counts from the next start.", Settings.CACHE_MB.map { it to if (it >= 1000) "${it / 1000} GB" else "$it MB" }, { it == s.cacheMb }) { s.cacheMb(it) }
            Act(Glyph.trash, "Clear recent songs", "Downloads stay", close = false) { run.launch { withContext(Dispatchers.IO) { PlayService.clearCache(app) }; emptied++; app.say("Cleared") } }
            Act(Glyph.download, if (app.folder.allowed) "Change the downloads folder" else "Also save downloads to a folder", if (app.folder.allowed) "Downloads are copied to ${Uri.parse(s.folder).lastPathSegment?.substringAfterLast(':').orEmpty()}" else "A second copy other apps can play", close = false) { runCatching { folder.launch(null) }.onFailure { app.say("This phone has no folder picker") } }
            if (s.folder != null) Act(Glyph.close, "Stop copying", "Files already in the folder stay", close = false) { app.folder.stop() } } }
        item("play") { Group("Playing") {
            Toggle("Keep playing similar songs", "When your own songs run out", s.autoplay) { s.autoplay(it) }
            Toggle("Cover fills the player", "Off, it floats as a card. Tapping the cover switches too.", s.coverFull) { s.coverFull(it) }; Toggle("Moving covers", "Plays a silent loop for songs that have one. Their name and artist are looked up in public libraries.", s.canvas) { s.canvas(it) }
            Toggle("Keep the screen on", "While the player is open", s.stayOn) { s.stayOn(it) }; Toggle("Vibration", "Small ticks when you hold or move something", s.haptics) { s.haptics(it) }; Toggle("Less motion", "Things appear instead of moving", s.lessMotion) { s.lessMotion(it) }
            Choice("Display size", "", Settings.SCALES.map { it to when (it) { .85f -> "Small"; 1f -> "Normal"; 1.15f -> "Large"; else -> "Largest" } }, { it == s.scale }) { s.scale(it) } } }
        item("words") { Group("Lyrics") { Slide("Lyrics size", (s.lyricSize - 16) / 24f, "Small", "Large", { "${16 + (it * 24).toInt()}" }) { s.lyricSize(16 + (it * 24).toInt()) }; Say("The words will look like this", type(s.lyricSize, androidx.compose.ui.text.font.FontWeight.Bold), Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), 2); Toggle("Centre the lines", "", s.lyricsCentred) { s.lyricsCentred(it) }
            Toggle("Light up word by word", "Off lights the whole line at once", s.lyricsByWord) { s.lyricsByWord(it) }
            Choice("Line spacing", "", listOf(0 to "Tight", 4 to "Normal", 12 to "Airy"), { it == s.lyricsSpacing }) { s.lyricsSpacing(it) }
            Choice("Lyrics timing", "For words that run late or early on every song", listOf(-1f to "1 s later", -.5f to "½ s later", 0f to "As written", .5f to "½ s sooner", 1f to "1 s sooner"), { it == s.lyricsDelay }) { s.lyricsDelay(it) }
            Toggle("Follow the song", "Keeps the sung line in view", s.lyricsFollow) { s.lyricsFollow(it) }
            Toggle("Scroll lyrics without timing", "Moves them steadily through the song", s.plainScroll) { s.plainScroll(it) }
            Act(Glyph.repeat, "Reset lyrics settings", "", close = false) { s.lyricSize(24); s.lyricsCentred(false); s.lyricsByWord(true); s.lyricsSpacing(4); s.lyricsDelay(0f); s.lyricsFollow(true); s.plainScroll(true); app.say("Lyrics are back to how they started") } } }
        item("voice") { Group("Allegra") {
            Toggle("Microphone in search", "Say a song and it plays", s.voiceButton) { s.voiceButton(it) }
            Choice("Allegra listens for", "Tamil and Hindi also work in English letters", listOf("en" to "English and mixed", "ta" to "தமிழ்", "hi" to "हिन्दी"), { it == s.voiceLanguage }) { s.voiceLanguage(it) }
            Toggle("Answer out loud", "A few words after the music has started", s.spokenReplies) { s.spokenReplies(it) }
            val permit = LocalPermit.current; if (app.allegra.wakeAble) Toggle("Listen for “Allegra”", "Only while the app is open. The sound stays on this phone. Uses more battery.", s.wakeWord) { on -> if (!on) s.wakeWord(false) else permit(android.Manifest.permission.RECORD_AUDIO) { ok -> if (ok) s.wakeWord(true) else app.say("LuvLyrics isn’t allowed to use the microphone") } } } }
        item("hold") { val lists = app.library.playlists.orEmpty(); Group("Library tab") { if (lists.isEmpty()) Say("Make a playlist and you can open it by holding the Library tab.", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), 2) else Choice("Hold Library to open", "One playlist, straight away", listOf("" to "Nothing") + lists.take(20).map { it.id to it.name }, { it == s.holdPlaylist }) { s.holdPlaylist(it) } } }
        item("widget") { val lists = app.library.playlists.orEmpty(); if (lists.isNotEmpty()) Group("Home screen widget") { Choice("Playlists on the widget", "Up to four", lists.take(20).map { it.id to it.name }, { it in s.pinned }) { id -> if (id in s.pinned) s.pinned(s.pinned - id) else if (s.pinned.size < 4) s.pinned(s.pinned + id) else app.say("Four is the most. Take one off first.") } } }
        item("name") { Group("This phone") { var n by remember { mutableStateOf(filled(s.deviceName)) }; Say("Its name on your other devices", Type.row, Modifier.padding(horizontal = Gap.gutter)); Entry(n, { n = it; s.deviceName(it.text) }, android.os.Build.MODEL) } }
        item("more") { Group("More") { Go("ListenBrainz", app.brainz.name?.let { "Connected as $it" } ?: "Keep a public record of what you play") { nav.push(Place(Kind.Brainz)) }; Go("Suggestions and privacy", "Learning, history, backup") { nav.push(Place(Kind.Privacy)) }; Go("Updates", "Version ${BuildConfig.VERSION_NAME}") { nav.push(Place(Kind.Updates)) }; Go("About", "Who made it, and where to report a problem") { nav.push(Place(Kind.About)) }; Go("Terms", "") { app.browse("/terms") }; Go("Privacy policy", "") { app.browse("/privacy") } } }
    }
}

/** What is learned, what is kept, and how to change or take it. */
@Composable fun PrivacyPage(key: String) {
    val app = LocalApp.current; val s = app.settings; val t = app.taste; val run = app.scope; val nav = app.nav; var busy by remember { mutableStateOf(false) }
    fun go(done: String, work: suspend () -> Unit) { if (busy) return; busy = true; run.launch { app.say(try { work(); done } catch (e: ApiProblem) { e.text } catch (_: IOException) { "That file couldn’t be written" } finally { busy = false }) } }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) go("Saved everything Allegra holds about you") { val o = app.api.ask("/api/me/export", own = true) as? JSONObject ?: throw ApiProblem(0, "That didn’t load. Try again."); withContext(Dispatchers.IO) { (app.contentResolver.openOutputStream(uri, "wt") ?: throw IOException()).use { it.write(o.toString(2).toByteArray()) } } } }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri -> if (uri != null) nav.show(Sheet.Seal(uri, true)) }; val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) nav.show(Sheet.Seal(uri, false)) }
    LazyColumn(Modifier.fillMaxSize(), nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Head("Suggestions and privacy") }
        item("learn") { Group("Suggestions") {
            Toggle("Learn from what I play", if (s.learning) "Plays and searches shape what is suggested" else "Nothing new is kept. Turning it off also made your account forget what it learned.", s.learning, !busy) { on -> go(if (on) "Learning is on" else "Learning is off") { t.learn(on) } }
            Say("How adventurous", Type.row, Modifier.padding(start = Gap.gutter, top = 10.dp)); Slide("How adventurous", s.adventure, "Favourites", "New things", { if (it < .1f) "Only favourites" else if (it < .4f) "Mostly favourites" else if (it < .7f) "Half and half" else "Mostly new" }) { s.adventure(it) }
            Choice("Languages", "None chosen means it follows what you play", Settings.LANGUAGES.map { it to name(it) }, { it in s.languages }) { l -> s.languages(if (l in s.languages) s.languages - l else s.languages + l) } } }
        val top = t.book?.topArtists.orEmpty().take(8)
        if (top.isNotEmpty() || t.less.isNotEmpty()) item("who") { Group("What it thinks you like") {
            for ((n, _) in top) Line(n, "Shapes your suggestions", { nav.push(Place(Kind.Artist, n, n)) }) { Pill("Less") { t.lessOf(n, true); app.say("Less of $n from now on") { t.lessOf(n, false) } } }
            for (n in t.less) Line(name(n), "Kept out of suggestions", { t.lessOf(n, false) }) { Pill("Allow") { t.lessOf(n, false) } } } }
        if (t.moods.moods.isNotEmpty()) item("mood") { Say("Moods it remembers music for: ${t.moods.moods.joinToString { it.label.lowercase() }}. It keeps the mood and the artists, never what you said.", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), 4) }
        item("clear") { Group("Clear") {
            Act(Glyph.search, "Clear searches", "", close = false) { nav.show(Sheet.Ask("Clear searches?", "Your recent searches leave this phone.", "Clear") { app.library.forgetSearches(); app.search.forget(); app.say("Searches cleared") }) }
            Act(Glyph.clock, "Clear listening history", "Your numbers start again from zero", close = false) { nav.show(Sheet.Ask("Clear listening history?", "Plays and your listening numbers leave this phone. Likes, playlists and songs stay.", "Clear") { app.library.forgetPlays(); app.say("History cleared") }) }
            Act(Glyph.repeat, "Start suggestions again", "Forgets everything learned about your taste", danger = true, close = false) { nav.show(Sheet.Ask("Start again?", "Plays, moods and the artists you turned down are forgotten here and in your account. Likes, playlists and songs stay.", "Start again") { go("Suggestions start fresh") { t.reset() } }) } } }
        item("backup") { Group("Backup") { Say("One file with your library, history and choices, locked with a password only you know. There is no way to open it without the password.", Type.meta, Modifier.padding(horizontal = Gap.gutter), 4)
            Act(Glyph.download, "Make a backup", "Song files are not included", close = false) { runCatching { save.launch("LuvLyrics backup.luvbackup") }.onFailure { app.say("This phone has no file picker") } }; Act(Glyph.repeat, "Bring a backup back", "Adds to what is here, removes nothing", close = false) { runCatching { open.launch(arrayOf("*/*")) }.onFailure { app.say("This phone has no file picker") } } } }
        if (app.account.signedIn) item("account") { Group("Your Allegra account") { Act(Glyph.download, "Take my data", "Everything the account holds, as a file", close = false) { runCatching { take.launch("allegra-data.json") }.onFailure { app.say("This phone has no file picker") } }
            Act(Glyph.trash, "Delete my account", "Likes, playlists and history, on every device", danger = true, close = false) { nav.show(Sheet.Ask("Delete your account?", "Your likes, playlists, history, shared links and sign-in are erased everywhere. This can’t be undone. Songs downloaded to this phone stay.", "Delete for good") { go("Your account is deleted") { app.api.ask("/api/me", own = true, method = "DELETE"); app.signOut(told = false) } }) } } }
    }
}

/** The password for a backup, asked twice when one is being made: a typing slip would lock it for ever. */
@Composable fun SealSheet(uri: Uri, making: Boolean) {
    val app = LocalApp.current; var a by remember { mutableStateOf("") }; var b by remember { mutableStateOf("") }; var busy by remember { mutableStateOf(false) }; var problem by remember { mutableStateOf<String?>(null) }; val ready = a.length >= (if (making) 8 else 1) && (!making || a == b)
    SheetTitle(if (making) "Choose a password" else "Password for this backup", if (making) "At least 8 characters. Write it down: nobody can open the file without it, not even us." else "The one chosen when the backup was made.")
    Secret(a, "Password") { a = it }; if (making) Secret(b, "The same again") { b = it }
    (problem ?: if (making && b.isNotEmpty() && a != b) "These don’t match yet" else null)?.let { Say(it, Type.meta.copy(color = Ink.danger), Modifier.padding(horizontal = 20.dp, vertical = 4.dp), 2) }
    Pill(if (busy) "One moment" else if (making) "Make backup" else "Bring it back", Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), main = true, enabled = ready && !busy) { busy = true; problem = null
        app.scope.launch { try { if (making) app.say("Backed up ${countOf(app.backup.save(uri, a), "song")}") else app.backup.load(uri, a).let { app.say(if (it.songs + it.likes + it.playlists == 0) "Everything in it was already here" else "Added ${countOf(it.songs, "song")}, ${countOf(it.likes, "like")} and ${countOf(it.playlists, "playlist")}") }; app.nav.show(null) }
            catch (e: IOException) { problem = e.message ?: "That file couldn’t be used" } catch (_: org.json.JSONException) { problem = "This backup is damaged" } finally { busy = false } } }
}
@Composable private fun Secret(v: String, hint: String, set: (String) -> Unit) = Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp).clip(RoundedCornerShape(12.dp)).background(Ink.control).padding(14.dp)) { if (v.isEmpty()) Say(hint, type(16, color = Ink.faint))
    BasicTextField(v, set, Modifier.fillMaxWidth().semantics { contentDescription = hint }, textStyle = type(16), singleLine = true, cursorBrush = SolidColor(Ink.text), visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)) }
