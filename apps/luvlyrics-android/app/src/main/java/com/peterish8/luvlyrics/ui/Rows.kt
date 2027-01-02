package com.peterish8.luvlyrics.ui

import androidx.compose.ui.semantics.heading
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Album
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.data.Download
import com.peterish8.luvlyrics.data.SyncPlan
import com.peterish8.luvlyrics.data.hits
import com.peterish8.luvlyrics.restore.Spot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

/** One song in any list. A tap plays it and stays here; a long press opens everything else. While songs are being picked, [pick] says whether this one is, and a tap changes that. */
@Composable fun SongRow(s: Song, modifier: Modifier = Modifier, under: String = s.by, playlist: String? = null, number: Int? = null, seek: String = "", add: Boolean = false, recent: Boolean = false, pick: Boolean? = null, end: (@Composable () -> Unit)? = null, play: () -> Unit) {
    val app = LocalApp.current; val now = app.player.song?.ref == s.ref; val lost = SyncPlan.isPlaceholder(s); val away = out(s)
    val menu = { app.nav.show(Sheet.SongMenu(s, playlist, recent = recent)) }; val spot = remember { Spot() }
    Line(s.name, if (lost) "No longer in the catalog" else if (away) "Needs the internet · $under" else under, { if (pick != null) play() else if (lost) app.say("This song isn’t in the catalog any more") else if (away && !now) app.say("You’re offline, and ${s.name} isn’t on this phone") else if (now) app.player.toggle() else { if (number == null) Flight.go(s.art(150), spot); play() } }, modifier.semantics { if (pick != null) selected = pick; customActions = if (lost || pick != null) emptyList() else listOf(CustomAccessibilityAction(if (app.library.isLiked(s)) "Remove from Liked songs" else "Add to Liked songs") { val had = app.library.isLiked(s); app.say(if (had) "Removed from Liked songs" else "Added to Liked songs", app.library.toggleLike(s)); true },
        CustomAccessibilityAction("Play next") { app.player.playNext(listOf(s)); app.say("${s.name} plays next"); true }, CustomAccessibilityAction("Add to queue") { app.player.addToQueue(listOf(s)); app.say("${s.name} is in the queue"); true }, CustomAccessibilityAction("Add to playlist") { app.nav.show(Sheet.SaveTo(listOf(s))); true }) + listOfNotNull(playlist?.let { id -> CustomAccessibilityAction("Remove from this playlist") { takeOut(app, id, s); true } }) }, now, if (pick == null) menu else null, if (pick != null) "${if (pick) "Leave out" else "Pick"} ${s.name}, ${s.by}" else "${if (now && app.player.playing) "Pause" else "Play"} ${s.name}, ${s.by}", dim = lost || away, shown = if (seek.isEmpty()) null else lit(s.name, seek), shownUnder = if (seek.isEmpty() || lost || away) null else lit(under, seek),
        cover = {
            if (number != null && !now) Box(Modifier.size(28.dp), Alignment.Center) { Say("$number", Type.meta) }
            else Box(Modifier.size(if (number != null) 28.dp else Gap.cover), Alignment.Center) { if (number == null) Cover(s.art(150), Gap.cover, Modifier.spot(spot)); if (now) { if (number == null) Box(Modifier.size(Gap.cover).clip(RoundedCornerShape(Bend.small)).background(Ink.ground.copy(alpha = .55f))); Bars(app.player.playing && !app.player.waiting) } }
        }) { val coming = if (s.onPhone) null else app.downloads.of(s)
            if (coming != null) DownloadKey(s, coming)
            else if (s.ref in app.library.files) Icon(Glyph.download, 15.dp, Ink.faint)
            if (add && !lost && pick == null) AddKey(s)
            if (pick != null) Mark(pick) else if (end != null) end() else IconKey(Glyph.more, "More for ${s.name}", color = Ink.faint, onClick = menu) }
}

/** A song that is new to you, put among your Liked songs in one touch. The key stays as a tick, and a second touch takes it back. */
@Composable private fun AddKey(s: Song) { val app = LocalApp.current; val spot = remember { Spot() }; val on = app.library.isLiked(s)
    val says = if (on) "Remove ${s.name} from Liked songs" else "Add ${s.name} to Liked songs"
    Box(Modifier.size(44.dp, Gap.touch).semantics { contentDescription = says; if (on) stateDescription = "Liked" }.press(says, androidx.compose.foundation.shape.CircleShape, give = .86f) { if (!on) Flight.light(spot); val undo = app.library.toggleLike(s); app.say(if (on) "Removed from Liked songs" else "Added to Liked songs", undo) }, Alignment.Center) {
        Beat(on) { Solid(if (on) Ion.added else Ion.add, 21.dp, if (on) Ink.text else Ink.soft, Modifier.spot(spot)) } } }

