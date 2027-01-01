package com.peterish8.luvlyrics.ui

import android.os.Build
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import kotlin.math.roundToInt
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.Stable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.background
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Animatable
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch

/** Lines somebody is choosing for a picture: one, or a few that follow each other. */
@Stable class Verse { var from by mutableIntStateOf(-1); private set; var to by mutableIntStateOf(-1); private set; val on get() = from >= 0; val lines get() = from..to; val size get() = if (on) to - from + 1 else 0
    fun begin(i: Int) { from = i; to = i } ; fun end() { from = -1; to = -1 }
    /** A line beside the chosen ones joins them, the first or last of them leaves, and any other one starts again. */
    fun touch(i: Int) { when { !on -> begin(i); i == from && i == to -> end(); i == from -> from++; i == to -> to--; i in from..to -> to = i; i < from && to - i < MOST -> from = i; i > to && i - from < MOST -> to = i; else -> begin(i) } }
    companion object { const val MOST = 6 } }

/** Words in time. The sung line leads, the rest wait quietly; touching the list lets the reader wander and brings it back later. A finger on the song's time takes the words with it. */
@OptIn(ExperimentalLayoutApi::class) @Composable fun LyricsPage(s: Song, modifier: Modifier, scrub: Scrub) {
    val app = LocalApp.current; val p = app.player; val w = app.words; val list = rememberLazyListState(); val calm = LocalMoves.current.calm
    LaunchedEffect(s.ref) { w.want(s) }
    val set = app.settings; val latest = w.lyrics.takeIf { w.of == s.ref }; val shift = w.shift + set.lyricsDelay; val verse = remember(s.ref) { Verse() }
    // New words don't jump into place: the old ones dim, and the new ones rise line by line out of soft focus.
    var held by remember(s.ref) { mutableStateOf(latest) }; val lyrics = held; val arrive = remember(s.ref) { Animatable(if (latest != null) 1f else 0f) }
    LaunchedEffect(latest, verse.on) {
        val old = held
        if (latest !== old) {
            // Somebody choosing lines keeps them until the choice is over.
            if (verse.on && latest != null) return@LaunchedEffect
            if (old != null && latest != null) arrive.animateTo(0f, tween(220, easing = Standard))
            if (old?.synced == false && latest?.synced == true) app.say("The words now follow the song")
            held = latest; verse.end(); arrive.snapTo(0f)
        }
        if (held != null) arrive.animateTo(1f, tween(if (calm) 200 else 900, easing = LinearEasing))
    }
    val time = { (if (scrub.on) scrub.at * p.length() else p.position()) + shift }
    val centred = w.centred ?: set.lyricsCentred
    val now by remember(lyrics, shift) { derivedStateOf { p.beat; lyrics?.at(time()) ?: -1 } }
    var left by remember(s.ref) { mutableLongStateOf(0L) }
    // Only a finger counts: the page's own scrolling never does.
    val dragged by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragged) { if (dragged || left > 0) left = System.currentTimeMillis() }
    var still by remember(s.ref) { mutableStateOf(false) }; val run = rememberCoroutineScope()
    LaunchedEffect(lyrics, still, set.plainScroll, dragged, verse.on) {
        if (lyrics == null || lyrics.synced || !set.plainScroll || still || dragged || verse.on) return@LaunchedEffect
        var owed = 0f
        while (true) {
            delay(100); val info = list.layoutInfo; val seen = info.visibleItemsInfo
            if (!p.playing || p.waiting || seen.isEmpty() || System.currentTimeMillis() - left < 4_000) continue
            val content = seen.sumOf { it.size }.toFloat() / seen.size * info.totalItemsCount
            owed += PlayerBits.plainStep(content, (info.viewportEndOffset - info.viewportStartOffset).toFloat(), p.length(), .1f) * p.speed
            if (owed >= 1f) { try { list.scrollBy(owed.toInt().toFloat()) } catch (e: CancellationException) { ensureActive() }; owed -= owed.toInt() }
        }
    }
    BackHandler(verse.on) { verse.end() }
    fun picture(from: Int = -1) { if (from >= 0) verse.begin(from); left = System.currentTimeMillis() }
    Box(modifier.fillMaxWidth()) {
        if (lyrics == null) { if (w.of == s.ref && w.done && latest == null) NoWords(app.online, { app.write(s) }, { w.want(s, true) }) else Coming(); return@Box }
        BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen; clip = true }.drawWithContent { drawContent(); val edge = (56.dp.toPx() / size.height).coerceAtMost(.3f); drawRect(Brush.verticalGradient(0f to Color.Transparent, edge to Color.Black, 1 - edge to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn) }) {
            val room = maxHeight; val glide = remember(lyrics) { Glide(lyrics.lines.size + 1) }; val density = LocalDensity.current; val anchor = if (PlayerTools.fullLyrics) .42f else .35f
            LaunchedEffect(now, left, set.lyricsFollow, room, anchor, verse.on, scrub.on) { if (dragged || !lyrics.synced || now < 0 || verse.on || (!scrub.on && (!set.lyricsFollow || System.currentTimeMillis() - left < 3_500))) return@LaunchedEffect; follow(list, now, with(density) { (AFAR + room * anchor).toPx() }, glide, calm) }
            LaunchedEffect(glide.trips) { glide.run() }
            // The list is a little taller than what shows of it, so a row that glides away or in is there for the whole way.
            LazyColumn(Modifier.fillMaxWidth().layout { m, c -> val more = AFAR.roundToPx(); val it = m.measure(c.copy(minHeight = c.maxHeight + 2 * more, maxHeight = c.maxHeight + 2 * more)); layout(it.width, c.maxHeight) { it.place(0, -more) } }, list, PaddingValues(start = 14.dp, end = 14.dp, top = AFAR + if (lyrics.synced) room * anchor else 24.dp, bottom = AFAR + room * (1 - anchor))) {
                itemsIndexed(lyrics.lines) { i, l -> val gap = 9.dp + set.lyricsSpacing.dp / 2; val chosen = verse.on && i in verse.lines
                    val base = Modifier.fillMaxWidth().graphicsLayer { val k = risen(arrive.value, i - list.firstVisibleItemIndex); alpha = k
                        translationY = glide.of(i) + if (calm) 0f else (1 - k) * 22.dp.toPx()
                        renderEffect = if (!calm && k < 1f && Build.VERSION.SDK_INT >= 31) BlurEffect((1 - k) * 14.dp.toPx() + .01f, (1 - k) * 14.dp.toPx() + .01f, TileMode.Decal) else null }.semantics { if (chosen) stateDescription = "Chosen" }
                        // Chosen lines that touch are one piece of light, round only at its ends.
                        .drawBehind { if (chosen) { val up = if (i == verse.from) 0f else 40.dp.toPx(); val down = if (i == verse.to) 0f else 40.dp.toPx(); clipRect { drawRoundRect(Color.White, Offset(0f, -up), Size(size.width, size.height + up + down), CornerRadius(Bend.card.toPx()), alpha = .16f) } } }
                        .press(if (verse.on) (if (chosen) "Leave out: ${l.text}" else "Choose: ${l.text}") else if (lyrics.synced) if (l.rest) "Go to: the music" else "Go to: ${l.text}" else l.text, RoundedCornerShape(Bend.small), enabled = !(verse.on && l.rest), hold = if (l.rest) null else ({ picture(i) }), holdName = "Make a picture of this line", give = .985f) {
                        if (verse.on) verse.touch(i) else if (lyrics.synced) { left = 0; p.seek((l.at - shift).coerceAtLeast(0f)) } }.padding(horizontal = 14.dp)
                    if (lyrics.synced) Box(base.heightIn(min = Gap.touch).padding(vertical = gap), Alignment.CenterStart) { SungLine(l, i - now, centred, dragged || verse.on || System.currentTimeMillis() - left < 3_500, { lyrics.rested(i, time()) }, time) }
                    else BasicText(l.text, base.padding(vertical = 7.dp), type((set.lyricSize * .84f).roundToInt(), FontWeight.SemiBold, Color.White, set.lyricSize * 1.18f, if (centred) TextAlign.Center else TextAlign.Start)) }
                // What can be done with the words: one quiet row of glass keys, so the words stay the page.
                item { Column(Modifier.graphicsLayer { translationY = glide.of(lyrics.lines.size) }.padding(start = 9.dp, end = 14.dp, top = 28.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (w.foreign) Round(if (set.latin) "Original letters" else "Latin letters", run = { w.latin(!set.latin) }) { Say(if (set.latin) "அ" else "Aa", type(14, FontWeight.SemiBold)) }
                        Round("Other lyrics", run = { app.nav.show(Sheet.LyricsChoices(s)) }) { Icon(Glyph.search, 17.dp) }
                        Round("Edit the words", run = { app.write(s) }) { Icon(Glyph.edit, 17.dp) }
                        Round("Make a picture", run = { picture(now.coerceAtLeast(0).let { n -> (n..lyrics.lines.lastIndex).firstOrNull { !lyrics.lines[it].rest } ?: lyrics.lines.indexOfFirst { !it.rest } }); run.launch { list.animateScrollToItem(verse.from.coerceAtLeast(0)) } }) { Icon(Glyph.share, 17.dp) }
                    }
                    if (lyrics.source.isNotEmpty()) Say("Words from ${lyrics.source}", type(12, color = Over.second), Modifier.padding(start = 5.dp, top = 6.dp), 2)
                } }
            }
        }
        val near = LocalDensity.current; val away by remember(lyrics) { derivedStateOf { val at = now; lyrics.synced && at >= 0 && list.layoutInfo.run { val afar = with(near) { AFAR.toPx() };  visibleItemsInfo.none { it.index == at && it.offset + it.size > viewportStartOffset + afar && it.offset < viewportEndOffset - afar } } } }
        val foot = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
        if (verse.on) Row(foot.clip(CircleShape).background(Color.Black.copy(alpha = .6f)).rim(100.dp).padding(4.dp), Arrangement.spacedBy(2.dp), Alignment.CenterVertically) { IconKey(Glyph.close, "Stop choosing", size = 18.dp) { verse.end() }
            Pill(if (verse.size > 1) "Picture of ${verse.size} lines" else "Make a picture", main = true) { val lines = verse.lines.mapNotNull { lyrics.lines.getOrNull(it) }.filter { !it.rest }.map { it.text }; if (lines.isNotEmpty()) app.nav.show(Sheet.Picture(s, lines)); verse.end() }
            // Holding a line already starts a choice, so leaving a moment stands beside the picture.
            if (verse.size == 1 && app.friends.there && app.account.signedIn && !s.onPhone) lyrics.lines.getOrNull(verse.from)?.takeIf { !it.rest }?.let { l -> IconKey(Glyph.heart, "Leave a moment at this line", size = 18.dp) { app.nav.show(Sheet.LeaveMoment(s, (if (lyrics.synced) l.at - shift else p.position()).coerceAtLeast(0f), l.text)); verse.end() } } }
        else if (away) Pill("Back to the line", foot) { left = 0; run.launch { if (calm) list.scrollToItem(now) else list.animateScrollToItem(now) } }
        else if (!lyrics.synced && set.plainScroll) Pill(if (still) "Scroll with the song" else "Stop scrolling", foot) { still = !still; left = 0 }
    }
}

