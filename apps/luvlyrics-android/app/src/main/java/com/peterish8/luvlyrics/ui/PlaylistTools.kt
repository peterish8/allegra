package com.peterish8.luvlyrics.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.peterish8.luvlyrics.core.countOf
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Words
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.data.Covers
import com.peterish8.luvlyrics.data.found
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The catalog's answer to [query], asked once the typing has paused. Null while it is on its way. */
@Composable fun catalog(query: String): Pair<List<Song>?, String?> {
    val app = LocalApp.current; var got by remember { mutableStateOf<List<Song>?>(null) }; var bad by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(query, app.online) {
        bad = null; got = null; if (Words.letters(query.trim()) < 2) { got = emptyList(); return@LaunchedEffect }
        delay(350); try { got = app.api.search(query.trim(), 20).distinctBy { it.ref } } catch (e: ApiProblem) { got = emptyList(); bad = if (e.offline) "Connect to the internet to search everywhere." else e.text }
    }
    return got to bad
}

/** Asks for one photo and hands back the app's own copy of it. */
@Composable fun photoPicker(got: (String) -> Unit): () -> Unit {
    val app = LocalApp.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) app.scope.launch { val path = Covers.keep(app, uri); if (path != null) got(path) else app.say("That picture couldn’t be read") } }
    return { runCatching { ask.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }.onFailure { Toast.makeText(app, "There is no photo picker on this phone", Toast.LENGTH_SHORT).show() } }
}

/** Songs to put in a playlist. A tap adds or takes out at once, like "Add to playlist" does. As covers or as rows. */
@Composable fun AddSongs(id: String) {
    val app = LocalApp.current; val lib = app.library; val inside by remember(id) { lib.songsOf(id) }.collectAsState(emptyList()); val here = inside.mapTo(HashSet()) { it.ref }
    var find by remember { mutableStateOf(TextFieldValue()) }; var grid by rememberSaveable { mutableStateOf(false) }; val across = if (LocalDensity.current.fontScale >= 1.3f) 2 else 3
    val own = remember(lib.liked, lib.songs, lib.downloaded) { (lib.liked.orEmpty() + lib.songs.orEmpty() + lib.downloaded).distinctBy { it.ref } }; val mine = remember(own, find.text) { found(own, find.text) }
    val (more, problem) = catalog(find.text); val rest = more.orEmpty().filter { c -> mine.none { it.ref == c.ref } }
    val put = { s: Song -> if (s.ref in here) lib.takeFrom(id, s) else lib.addTo(id, listOf(s)) }
    Column {
        Row(Modifier.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f).padding(vertical = 6.dp)) { Title("Add songs"); Roll("${countOf(inside.size, "song")} in this playlist", Type.meta) }
            IconKey(if (grid) Glyph.rows else Glyph.grid, if (grid) "Show as a list" else "Show as a grid", size = 20.dp) { grid = !grid } }
        Entry(find, { find = it }, "Find a song")
        LazyColumn(Modifier.weight(1f, false)) {
            fun rows(list: List<Song>, tag: String) = if (grid) items(list.chunked(across), { "$tag#${it.first().ref}" }) { r -> Row(Modifier.padding(horizontal = 20.dp, vertical = 6.dp), Arrangement.spacedBy(10.dp)) { for (s in r) Pickable(s, s.ref in here, Modifier.weight(1f)) { put(s) }; repeat(across - r.size) { Spacer(Modifier.weight(1f)) } } }
                else items(list, { "$tag:${it.ref}" }) { s -> val has = s.ref in here; Line(s.name, s.by, { put(s) }, name = "${if (has) "Remove" else "Add"} ${s.name}, ${s.by}", cover = { Cover(s.art(150), Gap.cover) }) { Mark(has) } }
            if (mine.isNotEmpty()) { item("m") { Section("Your songs", tight = true) }; rows(mine, "m") }
            if (find.text.isNotBlank()) { item("c") { Section("Everywhere") }; if (more == null) item("w") { Soon { Waiting(3) } } else if (rest.isEmpty()) item("n") { Say(problem ?: "Nothing else found", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), 3) } else rows(rest, "c") }
            else if (mine.isEmpty()) item("e") { Empty("Nothing saved yet", "Type a song or artist to search everywhere.") }
        }
        Pill("Done", Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth(), true) { app.nav.show(null) }
    }
}
@Composable private fun Pickable(s: Song, on: Boolean, modifier: Modifier, run: () -> Unit) = Column(modifier.press("${if (on) "Remove" else "Add"} ${s.name}, ${s.by}", Bend.tile, run = run), Arrangement.spacedBy(1.dp)) {
    BoxWithConstraints { Cover(s.art(500), maxWidth, corner = Bend.small, first = s.art(150)); Mark(on, Modifier.align(Alignment.BottomEnd).padding(8.dp)) }
    Say(s.name, type(13, FontWeight.SemiBold), Modifier.padding(top = 6.dp)); Say(s.by, type(12, color = Ink.soft), Modifier.padding(bottom = 4.dp)) }

/** How a list is sorted. */
@Composable fun SortBy(s: Sheet.SortBy) { val nav = LocalApp.current.nav; SheetTitle("Sort songs"); for (o in s.options) Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).semantics { selected = o == s.current }.press(o.label, give = .985f, role = Role.RadioButton) { nav.show(null); s.pick(o) }.padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) { Say(o.label, if (o == s.current) Type.rowOn else Type.row, Modifier.weight(1f)); Mark(o == s.current) } }
