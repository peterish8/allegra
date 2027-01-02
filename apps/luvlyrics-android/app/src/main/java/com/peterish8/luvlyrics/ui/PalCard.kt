package com.peterish8.luvlyrics.ui

import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.social.Friends
import com.peterish8.luvlyrics.social.Pal
import com.peterish8.luvlyrics.social.STICKERS
import com.peterish8.luvlyrics.social.Theirs
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/** The colours somebody chose, or null where they follow their song and there is nothing to show of it here. */
internal fun tideOf(flow: String?): Tide? = Tide.entries.firstOrNull { it.name == flow && it != Tide.Song }

/** What [p] is hearing now, and the note they left, as far as this phone knows. */
internal fun Friends.songOf(p: Pal, now: Long): Song? = hearing.firstOrNull { it.from.name == p.name && it.until > now }?.song
internal fun Friends.noteOf(p: Pal, now: Long): Theirs? = moments.firstOrNull { it.from.name == p.name && it.moment.endsAt > now }

/** Whoever is listening comes first, then whoever left a note that is not answered yet. */
internal fun Friends.inOrder(pals: List<Pal>, now: Long) = pals.sortedBy { p -> if (songOf(p, now) != null) 0 else noteOf(p, now).let { if (it == null) 3 else if (it.mine == null) 1 else 2 } }
/** What a screen reader says of them. */
internal fun Friends.says(p: Pal, now: Long) = listOfNotNull(p.displayName, songOf(p, now)?.let { "listening to ${it.name}" }, noteOf(p, now)?.let { if (it.mine == null) "left a note" else "left a note, answered" }).joinToString(", ")

/**
 * A friend's face and what is new with them: a light goes round it and the cover lies on it while they listen, and a dot stands
 * on it when they left a note. The dot is full until the note is answered.
 */
@Composable fun FriendFace(p: Pal, size: Dp, song: Song?, note: Theirs?, modifier: Modifier = Modifier) { val t = loop(6_000, song != null); val tint = tideOf(p.flow)?.main ?: LocalLight.current.main
    Box(modifier.size(size).drawBehind { if (song != null) { val line = 2.dp.toPx(); val r = this.size.minDimension / 2 - line / 2
        drawCircle(Color.White, r, alpha = .16f, style = Stroke(line))
        rotate(t.value % 1f * 360f) { drawArc(Brush.sweepGradient(0f to tint.copy(alpha = 0f), .45f to tint, .5f to Color.White, .52f to Color.Transparent), 0f, 180f, false, Offset(line / 2, line / 2), Size(2 * r, 2 * r), style = Stroke(line, cap = StrokeCap.Round)) } } }, Alignment.Center) {
        Initial(p, size - 8.dp)
        if (song != null) Cover(song.art(150), size * .38f, Modifier.align(Alignment.BottomEnd).border(2.dp, Ink.ground, CircleShape), round = true)
        if (note != null) Box(Modifier.align(Alignment.TopEnd).size(16.dp).drawBehind { drawCircle(Ink.ground); if (note.mine == null) drawCircle(Color.White, 5.dp.toPx()) else drawCircle(Color.White, 4.dp.toPx(), style = Stroke(1.6.dp.toPx())) })
    }
}

/** A sticker on its way from the finger to the face of whoever it is for. */
internal class Toss { var what by mutableStateOf<String?>(null); var from = Offset.Zero; val way = Animatable(0f); val ring = Animatable(1f)
    suspend fun send(emoji: String, at: Offset, calm: Boolean) { if (calm) return; from = at; what = emoji; way.snapTo(0f); ring.snapTo(1f); way.animateTo(1f, spring(.86f, 120f)); what = null; ring.snapTo(0f); ring.animateTo(1f, spring(1f, 90f)) } }
/** Draws it over a card that stands at [home]; it lands at [to], measured in the card. */
@Composable internal fun Toss.Flying(home: () -> Offset, to: Offset) { val e = what ?: return
    Box(Modifier.clearAndSetSemantics { }.graphicsLayer { val k = way.value; val a = from - home(); val half = 18.dp.toPx(); translationX = a.x + (to.x - a.x) * k - half; translationY = a.y + (to.y - a.y) * k - 64.dp.toPx() * sin(PI.toFloat() * k.coerceIn(0f, 1f)) - half; val s = 1f + .7f * sin(PI.toFloat() * k.coerceIn(0f, 1f)) - .45f * k; scaleX = s; scaleY = s; rotationZ = -14f * sin(2 * PI.toFloat() * k) }.size(36.dp), Alignment.Center) { Say(e, type(26)) } }

