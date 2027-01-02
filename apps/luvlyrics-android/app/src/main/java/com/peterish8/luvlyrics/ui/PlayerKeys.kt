package com.peterish8.luvlyrics.ui

import android.Manifest
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.data.ApiProblem
import kotlinx.coroutines.launch
import com.peterish8.luvlyrics.core.clock
import com.peterish8.luvlyrics.play.Trouble
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** White at the strengths the player uses over a cover: words, a quiet icon, a glass button. The light under them is deepened to fit, see [StageMath.calm]. */
internal object Over { val quiet = Color.White.copy(alpha = .78f); val second = Color.White.copy(alpha = .86f); val glass = Color.White.copy(alpha = .16f); val side = 28.dp; val thumb = 46.dp }

/** A round glass button of 38, with a finger's worth of room around it. */
@Composable internal fun Round(name: String, state: String? = null, run: () -> Unit, icon: @Composable () -> Unit) = Box(Modifier.width(48.dp).height(48.dp).semantics { contentDescription = name; if (state != null) stateDescription = state }.press(name, CircleShape, give = .9f, run = run), Alignment.Center) { Box(Modifier.size(38.dp).clip(CircleShape).background(Over.glass), Alignment.Center) { icon() } }

/** The song and what can be done with it. [aside] makes room at the start for the cover once it is a thumbnail. */
/** Opens the album a song came from, looking it up when the song does not say. */
internal fun App.openAlbum(s: Song) { scope.launch {
    val id = try { api.albumOf(s) } catch (e: ApiProblem) { say(e.text); return@launch } catch (e: java.io.IOException) { say("That didn’t load. Try again."); return@launch }
    if (id == null) say("No official album found for ${s.name}") else nav.push(Place(Kind.Album, id, s.album.orEmpty()))
} }
@Composable internal fun TitleRow(s: Song, aside: () -> Float, modifier: Modifier, loved: (Offset) -> Unit = {}) {
    val app = LocalApp.current; val nav = app.nav; val liked = app.library.isLiked(s); val seen = nav.deck != Deck.Closed
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Spacer(Modifier.layout { m, _ -> val x = m.measure(Constraints.fixed(((Over.thumb + 12.dp).toPx() * aside()).roundToInt(), 0)); layout(x.width, 0) { x.place(0, 0) } })
        Column(Modifier.weight(1f)) {
            Rolls(s.ref to s.name, Modifier.fillMaxWidth().semantics { heading() }) { Box(Modifier.press("Go to the album of ${s.name}", CircleShape, enabled = !s.onPhone) { app.openAlbum(s) }, Alignment.CenterStart) { Passing(it.second, type(24, FontWeight.Bold, Color.White, 32f), Modifier.heightIn(min = 30.dp), seen) } }
            // Only a new name moves: a new cover for the same song does not.
            Rolls(s.copy(artwork = ""), Modifier.fillMaxWidth()) { x -> Box(Modifier.heightIn(min = 26.dp).press("Go to ${x.leadArtist}", CircleShape, enabled = !x.onPhone && x.leadArtist.isNotBlank()) { nav.push(Place(Kind.Artist, x.leadArtist, x.leadArtist)) }, Alignment.CenterStart) { Passing(x.by, type(16, color = Over.second, line = 24f), move = seen) } }
        }
        Spacer(Modifier.width(6.dp))
        // With the words already beside the song there is no full screen of them to go to.
        if (nav.deck != Deck.Queue && !LocalSpace.current.split) Round(if (PlayerTools.fullLyrics) "Leave full screen" else "Full screen lyrics", run = { if (nav.deck != Deck.Lyrics) nav.deck(Deck.Lyrics); PlayerTools.fullLyrics = !PlayerTools.fullLyrics }) { Solid(if (PlayerTools.fullLyrics) Ion.shrink else Ion.grow, 19.dp) }
        if (!PlayerTools.fullLyrics) Round("More for ${s.name}", run = { nav.show(Sheet.SongMenu(s)) }) { Solid(Ion.more, 18.dp) }
        val spot = remember { Spot() }
        Round(if (liked) "Remove from Liked songs" else "Add to Liked songs", run = { if (!liked) spot.rect()?.let { loved(it.center) }; app.library.toggleLike(s) }) { Beat(liked) { Solid(if (liked) Ion.heart else Ion.heartLine, 20.dp, modifier = Modifier.spot(spot)) } }
    }
}

