package com.peterish8.luvlyrics.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.data.SongList
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** A pasted list being matched. It outlives the page, so leaving it doesn't lose the work. */
object ListJob {
    /** [matches] is null while the line is being looked up. */
    data class Row(val entry: SongList.Entry, val query: String, val matches: List<Song>? = null, val at: Int = 0, val skipped: Boolean = false) { val song get() = matches?.getOrNull(at)?.takeIf { !skipped } }
    var text by mutableStateOf(TextFieldValue())
    var rows by mutableStateOf<List<Row>>(emptyList()); private set
    var offline by mutableStateOf(false); private set
    private var job: Job? = null
    private var owner: String? = null

    /** Another listener never sees this one's list. */
    fun look(now: String) { if (owner != null && owner != now) clear(); owner = now }
    fun clear() { job?.cancel(); rows = emptyList(); text = TextFieldValue(); offline = false }
    fun back() { job?.cancel(); rows = emptyList() }
    fun change(i: Int, to: (Row) -> Row) { rows = rows.mapIndexed { at, r -> if (at == i) to(r) else r } }

    fun find(app: App) { job?.cancel(); rows = SongList.parse(text.text).map { Row(it, it.query) }; look(app); }
    /** Looks up every line still waiting, two at a time. */
    fun look(app: App) {
        job?.cancel(); offline = false
        job = app.scope.launch {
            val left = ArrayDeque(rows.indices.filter { rows[it].matches == null })
            coroutineScope { repeat(2) { launch { while (!offline) { val i = left.removeFirstOrNull() ?: break
                try { val found = app.api.search(rows[i].query, 5).distinctBy { it.ref }; change(i) { it.copy(matches = found, at = 0) } }
                catch (e: ApiProblem) { if (e.offline) offline = true else change(i) { it.copy(matches = emptyList()) } } } } } }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class) fun LazyListScope.listFlow(app: App) {
    val rows = ListJob.rows
    if (rows.isEmpty()) {
        item("paste") { val n = remember(ListJob.text.text) { SongList.parse(ListJob.text.text).size }; Column {
            Entry(ListJob.text, { ListJob.text = it }, "One song on each line", lines = 10)
            Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp)) {
                if (ListJob.text.text.isEmpty()) Pill("Paste") { val t = app.share.pasted(); if (t.isBlank()) app.say("There is nothing to paste") else ListJob.text = filled(t) } else Pill("Clear") { ListJob.text = TextFieldValue() }
                Pill(if (n == 0) "Find songs" else "Find ${countOf(n, "song")}", Modifier.weight(1f), true, n > 0) { ListJob.find(app) } }
            Say("“Title - Artist” is best, a title alone works too. Up to ${SongList.LIMIT} songs.", Type.meta, Modifier.padding(horizontal = 32.dp, vertical = 6.dp), 4)
        } }
        return
    }
    val ready = rows.count { it.song != null }; val looking = rows.count { it.matches == null }
    item("landing") { Landing(rows.mapNotNull { it.song?.art(150) }) }
    // The line of progress closes softly once it is full, so nothing under it jumps.
    item("sum") { Column(Modifier.animateContentSize(LocalMoves.current.settle())) { if (looking > 0) Progress(rows.size - looking, rows.size, "Looking for your songs")
        Roll(if (ListJob.offline) "The connection dropped. What was found is kept." else if (looking > 0) "Looking: ${rows.size - looking} of ${rows.size}" else "${countOf(ready, "song")} ready. Tap a line to change it.", Type.meta, Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 6.dp)) } }
    item("go") { FlowRow(Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
        if (ListJob.offline) Pill("Try again", main = true) { ListJob.look(app) } else Pill("Save ${countOf(ready, "song")}", main = true, enabled = ready > 0 && looking == 0) { app.nav.show(Sheet.ListSave) }
        Pill("Edit the list") { ListJob.back() }
    } }
    itemsIndexed(rows, { i, _ -> "l:$i" }) { i, r ->
        val s = r.matches?.getOrNull(r.at)
        val under = if (r.matches == null) "Looking" else if (s == null) "Not found · tap to search again" else if (r.skipped) "Left out" else "${s.name} · ${s.by}"
        Line(r.entry.query, under, { app.nav.show(Sheet.ListRow(i)) }, dim = r.skipped, name = "${r.entry.query}. $under", cover = { Cover(s?.art(150).orEmpty(), Gap.cover) }) {
            if (s != null) IconKey(if (r.skipped) Glyph.plus else Glyph.close, if (r.skipped) "Put ${r.entry.title} back" else "Leave out ${r.entry.title}", color = Ink.faint, size = 18.dp) { ListJob.change(i) { it.copy(skipped = !it.skipped) } } }
    }
}

/** Another match for one line. */
@Composable fun ListRow(i: Int) {
    val app = LocalApp.current; val r = ListJob.rows.getOrNull(i) ?: return; var find by remember { mutableStateOf(filled(r.query)) }
    val again = { val q = find.text.trim(); if (q.isNotEmpty()) { ListJob.change(i) { it.copy(query = q, matches = null, skipped = false) }; ListJob.look(app) } }
    Column {
        SheetTitle(r.entry.query, "Pick the right song.")
        Entry(find, { find = it }, "Search again", done = again); Pill("Search", Modifier.padding(horizontal = 20.dp, vertical = 4.dp), onClick = again)
        LazyColumn(Modifier.weight(1f, false)) {
            val list = r.matches
            if (list == null) item("w") { Waiting(3) } else if (list.isEmpty()) item("n") { Empty("Nothing found", "Try other words.") }
            else items(list, { it.ref }) { s -> val on = list.indexOf(s) == r.at && !r.skipped; Line(s.name, s.by, { ListJob.change(i) { it.copy(at = list.indexOf(s), skipped = false) }; app.nav.show(null) }, name = "Use ${s.name} by ${s.by}", cover = { Cover(s.art(150), Gap.cover) }) { Mark(on) } }
        }
        Act(Glyph.close, "Leave this line out") { ListJob.change(i) { it.copy(skipped = true) } }
    }
}

/** Where the whole list goes: a new playlist or one that is there, downloaded too if wanted. */
@Composable fun ListSave() {
    val app = LocalApp.current; val lib = app.library; val songs = ListJob.rows.mapNotNull { it.song }.distinctBy { it.ref }
    var name by remember { mutableStateOf(TextFieldValue()) }; var keep by remember { mutableStateOf(false) }
    fun done(id: String, title: String) { if (keep) app.downloads.add(songs); ListJob.clear(); app.nav.push(Place(Kind.Playlist, id, title)); app.say("Saved ${countOf(songs.size, "song")}") }
    val make = { val title = name.text.trim().ifEmpty { "New playlist" }; done(lib.create(title, songs), title) }
    Column {
        SheetTitle("Save ${countOf(songs.size, "song")}")
        Act(Glyph.download, "Download them too", on = keep, close = false) { keep = !keep }
        Entry(name, { name = it }, "New playlist name", done = make); Pill("Create playlist", Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth(), true, onClick = make)
        LazyColumn(Modifier.weight(1f, false)) { items(lib.playlists.orEmpty(), { it.id }) { p -> Line(p.name, countOf(p.songs, "song"), { lib.addTo(p.id, songs); done(p.id, p.name) }, name = "Add to ${p.name}", cover = { PlaylistCover(p.id, p.cover, Gap.cover) }) } }
    }
}
