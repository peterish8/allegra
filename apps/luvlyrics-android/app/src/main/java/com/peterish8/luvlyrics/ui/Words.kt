package com.peterish8.luvlyrics.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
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
        BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent { drawContent(); val edge = (56.dp.toPx() / size.height).coerceAtMost(.3f); drawRect(Brush.verticalGradient(0f to Color.Transparent, edge to Color.Black, 1 - edge to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn) }) {
            val room = maxHeight; val anchor = if (PlayerTools.fullLyrics) .42f else .35f
            LaunchedEffect(now, left, set.lyricsFollow, room, anchor) { if (!set.lyricsFollow || dragged || !lyrics.synced || now < 0 || System.currentTimeMillis() - left < 3_500) return@LaunchedEffect; follow(list, now, anchor, calm) }
            LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(start = 28.dp, end = 28.dp, top = if (lyrics.synced) room * anchor else 24.dp, bottom = room * (1 - anchor))) {
                itemsIndexed(lyrics.lines) { i, l -> val gap = 10.dp + set.lyricsSpacing.dp / 2
                    if (lyrics.synced) Box(Modifier.fillMaxWidth().press("Go to: ${l.text}", give = .985f) { left = 0; p.seek((l.at - shift).coerceAtLeast(0f)) }.padding(vertical = gap)) { SungLine(l, i - now, dragged || System.currentTimeMillis() - left < 3_500) { p.position() + shift } }
                    else BasicText(l.text, Modifier.padding(vertical = 6.dp), type(20, FontWeight.SemiBold, line = 28f)) }
                item { Row(Modifier.padding(top = 28.dp), Arrangement.spacedBy(8.dp)) { Pill("Other lyrics") { app.nav.show(Sheet.LyricsChoices(s)) }; Pill("Edit", icon = Glyph.edit) { app.nav.push(Place(Kind.LyricsEditor, s.ref, s.name, listOf(s))) } }; if (lyrics.source.isNotEmpty()) Say("Words from ${lyrics.source}", Type.meta, Modifier.padding(top = 12.dp)) }
            }
        }
        val away by remember(lyrics) { derivedStateOf { val at = now; lyrics.synced && at >= 0 && list.layoutInfo.visibleItemsInfo.none { it.index == at } } }
        if (away) Pill("Back to the line", Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)) { left = 0; run.launch { if (calm) list.scrollToItem(now) else list.animateScrollToItem(now) } }
        else if (!lyrics.synced && set.plainScroll) Pill(if (still) "Scroll with the song" else "Stop scrolling", Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)) { still = !still; left = 0 }
    }
}

/** Glides until the line called [now] sits at [anchor] of the page. A line far away is brought near first, so nothing races past. */
private suspend fun follow(list: LazyListState, now: Int, anchor: Float, calm: Boolean) {
    fun off(): Float? = list.layoutInfo.run { visibleItemsInfo.firstOrNull { it.index == now }?.let { it.offset - viewportStartOffset + it.size / 2f - (viewportEndOffset - viewportStartOffset) * anchor } }
    // The top padding is the anchor, so the row's own place is already nearly right.
    if (off() == null || calm) list.scrollToItem(now); if (calm) { off()?.let { list.scrollBy(it) }; return }
    // Critically damped with a time of .42 s: it starts at once and lands without a wobble.
    off()?.let { list.animateScrollBy(it, spring(1f, 22.7f)) }
}

/** How bright a waiting line is: the last one still glows, the next one is ready, the rest step back. While reading, all are clear. */
private fun rest(far: Int, reading: Boolean, sweeping: Boolean) = when { reading -> if (far == 0 && !sweeping) 1f else .62f; far == 0 -> if (sweeping) .45f else 1f; far == -1 -> .62f; far == -2 -> .46f; far < 0 -> .36f; far == 1 -> .42f; far == 2 -> .33f; else -> .27f }

