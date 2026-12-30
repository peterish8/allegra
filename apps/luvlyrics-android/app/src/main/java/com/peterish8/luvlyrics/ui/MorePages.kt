package com.peterish8.luvlyrics.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Lyrics
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.text
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.data.Download
import com.peterish8.luvlyrics.data.Join
import com.peterish8.luvlyrics.data.Made
import com.peterish8.luvlyrics.data.PhoneMusic
import com.peterish8.luvlyrics.core.Words
import kotlinx.coroutines.launch
import org.json.JSONObject

/** The pages the first journey does not need. Each group lives in its own file. */
@Composable fun MorePages(p: Place, key: String) { when (p.kind) {
    Kind.Downloads -> DownloadsPage(key); Kind.Phone -> PhonePage(key); Kind.LyricsEditor -> LyricsEditor(p.songs.firstOrNull()); Kind.SharedPlaylist -> SharedPage(p, key)
    Kind.Scan -> ScanPage(p); Kind.Blends -> BlendsPage(key); Kind.Blend -> BlendPage(p, key); Kind.BlendJoin -> BlendJoinPage(p); Kind.Profile -> ProfilePage(key); Kind.Settings -> SettingsPage(p, key); Kind.Privacy -> PrivacyPage(p, key); Kind.Updates -> UpdatesPage(key); Kind.Import -> ImportPage(p, key); Kind.LuvLink -> LuvLinkPage(p, key); Kind.Echo -> EchoPage(key); Kind.Brainz -> BrainzPage(key)
    Kind.Stats -> StatsPage(key); Kind.StatsTop -> StatsTopPage(p, key); Kind.About -> AboutPage(key)
    Kind.WorldCup -> if (p.arg.isEmpty()) WorldCupsPage(key) else WorldCupPage(p, key)
    else -> Column { Head(p.title) }
} }

/** Puts songs on the phone and says so, with a way back. The one call for "Download all", wherever it stands. */
fun keepAll(app: App, songs: List<Song>) { val left = songs.filter { !it.onPhone && it.ref !in app.library.files && app.downloads.of(it) == null }.distinctBy { it.ref }
    if (left.isEmpty()) return app.say(if (songs.any { app.downloads.of(it) != null }) "Already on the way" else "Already on this phone")
    app.downloads.add(left); app.say(if (app.online) "Downloading ${countOf(left.size, "song")}" else "${countOf(left.size, "song")} will download when you’re online") { left.forEach { app.downloads.cancel(it.ref) } } }

