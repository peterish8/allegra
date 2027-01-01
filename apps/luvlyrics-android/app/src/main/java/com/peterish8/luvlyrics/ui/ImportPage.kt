package com.peterish8.luvlyrics.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.data.ImportFile
import com.peterish8.luvlyrics.data.Importer
import com.peterish8.luvlyrics.data.SpotifyLink
import kotlinx.coroutines.launch

/** The ways in. Each has a page of its own, and the sign on its tile grows into the head of that page. */
private enum class From(val arg: String, val title: String, val about: String, val icon: Path, val tint: Color) {
    Spotify("spotify", "Import with Spotify", "Bring liked songs and playlists across in a couple of taps. Spotify opens in your browser once and asks whether they may be read.", Glyph.link, Part.Voice.tint),
    File("file", "A file", "The ZIP from Spotify�?Ts �?oDownload your data�??, one of its JSON files, or a table with titles and artists. The file stays on this phone; only titles and artists are looked up.", Glyph.download, Part.Touch.tint),
    List("list", "A list of songs", "Paste titles from a chat, a note or a top ten. Each line is looked up, and you see what was found before anything is saved.", Glyph.words, Part.Words.tint),
    Old("old", "The old LuvLyrics", "Your songs, likes, playlists, plays and downloads from before. Nothing of the old app is changed or deleted.", Glyph.phone, Part.Sound.tint),
}

