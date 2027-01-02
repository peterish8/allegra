package com.peterish8.luvlyrics.ui

import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import coil3.request.crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.peterish8.luvlyrics.core.Song

/* The light on a page, with the numbers of the app this one replaces: soft pools of the cover's colours, never a tint over the page. */

private fun DrawScope.pool(c: Color, at: Offset, rx: Float, ry: Float, vararg stops: Pair<Float, Float>) = withTransform({ scale(1f, ry / rx, at) }) {
    drawCircle(Brush.radialGradient(*stops.map { (x, a) -> x to c.copy(alpha = a) }.toTypedArray(), center = at, radius = rx), rx, at) }

/** Two pools over the top fifth of Stream and Library. They leave with the header as the page scrolls. */
fun DrawScope.headerGlow(light: Glow.Light?, scrolled: Float, top: Float, power: Float = 1f) {
    if (light == null || power <= 0f) return; val body = maxOf(120.dp.toPx(), size.height * .2f) + top; val on = (1 - scrolled / body) * power; if (on <= 0f) return
    val tall = body * 1.6f; val out = 16.dp.toPx(); val w = size.width + 2 * out; fun at(x: Float, y: Float) = Offset(w * x - out, tall * y - scrolled)
    // A dark version of the cover's colour: at full strength it reads as paint.
    val a = lerp(Color.Black, light.main, .72f); val b = lerp(Color.Black, light.other, .72f)
    pool(a, at(.22f, .18f), w * .62f, tall * .58f, 0f to .42f * on, .55f to .14f * on, 1f to 0f); pool(b, at(.84f, .10f), w * .52f, tall * .50f, 0f to .36f * on, .6f to .10f * on, 1f to 0f)
}

private val Neutral = Glow.Light(Color(0xFF808080), Color(0xFF606060))
/** Settings' own room: a glow behind the title and a quieter one off the top right, both gone by the middle, so everything sits on black. */
fun DrawScope.settingsGlow(light: Glow.Light?) { val l = light ?: Neutral
    pool(l.main, Offset(size.width * .3f, 0f), size.width * .95f, size.height * .42f, 0f to .42f, .45f to .14f, 1f to 0f); pool(l.other, Offset(size.width * .96f, size.height * .06f), size.width * .6f, size.height * .28f, 0f to .22f, 1f to 0f)
    drawRect(Brush.verticalGradient(.18f to Color.Transparent, .5f to Color.Black)) }

/** The dark a picture goes down into. It begins above the words and is deep where they start ([from], as a part of the height), so they can be read on a white cover, however many lines there are. */
private fun melt(from: Float) = shade(0f to 0f, (from - .26f).coerceAtLeast(.02f) to 0f, (from - .12f).coerceAtLeast(.04f) to .22f, (from - .02f).coerceAtLeast(.06f) to .56f, (from + (1 - from) * .4f) to .78f, (from + (1 - from) * .75f) to .94f, 1f to 1f)
private fun shade(vararg stops: Pair<Float, Float>) = Brush.verticalGradient(*stops.map { (y, a) -> y to Color.Black.copy(alpha = a) }.toTypedArray())

/** Liked songs' own colour while nothing is playing. */
private val EMERALD = Color(0xFF22C58B)

/** A cover's colour, bright and full enough to glow. A grey cover stays grey. */
private fun vivid(c: Color): Color { val v = FloatArray(3); android.graphics.Color.colorToHSV(c.toArgb(), v)
    if (v[1] > .12f) v[1] = v[1].coerceAtLeast(.72f); v[2] = v[2].coerceAtLeast(.9f); return Color(android.graphics.Color.HSVToColor(v)) }
private fun turned(c: Color, by: Float): Int { val v = FloatArray(3); android.graphics.Color.colorToHSV(c.toArgb(), v); v[0] = (v[0] + by + 360f) % 360f; return android.graphics.Color.HSVToColor(v) and 0xFFFFFF }

private fun rgb(c: Int) = floatArrayOf((c shr 16 and 255) / 255f, (c shr 8 and 255) / 255f, (c and 255) / 255f)

/** The colour of what is playing, moving smoothly from one song's to the next. */
@Composable private fun likedTint(): Color {
    val playing = Glow.light(LocalApp.current.player.song?.art(150)?.ifEmpty { null })
    val tint by animateColorAsState(playing?.let { vivid(it.main) } ?: EMERALD, tween(1_400, easing = Standard), label = "liked")
    return tint
}