/** The six answers. The one that was sent stands out and the rest step back. [send] is told where on the screen it was touched. */
@OptIn(ExperimentalLayoutApi::class) @Composable internal fun Stickers(mine: String?, send: (String, Offset) -> Unit) { val moves = LocalMoves.current; val view = LocalView.current; val run = rememberCoroutineScope()
    FlowRow(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Arrangement.spacedBy(4.dp)) { for ((emoji, name) in STICKERS) { val on = mine == emoji; val pop = remember { Animatable(1f) }; val at = remember { arrayOf(Offset.Zero) }
        Box(Modifier.size(Gap.touch).onGloballyPositioned { at[0] = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f) }.semantics { contentDescription = name; if (on) stateDescription = "Sent" }
            .press(if (on) "$name, sent" else name, CircleShape, give = .8f) { view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); if (!moves.calm) run.launch { pop.snapTo(.6f); pop.animateTo(1f, spring(.38f, 500f)) }; send(emoji, at[0]) }
            .background(if (on) Color.White.copy(alpha = .20f) else Color.White.copy(alpha = .07f)).then(if (on) Modifier.border(1.5.dp, Color.White.copy(alpha = .8f), CircleShape) else Modifier), Alignment.Center) {
            Say(if (emoji == "🥹") "🥺" else emoji, type(23), Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = if (mine == null || on) 1f else .55f }) } } }
}

private val FACE = 72.dp; private val PAD = 18.dp

/**
 * One friend, over whatever page they were touched on: their face grows out of the row it stood in, and under it is what they
 * hear, the note they left with its song and the answers to it, and the way to listen together.
 */
