package com.peterish8.luvlyrics.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.data.ImportFile
import com.peterish8.luvlyrics.data.Importer
import com.peterish8.luvlyrics.data.SpotifyLink
import kotlinx.coroutines.launch

private enum class From { Old, List, File, Spotify }

/** Bringing music in: from the LuvLyrics that was here before, from a file, or from a connected Spotify. */
@Composable fun ImportPage(key: String) {
    val app = LocalApp.current; var from by rememberSaveable { mutableStateOf<From?>(null) }
    val importer = app.importer; val spotify = app.spotify; val old = app.oldApp
    LaunchedEffect(app.account.owner) { importer.look(); spotify.look(); ListJob.look(app.account.owner) }
    // Coming back from Spotify's page, with or without its link, asks again where things stand.
    LaunchedEffect(from, app.account.owner, app.inFront) { if (from == From.Spotify && app.inFront && app.account.signedIn && !spotify.syncing) spotify.refresh() }
    // Spotify's way back into the app lands here with something to say.
    LaunchedEffect(spotify.message) { if (from == null && spotify.message != null) from = From.Spotify }
    BackHandler(from != null) { from = null }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) importer.open(uri) }
    val pick = { take.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/json", "text/*", "application/vnd.ms-excel", "application/octet-stream")) }
    LazyColumn(Modifier.fillMaxSize(), app.nav.list("$key#${from?.name.orEmpty()}"), PaddingValues(bottom = LocalEdges.current.bottom)) {
        item("head") { Head(when (from) { From.Old -> "From the old LuvLyrics"; From.File -> "From a file"; From.Spotify -> "Spotify"; From.List -> "A list of songs"; null -> "Bring your music in" }) }
        when (from) {
            null -> {
                if (old.waiting || old.last != null) source("old", "The old LuvLyrics", "Songs, likes, playlists and downloads on this phone", Glyph.library) { from = From.Old }
                source("list", "A list of songs", if (ListJob.rows.isEmpty()) "Paste titles from a chat or a note" else "Carry on where you left off", Glyph.words) { from = From.List }
                source("file", "A Spotify download or a CSV", if (importer.step == Importer.Step.Choose) "A ZIP, JSON or CSV file. It stays on this phone." else "Carry on where you left off", Glyph.download) { from = From.File }
                source("spotify", "Connect Spotify", if (spotify.syncing) "Transferring now" else "Bring liked songs and playlists across", Glyph.link) { from = From.Spotify }
            }
            From.Old -> oldFlow(app)
            From.List -> listFlow(app)
            From.File -> if (!app.account.signedIn) signIn(app) else fileFlow(app, pick)
            From.Spotify -> if (!app.account.signedIn) signIn(app) else spotifyFlow(app)
        }
    }
}

private fun LazyListScope.source(key: String, title: String, under: String, icon: androidx.compose.ui.graphics.Path, open: () -> Unit) =
    item(key) { Line(title, under, open, name = "$title. $under", cover = { Cover("", Gap.cover, glyph = icon) }) { Icon(Glyph.forward, 18.dp, Ink.faint, Modifier.padding(end = 14.dp)) } }

private fun LazyListScope.signIn(app: App) = item("signin") {
    Empty("Sign in to bring this over", "Allegra finds your songs for your account, and they follow you to every device.", "Sign in") { app.nav.show(Sheet.SignIn) }
}

private fun LazyListScope.note(key: String, text: String) = item(key) {
    Say(text, Type.meta, Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, 6)
}

private fun LazyListScope.actions(key: String, content: @Composable () -> Unit) = item(key) {
    Row(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(8.dp)) { content() }
}

/** A row that is ticked or not. */
private fun LazyListScope.choice(key: String, title: String, under: String, on: Boolean, art: String = "", toggle: () -> Unit) = item(key) { Choice(title, under, on, art, toggle) }
@Composable private fun Choice(title: String, under: String, on: Boolean, art: String = "", toggle: () -> Unit) =
    Line(title, under, toggle, name = "$title, $under, ${if (on) "chosen" else "not chosen"}", cover = { Cover(art, Gap.cover) }) {
        Box(Modifier.padding(end = 14.dp)) { if (on) Icon(Glyph.tick, 20.dp) else Box(Modifier.padding(10.dp)) }
    }

/* ---------- the old app ---------- */

private fun LazyListScope.oldFlow(app: App) {
    val old = app.oldApp; val result = old.last
    if (result != null) note("result", result.problem ?: "Brought over ${countOf(result.songs, "song")}, ${countOf(result.likes, "like")} and ${countOf(result.playlists, "playlist")}.")
    if (old.busy) note("busy", "Bringing your music over. Downloads stay where they are.")
    else if (old.waiting) {
        if (result == null) note("what", "Your songs, likes, playlists, plays and downloads from before. Nothing of the old app is changed or deleted.")
        actions("go") { Pill(if (result == null) "Bring it over" else "Try again", main = true) { app.scope.launch { old.bring() } } }
    } else actions("library") { Pill("Open Library", main = true) { app.nav.open(Tab.Library) } }
}

/* ---------- a file ---------- */

private fun LazyListScope.fileFlow(app: App, pick: () -> Unit) {
    val job = app.importer; val bundle = job.bundle
    job.problem?.let { note("problem", it) }
    when (job.step) {
        Importer.Step.Choose -> {
            note("how", "Choose the ZIP from Spotify’s “Download your data”, one of its JSON files, or a CSV with title and artist columns. The file is read on this phone and never uploaded.")
            if (job.reading) note("reading", "Reading the file…") else actions("pick") { Pill("Choose a file", main = true, icon = Glyph.plus, onClick = pick) }
        }
        Importer.Step.Preview -> if (bundle != null) {
            if (bundle.truncated) note("cut", "This file is very large. The first 10,000 songs and 200 playlists are shown.")
            if (bundle.skipped > 0) note("skipped", "${countOf(bundle.skipped, "row")} without a song and artist, such as podcasts, will be left out.")
            val wanted = job.wanted
            actions("go") {
                Pill(if (wanted == 0) "Choose what to bring" else if (job.results.isNotEmpty()) "Continue" else "Find ${countOf(wanted, "song")}", main = true, enabled = wanted > 0) { job.match() }
                Pill("Start over") { job.startOver() }
            }
            if (bundle.liked.isNotEmpty()) choice("liked", "Liked songs", countOf(bundle.liked.size, "song"), job.liked) { job.toggleLiked() }
            items(bundle.playlists, { "p:${it.identity}" }) { p -> Choice(p.name, countOf(p.tracks.size, "song"), p.identity in job.lists) { job.toggleList(p.identity) } }
        }
        Importer.Step.Matching -> {
            item("bar") { Progress(job.done, job.total) }
            note("count", "Finding your songs: ${job.done} of ${job.total}. You can leave this page.")
            actions("stop") { Pill("Stop") { job.stop() } }
        }
        Importer.Step.Review -> review(job)
        Importer.Step.Saving -> note("saving", "Saving to your library…")
        Importer.Step.Done -> {
            job.brought?.let { n -> note("done", "Added ${countOf(n.likes, "liked song")} and ${countOf(n.playlists, "new playlist")}. Songs already here were not added twice.") }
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
    note("sum", "${countOf(accepted, "song")} ready to save.")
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
            if (t != null && s != null) Choice(s.name + " · " + s.by, "For ${t.title} · ${t.artist}", m.accepted, s.art(150)) { job.toggle(key) }
        }
    }
    missing(job)
}

private fun LazyListScope.missing(job: Importer) {
    val gone: List<ImportFile.Track> = job.results.entries.filter { it.value.song == null && !it.value.retryable }.mapNotNull { job.track(it.key) }
    if (gone.isEmpty()) return
    item("gone", "head") { Section("Not found") }
    items(gone, { "g:${ImportFile.key(it.title, it.artist)}" }) { t ->
        androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 6.dp).semantics(mergeDescendants = true) {}) { Say(t.title, Type.row); Say(t.artist, Type.meta) }
    }
}