/** The last picture drawn of each light, so a page that is just opening has it from its first frame. */
private val carried = HashMap<String, androidx.compose.ui.graphics.ImageBitmap>()

/**
 * One window of the shader, drawn off the main thread into one of three bitmaps in turn, so the one on screen is never
 * the one being written. The bitmap is stretched to whatever the window is, so a tile growing into a page stays one picture.
 */
@Composable private fun Shaded(modifier: Modifier, still: Boolean, small: Boolean, plain: DrawScope.() -> Unit, name: String = "liked", wide: Int = 270, high: Int = 360, again: Any? = null, frame: () -> LightShader.Look) {
    val context = LocalContext.current.applicationContext
    var shown by remember(name) { mutableStateOf(carried[name]) }
    val now by rememberUpdatedState(frame)
    LaunchedEffect(still, name, again) {
        val sheets = List(3) { android.graphics.Bitmap.createBitmap(wide, high, android.graphics.Bitmap.Config.ARGB_8888) }
        var next = 0
        while (true) {
            val look = now()
            val sheet = sheets[next]
            if (!kotlinx.coroutines.withContext(LightShader.thread) { LightShader.paint(context, sheet, look) }) break
            sheet.asImageBitmap().let { shown = it; carried[name] = it }; next = (next + 1) % sheets.size
            if (still) break
            // The frame clock stops with the app, so nothing is drawn for a screen nobody sees.
            // A thumbnail keeps moving at about 15 pictures a second, which at its size is not seen and costs a quarter.
            kotlinx.coroutines.delay(if (small) 60 else 8); withInfiniteAnimationFrameNanos { }
        }
    }
    Box(modifier.drawBehind { val image = shown; if (image == null) plain() else drawImage(image, dstSize = IntSize(size.width.toInt(), size.height.toInt()), filterQuality = FilterQuality.Medium) })
}

/**
 * The moving light behind Liked songs. It rests when movement is turned down.
 * [open] runs from 0, where it looks like the tile that was touched, to 1, where its foot has drawn up to make room for the list.
 */
@Composable internal fun LikedWash(modifier: Modifier, fade: Boolean = true, small: Boolean = false, open: () -> Float = { 1f }) {
    val still = LocalMoves.current.calm || !LocalAwake.current.value
    val tint = likedTint()
    fun foot() = if (fade) 1f - .28f * open() else 1f
    val plain: DrawScope.() -> Unit = { val foot = foot(); drawRect(Brush.verticalGradient(0f to Color.Black, foot * .45f to tint.copy(alpha = .28f).compositeOver(Color.Black), foot * .9f to tint, foot to if (fade) Color.Black else tint)) }
    // One clock for every window, so the tile and the page it opens show the same wave at the same moment.
    Shaded(modifier, still, small, plain) {
        val t = android.os.SystemClock.uptimeMillis() % 3_600_000 / 1000f
        LightShader.Look(t, foot(), rgb(tint.toArgb()), rgb(turned(tint, 48f)))
    }
}

/** The same light in a small round, in the colours of [flow]. */
@Composable internal fun FlowWash(flow: Tide, modifier: Modifier, awake: Boolean) {
    val still = LocalMoves.current.calm || !LocalAwake.current.value || !awake; val song = flow == Tide.Song
    val tint = if (song) likedTint() else animateColorAsState(flow.main, tween(700, easing = Standard), label = "flow").value
    val other = if (song) Color(turned(tint, 48f) or (0xFF shl 24)) else animateColorAsState(flow.other, tween(700, easing = Standard), label = "under").value
    val plain: DrawScope.() -> Unit = { drawRect(Brush.verticalGradient(0f to Color.Black, .55f to tint, .85f to other, 1f to Color.White)) }
    // Standing still it is drawn again only for other colours, and then in the ones it is going to.
    Shaded(modifier, still, true, plain, "flow ${flow.name}", 96, 96, if (still && song) tint else null) {
        LightShader.Look(android.os.SystemClock.uptimeMillis() % 3_600_000 / 1000f, 1f, rgb((if (still && !song) flow.main else tint).toArgb()), rgb((if (still && !song) flow.other else other).toArgb())) }
}