/** Bringing music in: from the LuvLyrics that was here before, a pasted list, a file, or a connected Spotify. */
@Composable fun ImportPage(p: Place, key: String) {
    val app = LocalApp.current; val importer = app.importer; val spotify = app.spotify; val from = From.entries.firstOrNull { it.arg == p.arg }
    LaunchedEffect(app.account.owner) { importer.look(); spotify.look(); ListJob.look(app.account.owner) }
    // Coming back from Spotify's page, with or without its link, asks again where things stand.
    LaunchedEffect(from, app.account.owner, app.inFront) { if (from == From.Spotify && app.inFront && app.account.signedIn && !spotify.syncing) spotify.refresh() }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) importer.open(uri) }
    val pick = { runCatching { take.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/json", "text/*", "application/vnd.ms-excel", "application/octet-stream")) }.onFailure { app.say("This phone has no file picker") }; Unit }
    // Flat and dark. The only colour is the small sign of the way in; ticks, bars and numbers are white.
    CompositionLocalProvider(LocalTint provides Ink.text) { LazyColumn(Modifier.fillMaxSize().imePadding(), app.nav.list(key), PaddingValues(bottom = LocalEdges.current.bottom)) {
        if (from == null) {
            item("head") { Crest(p.key, Glyph.library, Part.Lists.tint, "Bring your music in", "Whatever comes in is added to what is here. Nothing of yours is replaced.") }
            item("ways") { Ways(app) }
            item("backup") { Slab(Modifier.padding(top = 7.dp), Part.Taste.tint) { Way("A LuvLyrics backup", "The locked file you made on another phone", Glyph.lock, Place(Kind.Privacy, "backup")) } }
            return@LazyColumn
        }
        // Once it is under way the page is about the songs, not about how it works.
        val under = when (from) { From.File -> importer.step == Importer.Step.Choose; From.List -> ListJob.rows.isEmpty(); else -> true }
        item("head") { Crest(p.key, from.icon, from.tint, from.title, if (under) from.about else "") }
        when (from) { From.Old -> oldFlow(app); From.List -> listFlow(app); From.File -> if (app.account.signedIn) fileFlow(app, pick) else signIn(app); From.Spotify -> if (app.account.signedIn) spotifyFlow(app) else signIn(app) }
    } }
}

/** The ways in as tiles, two beside each other, or under each other when the words are large. */
@Composable private fun Ways(app: App) { val old = app.oldApp
    val all = From.entries.filter { it != From.Old || old.waiting || old.last != null }.map { f -> f to when (f) { From.Old -> if (old.waiting) "Everything you had, already on this phone" else "It has all arrived"; From.List -> if (ListJob.rows.isEmpty()) "Pasted from a chat or a note" else "Carry on where you left off"
        From.File -> if (app.importer.step == Importer.Step.Choose) "Spotify’s own download, or a table" else "Carry on where you left off"; From.Spotify -> if (app.spotify.syncing) "Bringing it over now" else "Playlists and liked songs" } }
    val across = if (LocalDensity.current.fontScale >= 1.3f) 1 else 2
    Column(Modifier.padding(horizontal = Gap.gutter), Arrangement.spacedBy(10.dp)) { for (row in all.chunked(across)) Row(Modifier.height(IntrinsicSize.Max), Arrangement.spacedBy(10.dp)) { for ((f, under) in row) Tile(f, under, Modifier.weight(1f).fillMaxHeight()) } }
}
@Composable private fun Tile(f: From, under: String, modifier: Modifier) { val lift = rememberLift(); val to = Place(Kind.Import, f.arg)
    Column(modifier.heightIn(min = 158.dp).press("${f.title}. $under", RoundedCornerShape(Bend.card), give = .97f) { lift.open(to) }.background(Ink.glass).rim(Bend.card).padding(16.dp), Arrangement.SpaceBetween) {
        Sign(f.icon, f.tint, 48.dp, Modifier.leaves(lift, to))
        Column(Modifier.padding(top = 18.dp)) { Say(f.title, type(16, FontWeight.SemiBold, line = 21f), lines = 2); Say(under, Type.meta, Modifier.padding(top = 2.dp), 4) } }
}

private fun LazyListScope.signIn(app: App) = item("signin") { Slab { SlabTitle("This one needs your account", "Allegra finds your songs for your account, and they follow you to every device."); Pill("Sign in", Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), main = true) { app.nav.show(Sheet.SignIn) } } }

private fun LazyListScope.note(key: String, text: String) = item(key) {
    Say(text, Type.meta, Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, 6)
}
@OptIn(ExperimentalLayoutApi::class) private fun LazyListScope.actions(key: String, content: @Composable () -> Unit) = item(key) {
    FlowRow(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { content() }
}

/** A row that is ticked or not, for a finger, a keyboard and a screen reader alike. */
private fun LazyListScope.pick(key: String, title: String, under: String, on: Boolean, art: String = "", glyph: Path = Glyph.disc, toggle: () -> Unit) = item(key) { Pick(title, under, on, art, glyph, toggle) }
@Composable private fun Pick(title: String, under: String, on: Boolean, art: String = "", glyph: Path = Glyph.disc, toggle: () -> Unit) =
    Row(Modifier.fillMaxWidth().toggleable(on, role = Role.Checkbox) { toggle() }.heightIn(min = Gap.row).padding(horizontal = Gap.gutter, vertical = 6.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        Cover(art, Gap.cover, glyph = glyph); Column(Modifier.weight(1f)) { Say(title, Type.row, lines = 2); Say(under, Type.meta, lines = 3) }; Tick(on) }

/** What came over, counted up in front of the listener. */
private fun LazyListScope.brought(key: String, vararg what: Pair<Int, String>) = item(key) { val words = what.joinToString(", ") { (n, w) -> countOf(n, w) }
    Slab(Modifier.clearAndSetSemantics { contentDescription = "Brought over: $words"; liveRegion = LiveRegionMode.Polite }) { Row(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(8.dp)) { for ((n, w) in what) Column(Modifier.weight(1f)) {
        Counted(n); Say(countOf(n, w).substringAfter(' '), Type.meta, lines = 2) } } } }
@Composable private fun Counted(n: Int) { val moves = LocalMoves.current; val k = remember { Animatable(0f) }; LaunchedEffect(n) { k.animateTo(n.toFloat(), moves.count()) }; Say("%,d".format(kotlin.math.round(k.value).toInt()), type(30, FontWeight.Bold, LocalTint.current, 36f)) }

private const val ACROSS = 6
/**
 * The real covers of what was found, set down one after another in two rows. A new one takes the place of the oldest, so
 * nothing else moves, and the places still empty are drawn as hair lines.
 */
@Composable internal fun Landing(arts: List<String>) { val moves = LocalMoves.current; val all = arts.filter { it.isNotEmpty() }.distinct(); val places = ACROSS * 2
    Column(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 8.dp).clearAndSetSemantics { }, Arrangement.spacedBy(6.dp)) {
        for (row in 0 until 2) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
            for (i in row * ACROSS until (row + 1) * ACROSS) BoxWithConstraints(Modifier.weight(1f).aspectRatio(1f).border(1.dp, Color.White.copy(alpha = .08f), RoundedCornerShape(Bend.small))) {
                // The last one that belongs in this place.
                val art = if (i >= all.size) null else all[i + (all.size - 1 - i) / places * places]
                if (art != null) key(art) { val k = remember { Animatable(if (moves.calm) 1f else 0f) }; LaunchedEffect(Unit) { k.animateTo(1f, moves.release()) }
                    Cover(art, maxWidth, Modifier.graphicsLayer { val e = k.value; scaleX = 1.22f - .22f * e; scaleY = scaleX; alpha = e.coerceIn(0f, 1f) }.background(Ink.raised, RoundedCornerShape(Bend.small))) }
            } } } }

/** The way through an import in three steps: what is done is ticked, where it stands now is white. */
@Composable private fun Steps(now: Int) { val names = listOf("Choose", "Match", "Done")
    Row(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 8.dp).clearAndSetSemantics { contentDescription = "Step ${now + 1} of 3: ${names[now]}" }.drawBehind { val y = 12.dp.toPx(); val third = size.width / 3; val gap = 22.dp.toPx()
        for (i in 0..1) drawLine(Color.White.copy(alpha = if (i < now) .6f else .14f), Offset(third * (i + .5f) + gap, y), Offset(third * (i + 1.5f) - gap, y), 1.dp.toPx()) }) {
        for ((i, name) in names.withIndex()) Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
            val done = i < now || now == 2
            Box(Modifier.size(24.dp).drawBehind { val r = size.minDimension / 2
                if (done) { drawCircle(Color.White.copy(alpha = .14f)); val g = 16.dp.toPx(); glyph(Glyph.tick, Offset(r - g / 2, r - g / 2), g, width = 2.2f) }
                else { drawCircle(Color.White.copy(alpha = if (i == now) .9f else .22f), r - 1.dp.toPx(), style = Stroke(1.5.dp.toPx())); if (i == now) drawCircle(Ink.text, 5.dp.toPx()) } })
            Say(name, type(13, FontWeight.SemiBold, if (i == now) Ink.text else Ink.soft, align = TextAlign.Center))
        } } }