@Composable private fun DownloadsPage(key: String) {
    val app = LocalApp.current; val waiting = app.downloads.waiting; val kept = app.library.downloaded; val list = app.nav.list(key); FindAgain(list, key)
    val about by produceState(emptyMap<String, Song>(), waiting.map { it.ref }) { value = waiting.mapNotNull { d -> app.library.row(d.ref)?.let { d.ref to it.song() } }.toMap() }
    val bytes by produceState<Long?>(null, kept.size) { value = app.downloads.bytes() }
    val going = waiting.count { it.state == Download.State.Queued || it.state == Download.State.Running }
    val held = if (going == 0) null else if (!app.online) "Waiting for the network" else if (app.settings.wifiOnly && app.metered) "Waiting for Wi-Fi" else null
    LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Column { Head("Downloads"); if (kept.isNotEmpty() || waiting.isNotEmpty()) Roll(listOfNotNull(countOf(kept.size, "song"), bytes?.takeIf { it > 0 }?.let(::sizeOf)).joinToString(" · "), Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 4.dp)) } }
        if (waiting.isNotEmpty()) { item("w", "head") { Column(Modifier.settles(this)) { Section("On the way", tight = true); Row(Modifier.fillMaxWidth().padding(start = Gap.gutter, end = 8.dp, bottom = 4.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Roll(held ?: if (going == 0) "Paused" else "${countOf(going, "song")} to go", Type.meta, Modifier.weight(1f)); if (waiting.size > 1) Pill(if (going > 0) "Pause all" else "Resume all", icon = if (going > 0) Glyph.pause else Glyph.play) { if (going > 0) app.downloads.pauseAll() else app.downloads.resumeAll() } } } }
            items(waiting, { "w:${it.ref}" }, { "coming" }) { d -> val s = about[d.ref] ?: Song(d.ref, "Song", "")
                Line(s.name, when (d.state) { Download.State.Failed -> d.error ?: "Didn’t download"; Download.State.Running -> "${(d.progress * 100).toInt()}% · ${s.by}"; Download.State.Paused -> "Paused at ${(d.progress * 100).toInt()}%"; else -> held ?: "In line" }, { if (d.state == Download.State.Running || d.state == Download.State.Queued) app.downloads.pause(d.ref) else app.downloads.retry(d.ref) }, Modifier.settles(this), name = "${if (d.state == Download.State.Running || d.state == Download.State.Queued) "Pause" else "Go on with"} ${s.name}", cover = { Cover(s.art(150), Gap.cover) }) {
                    DownloadKey(s, d); IconKey(Glyph.close, "Cancel the download of ${s.name}", size = 16.dp, color = Ink.faint) { app.downloads.cancel(d.ref); app.say("Won’t download ${s.name}") { app.downloads.add(listOf(s)) } } } } }
        if (kept.isNotEmpty()) { item("play") { Strip(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp)) { val here = app.player.from == "Downloads" && app.player.playing; Pill(if (here) "Pause" else "Play", main = true, icon = if (here) Glyph.pause else Glyph.play) { if (here) app.player.toggle() else app.player.play(kept, 0, "Downloads") }; IconKey(Glyph.shuffle, "Shuffle downloads") { app.player.play(kept, kept.indices.random(), "Downloads", true) } } }
            items(kept, { it.ref }, { "song" }) { s -> SongRow(s, Modifier.settles(this)) { app.player.play(kept, kept.indexOf(s), "Downloads") } } }
        else if (waiting.isEmpty()) item("none") { val liked = app.library.liked.orEmpty().filter { !it.onPhone }
            // Something to do, not only a sentence: the likes are what most people want with them.
            Empty("Nothing downloaded", "Songs you download play without a connection. Look for the arrow on a playlist or in a song’s menu.", if (liked.isEmpty()) null else "Download my ${countOf(liked.size, "liked song")}") { keepAll(app, liked) } }
    }
}
fun sizeOf(b: Long): String = when { b >= 1_000_000_000 -> "%.1f GB".format(b / 1e9); b >= 1_000_000 -> "${b / 1_000_000} MB"; else -> "${(b / 1000).coerceAtLeast(0)} KB" }

/** Music files on this phone: ask once, play them, keep some in the Library. */
@Composable private fun PhonePage(key: String) {
    val app = LocalApp.current; val permit = LocalPermit.current; val phone = remember { PhoneMusic(app) }; var allowed by remember { mutableStateOf(phone.granted()) }; var refused by remember { mutableStateOf(false) }
    val songs by produceState<List<Song>?>(null, allowed) { if (allowed) value = phone.songs() }; val saved = app.library.songs.orEmpty().mapTo(HashSet()) { it.ref }
    var asked by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }; var choosing by remember { mutableStateOf(false) }; var chosen by remember { mutableStateOf(emptySet<String>()) }
    val shown = remember(songs, asked.text) { val words = Words.of(asked.text); songs?.filter { words.isEmpty() || Words.match(Words.of("${it.title} ${it.artist} ${it.album.orEmpty()}"), words) } }
    val leave = { choosing = false; chosen = emptySet() }
    BackHandler(choosing) { leave() }
    fun add(these: List<Song>) { app.say("Added ${countOf(these.size, "song")}", app.library.save(these)) }
    LazyColumn(Modifier.fillMaxSize().imePadding(), app.nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Head("On this phone") }
        val all = shown
        if (!allowed) item("ask") { Empty("Play the music already here", if (refused) "LuvLyrics isn’t allowed to see your music. You can change that in the phone’s settings." else "LuvLyrics needs to see your music files. They stay on this phone.", if (refused) "Open settings" else "Allow") { if (refused) app.openSettings() else permit(phone.permission) { allowed = it; refused = !it } } }
        else if (all == null) item("wait") { Waiting() } else if (songs.orEmpty().isEmpty()) item("none") { Empty("No music files found", "Songs you copy to this phone show up here.") }
        else {
            item("find") { Entry(asked, { asked = it }, "Search these songs") }
            item("play") { val left = all.filter { it.ref !in saved }; val picked = left.filter { it.ref in chosen }
                LazyRow(contentPadding = PaddingValues(horizontal = Gap.gutter, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (choosing) {
                        item { Pill("Add ${picked.size}", main = true, enabled = picked.isNotEmpty()) { add(picked); leave() } }
                        item { Pill("Select all", enabled = picked.size < left.size) { chosen = left.mapTo(HashSet()) { it.ref } } }
                        item { Pill("Cancel") { leave() } }
                    } else if (all.isNotEmpty()) {
                        item { Pill("Play", main = true, icon = Glyph.play) { app.player.play(all, 0, "On this phone") } }
                        if (left.isNotEmpty()) { item { Pill("Select") { choosing = true } }; item { Pill("Add all to Library") { add(left) } } }
                    }
                } }
            if (all.isEmpty()) item("nomatch") { Empty("No matches", "No file here matches “${asked.text.trim()}”.") }
            items(all, { it.ref }) { s -> val on = s.ref in saved; val ticked = s.ref in chosen
                val tick = { if (!on) chosen = if (ticked) chosen - s.ref else chosen + s.ref }
                SongRow(s, end = {
                    if (!choosing) IconKey(if (on) Glyph.tick else Glyph.plus, if (on) "Remove from Library" else "Add to Library", color = if (on) Ink.text else Ink.faint) { app.library.save(listOf(s), !on) }
                    else if (on) Say("In Library", Type.meta, Modifier.padding(end = 12.dp))
                    else IconKey(Glyph.tick, "Select ${s.name}", color = if (ticked) Ink.text else Ink.faint.copy(alpha = .3f), state = if (ticked) "Selected" else "Not selected") { tick() }
                }) { if (choosing) tick() else app.player.play(all, all.indexOf(s), "On this phone") } } }
    }
}

