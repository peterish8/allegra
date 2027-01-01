package com.peterish8.luvlyrics.ui

import android.graphics.Bitmap
import android.view.HapticFeedbackConstants
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import kotlinx.coroutines.delay
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.peterish8.luvlyrics.sight.CoverSeek
import com.peterish8.luvlyrics.sight.Frame
import com.peterish8.luvlyrics.sight.Guess
import com.peterish8.luvlyrics.sight.Seen
import com.peterish8.luvlyrics.sight.Verdict
import kotlin.math.roundToInt

/** What the camera is pointed at: a LuvLyrics code, or any cover, poster or screen with a song on it. */
enum class Aiming(val label: String) { Code("Code"), Cover("Cover") }

internal val PHOTO: Path = PathParser().parsePathString("M6.5 4.5h11a2 2 0 0 1 2 2v11a2 2 0 0 1-2 2h-11a2 2 0 0 1-2-2v-11a2 2 0 0 1 2-2M4.8 16.6l4.4-4.6 3.6 3.7 2.2-2.2 4.2 4.1M14.6 8.9h.01").toPath()
internal val BOLT: Path = PathParser().parsePathString("M13.2 3.6 6.2 13.4h5l-.7 7 7.3-10.2h-5.2z").toPath()

/** Two words and the light between them. */
@Composable fun AimSwitch(at: Aiming, set: (Aiming) -> Unit) { val moves = LocalMoves.current; val k = animateFloatAsState(if (at == Aiming.Cover) 1f else 0f, moves.settle(), label = "aim")
    Row(Modifier.clip(CircleShape).background(Ink.control).rim(100.dp).drawBehind { val g = 4.dp.toPx(); val w = size.width / 2 - g; drawRoundRect(Color.White.copy(alpha = .16f), Offset(g + (size.width / 2 - g) * k.value, g), Size(w, size.height - 2 * g), CornerRadius(size.height)) }.selectableGroup()) {
        for (a in Aiming.entries) Box(Modifier.width(104.dp).height(Gap.touch).semantics { selected = a == at }.press(a.label, CircleShape, role = Role.Tab) { set(a) }, Alignment.Center) { Say(a.label, Type.action.copy(color = if (a == at) Ink.text else Ink.soft)) } } }

/** The round button that takes the photo. */
@Composable fun Shutter(run: () -> Unit) = Box(Modifier.size(72.dp).press("Take the photo", CircleShape, give = .88f, run = run).drawBehind { val r = size.width / 2; drawCircle(Color.White, r - 2.dp.toPx(), style = Stroke(3.dp.toPx())); drawCircle(Color.White, r - 8.dp.toPx()) })

/** Where a photo of [w] by [h] lies in a room, whole. */
internal fun fitted(w: Int, h: Int, room: Size): Rect { val k = minOf(room.width / w, room.height / h); val a = Size(w * k, h * k); return Rect(Offset((room.width - a.width) / 2, (room.height - a.height) / 2), a) }
private fun Rect.part(f: Frame) = Rect(left + f.left * width, top + f.top * height, left + f.right * width, top + f.bottom * height)

/**
 * The photo that was taken, while its song is looked for and after. A light passes over it and the words it reads stay lit; the
 * place where the cover was found glows; and then the real cover comes up out of that very place.
 */