/** The song can't be heard now: there is no connection, and it is neither downloaded nor still whole from the last time it played. */
@Composable fun out(s: Song): Boolean { val app = LocalApp.current; if (app.online || s.onPhone || s.ref in app.library.files) return false
    val whole by androidx.compose.runtime.produceState(true, s.ref) { value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { com.peterish8.luvlyrics.play.PlayService.whole(app, s.ref) != null }.getOrDefault(false) } }; return !whole }

/** A song on its way to the phone: a ring that fills. A touch pauses it, goes on, or tries again. */
@Composable fun DownloadKey(s: Song, d: Download, modifier: Modifier = Modifier) { val app = LocalApp.current; val moves = LocalMoves.current; val k by androidx.compose.animation.core.animateFloatAsState(d.progress, moves.open(), label = "ring")
    val percent = "${(d.progress * 100).toInt()} percent"; val (says, state) = when (d.state) { Download.State.Running -> "Pause the download of ${s.name}" to percent; Download.State.Queued -> "Pause the download of ${s.name}" to "In line"; Download.State.Paused -> "Resume the download of ${s.name}" to "Paused at $percent"; Download.State.Failed -> "Try the download of ${s.name} again" to (d.error ?: "Didn’t download") }
    Box(modifier.size(40.dp, Gap.touch).semantics { contentDescription = says; stateDescription = state }.press(says, androidx.compose.foundation.shape.CircleShape, give = .88f) { if (d.state == Download.State.Running || d.state == Download.State.Queued) app.downloads.pause(d.ref) else app.downloads.retry(d.ref) }, Alignment.Center) {
        Box(Modifier.size(26.dp).drawBehind { val w = 2.dp.toPx(); val line = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round); val r = this.size.minDimension / 2 - w / 2; val c = if (d.state == Download.State.Failed) Ink.danger else Ink.text
            drawCircle(Ink.text, r, alpha = .16f, style = line); if (d.state == Download.State.Failed) drawCircle(c, r, alpha = .7f, style = line) else if (k > 0f) drawArc(c, -90f, 360f * k, false, Offset(center.x - r, center.y - r), Size(2 * r, 2 * r), alpha = if (d.state == Download.State.Paused) .5f else 1f, style = line) }, Alignment.Center) {
            Icon(when (d.state) { Download.State.Running, Download.State.Queued -> Glyph.pause; Download.State.Paused -> Glyph.play; Download.State.Failed -> Glyph.repeat }, 13.dp, if (d.state == Download.State.Failed) Ink.danger else if (d.state == Download.State.Queued) Ink.soft else Ink.text, fill = d.state == Download.State.Paused) } } }

/** Three bars on the playing song. They move with the sound and stand still without it. */
@Composable fun Bars(moving: Boolean, size: Dp = 16.dp) {
    val calm = LocalMoves.current.calm; val t = remember { Animatable(0f) }
    OnShow(moving, calm) { if (moving && !calm) t.animateTo(t.value + 1000f, infiniteRepeatable(tween(1_600_000, easing = LinearEasing), RepeatMode.Restart)) }
    Box(Modifier.size(size).drawBehind {
        val w = this.size.width / 4.6f
        for (i in 0..2) { val h = this.size.height * if (moving) .35f + .6f * kotlin.math.abs(kotlin.math.sin(t.value * (2.1f + i * .55f) + i * 1.3f)) else .35f; drawRoundRect(Ink.text, Offset(i * w * 1.8f, this.size.height - h), Size(w, h), CornerRadius(w / 2)) }
    })
}

