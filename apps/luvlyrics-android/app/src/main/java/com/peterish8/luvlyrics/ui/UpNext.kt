package com.peterish8.luvlyrics.ui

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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

/** What plays next, on glass made of the song's own light. It opens on the song that is playing; [close] says whether to put it away. */
@Composable fun UpNext(stage: Stage, modifier: Modifier, foot: Dp, close: (Boolean) -> Unit) {
    val app = LocalApp.current; val p = app.player; val rows = p.queue; val list = rememberLazyListState(); val moves = LocalMoves.current; val pull = remember { Animatable(0f) }; val run = rememberCoroutineScope(); var tall by remember { mutableFloatStateOf(1000f) }
    LaunchedEffect(Unit) { list.scrollToItem((p.index - 1).coerceAtLeast(0)) }
    // The list follows the music, unless a finger is on it.
    LaunchedEffect(p.index) { if (!list.isScrollInProgress && p.index in rows.indices) list.animateScrollToItem((p.index - 1).coerceAtLeast(0)) }
    val drag = rememberDraggableState { by -> run.follow { pull.snapTo((pull.value + by).coerceAtLeast(0f)) } }
    Column(modifier.onSizeChanged { tall = it.height.toFloat() }.graphicsLayer { translationY = pull.value }.clip(RoundedCornerShape(topStart = Bend.sheet, topEnd = Bend.sheet)).drawBehind { drawRect(Ink.raised); room(stage, .8f); drawRect(Color.Black, alpha = .28f); drawRect(Color.White, alpha = .05f) }
        .draggable(drag, Orientation.Vertical, onDragStopped = { v -> if (v > 800 || pull.value > tall * .25f) { close(true) } else launch { pull.animateTo(0f, moves.open(), v) } })) {
        Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp).size(36.dp, 5.dp).clip(CircleShape).background(Color.White.copy(alpha = .35f)))
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 14.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Say("Playing from", type(13, color = Color.White.copy(alpha = .78f))); Say(p.from.ifEmpty { "Your music" }, type(17, FontWeight.Bold)) }
            Box(Modifier.size(Gap.touch).semantics { contentDescription = "What plays next" }.press("What plays next", CircleShape, give = .9f) { app.nav.show(Sheet.QueueOptions) }, Alignment.Center) { Solid(Ion.options, 22.dp) }
            Row(Modifier.heightIn(min = 40.dp).press("Shuffle what plays next", CircleShape) { p.changeShuffle(!p.shuffle); app.say(if (p.shuffle) "Shuffled what plays next" else "Back in order") }.background(if (p.shuffle) Color.White else Color.White.copy(alpha = .14f)).padding(horizontal = 16.dp, vertical = 9.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { val c = if (p.shuffle) Ink.ground else Color.White; Solid(Ion.shuffle, 18.dp, c); Say("Shuffle", type(14, FontWeight.SemiBold, c)) }
        }
        LazyColumn(Modifier.weight(1f), list, PaddingValues(start = 8.dp, end = 8.dp, bottom = foot + 24.dp)) {
            itemsIndexed(rows, { _, x -> x.id }, { _, _ -> "song" }) { n, x -> Column(Modifier.animateItem()) {
                if (x.auto && (n == 0 || !rows[n - 1].auto)) Say("Autoplay", type(13, color = Color.White.copy(alpha = .78f)), Modifier.padding(start = 12.dp, top = 14.dp, bottom = 4.dp))
                QueueRow(x, n) } }
            if (p.upcoming.isEmpty()) item("none") { Empty("You’re all caught up", "This song can keep playing. Add songs from Stream or your Library to keep the music going.") }
        }
    }
}

