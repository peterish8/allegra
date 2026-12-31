package com.peterish8.luvlyrics.ui

import androidx.compose.ui.zIndex
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.play.Item
import com.peterish8.luvlyrics.play.QueueMix
import kotlinx.coroutines.launch
import kotlin.math.abs

/** What plays next, on glass made of the song's own light. It opens on the song that is playing; [close] says whether to put it away.
 *  [set] in a pane that has its own glass, it is only the list and its header, and nothing puts it away. */
@Composable fun UpNext(stage: Stage, modifier: Modifier, foot: Dp, set: Boolean = false, close: (Boolean) -> Unit) {
    val app = LocalApp.current; val p = app.player; val rows = p.queue; val list = rememberLazyListState(); val moves = LocalMoves.current; val pull = remember { Animatable(0f) }; val run = rememberCoroutineScope(); var tall by remember { mutableFloatStateOf(1000f) }; val haul = remember { Haul(list) }
    // The radio's songs stand under a word of their own, which is one more place in the list.
    val cut = rows.indexOfFirst { it.auto }.let { if (it < 0) rows.size else it }; fun lies(n: Int) = if (n >= cut) n + 1 else n
    LaunchedEffect(Unit) { list.scrollToItem(lies((p.index - 1).coerceAtLeast(0))) }
    // The list follows the music, unless a finger is on it.
    LaunchedEffect(p.index) { if (!list.isScrollInProgress && haul.held == null && p.index in rows.indices) list.animateScrollToItem(lies((p.index - 1).coerceAtLeast(0))) }
    val drag = rememberDraggableState { by -> run.follow { pull.snapTo((pull.value + by).coerceAtLeast(0f)) } }
    val sheet = if (set) Modifier else Modifier.graphicsLayer { translationY = pull.value }.clip(RoundedCornerShape(topStart = Bend.sheet, topEnd = Bend.sheet)).drawBehind { drawRect(Ink.raised); room(stage, .8f); drawRect(Color.Black, alpha = .28f); drawRect(Color.White, alpha = .05f) }
        .draggable(drag, Orientation.Vertical, onDragStopped = { v -> if (v > 800 || pull.value > tall * .25f) { close(true) } else launch { pull.animateTo(0f, moves.open(), v) } })
    Column(modifier.onSizeChanged { tall = it.height.toFloat() }.then(sheet)) {
        if (!set) Box(Modifier.align(Alignment.CenterHorizontally).size(120.dp, 22.dp).semantics { contentDescription = "Close up next" }.press(null, CircleShape) { close(true) }, Alignment.Center) { Box(Modifier.size(36.dp, 5.dp).clip(CircleShape).background(Color.White.copy(alpha = .5f))) }
        val large = LocalDensity.current.fontScale > 1.25f
        val words: @Composable (Modifier) -> Unit = { m -> Column(m) { Say("Playing from", type(13, color = Over.second), lines = 2); Say(p.from.ifEmpty { "Your music" }, type(17, FontWeight.Bold), Modifier.semantics { heading() }, if (large) 2 else 1) } }
        val keys: @Composable () -> Unit = { Box(Modifier.size(Gap.touch).semantics { contentDescription = "What plays next" }.press("What plays next", CircleShape, give = .9f) { app.nav.show(Sheet.QueueOptions) }, Alignment.Center) { Solid(Ion.options, 22.dp) }
            Row(Modifier.heightIn(min = Gap.touch).semantics { stateDescription = if (p.shuffle) "On" else "Off" }.press("Shuffle what plays next", CircleShape) { p.changeShuffle(!p.shuffle); app.say(if (p.shuffle) "Shuffled what plays next" else "Back in order") }.background(if (p.shuffle) Color.White else Color.White.copy(alpha = .14f)).padding(horizontal = 16.dp, vertical = 9.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { val c = if (p.shuffle) Ink.ground else Color.White; Solid(Ion.shuffle, 18.dp, c); Say("Shuffle", type(14, FontWeight.SemiBold, c)) } }
        if (large) Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 10.dp)) { words(Modifier); Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { keys() } }
        else Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) { words(Modifier.weight(1f)); keys() }
        LazyColumn(Modifier.weight(1f), list, PaddingValues(start = 8.dp, end = 8.dp, bottom = foot + 24.dp)) {
            fun row(n: Int, x: Item) = item(x.id, "song") { val own = haul.held == x.id; Box(Modifier.zIndex(if (own) 1f else 0f).then(if (haul.still || haul.held != null) Modifier else Modifier.animateItem())) { QueueRow(x, n, lies(n), haul, cut) } }
            for (n in 0 until cut) row(n, rows[n])
            if (cut < rows.size) item("autoplay", "word") { val step = rememberAside(haul, cut, "autoplay"); Say("Autoplay", type(13, FontWeight.SemiBold, Over.second), Modifier.graphicsLayer { translationY = step.value }.padding(start = 12.dp, top = 14.dp, bottom = 4.dp)) }
            for (n in cut until rows.size) row(n, rows[n])
            if (p.upcoming.isEmpty()) item("none") { Empty("You’re all caught up", "This song can keep playing. Add songs from Stream or your Library to keep the music going.") }
        }
    }
}
/** Steps aside for a row in the hand, with the weight of a real one, and stands in its own place again the moment that is put down. */
@Composable private fun rememberAside(haul: Haul, at: Int, key: Any): Animatable<Float, androidx.compose.animation.core.AnimationVector1D> { val moves = LocalMoves.current; val a = remember(haul.laid) { Animatable(0f) }; val to = haul.aside(at, key); LaunchedEffect(to, a) { a.animateTo(to, moves.settle()) }; return a }