@Composable fun PalHost(behind: Behind) {
    val app = LocalApp.current; val nav = app.nav; val moves = LocalMoves.current; val want = nav.sheet as? Sheet.Pal
    var shown by remember { mutableStateOf<Sheet.Pal?>(null) }; val k = remember { Animatable(0f) }
    LaunchedEffect(want) { if (want != null) { shown = want; k.animateTo(1f, if (moves.calm) moves.fade() else spring(.82f, 360f)) } else if (shown != null) { k.animateTo(0f, if (moves.calm) moves.fade() else moves.open()); shown = null } }
    SideEffect { behind.pal = shown != null }
    val s = shown ?: return
    Needs(Friends.ME, Friends.LIST, Friends.THEIRS, Friends.HEARING)
    val f = app.friends; val edges = LocalEdges.current; val d = LocalDensity.current; val run = rememberCoroutineScope()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }; LaunchedEffect(Unit) { while (true) { delay(1_000); now = System.currentTimeMillis() } }
    val p = f.circle.friends.firstOrNull { it.name == s.name } ?: f.moments.firstOrNull { it.from.name == s.name }?.from ?: Pal(s.name, s.name)
    val song = f.songOf(p, now); val note = f.noteOf(p, now); val tint = tideOf(p.flow)?.main ?: LocalLight.current.main
    val waits = f.knocking.let { it != null && !it.over && it.to.name == p.name }
    var all by remember { mutableStateOf(IntSize.Zero) }; var tall by remember { mutableIntStateOf(0) }; var home by remember { mutableStateOf(Offset.Zero) }
    val toss = remember { Toss() }; var said by remember(note?.moment?.id) { mutableStateOf<String?>(null) }; val answer = said ?: note?.mine
    val scroll = rememberScrollState(); val face = with(d) { FACE.toPx() }; val pad = with(d) { PAD.toPx() }; val middle = Offset(pad + face / 2, pad + face / 2); val rings = loop(2_400, waits)
    Box(Modifier.fillMaxSize().onSizeChanged { all = it }) {
        Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black, alpha = .5f * k.value.coerceIn(0f, 1f)) }.semantics { contentDescription = "Close"; onClick { nav.show(null); true } }.pointerInput(Unit) { detectTapGestures { nav.show(null) } })
        val top = with(d) { (edges.top + 8.dp).toPx() }; val room = with(d) { (all.height - top - edges.bottom.toPx()).coerceAtLeast(0f) }
        // It opens where the finger is: its own face lies over the one that was touched, as far as the screen has room.
        fun y() = (if (s.from == null) (all.height - tall) / 2f else s.from.top - pad).coerceIn(top, maxOf(top, top + room - tall))
        Box(Modifier.align(Alignment.TopCenter).padding(horizontal = 16.dp).widthIn(max = 420.dp).offset { IntOffset(0, y().roundToInt()) }.onSizeChanged { tall = it.height }.onGloballyPositioned { home = it.positionInRoot() }) {
            Column(Modifier.graphicsLayer { val v = k.value; alpha = (v * 1.6f).coerceIn(0f, 1f); if (!moves.calm) { val a = s.from?.center?.minus(home) ?: middle; transformOrigin = TransformOrigin((a.x / size.width).coerceIn(0f, 1f), (a.y / size.height.coerceAtLeast(1f)).coerceIn(0f, 1f)); scaleX = .55f + .45f * v; scaleY = .55f + .45f * v } }
                .fillMaxWidth().heightIn(max = with(d) { room.toDp() }.coerceAtLeast(200.dp)).frosted(behind, Bend.sheet) { home }.pointerInput(Unit) { detectTapGestures { } }
                .drawBehind { drawCircle(Brush.radialGradient(listOf(tint.copy(alpha = .22f), Color.Transparent), middle, size.width * .76f), size.width * .76f, middle) }
                .semantics { paneTitle = p.displayName }.verticalScroll(scroll).padding(PAD), Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth().heightIn(min = FACE), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { Spacer(Modifier.size(FACE))
                    Column(Modifier.weight(1f)) { Title(p.displayName, style = type(22, FontWeight.Bold, line = 27f)); Say("@${p.name}", Type.meta) }
                    IconKey(Glyph.more, "More about ${p.displayName}", color = Ink.soft) { nav.show(Sheet.PalMenu(p.name, note?.moment?.id)) } }
                if (song != null) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Cover(song.art(150), Gap.cover); Column(Modifier.weight(1f)) { Say("Listening now", Type.meta); Say(song.name, Type.rowOn, lines = 2); Say(song.by, Type.meta) }; Bars(true) }
                if (note != null) { Note(note, tint) { val here = app.player.song?.ref == note.moment.song.ref
                        if (here && f.opened?.moment?.id == note.moment.id) app.player.toggle() else { f.opened = note; app.player.play(note.moment.song, "A moment from ${p.displayName}"); app.player.seek(note.moment.startSec.toFloat()) } }
                    Say(when { answer == null -> "Say something back"; answer == "song" -> "You sent a song back"; else -> "Sent to ${p.displayName}" }, Type.meta, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                    Stickers(answer) { emoji, at -> val was = said; said = emoji; run.launch { toss.send(emoji, at, moves.calm) }
                        app.scope.launch { var ok = false; app.friendly({ ok = true }) { tell("moments:react", "id" to note.moment.id, "emoji" to emoji) }.join(); if (!ok) said = was else if (f.opened?.moment?.id == note.moment.id) f.opened = f.opened?.copy(mine = emoji) } }
                    Pill("Send a song back", Modifier.fillMaxWidth(), icon = Glyph.share) { nav.show(Sheet.SongBack(note.moment.id)) } }
                AskToJoin(p, now)
                if (!app.room.on) Pill("Listen together", Modifier.fillMaxWidth(), main = song == null, enabled = !app.room.busy && app.online) {
                    nav.show(null)
                    nav.push(Place(Kind.LuvLink, "@${p.name}"))
                }
            }
            // The face is not part of the card that grows: it travels from the row to its own place.
            Box(Modifier.size(FACE).offset { IntOffset(pad.roundToInt(), pad.roundToInt() - scroll.value) }.graphicsLayer { val v = k.value; alpha = if (moves.calm || s.from == null) v.coerceIn(0f, 1f) else (v * 6).coerceIn(0f, 1f) * (1 - scroll.value / face).coerceIn(0f, 1f)
                if (!moves.calm && s.from != null) { val by = s.from.center - home - middle; translationX = by.x * (1 - v); translationY = by.y * (1 - v); val z = s.from.width / size.width; val land = 1 + .10f * sin(PI.toFloat() * toss.ring.value); scaleX = (z + (1 - z) * v) * land; scaleY = scaleX } }
                .drawBehind { val r = size.minDimension / 2
                    if (waits) for (i in 0..1) { val g = (rings.value + i / 2f) % 1f; drawCircle(tint, r * (1 + .7f * g), alpha = (1 - g) * .7f, style = Stroke(2.dp.toPx())) }
                    val g = toss.ring.value; if (g < 1f) drawCircle(Color.White, r * (1 + .6f * g), alpha = 1 - g, style = Stroke(3.dp.toPx() * (1 - g))) }) {
                FriendFace(p, FACE, song, note)
                if (answer != null && answer != "song" && toss.what == null) Box(Modifier.align(Alignment.TopEnd).clearAndSetSemantics { }.size(28.dp).clip(CircleShape).background(Ink.raised).rim(100.dp), Alignment.Center) { Say(if (answer == "🥹") "🥺" else answer, type(15)) }
            }
            toss.Flying({ home }, Offset(pad + face * .82f, pad + face * .18f))
        }
    }
}