/** Something small that jumps once when it becomes true, and only then. */
@Composable fun Beat(on: Boolean, content: @Composable () -> Unit) { val moves = LocalMoves.current; val s = remember { Animatable(1f) }; var was by remember { mutableStateOf(on) }
    LaunchedEffect(on) { if (on && !was) { s.snapTo(.72f); s.animateTo(1f, moves.release()) }; was = on }; Box(Modifier.graphicsLayer { scaleX = s.value; scaleY = s.value }) { content() } }
/** The heart gives a small beat when it is filled, and only then. */
@Composable fun Heart(on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) = Beat(on) { IconKey(Glyph.heart, if (on) "Remove from Liked songs" else "Add to Liked songs", modifier, fill = on, onClick = onClick) }

@Composable internal fun Transport(modifier: Modifier, arrows: () -> Float = { 1f }, key: () -> Float = { 1f }) { val p = LocalApp.current.player
    Row(modifier.fillMaxWidth().height(72.dp), verticalAlignment = Alignment.CenterVertically) {
        val side = Modifier.weight(1f).graphicsLayer { alpha = arrows() }
        Skip(side, Ion.back, "Previous song", -1) { p.back() }; Box(Modifier.weight(1f).graphicsLayer { alpha = key() }, Alignment.Center) { PlayKey(72.dp) }; Skip(side, Ion.next, "Next song", 1) { p.next() } } }
/** The arrows lean the way they send the song. */
@Composable private fun Skip(modifier: Modifier, icon: Path, name: String, way: Int, run: () -> Unit) { val moves = LocalMoves.current; val x = remember { Animatable(0f) }; val go = rememberCoroutineScope()
    Box(modifier, Alignment.Center) { Box(Modifier.size(76.dp, 72.dp).semantics { contentDescription = name }.press(name, CircleShape, give = .92f) { run(); if (!moves.calm) go.launch { x.animateTo(way * 7f, moves.press()); x.animateTo(0f, moves.release()) } }, Alignment.Center) { Solid(icon, 42.dp, Color.White, Modifier.graphicsLayer { translationX = x.value.dp.toPx() }) } } }