/** 0 to 1 once, as the Liked page opens; already 1 when somebody comes back to it, or has turned movement down. */
@Composable private fun openingOf(liked: Boolean): () -> Float {
    var done by rememberSaveable { mutableStateOf(false) }
    val skip = !liked || LocalMoves.current.calm
    val way = remember { androidx.compose.animation.core.Animatable(if (done || skip) 1f else 0f) }
    LaunchedEffect(Unit) { way.animateTo(1f, androidx.compose.animation.core.spring(1f, 130f)); done = true }
    return { way.value.coerceIn(0f, 1f) }
}

/** The heart in the middle of Liked songs, with a soft light around it. */
@Composable private fun LikedHeart(glyph: Path, size: Dp) = Box(Modifier.drawBehind {
    val r = size.toPx() * 1.7f; drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = .30f), Color.Transparent), center = center, radius = r), r, center)
}, Alignment.Center) { Icon(glyph, size, Color.White, Modifier, fill = true) }

@Composable fun heroHeight(art: Boolean): Dp { val c = LocalConfiguration.current; return if (art) min((c.screenWidthDp * 1.05f).dp, (c.screenHeightDp * if (LocalSpace.current.tablet) .42f else .55f).dp) else LocalEdges.current.top + 190.dp }
private fun LazyListState.past(far: Float) = if (firstVisibleItemIndex > 0) far else firstVisibleItemScrollOffset.toFloat()

/**
 * The head of an album, an artist, a playlist or a mix: its picture from edge to edge, going down into black, with the title on
 * the dark end. The picture is the one that was touched to come here: it grows into this place, and only then does the black rise.
 */
@OptIn(androidx.compose.animation.ExperimentalSharedTransitionApi::class)
/** Shared by the playlist and LuvLink so the same covers occupy the same width. */
@Composable internal fun handSide() = if (LocalSpace.current.two) 188.dp else heroHeight(true) * .52f