/** Words the listener writes, pastes or corrects. Timed lines keep their [m:ss.xx] in front. */
@Composable private fun LyricsEditor(s: Song?) {
    val app = LocalApp.current; if (s == null) return Column { Head("Lyrics") }
    var text by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }; var shift by rememberSaveable { mutableStateOf(0) }; var ready by rememberSaveable { mutableStateOf(false) }; var was by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(s.ref) { if (!ready) { app.words.saved(s.ref)?.let { r -> was = Lyrics.text(JSONObject(r.body)); text = TextFieldValue(was); shift = r.shiftMs }; ready = true } }
    Column(Modifier.fillMaxSize().imePadding()) {
        Head("Edit lyrics") { Pill("Save", main = true, enabled = text.text.isNotBlank()) { app.words.choose(s, Lyrics.parse(text.text, "You"), shift); app.nav.back(); app.say("Lyrics saved") } }
        Say("${s.name} · ${s.by}", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 4.dp))
        Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconKey(Glyph.back, "Words earlier by a tenth of a second") { shift += 100 }; Say(if (shift == 0) "In time" else "%+.1f s".format(shift / 1000f), Type.rowOn); IconKey(Glyph.skip, "Words later by a tenth of a second") { shift -= 100 }
            Box(Modifier.weight(1f)); val t = app.player.takeIf { it.song?.ref == s.ref }
            if (t != null) Pill("Stamp line") { text = stamp(text, t.position()) }; Box(Modifier.padding(4.dp)) { Pill("Find") { app.nav.show(Sheet.LyricsChoices(s)) } }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = LocalEdges.current.bottom)) { Entry(text, { text = it }, "Type or paste the words, one line each", lines = Int.MAX_VALUE); if (was.isNotEmpty()) Box(Modifier.padding(20.dp)) { Pill("Use the original again") { app.words.reset(s); app.nav.back() } } }
    }
}
/** Puts the song's time in front of the line the cursor is on, and moves to the next one. */
private fun stamp(v: TextFieldValue, at: Float): TextFieldValue {
    val t = v.text; val from = t.lastIndexOf('\n', (v.selection.start - 1).coerceAtLeast(0)).let { if (v.selection.start == 0 || it < 0) 0 else it + 1 }; val to = t.indexOf('\n', from).let { if (it < 0) t.length else it }
    val mark = "[%02d:%05.2f] ".format(java.util.Locale.US, at.toInt() / 60, at % 60); val line = mark + t.substring(from, to).replace(Regex("""^(\[\d+:\d+(?:[.:]\d+)?]\s*)+"""), "")
    return TextFieldValue(t.replaceRange(from, to, line), androidx.compose.ui.text.TextRange((from + line.length + 1).coerceAtMost(t.length - (to - from) + line.length)))
}