/** One honest number, large, with what it counts. */
@OptIn(ExperimentalLayoutApi::class) @Composable private fun Tally(n: Int, words: String) {
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 4.dp).clearAndSetSemantics { contentDescription = "${"%,d".format(n)} $words" }, Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.Bottom) {
        Say("%,d".format(n), type(56, FontWeight.Bold, line = 62f)); Say(words, type(17, color = Ink.soft), Modifier.padding(bottom = 10.dp), 2) } }

/** How far a long job is. */
@Composable internal fun Progress(done: Int, total: Int, said: String) { val tint = LocalTint.current; val at = animateFloatAsState(if (total > 0) done.toFloat() / total else 0f, LocalMoves.current.settle(), label = "progress")
    Box(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 8.dp).height(20.dp).semantics { contentDescription = said; progressBarRangeInfo = ProgressBarRangeInfo(if (total > 0) done.toFloat() / total else 0f, 0f..1f) }.drawBehind { val h = 6.dp.toPx(); val y = size.height / 2; val x = (size.width * at.value.coerceIn(0f, 1f)).coerceAtLeast(h)
        drawRoundRect(Color.White.copy(alpha = .12f), Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2)); drawRoundRect(tint, Offset(0f, y - h / 2), Size(x, h), CornerRadius(h / 2)) })
}