/** The words are on their way: lines of the length that lines have, breathing. */
/** A song nobody has the words for: three unsung lines where they would be, what happened, and both ways on, side by side. */
@Composable internal fun NoWords(online: Boolean, add: () -> Unit, retry: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 32.dp, vertical = 24.dp).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Box(Modifier.padding(bottom = 20.dp).size(132.dp, 48.dp).drawBehind {
            val tall = 8.dp.toPx()
            listOf(.62f to .16f, 1f to .55f, .44f to .16f).forEachIndexed { i, (wide, lit) -> val w = size.width * wide
                drawRoundRect(Color.White, Offset((size.width - w) / 2, i * (size.height - tall) / 2), Size(w, tall), CornerRadius(tall / 2), alpha = lit) }
        })
        Title("No lyrics yet", style = Type.section.copy(textAlign = TextAlign.Center))
        Say(if (online) "Nobody has written this one down." else "You’re offline. Lyrics load when you’re back.", Type.meta.copy(textAlign = TextAlign.Center), lines = 3)
        if (online) Either(Modifier.padding(top = 16.dp), Alignment.CenterHorizontally) { Pill("Add lyrics", main = true, onClick = add); Pill("Try again", icon = Glyph.again, onClick = retry) }
    }
}

@Composable private fun Coming() { val calm = LocalMoves.current.calm; val k = remember { Animatable(.5f) }; LaunchedEffect(calm) { if (!calm) k.animateTo(1f, infiniteRepeatable(tween(900, easing = Standard), RepeatMode.Reverse)) }
    Column(Modifier.fillMaxWidth().semantics { contentDescription = "Finding the words" }.padding(start = 28.dp, end = 28.dp, top = 96.dp), Arrangement.spacedBy(26.dp)) { for ((i, part) in listOf(.82f, .58f, .74f, .46f, .66f, .52f).withIndex()) Box(Modifier.fillMaxWidth(part).height(22.dp).graphicsLayer { alpha = k.value * (1 - i * .12f) }.clip(CircleShape).background(Color.White.copy(alpha = .16f))) } }