/** One line. When its words are timed, white runs through them as they are sung; only this line draws every frame. */
@Composable private fun SungLine(l: Lyric, far: Int, reading: Boolean, time: () -> Float) {
    val set = LocalApp.current.settings; val on = far == 0; val sweeping = on && l.sung.isNotEmpty() && set.lyricsByWord && !l.rest
    val bright by animateFloatAsState(rest(far, reading, sweeping), if (LocalMoves.current.calm) snap() else tween(360, easing = Standard), label = "line")
    if (l.rest) return Rest(on) { bright }
    val style = type(set.lyricSize, FontWeight.Bold, Color.White, set.lyricSize * 1.22f, if (set.lyricsCentred) TextAlign.Center else TextAlign.Start)
    if (!sweeping) return BasicText(l.text, Modifier.fillMaxWidth().graphicsLayer { alpha = bright }, style)
    val p = LocalApp.current.player; var frame by remember { mutableLongStateOf(0L) }; var laid by remember { mutableStateOf<TextLayoutResult?>(null) }
    LaunchedEffect(p.playing) { if (p.playing) while (true) withFrameNanos { frame = it } }
    Box { BasicText(l.text, Modifier.fillMaxWidth().graphicsLayer { alpha = bright }, style)
        BasicText(l.text, Modifier.fillMaxWidth().drawWithContent { frame; val t = laid ?: return@drawWithContent; val n = l.letters(time()).coerceIn(0f, l.text.length.toFloat()); val at = n.toInt()
            for (row in 0 until t.lineCount) { val from = t.getLineStart(row); val to = t.getLineEnd(row); if (at < from) break
                val start = t.getLineLeft(row); val x = if (at >= to) size.width else { val a = t.getHorizontalPosition(at, true); val b = if (at + 1 <= l.text.length) t.getHorizontalPosition(at + 1, true) else a; a + (if (b > a) b - a else 0f) * (n - at) }
                // The edge of the light is soft: two fainter copies run a little ahead.
                for ((ahead, a) in listOf(14f to .3f, 7f to .45f, 0f to 1f)) { val edge = if (x >= size.width || x <= start) x else x + ahead * density / 2; drawContext.canvas.saveLayer(Rect(0f, t.getLineTop(row), size.width, t.getLineBottom(row)), Paint().apply { alpha = a }); clipRect(0f, t.getLineTop(row), edge, t.getLineBottom(row)) { this@drawWithContent.drawContent() }; drawContext.canvas.restore() } } }, style, onTextLayout = { laid = it }) }
}

/** Nobody sings here: five bars that move with the music and rest without it. */
@Composable private fun Rest(on: Boolean, bright: () -> Float) { val p = LocalApp.current.player; val moving = on && p.playing && !LocalMoves.current.calm; var ms by remember { mutableLongStateOf(0L) }
    LaunchedEffect(moving) { if (moving) { val from = withFrameNanos { it }; while (true) withFrameNanos { ms = (it - from) / 1_000_000 } } }
    Box(Modifier.semantics { contentDescription = "Music" }.size(48.dp, 52.dp).drawBehind { for (i in 0 until 5) { val (low, high, time) = BARS[i]; val part = (ms % (time * 2)) / time.toFloat(); val up = if (part <= 1) part else 2 - part; val eased = (1 - kotlin.math.cos(Math.PI * up)).toFloat() / 2
        val h = (if (moving) low + (high - low) * eased else 6f).dp.toPx(); drawRoundRect(Color.White, Offset(i * 9.dp.toPx(), (size.height - h) / 2), Size(4.dp.toPx(), h), CornerRadius(2.dp.toPx()), alpha = bright()) } }) }
private val BARS = listOf(Triple(9f, 25f, 420L), Triple(14f, 39f, 360L), Triple(18f, 48f, 300L), Triple(14f, 39f, 380L), Triple(9f, 25f, 440L))