/** What plays next on the left, the sound in the middle, the words on the right. */
@Composable internal fun Foot(s: Song, modifier: Modifier) {
    val app = LocalApp.current; val p = app.player; val nav = app.nav; val on = nav.deck == Deck.Lyrics; var taps by remember { mutableIntStateOf(0) }; var tapped by remember { mutableLongStateOf(0L) }
    // On a wide tablet the switch over the right half stands for the two buttons at the ends.
    val split = LocalSpace.current.split
    Row(modifier.fillMaxWidth(), if (split) Arrangement.Center else Arrangement.SpaceBetween, Alignment.CenterVertically) {
        if (!split) Box(Modifier.size(48.dp).semantics { contentDescription = "Up next" }.press("Up next", CircleShape, give = .86f) { nav.deck(Deck.Queue) }, Alignment.Center) { Solid(Ion.list, 26.dp, Over.quiet) }
        Row(Modifier.clip(CircleShape).background(Color.White.copy(alpha = .14f)).height(48.dp), verticalAlignment = Alignment.CenterVertically) {
            val far = app.connect.view.far
            Box(Modifier.widthIn(min = 64.dp).fillMaxHeight().semantics { contentDescription = if (far) "Devices" else "Sound and player tools" }.press(if (far) "Devices" else "Sound and player tools", CircleShape) { if (far) nav.show(Sheet.Devices) else nav.show(Sheet.Tools) }.padding(horizontal = 16.dp), Alignment.Center) { Solid(if (far) Ion.devices else Ion.speaker, 22.dp, if (far) Color.White else Over.quiet) }
            Box(Modifier.width(1.dp).height(22.dp).background(Color.White.copy(alpha = .3f)))
            // Only there while another phone or tablet of the listener's is.
            val both = app.connect.view.together.size > 1
            if (both || app.mates().isNotEmpty()) {
                Box(Modifier.widthIn(min = 64.dp).fillMaxHeight().semantics { contentDescription = "Play on both"; stateDescription = if (both) "On" else "Off" }.press("Play on both", CircleShape) { nav.show(Sheet.Both) }.padding(horizontal = 16.dp), Alignment.Center) { Box(Modifier.size(24.dp).drawBehind { bothSign(if (both) Color.White else Over.quiet, both) }) }
                Box(Modifier.width(1.dp).height(22.dp).background(Color.White.copy(alpha = .3f)))
            }
            val left = if (p.sleepLeft > 0) clock((p.sleepLeft / 1000).toInt()) else if (p.pauseAtEnd) "End" else null
            Row(Modifier.widthIn(min = 64.dp).fillMaxHeight().semantics { contentDescription = "Sleep timer"; stateDescription = if (p.pauseAtEnd) "Until the end of this song" else left?.let { "$it left" } ?: "Off" }.press("Sleep timer", CircleShape) { nav.show(Sheet.Sleep) }.padding(horizontal = 16.dp), Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) { Solid(Ion.timer, 21.dp, if (left != null) Color.White else Over.quiet); if (left != null) { val t = type(13, FontWeight.SemiBold, Color.White); if (p.pauseAtEnd) Say(left, t) else Digits(left, t) } }
        }
        if (!split) Box(Modifier.size(48.dp).semantics { contentDescription = "Lyrics"; stateDescription = if (on) "On" else "Off" }.press(null, CircleShape, give = .86f, hold = { nav.show(Sheet.LyricsChoices(s)) }, holdName = "Choose other lyrics") {
            val t = android.os.SystemClock.uptimeMillis(); taps = if (t - tapped < 320) taps + 1 else 1; tapped = t
            // Three quick taps change how a line lights up: all at once, or word by word.
            if (taps == 3) { app.settings.lyricsByWord(!app.settings.lyricsByWord); app.say(if (app.settings.lyricsByWord) "Lyrics light up word by word" else "Lyrics light up line by line"); nav.deck(Deck.Lyrics) } else nav.deck(if (on) Deck.Player else Deck.Lyrics)
        }, Alignment.Center) { val lit = remember { Animatable(if (on) 1f else 0f) }; val moves = LocalMoves.current; LaunchedEffect(on) { lit.animateTo(if (on) 1f else 0f, moves.settle()) }
            // The white disc grows out of the sign, so it can be seen where the words went.
            Box(Modifier.size(44.dp).drawBehind { val k = lit.value.coerceIn(0f, 1.1f); drawCircle(Color.White, size.minDimension / 2 * (.5f + .5f * k), alpha = (.92f * k).coerceIn(0f, 1f)) }, Alignment.Center) { Box(Modifier.size(24.dp).drawBehind { scale(size.width / 24f, Offset.Zero) { drawPath(Ion.quote, androidx.compose.ui.graphics.lerp(Over.quiet, Ink.ground, lit.value.coerceIn(0f, 1f))) } }) } }
    }
}

/** The play sign turns into the pause sign and back: its two halves become the two bars. */
@Composable fun PlayMark(playing: Boolean, size: Dp, color: Color = Color.White) { val moves = LocalMoves.current; val k = remember { Animatable(if (playing) 1f else 0f) }; val path = remember { Path() }
    LaunchedEffect(playing) { k.animateTo(if (playing) 1f else 0f, moves.press()) }
    Box(Modifier.size(size).drawBehind { mark(path, k.value, color) }) }
private val PLAY = floatArrayOf(6.3f, 4.6f, 12.4f, 8.2f, 12.4f, 15.8f, 6.3f, 19.4f, 12.3f, 8.15f, 18.7f, 11.95f, 18.7f, 12.05f, 12.3f, 15.85f)
private val PAUSE = floatArrayOf(7.7f, 4.9f, 9.5f, 4.9f, 9.5f, 19.1f, 7.7f, 19.1f, 14.5f, 4.9f, 16.3f, 4.9f, 16.3f, 19.1f, 14.5f, 19.1f)
private fun DrawScope.mark(path: Path, k: Float, color: Color) { path.rewind(); fun at(i: Int) = lerp(PLAY[i], PAUSE[i], k)
    for (h in 0..1) { val o = h * 8; path.moveTo(at(o), at(o + 1)); for (i in 2..6 step 2) path.lineTo(at(o + i), at(o + i + 1)); path.close() }
    scale(size.width / 24f, Offset.Zero) { drawPath(path, color); drawPath(path, color, style = Stroke(1.9f, cap = StrokeCap.Round, join = StrokeJoin.Round)) } }

