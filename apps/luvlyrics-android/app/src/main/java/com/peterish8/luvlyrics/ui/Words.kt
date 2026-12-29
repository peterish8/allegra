package com.peterish8.luvlyrics.ui

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Lyric
import com.peterish8.luvlyrics.core.PlayerBits
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.countOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** Words in time. The sung line leads, the rest wait quietly; touching the list lets the reader wander and brings it back later. */
@Composable fun LyricsPage(s: Song, modifier: Modifier) {
    val app = LocalApp.current; val p = app.player; val w = app.words; val list = rememberLazyListState(); val calm = LocalMoves.current.calm
    LaunchedEffect(s.ref) { w.want(s) }
    val set = app.settings; val lyrics = w.lyrics.takeIf { w.of == s.ref }; val shift = w.shift + set.lyricsDelay
    val now by remember(lyrics, shift) { derivedStateOf { p.beat; lyrics?.at(p.position() + shift) ?: -1 } }
    var left by remember(s.ref) { mutableLongStateOf(0L) }
    // Only a finger counts: the page's own scrolling never does.
    val dragged by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if (dragged || left > 0) left = System.currentTimeMillis() }
    var still by remember(s.ref) { mutableStateOf(false) }; val run = rememberCoroutineScope()
    LaunchedEffect(lyrics, still, set.plainScroll, dragged) {
        if (lyrics == null || lyrics.synced || !set.plainScroll || still || dragged) return@LaunchedEffect
        var owed = 0f
        while (true) {
            delay(100); val info = list.layoutInfo; val seen = info.visibleItemsInfo
            if (!p.playing || p.waiting || seen.isEmpty() || System.currentTimeMillis() - left < 4_000) continue
            val content = seen.sumOf { it.size }.toFloat() / seen.size * info.totalItemsCount
            owed += PlayerBits.plainStep(content, (info.viewportEndOffset - info.viewportStartOffset).toFloat(), p.length(), .1f) * p.speed
            if (owed >= 1f) { try { list.scrollBy(owed.toInt().toFloat()) } catch (e: CancellationException) { ensureActive() }; owed -= owed.toInt() }
        }
    }
    Box(modifier.fillMaxWidth()) {
        if (lyrics == null) { if (w.of == s.ref && w.done) Column(horizontalAlignment = Alignment.CenterHorizontally) { Empty("No lyrics yet", if (app.online) "Nobody has the words for this one. You can add them." else "You’re offline. Lyrics load when you’re back.", if (app.online) "Add lyrics" else null) { app.nav.push(Place(Kind.LyricsEditor, s.ref, s.name, listOf(s))) }; if (app.online) Pill("Try again") { w.want(s, true) } } else Box(Modifier.fillMaxSize(), Alignment.Center) { Say("Finding the words", Type.meta) }; return@Box }
        BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { drawContent(); drawRect(Brush.verticalGradient(0f to Color.Transparent, .08f to Color.Black, .88f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn) }) {
            val third = maxHeight / 3
            LaunchedEffect(now, left, set.lyricsFollow) { if (!set.lyricsFollow || dragged || !lyrics.synced || now < 0 || System.currentTimeMillis() - left < 4_000) return@LaunchedEffect; if (calm) list.scrollToItem(now) else list.animateScrollToItem(now) }
            LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(start = 24.dp, end = 24.dp, top = if (lyrics.synced) third else 24.dp, bottom = third * 2), verticalArrangement = Arrangement.spacedBy(set.lyricsSpacing.dp)) {
                itemsIndexed(lyrics.lines) { i, l -> if (lyrics.synced) Box(Modifier.fillMaxWidth().press("Go to: ${l.text}", give = .99f) { left = 0; p.seek((l.at - shift).coerceAtLeast(0f)) }.padding(vertical = 8.dp)) { SungLine(l, i == now, i < now) { p.position() + shift } } else BasicText(l.text, Modifier.padding(vertical = 6.dp), type(20, FontWeight.SemiBold, line = 28f)) }
                item { Row(Modifier.padding(top = 28.dp), Arrangement.spacedBy(8.dp)) { Pill("Other lyrics") { app.nav.show(Sheet.LyricsChoices(s)) }; Pill("Edit", icon = Glyph.edit) { app.nav.push(Place(Kind.LyricsEditor, s.ref, s.name, listOf(s))) } }; if (lyrics.source.isNotEmpty()) Say("Words from ${lyrics.source}", Type.meta, Modifier.padding(top = 12.dp)) }
            }
        }
        IconKey(if (PlayerTools.fullLyrics) Glyph.close else Glyph.fill, if (PlayerTools.fullLyrics) "Leave full screen" else "Full screen lyrics", Modifier.align(Alignment.TopEnd).padding(end = 4.dp), color = Ink.soft) { PlayerTools.fullLyrics = !PlayerTools.fullLyrics }
        val away by remember(lyrics) { derivedStateOf { val at = now; lyrics.synced && at >= 0 && list.layoutInfo.visibleItemsInfo.none { it.index == at } } }
        if (away) Pill("Back to the line", Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)) { left = 0; run.launch { if (calm) list.scrollToItem(now) else list.animateScrollToItem(now) } }
        else if (!lyrics.synced && set.plainScroll) Pill(if (still) "Scroll with the song" else "Stop scrolling", Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)) { still = !still; left = 0 }
    }
}