/** A note as something said: a bubble with its tail towards the face, the line, their own words, and its song to hear from that second. */
@Composable private fun Note(x: Theirs, tint: Color, play: () -> Unit) { val app = LocalApp.current; val m = x.moment; val on = app.player.playing && app.player.song?.ref == m.song.ref && app.friends.opened?.moment?.id == m.id; val tail = remember { Path() }
    Column(Modifier.fillMaxWidth().drawBehind { val r = CornerRadius(Bend.card.toPx()); val a = FACE.toPx() / 2; val w = 9.dp.toPx(); tail.rewind(); tail.moveTo(a - w, 0f); tail.lineTo(a, -w); tail.lineTo(a + w, 0f); tail.close()
        drawRoundRect(Color.White, cornerRadius = r, alpha = .10f); drawPath(tail, Color.White, .10f); if (on) drawRoundRect(Brush.radialGradient(listOf(tint.copy(alpha = .28f), Color.Transparent), Offset(size.width, size.height), size.width * .8f), cornerRadius = r) }.padding(14.dp), Arrangement.spacedBy(10.dp)) {
        m.words?.let { Say(it, type(18, FontWeight.SemiBold, line = 24f), lines = 4) }
        m.line?.let { Say("“$it”", if (m.words == null) type(18, FontWeight.SemiBold, line = 24f) else type(15, color = Color.White.copy(alpha = .82f)), lines = 4) }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) { Cover(m.song.art(150), Gap.cover); Column(Modifier.weight(1f)) { Say(m.song.name, Type.rowOn, lines = 2); Say(m.song.by, Type.meta) }
            Box(Modifier.size(Gap.touch).semantics { contentDescription = if (on) "Pause" else "Play ${m.song.name} from that line" }.press(if (on) "Pause" else "Play", CircleShape, give = .88f, run = play).background(Ink.text), Alignment.Center) { Icon(if (on) Glyph.pause else Glyph.play, 20.dp, Ink.ground, fill = !on) } }
    }
}

/** The way to them: ask, wait with a light that runs out, or let them in when they are the one asking. */
@Composable private fun AskToJoin(p: Pal, now: Long) { val app = LocalApp.current; val f = app.friends; val r = app.room; val moves = LocalMoves.current; val out = f.knocking?.takeIf { it.to.name == p.name }; val at = f.incoming.firstOrNull { it.who.name == p.name && it.endsAt > now }
    val other = f.knocking?.takeIf { !it.over && it.to.name != p.name }
    val state = when { r.on -> 0; at != null -> 1; out != null && !out.over -> 2; else -> 3 }
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
        AnimatedContent(state, Modifier.fillMaxWidth(), { ContentTransform(fadeIn(moves.arrive()), fadeOut(moves.leave()), sizeTransform = if (moves.calm) null else SizeTransform(false) { _, _ -> moves.settle() }) }, label = "ask") { now2 -> when (now2) {
            0 -> if (r.invite != null) Pill("Invite to your LuvLink", Modifier.fillMaxWidth(), true, icon = Glyph.share) { invite(app.nav, r) } else Spacer(Modifier.size(0.dp))
            1 -> Pill("Let ${p.displayName} in", Modifier.fillMaxWidth(), true) { at?.let { letIn(app, it) } }
            2 -> Row(Modifier.fillMaxWidth().clip(CircleShape).background(Color.White.copy(alpha = .08f)).drawBehind { val left = ((out?.endsAt ?: now) - now) / 60_000f; drawRoundRect(Color.White, size = Size(size.width * left.coerceIn(0f, 1f), size.height), cornerRadius = CornerRadius(size.height / 2), alpha = .14f) }.padding(start = 20.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Say("Waiting for ${p.displayName}", Type.rowOn, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, 2); IconKey(Glyph.close, "Stop asking", color = Ink.soft) { stopAsking(app) } }
            else -> Pill(if (out?.over == true) "Ask again" else "Ask to join", Modifier.fillMaxWidth(), true, enabled = other == null) { app.friendly { knock(p) } }
        } }
        if (state == 3 && other != null) Say("Waiting for ${other.to.displayName}", Type.meta, lines = 2)
        if (state == 2 || (state == 3 && out?.over == true)) Say(if (out?.over == true) "No answer this time" else "They have a minute to let you in, if LuvLyrics is open on their phone.", type(13, color = Ink.soft, align = TextAlign.Center), Modifier.fillMaxWidth(), 3)
    }
}