/* ---------- the old app ---------- */

private fun LazyListScope.oldFlow(app: App) {
    val old = app.oldApp; val result = old.last
    if (result != null) if (result.problem != null) note("problem", result.problem) else brought("result", result.songs to "song", result.likes to "like", result.playlists to "playlist")
    if (old.busy) { note("busy", "Bringing your music over. Downloads stay where they are."); item("wait") { Waiting(4, "Bringing your music over") } }
    else if (old.waiting) actions("go") { Pill(if (result == null) "Bring it over" else "Try again", main = true) { app.scope.launch { old.bring { app.player.adopt(it.songs, it.at, it.second) } } } }
    else actions("library") { Pill("Open Library", main = true) { app.nav.open(Tab.Library) } }
}

/* ---------- a file ---------- */

private fun LazyListScope.fileFlow(app: App, pick: () -> Unit) {
    val job = app.importer; val bundle = job.bundle
    job.problem?.let { item("problem") { Say(it, Type.row.copy(color = Ink.danger), Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, 6) } }
    item("steps") { Steps(when (job.step) { Importer.Step.Choose, Importer.Step.Preview -> 0; Importer.Step.Matching, Importer.Step.Review -> 1; else -> 2 }) }
    when (job.step) {
        Importer.Step.Choose -> if (job.reading) item("reading") { Waiting(4, "Reading the file") } else actions("pick") { Pill(if (job.problem == null) "Choose a file" else "Choose another file", main = true, icon = Glyph.plus, onClick = pick) }
        Importer.Step.Preview -> if (bundle != null) {
            if (bundle.truncated) note("cut", "This file is very large. The first 10,000 songs and 200 playlists are shown.")
            if (bundle.skipped > 0) note("skipped", "${countOf(bundle.skipped, "row")} without a song and artist, such as podcasts, will be left out.")
            val wanted = job.wanted
            actions("go") {
                Pill(if (wanted == 0) "Choose what to bring" else if (job.results.isNotEmpty()) "Continue" else "Find ${countOf(wanted, "song")}", main = true, enabled = wanted > 0) { job.match() }
                Pill("Start over") { job.startOver() }
            }
            if (bundle.liked.isNotEmpty()) pick("liked", "Liked songs", countOf(bundle.liked.size, "song"), job.liked, glyph = Glyph.heart) { job.toggleLiked() }
            items(bundle.playlists, { "p:${it.identity}" }) { p -> Pick(p.name, countOf(p.tracks.size, "song"), p.identity in job.lists, glyph = Glyph.library) { job.toggleList(p.identity) } }
        }
        Importer.Step.Matching -> {
            item("matching") { Slab(Modifier.padding(top = 8.dp)) {
                Tally(job.results.values.count { it.song != null }, "of ${"%,d".format(job.total)} found")
                Progress(job.done, job.total, "Finding your songs")
                Roll("${"%,d".format(job.done)} of ${"%,d".format(job.total)} looked up", Type.meta, Modifier.padding(horizontal = Gap.gutter))
                Landing(job.results.values.mapNotNull { it.song?.art(150) }) } }
            note("leave", "You can leave this page. It goes on.")
            actions("stop") { Pill("Stop") { job.stop() } }
        }
        Importer.Step.Review -> review(job)
        Importer.Step.Saving -> item("saving") { Waiting(4, "Saving to your library") }
        Importer.Step.Done -> {
            job.brought?.let { n -> brought("done", n.likes to "liked song", n.playlists to "new playlist"); note("twice", "Songs that were already here were not added twice.") }
            actions("after") { Pill("Open Library", main = true) { app.nav.open(Tab.Library) }; Pill("Import another file") { job.startOver() } }
            missing(job)
        }
    }
}