@Composable private fun Progress(done: Int, total: Int) {
    val at by animateFloatAsState(if (total > 0) done.toFloat() / total else 0f, LocalMoves.current.settle(), label = "progress")
    Box(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 8.dp).height(4.dp).clip(CircleShape).background(Ink.control)) {
        Box(Modifier.fillMaxWidth().height(4.dp).graphicsLayer { scaleX = at.coerceIn(0f, 1f); transformOrigin = TransformOrigin(0f, .5f) }.background(Ink.text))
    }
}

/* ---------- a connected Spotify ---------- */

private fun LazyListScope.spotifyFlow(app: App) {
    val link = app.spotify; val status = link.status
    link.message?.let { note("message", it) }
    if (status == null) {
        if (link.busy) item("wait") { Waiting(4) } else actions("again") { Pill("Try again", main = true) { link.refresh() } }
        return
    }
    if (!status.configured) { note("off", "Connecting Spotify isn’t available yet. A Spotify download or a CSV still works."); return }
    if (!status.connected) {
        note("what", "Spotify opens in your browser and asks for permission to read your playlists. Songs are matched to Allegra’s catalog.")
        actions("connect") { Pill(if (link.busy) "Opening Spotify…" else "Connect Spotify", main = true, enabled = !link.busy, icon = Glyph.link) { link.connect() } }
        return
    }
    val chosen = link.sources.count { it.id in link.selected }
    if (link.needsReconnect) actions("reconnect") { Pill("Reconnect Spotify", main = true, enabled = !link.busy && !link.syncing) { link.connect() } }
    actions("go") {
        if (link.syncing) Pill("Stop", icon = Glyph.pause) { link.pause() }
        else {
            Pill(if (chosen == 0) "Choose what to transfer" else "Transfer $chosen", main = true, enabled = chosen > 0 && !link.busy) { link.transfer() }
            Pill("Select all", enabled = link.sources.isNotEmpty()) { link.toggleAll() }
            IconKey(Glyph.repeat, "Refresh playlists", enabled = !link.busy) { link.refresh() }
        }
    }
    if (link.sources.isEmpty()) { if (link.busy) item("wait") { Waiting(4) } else note("none", "Nothing on Spotify to transfer yet.") }
    items(link.sources, { "s:${it.id}" }) { s ->
        val run = link.runs[s.id]
        val under = when {
            s.needsReconnect -> "Reconnect Spotify to include these"
            run?.state == SpotifyLink.State.Waiting -> "Up next"
            run?.state == SpotifyLink.State.Syncing -> "Matching · ${run.added} added"
            run?.state == SpotifyLink.State.Done -> "${run.added} added" + if (run.review > 0) " · ${run.review} not exact, skipped" else ""
            run?.state == SpotifyLink.State.Failed -> run.message
            else -> listOfNotNull(if (s.totalUnknown) "Song count unavailable" else countOf(s.total, "song"), "brought before".takeIf { s.id in status.synced }).joinToString(" · ")
        }
        if (s.needsReconnect) Line(s.name, under, { link.connect() }, name = "${s.name}, $under", cover = { Cover(s.image.orEmpty(), Gap.cover, glyph = Glyph.heart) })
        else Choice(s.name, under, s.id in link.selected, s.image.orEmpty()) { link.toggle(s.id) }
    }
    choice("daily", "Check daily for new songs", "For what you have transferred", status.daily) { if (!link.busy) link.daily(!status.daily) }
    actions("out") {
        Pill("Disconnect Spotify", enabled = !link.busy && !link.syncing) {
            app.nav.show(Sheet.Ask("Disconnect Spotify?", "Your playlists and likes stay. Daily checks stop.", "Disconnect") { link.disconnect() })
        }
    }
}