/** A heading with an optional way to see the rest. */
@Composable fun Section(text: String, modifier: Modifier = Modifier, more: (() -> Unit)? = null, moreName: String = "See all", tight: Boolean = false) =
    Row(modifier.fillMaxWidth().padding(start = Gap.gutter, end = 4.dp, top = if (tight) 2.dp else 20.dp, bottom = if (tight) 0.dp else 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Title(text, Modifier.weight(1f).padding(vertical = 10.dp)); if (more != null) IconKey(Glyph.forward, "$moreName, $text", color = Ink.soft, onClick = more) }

/** A square card for a shelf. */
@Composable fun Card(title: String, under: String, art: String, size: Dp = 148.dp, round: Boolean = false, glyph: Path = Glyph.disc, hold: (() -> Unit)? = null, to: Place? = null, onClick: () -> Unit = {}) { val lift = rememberLift(); val spot = remember { Spot() }
    Column(Modifier.width(size).press("$title${if (under.isEmpty()) "" else ", $under"}", Bend.tile, hold = hold, holdName = "More") { if (to != null) lift.open(to, art) else { Flight.go(art, spot); onClick() } }, Arrangement.spacedBy(2.dp), if (round) Alignment.CenterHorizontally else Alignment.Start) {
        Cover(art, size, Modifier.spot(spot).leaves(lift, to), Bend.card, round, glyph); Spacer(Modifier.height(6.dp)); Say(title, Type.rowOn, lines = roomy()); if (under.isNotEmpty()) Say(under, Type.meta) } }

@Composable fun SongShelf(songs: List<Song>, from: String, big: Boolean = true, recent: Boolean = false) { val app = LocalApp.current
    LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Gap.gutter), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(songs, { it.ref }) { s -> Card(s.name, s.by, s.art(500), if (big) 148.dp else 116.dp, hold = { app.nav.show(Sheet.SongMenu(s, recent = recent)) }) { app.player.play(songs, songs.indexOf(s), from) } } } }
@Composable fun AlbumShelf(albums: List<Album>) { val app = LocalApp.current
    LazyRow(contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = Gap.gutter), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(albums, { it.id }) { a -> Card(a.name, listOfNotNull(a.year, a.artist.ifBlank { null }).joinToString(" · "), a.artwork, hold = { app.nav.show(Sheet.ListMenu(a.name, a.artist, a.artwork, a.songs, Place(Kind.Album, a.id, a.name), true)) }, to = Place(Kind.Album, a.id, a.name)) } } }

/** A name with the letters that were typed in full white and the rest a step quieter, so the eye finds the match. */
@Composable fun lit(text: String, typed: String): androidx.compose.ui.text.AnnotatedString = remember(text, typed) { val at = hits(text, typed); if (at.isEmpty()) androidx.compose.ui.text.AnnotatedString(text) else androidx.compose.ui.text.buildAnnotatedString { append(text); addStyle(androidx.compose.ui.text.SpanStyle(color = Ink.soft), 0, text.length); for (r in at) addStyle(androidx.compose.ui.text.SpanStyle(color = Ink.text, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold), r.first, r.last + 1) } }

/** Words that change in place: the old ones rise away, the new ones come from below. A number that grew and a name that changed both read as one movement. */
@Composable fun Roll(text: String, style: androidx.compose.ui.text.TextStyle, modifier: Modifier = Modifier) { val moves = LocalMoves.current
    androidx.compose.animation.AnimatedContent(text, modifier, { if (moves.calm) androidx.compose.animation.ContentTransform(fadeIn(moves.arrive()), fadeOut(moves.leave()), sizeTransform = null)
        else androidx.compose.animation.ContentTransform(fadeIn(moves.arrive()) + slideInVertically(moves.settle()) { it / 2 }, fadeOut(moves.leave()) + slideOutVertically(moves.settle()) { -it / 2 }, sizeTransform = androidx.compose.animation.SizeTransform(false) { _, _ -> moves.settle() }) }, Alignment.CenterStart, "roll") { Say(it, style, lines = 2) } }

/** What scrolls up under a fixed header fades before it reaches it, and only once something is up there. */
fun Modifier.veiled(list: LazyListState) = veiled { if (list.firstVisibleItemIndex > 0) 1e4f else list.firstVisibleItemScrollOffset.toFloat() }
fun Modifier.veiled(gone: () -> Float) = graphicsLayer { compositingStrategy = if (gone() > 0f) androidx.compose.ui.graphics.CompositingStrategy.Offscreen else androidx.compose.ui.graphics.CompositingStrategy.Auto }.drawWithContent { drawContent(); val k = (gone() / 24.dp.toPx()).coerceIn(0f, 1f)
    // It takes the words away instead of painting over them, so whatever light lies behind stays whole.
    if (k > 0f) { val h = 28.dp.toPx(); drawRect(Brush.verticalGradient(0f to androidx.compose.ui.graphics.Color.Black.copy(alpha = 1 - k), 1f to androidx.compose.ui.graphics.Color.Black, endY = h), size = Size(size.width, h), blendMode = androidx.compose.ui.graphics.BlendMode.DstIn) } }

/** Brings a chosen chip fully into sight. */
suspend fun LazyListState.show(i: Int, calm: Boolean) { val at = layoutInfo.visibleItemsInfo.firstOrNull { it.index == i }; val end = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
    val by = if (at == null) { scrollToItem(i); 0 } else if (at.offset < 0) at.offset else if (at.offset + at.size > end) at.offset + at.size - end else 0; if (by != 0) if (calm) scrollBy(by.toFloat()) else animateScrollBy(by.toFloat()) }