/** How far the list reaches past what shows of it, above and below. */
private val AFAR = 120.dp
/** Puts the line called [now] at [anchor] in one step and lets the rows glide there. A line far away is simply shown, so nothing races past. */
private suspend fun follow(list: LazyListState, now: Int, anchor: Float, glide: Glide, calm: Boolean) {
    fun off(): Float? = list.layoutInfo.run { visibleItemsInfo.firstOrNull { it.index == now }?.let { it.offset - viewportStartOffset + it.size / 2f - anchor } }
    val near = off() != null; if (!near) { list.scrollToItem(now); glide.drop() }
    val by = off() ?: return; if (kotlin.math.abs(by) < 1f) return
    val moved = list.scrollBy(by); if (near && !calm) glide.shift(moved, now)
}

/** How far the line in [place] from the top has come in, when the whole arrival is at [t]: each a little after the one above. */
private fun risen(t: Float, place: Int) = Standard.transform(((t - place.coerceIn(0, 9) * .06f) / .46f).coerceIn(0f, 1f))

/** How bright a waiting line is: the last one still glows, the next one is ready, the rest step back but can be read. While reading, all are clear. */
private fun rest(far: Int, reading: Boolean) = when { far == 0 -> 1f; reading -> .8f; far == -1 || far == 1 -> .64f; far == -2 || far == 2 -> .55f; else -> .48f }

