package com.peterish8.luvlyrics.ui

import android.app.Activity
import android.app.RecoverableSecurityException
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.clock
import com.peterish8.luvlyrics.data.Covers
import com.peterish8.luvlyrics.data.Downloads
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** A new picture for one song: a photo, one chosen before, one found online, or the original again. Covers are picked by eye, so they are shown as covers. */
@Composable fun CoverPick(s: Song) {
    val app = LocalApp.current; val lib = app.library
    val row by produceState<Pair<String?, String?>>(null to null, s.ref) { value = lib.row(s.ref).let { it?.cover to it?.file } }; val before by produceState(emptyList<String>()) { value = Covers.recent(app) }
    fun set(path: String?) { val undo = lib.cover(s, path); app.nav.show(null); app.say(if (path == null) "Original cover is back" else "Cover changed", Sight(art = path.orEmpty()), undo) }
    val photo = photoPicker { set(it) }; val across = if (LocalDensity.current.fontScale >= 1.3f) 2 else 3
    var find by remember { mutableStateOf(filled("${s.name} ${s.leadArtist}".trim())) }; val (got, problem) = catalog(find.text); var busy by remember { mutableStateOf<String?>(null) }
    Column {
        SheetTitle("Change cover", "Changes the picture on this phone.")
        LazyColumn(Modifier.weight(1f, false)) {
            item("photo") { Act(Glyph.disc, "Choose from photos", close = false) { photo() } }
            if (Covers.picked(row.first)) item("first") { Act(Glyph.back, "Use the original cover", close = false) {
                // A downloaded song goes back to the picture that came with the download.
                set(row.second?.let { File(app.filesDir, "downloads/${Downloads.name(s.ref)}.jpg").takeIf(File::isFile)?.let { f -> "file://${f.path}" } })
            } }
            if (before.isNotEmpty()) item("before") { Section("Chosen before", tight = true); LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { itemsIndexed(before, { _, it -> it }) { i, path -> Box(Modifier.press("Use picture ${i + 1} of ${before.size}", RoundedCornerShape(Bend.small)) { set(path) }.semantics { contentDescription = "Picture ${i + 1} of ${before.size}" }) { Cover(path, 84.dp) } } } }
            item("find") { Entry(find, { find = it }, "Search for a cover") }
            val art = got?.filter { it.artwork.isNotEmpty() }?.distinctBy { it.artwork }
            if (art == null) item("w") { Soon { Waiting(3) } } else if (art.isEmpty()) item("n") { Empty("No pictures found", problem ?: "Try other words.") }
            else items(art.chunked(across), { it.first().ref }) { r -> Row(Modifier.arrives(this).padding(horizontal = 20.dp, vertical = 6.dp), Arrangement.spacedBy(10.dp)) { for (c in r) Picture(c, busy == c.ref, Modifier.weight(1f)) {
                if (busy == null) { busy = c.ref; app.scope.launch { val path = Covers.fetch(app, c.art(500)); busy = null; if (path != null) set(path) else app.say("That picture didn’t load. Try again.") } } }; repeat(across - r.size) { Spacer(Modifier.weight(1f)) } } }
        }
    }
}
@Composable private fun Picture(c: Song, busy: Boolean, modifier: Modifier, run: () -> Unit) = Column(modifier.press("Use the cover of ${c.album ?: c.name}", Bend.tile, run = run), Arrangement.spacedBy(4.dp)) {
    BoxWithConstraints(contentAlignment = Alignment.Center) { Cover(c.art(500), maxWidth, corner = Bend.small, first = c.art(150)); if (busy) Box(Modifier.matchParentSize().background(Ink.ground.copy(alpha = .6f)), Alignment.Center) { Say("Getting it", type(12, FontWeight.SemiBold)) } }
    Say(c.album ?: c.name, type(12, color = Ink.soft), Modifier.padding(bottom = 4.dp)) }