/** One line. When its words are timed, white runs through them as they are sung; only this line draws every frame. */
@Composable private fun SungLine(l: Lyric, on: Boolean, past: Boolean, time: () -> Float) {
    val set = LocalApp.current.settings; val style = type(set.lyricSize, FontWeight.Bold, line = set.lyricSize * 1.3f, align = if (set.lyricsCentred) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start); val dim = Color.White.copy(alpha = if (past) .38f else .3f)
    if (!on || l.sung.isEmpty() || !set.lyricsByWord) return BasicText(l.text, Modifier.fillMaxWidth(), style.copy(color = if (on) Ink.text else dim))
    val p = LocalApp.current.player; var frame by remember { mutableLongStateOf(0L) }; var laid by remember { mutableStateOf<TextLayoutResult?>(null) }
    LaunchedEffect(p.playing) { if (p.playing) while (true) withFrameNanos { frame = it } }
    Box { BasicText(l.text, Modifier.fillMaxWidth(), style.copy(color = dim))
        BasicText(l.text, Modifier.fillMaxWidth().drawWithContent { frame; val t = laid ?: return@drawWithContent; val n = l.letters(time()).coerceIn(0f, l.text.length.toFloat()); val at = n.toInt()
            for (row in 0 until t.lineCount) { val from = t.getLineStart(row); val to = t.getLineEnd(row); if (at < from) break
                val x = if (at >= to) size.width else { val a = t.getHorizontalPosition(at, true); val b = if (at + 1 <= l.text.length) t.getHorizontalPosition(at + 1, true) else a; a + (if (b > a) b - a else 0f) * (n - at) }
                clipRect(0f, t.getLineTop(row), x, t.getLineBottom(row)) { this@drawWithContent.drawContent() } } }, style.copy(color = Ink.text), onTextLayout = { laid = it }) }
}

/** What comes next: the listener's own first, then what the radio adds. */
@Composable fun QueuePage(modifier: Modifier) {
    val app = LocalApp.current; val p = app.player; val next = p.upcoming
    LazyColumn(modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 12.dp)) {
        p.item?.let { i -> item("now") { Say("Playing", Type.meta, Modifier.padding(start = Gap.gutter, top = 8.dp, bottom = 4.dp)); SongRow(i.song) { p.toggle() } } }
        if (next.isEmpty()) item("none") { Empty("Nothing lined up", "Add songs from their menu, or turn on autoplay and it keeps going.") }
        else item("head") { Row(Modifier.fillMaxWidth().padding(start = Gap.gutter, end = 8.dp, top = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Say(countOf(next.size, "song") + " next", Type.meta, Modifier.weight(1f)); IconKey(Glyph.shuffle, "Shuffle", color = if (p.shuffle) Ink.text else Ink.faint, state = if (p.shuffle) "On" else "Off") { p.changeShuffle(!p.shuffle) }; Box(Modifier.press("Clear the queue") { val back = p.clearUpcoming(); app.say("Queue cleared", back) }.padding(12.dp)) { Say("Clear", Type.meta) } } }
        itemsIndexed(next, { _, x -> x.id }, { _, _ -> "song" }) { n, x -> Column(Modifier.animateItem()) {
            if (x.auto && (n == 0 || !next[n - 1].auto)) Say("Autoplay", Type.meta, Modifier.padding(start = Gap.gutter, top = 14.dp, bottom = 4.dp))
            SongRow(x.song, under = if (x.auto) app.autoplay.why[x.song.ref] ?: x.song.by else x.song.by, end = { Row(verticalAlignment = Alignment.CenterVertically) { IconKey(Glyph.close, "Remove ${x.song.name}", size = 16.dp, color = Ink.faint) { if (x.auto) app.autoplay.drop(x.song); p.remove(x.id)?.let { app.say("Removed ${x.song.name}", it) } }
                Box(Modifier.reorder(x.id, { by -> val at = p.queue.indexOfFirst { it.id == x.id }; val to = at + by; if (at < 0 || to <= p.index || to > p.queue.lastIndex) false else { p.move(x.id, to); true } }, {}).padding(horizontal = 10.dp, vertical = 14.dp)) { Icon(Glyph.grip, 20.dp, Ink.faint) } } }) { p.to(p.queue.indexOfFirst { it.id == x.id }) } } }
    }
}