/**
 * One line. It comes a little closer when its turn comes. Where its words are timed, light runs through them as they are sung, each
 * word rises as it is reached, and one that is held for long glows. Only this line draws every frame.
 */
@Composable private fun SungLine(l: Lyric, far: Int, centred: Boolean, reading: Boolean, over: () -> Float, time: () -> Float) {
    val set = LocalApp.current.settings; val calm = LocalMoves.current.calm; val on = far == 0
    val bright by animateFloatAsState(rest(far, reading), if (calm) snap() else tween(360, easing = Standard), label = "line")
    val here = remember { Animatable(if (on) 1f else 0f) }; LaunchedEffect(on) { here.animateTo(if (on) 1f else 0f, if (calm) snap() else spring(.9f, if (on) 260f else 120f)) }
    if (l.rest) return Rest(on, over) { bright }
    val style = type(set.lyricSize, FontWeight.Bold, Color.White, set.lyricSize * 1.26f, if (centred) TextAlign.Center else TextAlign.Start)
    val sweeping = l.sung.isNotEmpty() && set.lyricsByWord
    val p = LocalApp.current.player; var frame by remember { mutableLongStateOf(0L) }; var laid by remember { mutableStateOf<TextLayoutResult?>(null) }
    if (on && sweeping) LaunchedEffect(p.playing) { if (p.playing) while (true) withFrameNanos { frame = it } }
    // A word that is held is written on its own, so the light around it is not cut by the next one.
    val pen = rememberTextMeasurer(8); val held = remember(l, style, sweeping) { if (!sweeping) emptyMap() else { var from = 0; HashMap<Int, TextLayoutResult>().also { m -> l.sung.forEachIndexed { i, w -> val bit = l.text.substring(from, w.end); if (w.to - w.from > HELD) m[i] = pen.measure(bit.trim(), style.copy(textAlign = TextAlign.Start), softWrap = false); from = w.end } } } }
    BasicText(l.text, Modifier.fillMaxWidth().graphicsLayer { alpha = if (sweeping) 1f else bright; val k = if (calm) 1f else .955f + .045f * here.value; scaleX = k; scaleY = k; transformOrigin = TransformOrigin(if (centred) .5f else 0f, .5f) }
        .drawWithContent { val t = laid; if (!sweeping || t == null || t.layoutInput.text.text != l.text) return@drawWithContent drawContent(); if (!on && here.value < .004f) return@drawWithContent drawText(t, Color.White, alpha = bright); frame; sung(t, l, held, if (on) time() else Float.MAX_VALUE, bright, .64f - .14f * here.value, if (calm) 0f else here.value) }, style, onTextLayout = { laid = it })
}
/** Draws every word on its own: [lit] is how strong a sung one is and [wait] one that is still to come. [here] is 1 while the line is the one being sung. */
private fun DrawScope.sung(t: TextLayoutResult, l: Lyric, held: Map<Int, TextLayoutResult>, now: Float, lit: Float, wait: Float, here: Float) { var from = 0; val soft = 13.dp.toPx(); val high = 2.6.dp.toPx() * here
    l.sung.forEachIndexed { n, w -> val end = w.end.coerceAtMost(t.layoutInput.text.length); if (end <= from) return@forEachIndexed; val k = ((now - w.from) / (w.to - w.from).coerceAtLeast(.05f)).coerceIn(0f, 1f)
        // The edge of the light is soft and runs a little ahead of the voice.
        fun light(x: Float) = Brush.horizontalGradient(listOf(Color.White.copy(alpha = lit), Color.White.copy(alpha = wait)), x - soft * .5f, x + soft * 1.5f)
        val own = held[n]; val first = t.layoutInput.text.text.let { x -> var c = from; while (c < end && x[c] == ' ') c++; c }
        if (own != null && k > 0f && k < 1f && t.getLineForOffset(first) == t.getLineForOffset(end - 1)) { val row = t.getLineForOffset(first); val x = t.getHorizontalPosition(first, true); val glow = .55f * kotlin.math.sin(Math.PI.toFloat() * k) * here
            translate(x, t.getLineBaseline(row) - own.firstBaseline - high * Standard.transform((k * 1.6f).coerceAtMost(1f))) { drawText(own, light(own.size.width * k), shadow = if (glow > .02f) Shadow(Color.White.copy(alpha = glow), Offset.Zero, 11.dp.toPx()) else Shadow.None) }
            from = end; return@forEachIndexed }
        // A long word can stand on two rows.
        var a = from; while (a < end) { val row = t.getLineForOffset(a); val b = minOf(end, t.getLineEnd(row)); val x0 = t.getHorizontalPosition(a, true); val x1 = if (b >= t.getLineEnd(row)) maxOf(t.getLineRight(row), x0) else t.getHorizontalPosition(b, true)
            val part = if (end - from == b - a) k else ((k * (end - from) - (a - from)) / (b - a)).coerceIn(0f, 1f)
            clipRect(x0 - .5f, t.getLineTop(row) - high, x1 + .5f, t.getLineBottom(row)) { translate(0f, -high * Standard.transform((part * 1.6f).coerceAtMost(1f))) {
                if (part >= 1f) drawText(t, Color.White, alpha = lit, shadow = Shadow.None) else if (part <= 0f) drawText(t, Color.White, alpha = wait, shadow = Shadow.None) else drawText(t, light(x0 + (x1 - x0) * part), shadow = Shadow.None) } }
            a = b }
        from = end }
    // What nobody timed at the end of a line, such as a bracket, waits with it.
    if (from < t.layoutInput.text.length) { val row = t.getLineForOffset(from); clipRect(t.getHorizontalPosition(from, true), t.getLineTop(row), size.width, size.height) { drawText(t, Color.White, alpha = if (now >= (l.sung.lastOrNull()?.to ?: 0f)) lit else wait) } } }