@Composable fun CoverLook(photo: Bitmap, again: () -> Unit, type: () -> Unit) {
    val app = LocalApp.current; val moves = LocalMoves.current; val view = LocalView.current; val image = remember(photo) { photo.asImageBitmap() }
    var seen by remember(photo) { mutableStateOf<Seen?>(null) }; LaunchedEffect(photo) { CoverSeek.look(app, photo).collect { seen = it } }
    val s = seen; val best = s?.answer?.songs?.firstOrNull(); val sure = s?.answer?.sure == true; var kept by remember(photo) { mutableStateOf<Guess?>(null) }
    // The first sure answer stays: a later one must not swap the cover under a finger. One that was only read waits a moment, in case the same song comes with the cover of the photo, and an album waits for its songs.
    val settled = sure && best != null && (s?.done == true || best.album == null && best.cover >= Verdict.SAME); val album = sure && best?.album != null; val told = sure && best != null && best.album == null && best.by && best.text >= .97f; val latest by rememberUpdatedState(best)
    LaunchedEffect(settled, told, album) { if ((settled || told || album) && kept == null) { if (!settled) delay(if (told) 700 else 2_500); kept = latest; view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) } }
    val got = kept; val over = got != null || s?.done == true; val light = Glow.light(got?.song?.art(150)); val glow by animateFloatAsState(if (light != null) 1f else 0f, moves.fade(), label = "glow")
    val sweep = remember(photo) { Animatable(0f) }; val lit = remember(photo) { Animatable(0f) }; val rise = remember(photo) { Animatable(0f) }
    LaunchedEffect(over, moves.calm) { if (!over && !moves.calm) while (true) { sweep.snapTo(0f); sweep.animateTo(1f, tween(1_500, easing = LinearEasing)) } else sweep.snapTo(0f) }
    LaunchedEffect(s?.lines?.isNotEmpty()) { if (s?.lines?.isNotEmpty() == true) lit.animateTo(1f, tween(if (moves.calm) 200 else 700)) }
    LaunchedEffect(got) { if (got != null) rise.animateTo(1f, if (moves.calm) moves.fade() else spring(.74f, 130f)) }
    val quiet by animateFloatAsState(if (over) 1f else 0f, moves.open(), label = "quiet")

    BoxWithConstraints(Modifier.fillMaxSize().padding(bottom = LocalEdges.current.bottom)) { val whole = maxHeight; val tall by animateDpAsState(if (got != null) minOf(whole * .46f, 320.dp) else if (over) whole * .28f else whole - 132.dp, moves.open(), label = "tall"); val side = minOf(232.dp, tall * .8f, maxWidth * .62f)
        Box(Modifier.fillMaxSize().drawBehind { light?.let { l -> drawRect(Brush.radialGradient(listOf(l.main.copy(alpha = .42f * glow), Color.Transparent), Offset(size.width / 2, tall.toPx() * .55f), size.width * .95f), Offset(0f, -160.dp.toPx()), Size(size.width, size.height + 160.dp.toPx())) } })
        Column(Modifier.fillMaxSize().then(if (over) Modifier.verticalScroll(rememberScrollState()) else Modifier), horizontalAlignment = Alignment.CenterHorizontally) {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter).height(tall)) { val w = constraints.maxWidth.toFloat(); val h = constraints.maxHeight.toFloat()
                Box(Modifier.fillMaxSize().graphicsLayer { clip = true; shape = RoundedCornerShape(Bend.sheet); alpha = if (got != null) 1 - quiet else 1 - .5f * quiet }.background(Ink.deep).drawBehind {
                    val r = fitted(photo.width, photo.height, size); drawImage(image, dstOffset = IntOffset(r.left.roundToInt(), r.top.roundToInt()), dstSize = IntSize(r.width.roundToInt(), r.height.roundToInt()))
                    if (!over) { drawRect(Color.Black, alpha = .22f); band(r, sweep.value, moves.calm) }
                    s?.lines?.forEachIndexed { i, l -> words(r.part(l.at), ((lit.value * 1.6f) - i.coerceAtMost(6) * .1f).coerceIn(0f, 1f)) }
                    (got ?: best)?.hit?.takeIf { it.score >= Verdict.SAME }?.let { found(r.part(it.at), light?.main ?: Color.White) } })
                if (got != null) { val d = androidx.compose.ui.platform.LocalDensity.current; val px = with(d) { side.toPx() }
                    // It starts as large as it is in the photo and where it is there. Not seen in it, it comes up from the middle.
                    val from = got.hit?.takeIf { it.score >= Verdict.SAME }?.let { fitted(photo.width, photo.height, Size(w, h)).part(it.at) } ?: Rect(Offset(w / 2 - px * .3f, h / 2 - px * .3f), Size(px * .6f, px * .6f))
                    Cover(got.song.art(500), side, Modifier.align(Alignment.Center).graphicsLayer { val k = rise.value; if (moves.calm) alpha = k else { val z = lerp(from.width / px, 1f, k); scaleX = z; scaleY = lerp(from.height / px, 1f, k); translationX = lerp(from.center.x - w / 2, 0f, k); translationY = lerp(from.center.y - h / 2, 0f, k); alpha = (k * 6).coerceIn(0f, 1f) }; shadowElevation = 24.dp.toPx() * k.coerceIn(0f, 1f); shape = RoundedCornerShape(Bend.card) }, Bend.card) } }
            Column(Modifier.fillMaxWidth().padding(top = 14.dp).semantics(!over) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                if (!over) { Say(if (s == null) "Reading the cover" else "Finding the song", Type.section.copy(textAlign = TextAlign.Center)); Say("The photo stays on this phone.",Type.meta.copy(textAlign = TextAlign.Center), Modifier.padding(horizontal = 32.dp), 2) }
                else AnimatedVisibility(true, enter = fadeIn()) { Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                    val rest = s?.answer?.songs.orEmpty().filter { it.song.ref != got?.song?.ref }.take(if (got != null) 4 else 6)
                    if (got != null) Won(got) else if (rest.isNotEmpty()) { Title("Is it one of these?", style = Type.page.copy(textAlign = TextAlign.Center)); Say("Touch the right one.", Type.meta) }
                    else if (s?.offline == true) { Title(if (app.online) "Search isn’t answering" else "No connection", style = Type.page.copy(textAlign = TextAlign.Center)); Say(if (app.online) "The words were read. Try again in a moment to find the song." else "The words were read. Connect to the internet to find the song.", Type.meta.copy(textAlign = TextAlign.Center), Modifier.padding(horizontal = 32.dp), 3) }
                    else { Title("I couldn’t find it", style = Type.page.copy(textAlign = TextAlign.Center)); Say(if (s?.lines.isNullOrEmpty()) "There were no words I could read. Try again closer and straight on, or type the name." else "I read “${s!!.lines.maxBy { it.at.height }.text}”, but no song goes with it.", Type.meta.copy(textAlign = TextAlign.Center), Modifier.padding(horizontal = 32.dp), 4) }
                    if (rest.isNotEmpty()) Column(Modifier.fillMaxWidth().padding(top = 6.dp)) { if (got != null) Section("Or one of these"); for (g in rest) Line(g.song.name, if (g.album != null) "Album · ${g.song.artist}" else g.song.by, { if (g.album != null) app.nav.push(Place(Kind.Album, g.album.id, g.album.name)) else { app.player.play(g.song, "Scanned"); app.nav.deck(Deck.Player) } }, hold = if (g.album != null) null else ({ app.nav.show(Sheet.SongMenu(g.song)) }), cover = { Cover(g.song.art(150), Gap.cover) }) }
                    Row(Modifier.padding(vertical = 10.dp), Arrangement.spacedBy(8.dp)) { Pill("Scan another", main = got == null && rest.isEmpty(), icon = Glyph.scan, onClick = again); if (got == null) Pill("Type the name", icon = Glyph.search, onClick = type) } } } }
        }
    }
}

