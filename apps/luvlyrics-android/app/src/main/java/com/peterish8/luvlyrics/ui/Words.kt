package com.peterish8.luvlyrics.ui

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
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.countOf

/** Words in time. The sung line leads, the rest wait quietly; touching the list lets the reader wander and brings it back later. */
@Composable fun LyricsPage(s: Song, modifier: Modifier) {
    val app = LocalApp.current; val p = app.player; val w = app.words; val list = rememberLazyListState(); val calm = LocalMoves.current.calm
    LaunchedEffect(s.ref) { w.want(s) }
    val lyrics = w.lyrics.takeIf { w.of == s.ref }; val shift = w.shift
    val now by remember(lyrics, shift) { derivedStateOf { p.beat; lyrics?.at(p.position() + shift) ?: -1 } }
    var left by remember(s.ref) { mutableLongStateOf(0L) }
    LaunchedEffect(list.isScrollInProgress) { if (list.isScrollInProgress && !auto) left = System.currentTimeMillis() }
    Box(modifier.fillMaxWidth()) {
        if (lyrics == null) { if (w.of == s.ref && w.done) Empty("No lyrics yet", if (app.online) "Nobody has the words for this one. You can add them." else "You’re offline. Lyrics load when you’re back.", if (app.online) "Add lyrics" else null) { app.nav.push(Place(Kind.LyricsEditor, s.ref, s.name, listOf(s))) } else Box(Modifier.fillMaxSize(), Alignment.Center) { Say("Finding the words", Type.meta) }; return@Box }
        BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { drawContent(); drawRect(Brush.verticalGradient(0f to Color.Transparent, .08f to Color.Black, .88f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn) }) {
            val third = maxHeight / 3
            LaunchedEffect(now, left) { if (!lyrics.synced || now < 0 || System.currentTimeMillis() - left < 4_000) return@LaunchedEffect; auto = true; try { if (calm) list.scrollToItem(now) else list.animateScrollToItem(now) } finally { auto = false } }
            LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(start = 24.dp, end = 24.dp, top = if (lyrics.synced) third else 24.dp, bottom = third * 2), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                itemsIndexed(lyrics.lines) { i, l -> if (lyrics.synced) Box(Modifier.fillMaxWidth().press("Go to: ${l.text}", give = .99f) { left = 0; p.seek((l.at - shift).coerceAtLeast(0f)) }.padding(vertical = 8.dp)) { SungLine(l, i == now, i < now) { p.position() + shift } } else BasicText(l.text, Modifier.padding(vertical = 6.dp), type(20, FontWeight.SemiBold, line = 28f)) }
                item { Row(Modifier.padding(top = 28.dp), Arrangement.spacedBy(8.dp)) { Pill("Other lyrics") { app.nav.show(Sheet.LyricsChoices(s)) }; Pill("Edit", icon = Glyph.edit) { app.nav.push(Place(Kind.LyricsEditor, s.ref, s.name, listOf(s))) } }; if (lyrics.source.isNotEmpty()) Say("Words from ${lyrics.source}", Type.meta, Modifier.padding(top = 12.dp)) }
            }
        }
    }
}
/** The list is moving by itself, so it must not count as the reader's hand. */
private var auto = false

/** One line. When its words are timed, white runs through them as they are sung; only this line draws every frame. */
@Composable private fun SungLine(l: Lyric, on: Boolean, past: Boolean, time: () -> Float) {
    val set = LocalApp.current.settings; val style = type(set.lyricSize, FontWeight.Bold, line = set.lyricSize * 1.3f, align = if (set.lyricsCentred) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start); val dim = Color.White.copy(alpha = if (past) .38f else .3f)
    if (!on || l.sung.isEmpty()) return BasicText(l.text, Modifier.fillMaxWidth(), style.copy(color = if (on) Ink.text else dim))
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
        else item("head") { Row(Modifier.fillMaxWidth().padding(start = Gap.gutter, end = 8.dp, top = 8.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Say(countOf(next.size, "song") + " next", Type.meta); Box(Modifier.press("Clear the queue") { val back = p.clearUpcoming(); app.say("Queue cleared", back) }.padding(12.dp)) { Say("Clear", Type.meta) } } }
        itemsIndexed(next, { _, x -> x.id }, { _, _ -> "song" }) { n, x -> Column(Modifier.animateItem()) {
            if (x.auto && (n == 0 || !next[n - 1].auto)) Say("Autoplay", Type.meta, Modifier.padding(start = Gap.gutter, top = 14.dp, bottom = 4.dp))
            SongRow(x.song, under = if (x.auto) app.autoplay.why[x.song.ref] ?: x.song.by else x.song.by, end = { Row(verticalAlignment = Alignment.CenterVertically) { IconKey(Glyph.close, "Remove ${x.song.name}", size = 16.dp, color = Ink.faint) { if (x.auto) app.autoplay.drop(x.song); p.remove(x.id)?.let { app.say("Removed ${x.song.name}", it) } }
                Box(Modifier.reorder(x.id, { by -> val at = p.queue.indexOfFirst { it.id == x.id }; val to = at + by; if (at < 0 || to <= p.index || to > p.queue.lastIndex) false else { p.move(x.id, to); true } }, {}).padding(horizontal = 10.dp, vertical = 14.dp)) { Icon(Glyph.grip, 20.dp, Ink.faint) } } }) { p.to(p.queue.indexOfFirst { it.id == x.id }) } } }
    }
}