@Composable private fun QueueRow(x: Item, n: Int, at: Int, haul: Haul, cut: Int) {
    val app = LocalApp.current; val p = app.player; val here = n == p.index; val away = remember { Animatable(0f) }; val run = rememberCoroutineScope(); var wide by remember { mutableFloatStateOf(1f) }; val moves = LocalMoves.current; val view = LocalView.current; val mine = haul.held == x.id; val light = LocalLight.current.main; val step = rememberAside(haul, at, x.id)
    val drop = { if (x.auto) app.autoplay.drop(x.song); p.remove(x.id)?.let { app.say("Removed ${x.song.name}", it) } }
    val drag = rememberDraggableState { by -> run.follow { away.snapTo((away.value + by).coerceAtMost(0f)) } }
    fun shift(by: Int): Boolean { val i = p.queue.indexOfFirst { it.id == x.id }; val to = i + by; if (i < 0 || to <= p.index || to > p.queue.lastIndex) return false; p.move(x.id, to); return true }
    val later by rememberUpdatedState(cut); val now by rememberUpdatedState(p.index)
    // A row in the hand must stay alive while the list moves under it.
    val pin = LocalPinnableContainer.current; DisposableEffect(mine, pin) { val h = if (mine) pin?.pin() else null; onDispose { h?.release() } }
    Box(Modifier.fillMaxWidth().onSizeChanged { wide = it.width.toFloat() }.graphicsLayer { translationY = if (mine) haul.offset() else step.value; val k = if (mine) haul.up.value else 0f; val s = 1f + .03f * k; scaleX = s; scaleY = s }
        .drawBehind { val k = (-away.value / wide).coerceIn(0f, 1f); if (k > 0f) glyph(Glyph.trash, Offset(size.width - 22.dp.toPx() - 24.dp.toPx(), size.height / 2 - 12.dp.toPx()), 24.dp.toPx(), if (k > .4f) Ink.danger else Color.White, (k * 5).coerceAtMost(1f)) }) {
        Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).graphicsLayer { translationX = away.value; alpha = 1 - (abs(away.value) / wide).coerceIn(0f, 1f) }
            .then(if (here) Modifier else Modifier.draggable(drag, Orientation.Horizontal, onDragStopped = { v -> if (v < -900 || away.value < -wide * .4f) { view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); away.animateTo(-wide, moves.settle(), v); drop() } else away.animateTo(0f, moves.settle(), v) }))
            .semantics { if (!here) customActions = listOf(CustomAccessibilityAction("Remove from up next") { drop(); true }) + if (n > p.index) listOf(CustomAccessibilityAction("Move up") { shift(-1) }, CustomAccessibilityAction("Move down") { shift(1) }) else emptyList() }
            .press("${if (here) "Playing" else "Play"} ${x.song.name}, ${x.song.by}", RoundedCornerShape(Bend.card), hold = { app.nav.show(Sheet.SongMenu(x.song, place = x.id)) }, holdName = "More", give = .985f) { if (here) p.toggle() else p.to(n) }
            .drawBehind { val k = if (mine) haul.up.value.coerceIn(0f, 1f) else 0f; if (here) drawRect(Color.White, alpha = .08f); if (k > 0f) { drawRect(lerp(light, Color.Black, .62f), alpha = .96f * k); drawRect(Color.White, alpha = .07f * k) } }.then(if (mine) Modifier.rim(Bend.card) else Modifier).padding(start = 12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Box(Modifier.size(48.dp), Alignment.Center) { Cover(x.song.art(150), 48.dp); if (here) { Box(Modifier.size(48.dp).clip(RoundedCornerShape(Bend.small)).background(Color.Black.copy(alpha = .45f))); Bars(p.playing && !p.waiting) } }
            Column(Modifier.weight(1f).padding(vertical = 8.dp)) { Say(x.song.name, type(15, FontWeight.SemiBold, line = 19f)); Say(if (x.auto) app.autoplay.why[x.song.ref] ?: x.song.by else x.song.by, type(13, color = Over.second, line = 17f), Modifier.padding(top = 2.dp)) }
            if (n > p.index) Box(Modifier.size(Gap.touch, 64.dp).semantics { contentDescription = "Move ${x.song.name}"; customActions = listOf(CustomAccessibilityAction("Move up") { shift(-1) }, CustomAccessibilityAction("Move down") { shift(1) }) }.pointerInput(x.id) {
                fun may() = now + 1..p.queue.size - if (later < p.queue.size) 0 else 1
                fun passed() { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) }
                // The grip is there for nothing else, so it needs no long press.
                detectVerticalDragGestures({ haul.wall = later; if (haul.take(x.id)) { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); run.launch { haul.up.animateTo(1f, moves.press()) }; run.launch { haul.roam(may(), ::passed) } } },
                    { run.launch { haul.drop(moves) { to -> p.move(x.id, if (to > later) to - 1 else if (to == later && at < later) to - 1 else to) } } }, { haul.cancel() }) { c, by -> c.consume(); if (haul.held == x.id && haul.by(by, may())) passed() } }, Alignment.Center) { Icon(Glyph.grip, 22.dp, Color.White.copy(alpha = .78f)) }
        }
    }
}