private fun LazyListScope.review(job: Importer) {
    val rows = job.results.entries.toList()
    val accepted = rows.count { it.value.accepted && it.value.song != null }
    val check = rows.filter { it.value.close && !it.value.retryable }
    val later = rows.count { it.value.retryable }
    item("landing") { Landing(rows.mapNotNull { it.value.song?.takeIf { _ -> it.value.accepted }?.art(150) }) }
    item("sum") { Roll("${countOf(accepted, "song")} ready to save", Type.section, Modifier.padding(horizontal = Gap.gutter, vertical = 4.dp)) }
    if (later > 0) note("later", "${countOf(later, "song")} couldn’t be looked up just now.")
    actions("go") {
        Pill("Save", main = true, enabled = accepted > 0) { job.save() }
        if (later > 0) Pill("Try those again") { job.match() }
        Pill("Start over") { job.startOver() }
    }
    if (check.isNotEmpty()) {
        item("check", "head") { Section("Check these") }
        note("why", "Close, but not certainly the same recording. Tick the ones that are right.")
        if (check.any { !it.value.accepted }) actions("all") { Pill("Tick all") { job.acceptAll() } }
        items(check, { "c:${it.key}" }) { (key, m) ->
            val t = job.track(key); val s = m.song
            if (t != null && s != null) Pick(s.name + " · " + s.by, "For ${t.title} · ${t.artist}", m.accepted, s.art(150)) { job.toggle(key) }
        }
    }
    missing(job)
}

private fun LazyListScope.missing(job: Importer) {
    val gone: List<ImportFile.Track> = job.results.entries.filter { it.value.song == null && !it.value.retryable }.mapNotNull { job.track(it.key) }
    if (gone.isEmpty()) return
    item("gone", "head") { Section("Not found") }
    items(gone, { "g:${ImportFile.key(it.title, it.artist)}" }) { t ->
        Column(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 6.dp).semantics(mergeDescendants = true) {}) { Say(t.title, Type.row, lines = 2); Say(t.artist, Type.meta, lines = 2) }
    }
}

/* ---------- a connected Spotify ---------- */

/** The pictures of the playlists on their way. One that has come over is ticked, the one being read stands bright, the rest wait. */
@OptIn(ExperimentalLayoutApi::class) @Composable private fun Pile(link: SpotifyLink) {
    FlowRow(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 8.dp).clearAndSetSemantics { }, Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        for (s in link.sources) { val state = link.runs[s.id]?.state ?: continue
            Box(Modifier.size(56.dp), Alignment.BottomEnd) {
                Cover(s.image.orEmpty(), 56.dp, Modifier.alpha(if (state == SpotifyLink.State.Waiting) .35f else 1f).then(if (state == SpotifyLink.State.Syncing) Modifier.border(1.dp, Color.White.copy(alpha = .8f), RoundedCornerShape(Bend.small)) else Modifier), glyph = if (s.liked) Glyph.heart else Glyph.library)
                if (state == SpotifyLink.State.Done || state == SpotifyLink.State.Failed) Box(Modifier.padding(3.dp).size(20.dp).background(Ink.ground, CircleShape), Alignment.Center) { Icon(if (state == SpotifyLink.State.Done) Glyph.tick else Glyph.close, 14.dp) }
            } } } }