@Composable private fun Won(g: Guess) { val app = LocalApp.current; val s = g.song; val saved = app.library.songs.orEmpty().any { it.ref == s.ref }
    Column(Modifier.padding(horizontal = Gap.gutter).semantics(true) { liveRegion = LiveRegionMode.Assertive }, horizontalAlignment = Alignment.CenterHorizontally) { Title(s.name, style = Type.page.copy(textAlign = TextAlign.Center)); Say(if (g.album != null) listOfNotNull("Album", s.artist.ifEmpty { null }, g.album.year).joinToString(" · ") else s.by, Type.meta.copy(textAlign = TextAlign.Center), Modifier.padding(top = 2.dp), 2) }
    if (g.album != null) Pill("Open the album", Modifier.padding(top = 6.dp), main = true) { app.nav.push(Place(Kind.Album, g.album.id, g.album.name)) }
    else Row(Modifier.padding(top = 6.dp), Arrangement.spacedBy(8.dp)) { Pill("Play", main = true, icon = Glyph.play) { app.player.play(s, "Scanned"); app.nav.deck(Deck.Player) }
        Pill(if (saved) "Saved" else "Save", icon = if (saved) Glyph.tick else Glyph.plus, enabled = !saved) { app.library.save(listOf(s)); app.say("Saved to Library") { app.library.save(listOf(s), false) } } } }

/** The light that reads: a bright line with a long soft tail, from top to bottom. */
private fun DrawScope.band(r: Rect, t: Float, calm: Boolean) { if (calm) return; val y = r.top + r.height * (-.15f + 1.3f * t); val tail = r.height * .26f
    drawRect(Brush.verticalGradient(0f to Color.Transparent, .8f to Color.White.copy(alpha = .20f), .985f to Color.White.copy(alpha = .55f), 1f to Color.Transparent, startY = y - tail, endY = y + 2.dp.toPx()), Offset(r.left, y - tail), Size(r.width, tail + 2.dp.toPx())) }
/** Words that were read: lit where they stand. */
private fun DrawScope.words(at: Rect, k: Float) { if (k <= 0f) return; val g = 5.dp.toPx(); val a = Rect(at.left - g, at.top - g * .6f, at.right + g, at.bottom + g * .6f); val c = CornerRadius(minOf(a.height / 2, 9.dp.toPx()))
    drawRoundRect(Color.White, a.topLeft, a.size, c, alpha = .20f * k); drawRoundRect(Color.White, a.topLeft, a.size, c, Stroke(1.2.dp.toPx()), alpha = .75f * k) }
/** The place where the cover was found, in its own light. */
private fun DrawScope.found(at: Rect, light: Color) { val c = 14.dp.toPx(); for (n in 1..6) { val g = n * 3.dp.toPx(); drawRoundRect(light, Offset(at.left - g, at.top - g), Size(at.width + 2 * g, at.height + 2 * g), CornerRadius(c + g), Stroke(3.dp.toPx()), alpha = .34f / n) }
    drawRoundRect(Color.White, at.topLeft, at.size, CornerRadius(c), Stroke(2.dp.toPx()), alpha = .9f) }
