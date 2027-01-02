package com.peterish8.luvlyrics.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Where a sheet comes to rest. All in pixels: 0 is its first height, [low] is gone below the edge, [high] (0 or less) is fully open. */
object Rise {
    const val FLICK = 900f
    fun rest(at: Float, speed: Float, low: Float, high: Float): Float = when {
        // A flick goes one stop in its direction, so throwing an open sheet down makes it small before it leaves.
        speed > FLICK -> if (at < 0f) 0f else low
        speed < -FLICK -> if (at > 0f) 0f else high
        at > low * .3f -> low
        at < high / 2 -> high
        else -> 0f
    }
    /** What the finger moves: freely between the ends, and not past them. */
    fun pull(at: Float, by: Float, low: Float, high: Float) = (at + by).coerceIn(high, low)
}

/** Sheets that draw themselves: the card of More, the side bar, the news and a friend's card. */
val Sheet?.own get() = this == Sheet.Create || this == Sheet.Me || this == Sheet.News || this is Sheet.Pal

/** What a screen reader says when the sheet opens. */
private fun nameOf(s: Sheet) = when (s) { is Sheet.SongMenu -> s.song.name; is Sheet.SaveTo -> "Add to playlist"; is Sheet.NewPlaylist -> "New playlist"; is Sheet.PlaylistMenu -> "Playlist"; is Sheet.RenamePlaylist -> "Edit playlist"; is Sheet.EditSong -> "Edit details"; is Sheet.Details -> "Song details"; is Sheet.Ask -> s.title
    Sheet.Sleep -> "Sleep timer"; Sheet.Tempo -> "Speed and pitch"; Sheet.Devices -> "Devices"; Sheet.Both -> "Play on both";Sheet.Tools -> "Sound and player"; is Sheet.Picture -> "A picture of these words"; Sheet.QueueOptions -> "Queue"; Sheet.Voice -> "Allegra is listening"; Sheet.SignIn -> "Sign in"; Sheet.Join -> "Bring your music together"; is Sheet.Seal -> "Backup password"; is Sheet.LyricsChoices -> "Lyrics"; is Sheet.Share -> "Share"
    is Sheet.AddSongs -> "Add songs"; is Sheet.SortBy -> "Sort songs"; is Sheet.CoverPick -> "Change cover"; is Sheet.Versions -> "Find another version"; is Sheet.DeleteSong -> "Delete song"; is Sheet.ListRow -> "Pick the right song"; Sheet.ListSave -> "Save the list"; is Sheet.PalMenu -> "About this person"; is Sheet.LeaveMoment -> "Leave a moment"; is Sheet.SongBack -> "Send a song back"; else -> "Menu" }

/**
 * The one sheet. It rises over a page that stays where it was and follows the finger both ways: down until it is gone, and up to
 * full height when there is more in it. A list inside pulls it down once it is at its own top. One sheet turns into the next in place.
 */
@Composable fun SheetHost() {
    val app = LocalApp.current; val nav = app.nav; val moves = LocalMoves.current; val run = rememberCoroutineScope(); val d = LocalDensity.current; var shown by remember { mutableStateOf<Sheet?>(null) }
    // Starts far below; the real distance is known once it is measured.
    val y = remember { Animatable(4000f) }; val box = remember { FloatArray(3) }
    fun low() = box[0].coerceAtLeast(1f)
    fun high() = -box[1]
    LaunchedEffect(nav.sheet) {
        val s = nav.sheet
        if (s != null && !s.own) { if (shown == null) y.snapTo(if (box[0] > 0f) low() else 4000f); shown = s; if (y.value > 0f) { androidx.compose.runtime.withFrameNanos { }; if (y.value > low()) y.snapTo(low()); y.animateTo(0f, moves.open()) } }
        else if (shown != null) { y.animateTo(low(), moves.open(), y.velocity); shown = null; box[0] = 0f } }
    val s = shown ?: return
    val drag = rememberDraggableState { by -> run.follow { y.snapTo(Rise.pull(y.value, by, low(), high())) } }
    suspend fun settle(v: Float) { val to = Rise.rest(y.value, v, low(), high()); if (to >= low()) nav.show(null) else y.animateTo(to, moves.open(), v) }
    val inner = remember { object : NestedScrollConnection {
        private fun take(by: Float): Offset { val to = Rise.pull(y.value, by, low(), high()); val used = to - y.value; if (used != 0f) run.follow { y.snapTo(to) }; return Offset(0f, used) }
        // Up: first the sheet grows, then the list moves. Down: first the list, then the sheet.
        override fun onPreScroll(available: Offset, source: NestedScrollSource) = if (available.y < 0 && y.value > high() && source == NestedScrollSource.UserInput) take(available.y) else Offset.Zero
        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource) = if (available.y > 0 && source == NestedScrollSource.UserInput) take(available.y) else Offset.Zero
        override suspend fun onPreFling(available: Velocity): Velocity { if (y.value == 0f || y.value <= high()) return Velocity.Zero; settle(available.y); return available }
    } }
    Box(Modifier.fillMaxSize(), Alignment.BottomCenter) {
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = .6f * (1 - y.value / low()).coerceIn(0f, 1f)) }.semantics { contentDescription = "Close"; onClick { nav.show(null); true } }.pointerInput(Unit) { detectTapGestures { nav.show(null) } })
        val top = LocalEdges.current.top + 8.dp
        Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().imePadding()
            .layout { m, c -> // Its first height leaves the page in sight. Pulled up, it takes what is there.
                val all = (c.maxHeight - top.roundToPx()).coerceAtLeast(0); val rest = minOf(660.dp.roundToPx(), (c.maxHeight * .82f).toInt()).coerceAtLeast(minOf(all, 300.dp.roundToPx())); val grown = (-y.value).coerceAtLeast(0f).toInt()
                val p = m.measure(c.copy(minHeight = 0, maxHeight = minOf(all, rest + grown))); box[1] = if (p.height >= minOf(all, rest + grown)) (all - rest).coerceAtLeast(0).toFloat() else grown.toFloat(); layout(p.width, p.height) { p.place(0, 0) } }
            .onSizeChanged { box[0] = it.height.toFloat() + with(d) { 40.dp.toPx() } }.graphicsLayer { translationY = y.value.coerceAtLeast(0f) }
            .clip(RoundedCornerShape(topStart = Bend.sheet, topEnd = Bend.sheet)).background(Ink.raised).rim(Bend.sheet)
            .draggable(drag, Orientation.Vertical, onDragStopped = { v -> settle(v) }).semantics { paneTitle = nameOf(s) }
            // The Tab key goes round inside.
            .focusProperties { onExit = { cancelFocusChange() } }.focusGroup().navigationBarsPadding()) {
            Box(Modifier.fillMaxWidth().padding(vertical = 10.dp), Alignment.Center) { Box(Modifier.size(36.dp, 5.dp).clip(CircleShape).background(Color.White.copy(alpha = .35f))) }
            AnimatedContent(s, Modifier.weight(1f, false).nestedScroll(inner), { ContentTransform(fadeIn(moves.fade()), fadeOut(moves.fade()), sizeTransform = if (moves.calm) null else SizeTransform(false) { _, _ -> moves.open() }) }, Alignment.TopStart, "sheet") { now -> Column(Modifier.padding(bottom = 12.dp)) { Body(now) } }
        }
    }
}