@Composable fun Hero(page: String, art: String, first: String, title: String, lines: List<String>, list: LazyListState, glyph: Path, liked: Boolean = false, hand: List<Song>? = null, waiting: Boolean = false, about: (@Composable () -> Unit)? = null, play: (Song) -> Unit = {}) {
    val cards = if (art.isEmpty() && !waiting) null else hand; val light = if (cards == null || art.isEmpty()) null else Glow.light(art)
    val lit by animateFloatAsState(if (light != null) 1f else 0f, tween(500), label = "lit")
    val tall = heroHeight(art.isNotEmpty() || liked || waiting); val far = with(LocalDensity.current) { tall.toPx() }; val moves = LocalMoves.current; val context = LocalContext.current
    val melt = LocalLeaf.current?.transition?.animateFloat({ moves.open() }, "melt") { if (it == EnterExitState.Visible) 1f else 0f }; var words by remember { mutableIntStateOf(0) }; val dark = remember(words, far) { melt(if (words == 0) .72f else (1 - words / far).coerceIn(.3f, .8f)) }; val top = remember { shade(0f to .5f, .28f to 0f) }
    // A hand of covers never has words on it, so there the head grows with a long title. A single picture takes them on its dark end.
    val opening = openingOf(liked)
    val fan = handSide(); val clear = if (cards == null) 0.dp else LocalEdges.current.top + 52.dp + fan * 1.14f
    Box(Modifier.fillMaxWidth().then(if (cards != null) Modifier.heightIn(min = tall) else Modifier.height(tall)).clipToBounds(), Alignment.BottomCenter) {
        // Many pictures: a hand of them in the light of the first, which stands behind and not over.
        if (cards != null) Box(Modifier.matchParentSize().drawBehind { light?.let { l -> val k = (melt?.value ?: 1f) * lit; pool(lerp(Color.Black, l.main, .8f), Offset(size.width * .5f, size.height * .42f), size.width * .78f, size.height * .56f, 0f to .52f * k, .5f to .20f * k, 1f to 0f) } }.graphicsLayer { translationY = list.past(far) * .35f }) {
            // Until the first song is known the hand is only its places, so the title is where it will stay.
            if (art.isEmpty()) HandPlaces(fan, Modifier.align(Alignment.TopCenter).padding(top = clear - fan * 1.14f)) else Hand(page, art, first, cards, fan, { (list.past(far) / far * 1.5f).coerceIn(0f, 1f) }, Modifier.align(Alignment.TopCenter).padding(top = clear - fan * 1.14f), play = play) }
        else Box(Modifier.graphicsLayer { translationY = list.past(far) * .5f }.lands(page).fillMaxSize().clipToBounds()
            // Round like the tile it came from, square by the time it is a page.
            .graphicsLayer { val k = opening(); if (k < 1f) { shape = RoundedCornerShape(Bend.card * (1f - k)); clip = true } }.drawWithContent {
            drawContent(); val k = melt?.value ?: 1f; drawRect(top, alpha = k); if (!liked) drawRect(dark, alpha = k) }) {
            if (liked) LikedWash(Modifier.matchParentSize(), open = opening)
            if (!liked && art.isNotEmpty()) AsyncImage(remember(art, first) { ImageRequest.Builder(context).data(art).placeholderMemoryCacheKey(first).crossfade(260).build() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else if (liked) Box(Modifier.align(Alignment.Center).revealed(0)) { LikedHeart(glyph, 44.dp) }
        }
        Column(Modifier.fillMaxWidth().revealed(1).onSizeChanged { if (cards == null) words = it.height }.padding(start = Gap.gutter, end = Gap.gutter, top = clear + 12.dp, bottom = 12.dp).graphicsLayer { alpha = 1 - ((list.past(far) / far - .25f) / .4f).coerceIn(0f, 1f) }, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
            Say(title, Type.hero.copy(textAlign = TextAlign.Center), Modifier.semantics { heading() }, 3); val said = type(14, color = Color.White.copy(alpha = .86f)).copy(textAlign = TextAlign.Center)
            // With more to tell, the count and the button that tells it stand on one line.
            if (about != null) Row(Modifier.heightIn(min = Gap.touch), Arrangement.Center, Alignment.CenterVertically) { val l = lines.filter { it.isNotEmpty() }.joinToString(" · "); if (l.isNotEmpty()) Say(l, said, Modifier.weight(1f, false).padding(end = 2.dp), 2); about() }
            else for (l in if (waiting && lines.all { it.isEmpty() }) listOf(" ") else lines) if (l.isNotEmpty()) Say(l, said, lines = 2) }
    }
}

/** The head of a list where it stands in a column of its own: the cover, or the hand of covers, whole and no larger than the column. */
@Composable fun Cover340(page: String, art: String, first: String, hand: List<Song>?, waiting: Boolean, glyph: Path, liked: Boolean, play: (Song) -> Unit) {
    val context = LocalContext.current
    // The outer cards go out at the column's edges, so none lies on the rail or on the songs.
    if (!liked && hand != null && (art.isNotEmpty() || waiting)) Box(Modifier.fillMaxWidth().height(252.dp).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent { drawContent(); drawRect(Brush.horizontalGradient(0f to Color.Transparent, .14f to Color.Black, .86f to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn) }.padding(top = 20.dp), Alignment.TopCenter) { if (art.isEmpty()) HandPlaces(188.dp, Modifier) else Hand(page, art, first, hand, handSide(), { 0f }, Modifier, play = play) }
    else Box(Modifier.widthIn(max = 260.dp).fillMaxWidth().aspectRatio(1f).lands(page).clip(RoundedCornerShape(Bend.card)).background(Ink.control), Alignment.Center) {
        if (liked) LikedWash(Modifier.matchParentSize(), fade = false)
        if (!liked && art.isNotEmpty()) AsyncImage(remember(art, first) { ImageRequest.Builder(context).data(art).placeholderMemoryCacheKey(first).crossfade(260).build() }, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Box(Modifier.align(Alignment.Center)) { LikedHeart(glyph, 44.dp) }
    }
}

/** Stays at the top of such a page: the way back, and the title on black once the picture has gone. [plain] where the title stands in its own column. */
@Composable fun HeroBar(title: String, art: Boolean, list: LazyListState, plain: Boolean = false, end: @Composable RowScope.() -> Unit = {}) {
    val nav = LocalApp.current.nav; val far = with(LocalDensity.current) { heroHeight(art).toPx() }; val on = { if (plain) 0f else ((list.past(far) / far - .55f) / .25f).coerceIn(0f, 1f) }
    Row(Modifier.fillMaxWidth().drawBehind { val k = on(); if (k > 0f) drawRect(Color.Black, alpha = k) }.revealed(1).padding(top = LocalEdges.current.top, start = 4.dp, end = 4.dp).height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        IconKey(Glyph.chevron, "Back") { nav.back() }; Say(title, type(16, androidx.compose.ui.text.font.FontWeight.SemiBold), Modifier.weight(1f).graphicsLayer { alpha = on() }); end() }
}