/** Songs you know, songs you don't, and the line-up as a whole. */
@Composable fun QueueOptions() {
    val app = LocalApp.current; val p = app.player; SheetTitle("What plays next")
    fun mix(familiar: Boolean) {
        val lib = app.library; val book = app.taste.book; val mine = (lib.recent + lib.liked.orEmpty() + lib.songs.orEmpty()).distinctBy { it.ref }; val known = (lib.recent + lib.liked.orEmpty()).mapTo(HashSet()) { it.ref }
        val pool = if (familiar) mine else app.discover.run { forYou + more + trending } + mine
        val next = QueueMix.make(p.queue.take(p.index + 1).map { it.song }, p.upcoming.map { it.song }, pool, familiar) { it.ref in known || book?.familiar(it) == true }
        if (next == null) app.say(if (familiar) "Everything up next is already familiar" else "Everything up next is already new to you") else if (next.isEmpty()) app.say("No songs like that to add yet") else { val back = p.lineUp(next); app.say(if (familiar) "Up next is now songs you know" else "Up next is now songs you haven’t heard", back) }
    }
    Act(Glyph.heart, "Familiar", "Only songs you know") { mix(true) }
    Act(Glyph.search, "Discover", "Only songs you haven’t heard") { mix(false) }
    Act(Glyph.radio, "Autoplay", if (app.settings.autoplay) "Similar songs follow when yours run out" else "Off. The music stops after your last song.", on = app.settings.autoplay, close = false) { app.settings.autoplay(!app.settings.autoplay) }
    if (p.queue.isNotEmpty()) Act(Glyph.plus, "Save as a playlist", "Everything in this queue, in this order", close = false) { app.nav.show(Sheet.SaveTo(p.queue.map { it.song }.distinctBy { it.ref })) }
    if (p.upcoming.isNotEmpty()) Act(Glyph.close, "Clear what plays next") { app.say("Queue cleared", p.clearUpcoming()) }
}