/** Another language or recording of a song, to take its place everywhere. */
@Composable fun Versions(s: Song) {
    val app = LocalApp.current; val lib = app.library; var find by remember { mutableStateOf(filled(s.bare)) }; val (got, problem) = catalog(find.text)
    Column {
        SheetTitle("Find another version", "The one you pick takes this song’s place in your likes, playlists and Library.")
        Entry(find, { find = it }, "Song, language or artist")
        LazyColumn(Modifier.weight(1f, false)) {
            val list = got?.filter { it.ref != s.ref }
            if (list == null) item("w") { Soon { Waiting(3) } } else if (list.isEmpty()) item("n") { Empty("Nothing found", problem ?: "Try other words.") }
            else items(list, { it.ref }) { c -> Line(c.name, listOfNotNull(c.by, c.language?.replaceFirstChar(Char::uppercase), clock(c.duration)).joinToString(" · "), {
                val had = s.ref in lib.files; val undo = lib.replace(s, c); if (had) app.downloads.swap(s, c); app.nav.show(null); app.say("${c.name} by ${c.by} is in its place", Sight(art = c.art(150))) { undo(); if (had) app.downloads.unswap(s, c) }
            }, name = "Use ${c.name} by ${c.by}", cover = { Cover(c.art(150), Gap.cover) }) }
        }
    }
}

/** Whether this app is able to delete the song's file: its own downloads and files, and the phone's from Android 10. */
fun canDelete(s: Song, downloaded: Boolean) = downloaded || s.ref.startsWith("file:") || (s.ref.startsWith("local:") && Build.VERSION.SDK_INT >= 29)

/** Removes a song and its file. A file the phone owns is only deleted once Android has asked the listener. */
@Composable fun DeleteSong(s: Song) {
    val app = LocalApp.current; val lib = app.library
    fun done() { lib.forget(s); app.nav.show(null); app.say("Deleted ${s.name}") }
    var again by remember { mutableStateOf<(() -> Unit)?>(null) }
    val system = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r -> if (r.resultCode == Activity.RESULT_OK) again?.invoke() else app.nav.show(null) }
    fun phoneFile() {
        val uri = Uri.parse(s.stream)
        if (Build.VERSION.SDK_INT >= 30) { again = ::done; system.launch(IntentSenderRequest.Builder(MediaStore.createDeleteRequest(app.contentResolver, listOf(uri)).intentSender).build()); return }
        try { app.contentResolver.delete(uri, null, null); done() }
        catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT >= 29 && e is RecoverableSecurityException) { again = ::phoneFile; system.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build()) } else app.say("Android didn’t allow that file to be deleted")
        }
    }
    SheetTitle("Delete ${s.name}?", "Its file is deleted from this phone and it leaves your likes, playlists and Library. This can’t be undone.")
    Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), Arrangement.spacedBy(10.dp)) {
        Pill("Cancel", Modifier.weight(1f)) { app.nav.show(null) }
        Pill("Delete", Modifier.weight(1f), true) { if (s.ref.startsWith("local:")) phoneFile() else { app.downloads.remove(s); if (s.onPhone) deleteOwn(app, s); done() } }
    }
}
/** A file the old app left inside this app's own folder. */
private fun deleteOwn(app: App, s: Song) { val f = File(s.stream.removePrefix("file://")); app.scope.launch(Dispatchers.IO) { if (f.canonicalPath.startsWith(app.filesDir.canonicalPath)) f.delete() } }

/** Sends a copy of the song's own file to another app. */
fun shareAudio(app: App, s: Song) {
    app.scope.launch {
        val copy = withContext(Dispatchers.IO) { runCatching {
            val from = Uri.parse(app.library.files[s.ref] ?: s.stream); val dir = File(app.cacheDir, "share").apply { mkdirs() }
            val head = ByteArray(12); app.contentResolver.openInputStream(from)!!.use { it.read(head) }
            val kind = app.contentResolver.getType(from) ?: if (String(head, 4, 4, Charsets.ISO_8859_1) == "ftyp") "audio/mp4" else "audio/mpeg"
            val name = "${s.name} - ${s.leadArtist}".replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), " ").trim().take(100)
            val to = File(dir, "$name.${if (kind == "audio/mp4") "m4a" else "mp3"}"); app.contentResolver.openInputStream(from)!!.use { i -> to.outputStream().use { i.copyTo(it) } }; to to kind
        }.getOrNull() }
        if (copy == null) app.say("That file couldn’t be read") else app.share.file(copy.first, copy.second)
    }
}