/** A row that arrives comes out of the dark, and nothing around it slides. */
@Composable fun Modifier.arrives(row: androidx.compose.foundation.lazy.LazyItemScope): Modifier { val moves = LocalMoves.current; return with(row) { animateItem(fadeInSpec = moves.fade(), placementSpec = null, fadeOutSpec = null) } }
/** A row of the listener's own list: when one leaves, the others close the gap softly, and one that comes back finds it open. */
@Composable fun Modifier.settles(row: androidx.compose.foundation.lazy.LazyItemScope): Modifier { val moves = LocalMoves.current; return with(row) { animateItem(fadeInSpec = moves.fade(), placementSpec = if (moves.calm) null else moves.settle(), fadeOutSpec = moves.fade()) } }

/** Shows what is inside only if the wait is long enough to notice. A quick answer never flashes a placeholder. */
@Composable fun Soon(after: Long = 260, inside: @Composable () -> Unit) { val k = remember { Animatable(0f) }; val moves = LocalMoves.current; LaunchedEffect(Unit) { delay(after); k.animateTo(1f, moves.fade()) }; Box(Modifier.graphicsLayer { alpha = k.value }) { inside() } }

/**
 * Rows that are on their way. Only their places are drawn, in hair lines, and the room's light passes over them from top to
 * bottom: no grey blocks that look like something broken. After a while it also says in words what is awaited.
 */
@Composable fun Waiting(rows: Int = 6, what: String = "Getting the songs") { val room = LocalLight.current; val calm = LocalMoves.current.calm; val t = remember { Animatable(0f) }; val said = remember { Animatable(0f) }
    OnShow(calm) { if (!calm) t.animateTo(1f, infiniteRepeatable(tween(1_500, easing = LinearEasing), RepeatMode.Restart)) }; LaunchedEffect(Unit) { kotlinx.coroutines.delay(1_200); said.animateTo(1f, tween(400)) }
    Box(Modifier.fillMaxWidth().height(Gap.row * rows).semantics { contentDescription = what; liveRegion = LiveRegionMode.Polite }.drawBehind { val line = 1.dp.toPx(); val side = Gap.cover.toPx(); val x = Gap.gutter.toPx(); val c = lerp(room.main, Color.White, .35f)
        for (i in 0 until rows) { val y = i * Gap.row.toPx() + 6.dp.toPx(); val near = if (calm) .4f else (1 - kotlin.math.abs(t.value * (rows + 3) - 1.5f - i) / 1.5f).coerceIn(0f, 1f); val a = (.07f + .40f * near * near) * (1 - i / (rows + 2f))
            drawRoundRect(c, Offset(x + line / 2, y + line / 2), Size(side - line, side - line), CornerRadius(Bend.small.toPx()), Stroke(line), a); val at = x + side + 14.dp.toPx(); val soft = Brush.horizontalGradient(listOf(c, Color.Transparent), at, at + (190 - i * 14).dp.toPx())
            drawLine(soft, Offset(at, y + 15.dp.toPx()), Offset(at + (190 - i * 14).dp.toPx(), y + 15.dp.toPx()), 2.dp.toPx(), StrokeCap.Round, alpha = a); drawLine(soft, Offset(at, y + 31.dp.toPx()), Offset(at + 110.dp.toPx(), y + 31.dp.toPx()), line * 1.5f, StrokeCap.Round, alpha = a * .7f) } }, Alignment.BottomCenter) {
        Say(what, Type.meta, Modifier.padding(bottom = 14.dp).graphicsLayer { alpha = said.value }.clearAndSetSemantics { }) } }

/** The parts of a page that opens in steps. Null where a page simply appears. */
val LocalReveal = androidx.compose.runtime.compositionLocalOf<Animatable<Float, androidx.compose.animation.core.AnimationVector1D>?> { null }
/** 0 to 1 once, after the picture that opened the page has landed. */
@Composable fun rememberReveal(key: String, on: Boolean): Animatable<Float, androidx.compose.animation.core.AnimationVector1D>? {
    if (!on || LocalMoves.current.calm) return null
    var seen by androidx.compose.runtime.saveable.rememberSaveable(key) { androidx.compose.runtime.mutableStateOf(false) }; val k = remember(key) { Animatable(if (seen) 1f else 0f) }
    LaunchedEffect(key) { if (!seen) { kotlinx.coroutines.delay(200); k.animateTo(1f, tween(800, easing = LinearEasing)); seen = true } }; return k }