/** What pressing play does now, for a screen reader. */
@Composable internal fun playName(): String { val p = LocalApp.current.player; return if (p.trouble != null && p.outside == null) "Try again" else if (p.playing) "Pause" else "Play" }
@Composable internal fun rememberPlay(): () -> Unit { val p = LocalApp.current.player; val permit = LocalPermit.current; return { if (!p.playing) permit(Manifest.permission.POST_NOTIFICATIONS) {}; p.toggle() } }
@Composable internal fun PlayKey(size: Dp) { val p = LocalApp.current.player; val name = playName()
    Box(Modifier.size(size).semantics { contentDescription = name; if (p.waiting) stateDescription = "Waiting for the network" }.press(null, CircleShape, give = .92f, run = rememberPlay()).background(Over.glass), Alignment.Center) { if (p.waiting) Pulse() else if (p.trouble != null && p.outside == null) Icon(Glyph.again, size * .46f, Color.White) else PlayMark(p.playing, size * .5f) } }

/** A quiet sign that sound is on its way. */
@Composable internal fun Pulse() { val calm = LocalMoves.current.calm; val k = remember { Animatable(.35f) }
    LaunchedEffect(calm) { if (!calm) k.animateTo(1f, infiniteRepeatable(tween(600), RepeatMode.Reverse)) }
    Box(Modifier.size(14.dp).graphicsLayer { alpha = k.value }.clip(CircleShape).background(Color.White)) }

/** Two buttons beside each other, or under each other when the words are large. */
@Composable internal fun Either(modifier: Modifier, across: Alignment.Horizontal = Alignment.Start, content: @Composable () -> Unit) = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f) Column(modifier, Arrangement.spacedBy(8.dp), across) { content() } else Row(modifier, Arrangement.spacedBy(8.dp)) { content() }

/** Why there is no sound, and what to do about it, on glass over the cover. A song that only waits for the network says that it goes on by itself. */
@Composable internal fun Halt(modifier: Modifier) { val app = LocalApp.current; val p = app.player; val moves = LocalMoves.current; val offline = p.waiting && !app.online; val why = p.trouble.takeIf { p.outside == null }
    val on = why != null || offline; val brief = app.nav.deck == Deck.Queue || (app.settings.wheel && androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f); val k = remember { Animatable(0f) }; LaunchedEffect(on) { k.animateTo(if (on) 1f else 0f, moves.open()) }
    var title by remember { mutableStateOf("") }; var text by remember { mutableStateOf("") }; if (on) { title = why?.title ?: "Waiting for the network"; text = why?.text ?: "The music goes on by itself when it is back." }
    if (!on && k.value == 0f) return
    Column(modifier.graphicsLayer { alpha = k.value.coerceIn(0f, 1f); translationY = (1 - k.value) * 16.dp.toPx() }.fillMaxWidth().clip(RoundedCornerShape(Bend.card)).background(Color.Black.copy(alpha = .74f)).rim(Bend.card).semantics { liveRegion = LiveRegionMode.Polite }.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = if (why != null && !brief) 8.dp else 14.dp)) {
        // Over the queue, and over the wheel with large words, there is only room for the reason; the play key tries again.
        Say(title, type(16, FontWeight.SemiBold), lines = 3); if (!brief) { Say(text, type(14, color = Ink.soft, line = 19f), Modifier.padding(top = 3.dp), 8)
        if (why != null) Either(Modifier.padding(top = 8.dp)) { Pill("Try again", main = true) { p.retry() }; if (why == Trouble.Gone) p.song?.let { s -> Pill("Another version") { app.nav.show(Sheet.Versions(s)) } } else if (why == Trouble.Away) { if (app.library.downloaded.isNotEmpty()) Pill("Open downloads") { app.nav.deck(Deck.Closed); app.nav.push(Place(Kind.Downloads)) } } else if (p.upcoming.isNotEmpty()) Pill("Next song") { p.next() } } }
    } }