/** Seconds from which a word counts as held. */
private const val HELD = 1.2f

/** Nobody sings here. Three lights fill one after another for as long as it really lasts, and step forward just before the voice comes back. */
@Composable private fun Rest(on: Boolean, over: () -> Float, bright: () -> Float) { val p = LocalApp.current.player; val calm = LocalMoves.current.calm; var frame by remember { mutableLongStateOf(0L) }; val here = remember { Animatable(if (on) 1f else 0f) }; val moves = LocalMoves.current
    LaunchedEffect(on) { here.animateTo(if (on) 1f else 0f, moves.settle()) }; LaunchedEffect(on, p.playing, calm) { if (on && p.playing) while (true) withFrameNanos { frame = it / 1_000_000 } }
    Box(Modifier.semantics { contentDescription = "Music" }.size(84.dp, 30.dp).drawBehind { val ms = frame; val k = here.value.coerceIn(0f, 1.1f); val done = if (on) over() else 1f; val last = ((done - .93f) / .07f).coerceIn(0f, 1f)
        val breath = if (calm || !p.playing) 1f else 1f + .07f * kotlin.math.sin(ms / 1_000f * 2.4f); val size0 = 3.dp.toPx() + 3.5.dp.toPx() * k * breath * (1f + .35f * kotlin.math.sin(Math.PI.toFloat() * last)); val step = 11.dp.toPx() + 8.dp.toPx() * k
        for (i in 0 until 3) { val fill = (done * 3.2f - i).coerceIn(0f, 1f); drawCircle(Color.White, size0, Offset(7.dp.toPx() + i * step, size.height / 2), alpha = (bright() * (1 - k.coerceAtMost(1f)) + k.coerceAtMost(1f) * (.30f + .70f * fill)) .coerceIn(0f, 1f)) } }) }