/** Part [step] of such a page: it fades in and rises a little, after the parts before it. */
@Composable fun Modifier.revealed(step: Int): Modifier { val k = LocalReveal.current ?: return this
    // A part that can't be seen yet can't be touched or read out either.
    val unseen by remember(k, step) { androidx.compose.runtime.derivedStateOf { k.value * 1.8f - step * .22f <= 0f } }
    return graphicsLayer { val x = (k.value * 1.8f - step * .22f).coerceIn(0f, 1f); val e = 1 - (1 - x) * (1 - x) * (1 - x); alpha = e; translationY = (1 - e) * 22.dp.toPx() }
        .then(if (!unseen) Modifier else Modifier.clearAndSetSemantics { }.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial).changes.forEach { it.consume() } } }) }

/** Rows that come after the page did: each rises a little into its own place, one after the other. Only the first time; coming back shows them at once. */
@Composable fun rememberArrival(key: String, here: Boolean, slow: Boolean = false): Animatable<Float, androidx.compose.animation.core.AnimationVector1D> { val moves = LocalMoves.current; var seen by androidx.compose.runtime.saveable.rememberSaveable(key) { androidx.compose.runtime.mutableStateOf(here && !slow) }; val k = remember(key) { Animatable(if (seen) 1f else 0f) }
    LaunchedEffect(key, here) { if (here && !seen) { if (moves.calm) k.animateTo(1f, moves.fade()) else { if (slow) kotlinx.coroutines.delay(480); k.animateTo(1f, tween(if (slow) 1_200 else 520, easing = LinearEasing)) }; seen = true } }; return k }
fun Modifier.arrives(k: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>, i: Int, calm: Boolean) = graphicsLayer { val x = if (calm) k.value else ((k.value * 1.6f - (i.coerceAtMost(9)) * .065f)).coerceIn(0f, 1f); val e = 1 - (1 - x) * (1 - x) * (1 - x); alpha = e; if (!calm) translationY = (1 - e) * 18.dp.toPx() }

/** Nothing here, or it failed: what happened and the one thing to do about it. */
@Composable fun Empty(title: String, text: String, action: String? = null, modifier: Modifier = Modifier, lit: Boolean = false, run: () -> Unit = {}) =
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = if (lit) 8.dp else 40.dp), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        // A long explanation waits behind the "i", so the page says one thing and offers one thing to do.
        val long = text.length > 48
        Row(verticalAlignment = Alignment.CenterVertically) { Say(title, (if (lit) Type.page else Type.section).copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), Modifier.weight(1f, false).semantics { heading() }, 5); if (long) InfoButton("About $title", title, text, emptyList(), { false }) }
        if (!long) Say(text, Type.meta.copy(textAlign = androidx.compose.ui.text.style.TextAlign.Center), lines = 4)
        if (action != null) Pill(action, Modifier.padding(top = 10.dp), main = lit, onClick = run) }

/** The page's own head: back, a title, and room for one or two actions. */
/** [back] steps out of something inside the page first, so a page never needs a second back button. */
@Composable fun Head(title: String, modifier: Modifier = Modifier, big: Boolean = false, back: (() -> Unit)? = null, end: @Composable () -> Unit = {}) { val nav = LocalApp.current.nav
    val out = back != null || nav.stack.isNotEmpty()
    Row(modifier.fillMaxWidth().padding(top = LocalEdges.current.top + 4.dp, start = if (out) 4.dp else Gap.gutter, end = 4.dp), Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
        if (out) IconKey(Glyph.chevron, "Back") { if (back != null) back() else nav.back() }
        val first = if (title == "LuvLink") "Luv" else title.substringBefore(' ')
        val rest = title.removePrefix(first).trimStart()
        PageHeading(first, rest, Modifier.weight(1f).padding(vertical = if (big) 12.dp else 8.dp), separator = if (title == "LuvLink") "" else " ")
        end()
    }
}

/** Puts a list back on the row it was left at, even when rows above it have come or gone since. */
@Composable fun FindAgain(list: LazyListState, key: String) { val nav = LocalApp.current.nav
    LaunchedEffect(key) {
        val spot: Spot = nav.anchor(key) ?: return@LaunchedEffect; val name = spot.key ?: return@LaunchedEffect
        snapshotFlow { list.layoutInfo.totalItemsCount }.first { it > spot.index }
        if (list.isScrollInProgress) return@LaunchedEffect
        list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == name }?.let { if (it.index != list.firstVisibleItemIndex) list.scrollToItem(it.index, spot.offset) }
    } }