@Composable private fun QueueRow(x: Item, n: Int) {
    val app = LocalApp.current; val p = app.player; val here = n == p.index; val away = remember { Animatable(0f) }; val run = rememberCoroutineScope(); var wide by remember { mutableFloatStateOf(1f) }; val moves = LocalMoves.current
    val drop = { if (x.auto) app.autoplay.drop(x.song); p.remove(x.id)?.let { app.say("Removed ${x.song.name}", it) } }
    val drag = rememberDraggableState { by -> run.follow { away.snapTo((away.value + by).coerceAtMost(0f)) } }
    Row(Modifier.fillMaxWidth().height(64.dp).onSizeChanged { wide = it.width.toFloat() }.graphicsLayer { translationX = away.value; alpha = 1 - (abs(away.value) / wide).coerceIn(0f, 1f) }
        .then(if (here) Modifier else Modifier.draggable(drag, Orientation.Horizontal, onDragStopped = { v -> if (v < -900 || away.value < -wide * .4f) { away.animateTo(-wide, moves.settle(), v); drop() } else away.animateTo(0f, moves.settle(), v) }))
        .semantics { if (!here) customActions = listOf(CustomAccessibilityAction("Remove from up next") { drop(); true }) }
        .press("${if (here) "Playing" else "Play"} ${x.song.name}, ${x.song.by}", RoundedCornerShape(Bend.card), hold = { app.nav.show(Sheet.SongMenu(x.song)) }, holdName = "More", give = .985f) { if (here) p.toggle() else p.to(n) }
        .background(if (here) Color.White.copy(alpha = .08f) else Color.Transparent).padding(start = 12.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Box(Modifier.size(48.dp), Alignment.Center) { Cover(x.song.art(150), 48.dp); if (here) { Box(Modifier.size(48.dp).clip(RoundedCornerShape(Bend.small)).background(Color.Black.copy(alpha = .45f))); Bars(p.playing && !p.waiting) } }
        Column(Modifier.weight(1f)) { Say(x.song.name, type(15, FontWeight.SemiBold, line = 19f)); Say(if (x.auto) app.autoplay.why[x.song.ref] ?: x.song.by else x.song.by, type(13, color = Color.White.copy(alpha = .78f), line = 17f), Modifier.padding(top = 2.dp)) }
        if (n > p.index) Box(Modifier.reorder(x.id, { by -> val at = p.queue.indexOfFirst { it.id == x.id }; val to = at + by; if (at < 0 || to <= p.index || to > p.queue.lastIndex) false else { p.move(x.id, to); true } }, {}).padding(horizontal = 14.dp, vertical = 20.dp)) { Icon(Glyph.grip, 22.dp, Color.White.copy(alpha = .5f)) }
    }
}

/** Songs you know, songs you don't, and the line-up as a whole. */
@Composable fun QueueOptions() {
    val app = LocalApp.current; val p = app.player; SheetTitle("What plays next")
    fun mix(familiar: Boolean) {
        val lib = app.library; val book = app.taste.book; val mine = (lib.recent + lib.liked.orEmpty() + lib.songs.orEmpty()).distinctBy { it.ref }; val known = (lib.recent + lib.liked.orEmpty()).mapTo(HashSet()) { it.ref }
        val pool = if (familiar) mine else app.discover.run { forYou + more + trending } + mine
        val next = QueueMix.make(p.queue.take(p.index + 1).map { it.song }, p.upcoming.map { it.song }, pool, familiar) { it.ref in known || book?.familiar(it) == true }
        if (next == null) app.say(if (familiar) "Everything up next is already familiar" else "Everything up next is already new to you") else { val back = p.lineUp(next); app.say(if (next.isEmpty()) "No songs like that to add yet" else if (familiar) "Up next is now songs you know" else "Up next is now songs you haven’t heard", back) }
    }
    Act(Glyph.heart, "Familiar", "Only songs you know") { mix(true) }
    Act(Glyph.search, "Discover", "Only songs you haven’t heard") { mix(false) }
    Act(Glyph.radio, "Autoplay", if (app.settings.autoplay) "Similar songs follow when yours run out" else "Off. The music stops after your last song.", on = app.settings.autoplay, close = false) { app.settings.autoplay(!app.settings.autoplay) }
    if (p.upcoming.isNotEmpty()) Act(Glyph.close, "Clear what plays next") { app.say("Queue cleared", p.clearUpcoming()) }
}