/** A playlist somebody shared. It is theirs: saving makes a copy. */
@Composable private fun SharedPage(p: Place, key: String) {
    val app = LocalApp.current; val run = rememberCoroutineScope(); val a = load("sh:${p.arg}") { app.share.shared(p.arg) }; val it = a.value
    Songs(key, it?.name ?: "Shared playlist", it?.let { "By ${it.by}" }.orEmpty(), it?.cover ?: it?.songs?.firstOrNull()?.art(500).orEmpty(), it?.songs, a.problem, a.again, extra = {
        if (it != null && it.songs.isNotEmpty()) item("save") { Row(Modifier.fillMaxWidth().padding(Gap.gutter), Arrangement.spacedBy(8.dp)) { Pill("Save a copy", icon = Glyph.plus) { val id = app.library.create(it.name, it.songs); app.nav.push(Place(Kind.Playlist, id, it.name)); app.say("Saved to your playlists") }
            Pill("Report") { app.nav.show(Sheet.Ask("Report this playlist?", "We look at every report. Use this for something illegal, abusive or copied without permission.", "Report") { run.launch { app.say(try { app.api.ask("/api/shared/${app.api.seg(p.arg)}/report", body = JSONObject().put("reason", "other")); "Thanks. We’ll look at it." } catch (e: ApiProblem) { e.text }) } }) } } }
    })
}

/* ---------- sheets ---------- */

@Composable fun MoreSheets(s: Sheet) { when (s) { is Sheet.LyricsChoices -> Choices(s.song); is Sheet.Picture -> PictureSheet(s.song, s.lines); is Sheet.Share -> ShareSheet(s); Sheet.Devices -> DevicesSheet(); Sheet.QueueOptions -> QueueOptions(); Sheet.Voice -> VoiceSheet(); Sheet.SignIn -> SignInSheet(); Sheet.Join -> JoinSheet(); is Sheet.Seal -> SealSheet(s.uri, s.making); else -> Unit } }

/** The first sign-in on a phone that already has music. Nothing is sent until one of these is chosen, and downloads are never touched. */
@Composable private fun JoinSheet() {
    val app = LocalApp.current; val here = app.joining ?: return; val there by produceState<Made?>(null, app.sync.syncedAt) { value = app.library.made(app.account.owner) }; val known = app.sync.arrived
    fun count(m: Made?) = "${countOf(m?.likes ?: 0, "liked song")} and ${countOf(m?.lists ?: 0, "playlist")}"
    SheetTitle("Bring your music together", "This phone has ${count(here)}. " + if (known) "Your account has ${count(there)}." else if (app.online) "Checking your account." else "Your account can’t be reached yet.")
    Act(Glyph.plus, "Keep both", "Everything from this phone and your account, in both places", close = false) { app.join(Join.Both) }
    Act(Glyph.download, "Use my account’s library", "This phone’s likes and playlists are replaced. Songs saved on this phone stay.", close = false) { app.join(Join.Account) }
    Act(Glyph.phone, "Use this phone’s library", "Your account’s likes and playlists are replaced, on the website too", close = false) { app.nav.show(Sheet.Ask("Replace your account’s library?", if (known) "Your account loses ${count(there)} and takes this phone’s instead. This can’t be undone." else "Your account’s likes and playlists are replaced by this phone’s. This can’t be undone.", "Replace it") { app.join(Join.Phone) }) }
}

@Composable private fun Choices(s: Song) {
    val app = LocalApp.current; val a = load("ly:${s.ref}") { app.api.lyricsChoices(s) }; val list = a.value; SheetTitle("Other lyrics", "Pick the words that fit this version of the song.")
    if (list == null) { if (a.problem == null) Waiting(3) else Empty("This didn’t load", a.problem, "Try again", run = a.again) } else if (list.isEmpty()) Empty("Nothing else found", "You can write or paste the words yourself.")
    else LazyColumn { items(list) { o -> val first = o.optJSONArray("lines").objects().map { it.optString("text") }.filter { it.isNotBlank() }.take(2).joinToString(" / "); Line(first, listOfNotNull(o.text("source"), if (o.optString("type") == "synced") "In time with the song" else "Words only").joinToString(" · "), { app.words.choose(s, o); app.nav.show(null); app.say("Lyrics changed") }) } }
    if (app.words.of == s.ref && app.words.lyrics?.synced == true) Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { IconKey(Glyph.back, "Words earlier") { app.words.nudge(s, .25f) }; Say("Words %+.2f s".format(app.words.shift), Type.meta); IconKey(Glyph.skip, "Words later") { app.words.nudge(s, -.25f) } }
}