private fun LazyListScope.spotifyFlow(app: App) {
    val link = app.spotify; val status = link.status
    link.message?.let { note("message", it) }
    if (status == null) {
        if (link.busy) item("wait") { Waiting(4, "Asking how things stand") } else actions("again") { Pill("Try again", main = true) { link.refresh() } }
        return
    }
    if (!status.configured) { item("off") { Slab { SlabTitle("Not here yet", "Connecting Spotify isn’t available yet. Its own download, or a table of songs, works today."); Way("Bring a file instead", "Spotify’s “Download your data” ZIP", From.File.icon, Place(Kind.Import, From.File.arg), tint = From.File.tint) } }; return }
    if (!status.connected) {
        actions("connect") { Pill(if (link.busy) "Opening Spotify" else "Connect Spotify", main = true, enabled = !link.busy, icon = Glyph.link) { link.connect() } }
        return
    }
    val chosen = link.sources.count { it.id in link.selected }
    val runs = link.runs.values; val over = runs.count { it.state == SpotifyLink.State.Done || it.state == SpotifyLink.State.Failed }; val added = runs.sumOf { it.added }
    val finished = !link.syncing && runs.isNotEmpty() && over == runs.size
    item("steps") { Steps(if (link.syncing) 1 else if (finished) 2 else 0) }
    if (link.needsReconnect) actions("reconnect") { Pill("Reconnect Spotify", main = true, enabled = !link.busy && !link.syncing) { link.connect() } }
    if (link.syncing || finished) item("bar") { Slab(Modifier.padding(top = 8.dp)) {
        val now = link.runs.entries.firstOrNull { it.value.state == SpotifyLink.State.Syncing }?.key?.let { id -> link.sources.firstOrNull { it.id == id }?.name }
        Tally(added, countOf(added, "song").substringAfter(' ') + if (link.syncing) " added so far" else " added")
        if (link.syncing) Progress(over, runs.size, if (now != null) "Bringing $now over" else "Bringing your playlists over")
        Say(if (link.syncing && now != null) "Bringing $now · $over of ${countOf(runs.size, "playlist")} done" else "$over of ${countOf(runs.size, "playlist")} done", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 4.dp), 2)
        Pile(link) } }
    val available = link.sources.count { !it.needsReconnect }
    actions("go") {
        if (link.syncing) Pill("Stop", icon = Glyph.pause) { link.pause() }
        else {
            Pill(if (chosen == 0) "Bring everything over" else "Bring $chosen over", main = !link.needsReconnect, enabled = (chosen > 0 || available > 0) && !link.busy) { link.transfer() }
            Pill(if (chosen > 0 && chosen == available) "Choose none" else "Choose all", enabled = available > 0) { link.toggleAll() }
            IconKey(Glyph.repeat, "Look for new playlists", enabled = !link.busy) { link.refresh() }
        }
    }
    if (link.sources.isEmpty()) { if (link.busy) item("wait") { Waiting(4, "Getting your playlists") } else note("none", "Nothing on Spotify to bring over yet.") }
    items(link.sources, { "s:${it.id}" }) { s ->
        val run = link.runs[s.id]
        val under = when {
            s.needsReconnect -> "Reconnect Spotify to include these"
            run?.state == SpotifyLink.State.Waiting -> "Up next"
            run?.state == SpotifyLink.State.Syncing -> "Finding the songs · ${run.added} added"
            run?.state == SpotifyLink.State.Done -> "${run.added} added" + if (run.review > 0) " · ${run.review} not exact, left out" else ""
            run?.state == SpotifyLink.State.Failed -> run.message
            else -> listOfNotNull(if (s.totalUnknown) "Song count unavailable" else countOf(s.total, "song"), "brought before".takeIf { s.id in status.synced }).joinToString(" · ")
        }
        if (s.needsReconnect) Line(s.name, under, { link.connect() }, name = "${s.name}, $under", cover = { Cover(s.image.orEmpty(), Gap.cover, glyph = Glyph.heart) })
        else Pick(s.name, under, s.id in link.selected, s.image.orEmpty(), if (s.liked) Glyph.heart else Glyph.library) { link.toggle(s.id) }
    }
    item("daily") { Slab(Modifier.padding(top = 8.dp)) { Toggle("Look for new songs every day", "In the playlists you have brought over", status.daily, !link.busy) { link.daily(it) }
        Act(Glyph.close, "Disconnect Spotify", "Your playlists and likes stay here", danger = true, close = false) { if (!link.busy && !link.syncing) app.nav.show(Sheet.Ask("Disconnect Spotify?", "Your playlists and likes stay. The daily look for new songs stops.", "Disconnect") { link.disconnect() }) } } }
}
