package com.peterish8.luvlyrics.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.core.lengthWords
import com.peterish8.luvlyrics.data.Settings

/** A page laid over Luvs: its own back, so closing it never leaves the tab. It fades in, and rises a little unless motion is reduced. */
@Composable private fun Over(title: String, close: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    val nav = LocalApp.current.nav; val moves = LocalMoves.current; val seen = remember { Animatable(0f) }
    LaunchedEffect(Unit) { seen.animateTo(1f, moves.fade()) }
    // A song's menu or the player opened from here goes first.
    BackHandler(nav.sheet == null && nav.deck == Deck.Closed, close)
    Column(Modifier.fillMaxSize().graphicsLayer { alpha = seen.value.coerceIn(0f, 1f); translationY = if (moves.calm) 0f else (1 - seen.value) * 32.dp.toPx() }
        .background(Ink.ground).pointerInput(Unit) { detectTapGestures { } }) {
        Row(Modifier.fillMaxWidth().padding(top = LocalEdges.current.top + 4.dp, start = 4.dp, end = 4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            IconKey(Glyph.chevron, "Back to Luvs", onClick = close); Title(title, Modifier.weight(1f).padding(vertical = 8.dp)) }
        body()
    }
}

/** Everything saved from Luvs, newest first. */
@Composable fun LuvsVaultPanel(close: () -> Unit) {
    val app = LocalApp.current; val vault = app.luvs.vault; val nav = app.nav; val permit = LocalPermit.current
    fun play(at: Int) { permit(Manifest.permission.POST_NOTIFICATIONS) {}; app.player.play(vault.songs, at, "Saved Luvs"); nav.deck(Deck.Player) }
    Over("Saved Luvs", close) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = LocalEdges.current.bottom)) {
            if (vault.songs.isEmpty()) item("none") { Empty("Nothing saved yet", "Press the bookmark under a song and it is kept here.", "Back to Luvs", run = close) }
            else item("all") { val left = vault.songs.filter { it.ref !in app.library.files && !it.onPhone && app.downloads.of(it) == null }; val coming = vault.songs.count { app.downloads.of(it) != null }
                Column(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 8.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) { Say("${countOf(vault.songs.size, "song")} · ${lengthWords(vault.songs.sumOf { it.duration }.toDouble())}", Type.meta)
                    Strip { Pill("Play all", main = true, icon = Glyph.play) { play(0) }; IconKey(Glyph.shuffle, "Shuffle") { permit(Manifest.permission.POST_NOTIFICATIONS) {}; app.player.play(vault.songs, vault.songs.indices.random(), "Saved Luvs", shuffled = true); nav.deck(Deck.Player) }
                        IconKey(if (left.isEmpty() && coming == 0) Glyph.tick else Glyph.download, if (left.isNotEmpty()) "Download all, ${countOf(left.size, "song")}" else if (coming > 0) "Downloading ${countOf(coming, "song")}" else "All downloaded", enabled = left.isNotEmpty()) { app.downloads.add(left); app.say(if (app.online) "Downloading ${countOf(left.size, "song")}" else "They download when you’re back online") } } } }
            itemsIndexed(vault.songs, { _, s -> s.ref }) { i, s ->
                SongRow(s, end = { IconKey(Glyph.close, "Remove ${s.name}", color = Ink.faint) { app.say("Removed from saved Luvs", vault.remove(s)) } }) { play(i) }
            }
        }
    }
}

/** The languages songs come in. The same choice as on the privacy page. */
@OptIn(ExperimentalLayoutApi::class) @Composable fun LuvsLanguagesPanel(close: () -> Unit) {
    val s = LocalApp.current.settings
    Over("What Luvs play", close) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = Gap.gutter, end = Gap.gutter, top = 8.dp, bottom = LocalEdges.current.bottom), Arrangement.spacedBy(16.dp)) {
            Title("Languages"); Say("None chosen means it follows what you play.", Type.meta, lines = 3)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (l in Settings.LANGUAGES) Chip(l.replaceFirstChar(Char::uppercase), l in s.languages, Modifier.heightIn(min = Gap.touch)) { s.languages(if (l in s.languages) s.languages - l else s.languages + l) }
            }
            Box(Modifier.layout { m, c -> val x = m.measure(c.copy(maxWidth = c.maxWidth + 2 * Gap.gutter.roundToPx())); layout(c.maxWidth, x.height) { x.place(-Gap.gutter.roundToPx(), 0) } }) { Toggle("Start at the best part", if (s.luvsHook) "About a third into each song" else "Each song from its beginning", s.luvsHook) { s.luvsHook(it) } }
            Pill("Done", Modifier.fillMaxWidth(), main = true, onClick = close)
        }
    }
}
