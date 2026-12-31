package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.data.ApiProblem
import kotlinx.coroutines.async
import kotlinx.coroutines.launch

/** What can be done with a whole list: an album, a mix, the likes or an artist, from its page or from its cover anywhere. */
@Composable internal fun ListMenu(m: Sheet.ListMenu) {
    val app = LocalApp.current; val nav = app.nav; val lib = app.library; val artist = m.to.kind == Kind.Artist
    // A cover in the Library knows only the songs that were saved. The rest is asked for at once, and a touch before it is here waits for it.
    val whole = remember { app.scope.async { if (!m.part) m.songs else try { (if (artist) app.api.artist(m.to.arg).songs else app.api.album(m.to.arg).songs).ifEmpty { m.songs } } catch (_: ApiProblem) { m.songs } } }
    var songs by remember { mutableStateOf(m.songs) }; LaunchedEffect(whole) { songs = whole.await() }
    fun with(run: (List<Song>) -> Unit) { nav.show(null); app.scope.launch { val all = whole.await(); if (all.isEmpty()) app.say(if (app.online) "No songs there right now" else "You’re offline") else run(all) } }
    Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 10.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { if (m.to.kind == Kind.Liked) LikedCover(72.dp) else Cover(m.art, 72.dp, corner = 16.dp, round = artist)
        Column(Modifier.weight(1f)) { Title(m.title); val says = m.under.ifEmpty { if (songs.isEmpty()) "" else countOf(songs.size, "song") }; if (says.isNotEmpty()) Say(says, Type.meta, Modifier.padding(top = 2.dp)) } }
    val web = songs.filter { !it.onPhone }; val here = web.isNotEmpty() && web.all { it.ref in lib.files }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        QuickRow(listOf(
            Quick(Glyph.shuffle, "Shuffle", "Shuffle") { _ -> with { app.player.play(it, it.indices.random(), m.title, shuffled = true) } },
            Quick(Glyph.skip, "Play next", "Play next") { spot -> Flight.light(spot); with { app.player.playNext(it); app.say("${countOf(it.size, "song")} next") } },
            Quick(Glyph.queue, "Queue", "Add to queue") { spot -> Flight.light(spot); with { app.player.addToQueue(it); app.say("${countOf(it.size, "song")} in the queue") } },
            Quick(Glyph.plus, "Playlist", "Add to playlist") { _ -> with { nav.show(Sheet.SaveTo(it)) } },
            if (here) Quick(Glyph.tick, "Downloaded", "Remove downloads", true) { _ -> with { all -> app.say("Removed ${countOf(all.size, "download")}", dropAll(app, all.filter { !it.onPhone }, emptyList())) } } else Quick(Glyph.download, "Download", "Download") { _ -> with { keepAll(app, it) } }))
        if (!m.part && nav.top?.key == m.to.key) Act(Glyph.tick, "Select songs", "Queue, copy or remove several at once") { nav.choosing = nav.key }
        if (artist) { val follows = lib.follows.any { it.name.equals(m.to.arg, true) }; Act(if (follows) Glyph.tick else Glyph.person, if (follows) "Unfollow" else "Follow") { lib.toggleFollow(m.to.arg, m.art.ifEmpty { null }); app.say(if (follows) "You don’t follow ${m.title} any more" else "You follow ${m.title}") { lib.toggleFollow(m.to.arg, m.art.ifEmpty { null }) } } }
        else if (m.to.kind != Kind.Liked) {
            val had = lib.songs.orEmpty().mapTo(HashSet()) { it.ref }; val saved = songs.isNotEmpty() && songs.all { it.ref in had }
            Act(Glyph.library, if (saved) "Remove from Library" else "Save to Library", on = saved, close = false) { with { app.say(if (saved) "Removed ${countOf(it.size, "song")} from Library" else "Saved ${countOf(it.size, "song")} to Library", lib.save(it, !saved)) } }
        }
        Act(Glyph.radio, "Go to radio", "Songs that go with these", close = false) { with { app.autoplay.from(it.random()) } }
        val by = songs.map { it.leadArtist }.distinct().singleOrNull()?.takeIf { it.isNotBlank() && !artist }; if (by != null) Act(Glyph.person, "Go to artist", by) { nav.push(Place(Kind.Artist, by, by)) }
    }
}
