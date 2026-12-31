package com.peterish8.luvlyrics.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Modifier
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

/** Songs to put in a playlist. A tap adds or takes out at once, like "Add to playlist" does. */
@Composable fun AddSongs(id: String) {
    val app = LocalApp.current; val lib = app.library; val inside by remember(id) { lib.songsOf(id) }.collectAsState(emptyList()); val here = inside.mapTo(HashSet()) { it.ref }
    var find by remember { mutableStateOf(TextFieldValue()) }; val mine = found((lib.liked.orEmpty() + lib.songs.orEmpty() + lib.downloaded).distinctBy { it.ref }, find.text)
    val (more, problem) = catalog(find.text); val rest = more.orEmpty().filter { c -> mine.none { it.ref == c.ref } }
    Column {
        SheetTitle("Add songs"); Entry(find, { find = it }, "Find a song")
        LazyColumn(Modifier.weight(1f, false)) {
            fun rows(list: List<Song>, tag: String) = items(list, { "$tag:${it.ref}" }) { s -> val has = s.ref in here
                Line(s.name, s.by, { if (has) lib.takeFrom(id, s) else lib.addTo(id, listOf(s)) }, name = "${if (has) "Remove" else "Add"} ${s.name}, ${s.by}", cover = { Cover(s.art(150), Gap.cover) }) { Mark(has) } }
            if (mine.isNotEmpty()) { item("m") { Section("Your songs") }; rows(mine, "m") }
            if (find.text.isNotBlank()) { item("c") { Section("Everywhere") }; if (more == null) item("w") { Waiting(3) } else if (rest.isEmpty()) item("n") { Say(problem ?: "Nothing else found", Type.meta, Modifier.padding(horizontal = Gap.gutter, vertical = 8.dp), 3) } else rows(rest, "c") }
            else if (mine.isEmpty()) item("e") { Empty("Nothing saved yet", "Type a song or artist to search everywhere.") }
        }
        Pill("Done", Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth(), true) { app.nav.show(null) }
    }
}

/** How a list is sorted. */
@Composable fun SortBy(s: Sheet.SortBy) { SheetTitle("Sort songs"); for (o in s.options) Act(Glyph.settings, o.label, on = o == s.current) { s.pick(o) } }
