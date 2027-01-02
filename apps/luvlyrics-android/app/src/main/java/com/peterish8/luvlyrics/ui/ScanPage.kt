package com.peterish8.luvlyrics.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Size as Frame
import android.view.HapticFeedbackConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.share.GreyImage
import com.peterish8.luvlyrics.share.LuvCode
import com.peterish8.luvlyrics.share.LuvPayload
import com.peterish8.luvlyrics.share.Share
import com.peterish8.luvlyrics.sight.CoverSeek
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Reads a LuvLyrics code with the camera or from a photo, then shows what it stands for. With a code as its place it starts from that one. */
@OptIn(ExperimentalLayoutApi::class) @Composable fun ScanPage(p: Place) {
    val app = LocalApp.current; val permit = LocalPermit.current; val context = LocalContext.current; val run = rememberCoroutineScope(); val moves = LocalMoves.current; val view = LocalView.current
    fun granted() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    val eye = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    var allowed by remember { mutableStateOf(granted()) }; var refused by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf(LuvCode.of(p.arg.ifEmpty { null })) }; var missed by remember { mutableStateOf<String?>(null) }; var reading by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<Camera?>(null) }; var broken by remember { mutableStateOf(!eye) }; var torch by remember { mutableStateOf(false) }
    // They may come back from the phone's settings having allowed it.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = granted() }
    var aim by rememberSaveable { mutableStateOf(Aiming.Code) }; var shot by remember { mutableStateOf<Bitmap?>(null) }; val finder = remember { arrayOfNulls<PreviewView>(1) }; val cover = aim == Aiming.Cover
    fun read(code: LuvPayload) { if (found == null) { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); found = code } }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) run.launch {
            missed = null; reading = true
            // A photo without a code is looked at as a cover, whichever of the two was chosen.
            val code = withContext(Dispatchers.Default) { runCatching { picture(context, uri)?.let { LuvCode.decodeImage(it, if (cover) 700 else 2_500) } }.getOrNull() }
            val image = if (code != null) null else withContext(Dispatchers.IO) { runCatching { CoverSeek.open(context, uri) }.getOrNull() }
            reading = false; if (code != null) read(code) else if (image != null) { aim = Aiming.Cover; shot = image } else missed = "That photo couldn’t be opened. Try another one."
        }
    }
    val live = allowed && !broken && found == null && shot == null && app.nav.deck == Deck.Closed
    val lit = camera?.takeIf { live && it.cameraInfo.hasFlashUnit() }
    val pick = { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }

    Column(Modifier.fillMaxSize()) {
        Head("Scan")
        AnimatedContent<Any?>(found ?: shot, Modifier.weight(1f), { ContentTransform(fadeIn(moves.fade()), fadeOut(moves.fade()), sizeTransform = null) }, label = "scan") { now ->
            if (now is LuvPayload) Result(now) { found = null; missed = null }
            else if (now is Bitmap) CoverLook(now, { shot = null; missed = null }) { app.nav.open(Tab.Search); app.search.summon() }
            else BoxWithConstraints(Modifier.fillMaxSize().padding(bottom = LocalEdges.current.bottom)) { val wide = maxWidth > maxHeight
                // The edge burns as the card to the records room does, while the page is in front of the listener.
                val room = LocalLight.current; val alive = !moves.calm && app.nav.deck == Deck.Closed && app.nav.sheet == null && app.inFront
                val pane: @Composable (Modifier) -> Unit = { m ->
                    Box(m.clip(RoundedCornerShape(Bend.sheet)).background(Ink.deep).rim(Bend.sheet), Alignment.Center) {
                        if (live) Finder({ camera = it; torch = false }, { broken = true }, ::read, finder)
                        // Over the picture from the camera, under the frame and the buttons.
                        Box(Modifier.matchParentSize().ember(room, Bend.sheet, alive))
                        Aim(live, cover, Modifier.widthIn(max = 420.dp).padding(horizontal = 24.dp).padding(bottom = if (cover && live) 76.dp else 0.dp))
                        if (cover && live) Row(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 14.dp), Arrangement.spacedBy(36.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
                            IconKey(PHOTO, "Choose a photo", enabled = !reading, onClick = pick)
                            Shutter { finder[0]?.bitmap?.let { view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK); shot = it } }
                            if (lit != null) IconKey(BOLT, if (torch) "Torch off" else "Torch on", color = if (torch) Ink.text else Ink.soft, fill = torch) { torch = !torch; lit.cameraControl.enableTorch(torch) } else Spacer(Modifier.size(Gap.touch)) }
                        else if (lit != null) Pill(if (torch) "Torch off" else "Torch on", Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp), main = torch) { torch = !torch; lit.cameraControl.enableTorch(torch) }
                    } }
                val words: @Composable (Modifier) -> Unit = { m ->
                    Column(m.padding(horizontal = Gap.gutter), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                        AimSwitch(aim) { aim = it; missed = null }
                        Column(Modifier.padding(top = 8.dp).semantics(true) { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                            Say(if (reading) "Looking at your photo" else if (missed != null) "That didn’t open" else if (cover && (allowed || !eye) && !broken) "Point at any cover" else if (!eye) "This phone has no camera" else if (broken) "The camera didn’t start" else if (refused && !allowed) "The camera is switched off for LuvLyrics" else "Point at a LuvLyrics code", Type.section.copy(textAlign = TextAlign.Center), lines = 3)
                            Say(missed ?: if (broken) (if (cover) "Choose a photo or a screenshot of a cover, and I’ll find the song." else "A photo or a screenshot of the code works just as well.") else if (refused && !allowed) "You can switch it on in the phone’s settings, or choose a photo." else if (cover) "A record, a poster or another phone. The song’s name should be in the picture." else if (allowed) "Fit the heart and the bars inside the frame." else "It looks like this. Nothing is recorded.", Type.meta.copy(textAlign = TextAlign.Center), lines = 5) }
                        FlowRow(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(8.dp)) {
                            if (!allowed && !broken) Pill(if (refused) "Open settings" else "Allow camera", main = true) { if (refused) app.openSettings() else permit(Manifest.permission.CAMERA) { allowed = it; refused = !it } }
                            if (!cover || !live) Pill("Choose a photo", main = broken, enabled = !reading, onClick = pick) } } }
                if (wide) Row(Modifier.fillMaxSize().padding(horizontal = Gap.gutter), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { pane(Modifier.weight(1.2f).fillMaxHeight()); words(Modifier.weight(1f).verticalScroll(rememberScrollState())) }
                else Column(Modifier.fillMaxSize(), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) { pane(Modifier.weight(1f).fillMaxWidth().padding(horizontal = Gap.gutter)); words(Modifier) }
            }
        }
    }
}

/** What a code looks like. It stands for nothing, so nobody can scan it. */
private val Pattern = intArrayOf(2, 5, 1, 3, 6, 4, 2, 7, 5, 3, 1, 4, 6, 3, 5, 2, 4, 7, 3, 1, 5, 2, 4, 3, 1)

/** Where the code or the cover goes: four corners, with a soft light that walks along them while the camera looks. They open from the shape of a code to that of a cover. Without a camera a pale code or record stands in it, so everyone knows what to look for. */
@Composable private fun Aim(live: Boolean, cover: Boolean, modifier: Modifier) { val open by animateFloatAsState(if (cover) 1f else 0f, LocalMoves.current.settle(), label = "open"); val calm = LocalMoves.current.calm; val walk = remember { Animatable(0f) }; val shape = remember { LuvCode.layout(Pattern).let { it to mark(it) } }
    LaunchedEffect(live, calm) { if (live && !calm) while (true) { walk.snapTo(0f); walk.animateTo(1f, tween(2_400, easing = LinearEasing)) } else walk.snapTo(0f) }
    Box(modifier.aspectRatio(3.1f - 2.1f * open.coerceIn(0f, 1f)).drawBehind { val r = 22.dp.toPx(); val arm = minOf(size.height * .30f, 44.dp.toPx()); val w = 3.dp.toPx(); val x = size.width * (-.3f + 1.6f * walk.value)
        val pen = if (live && !calm) Brush.horizontalGradient(listOf(Color.White.copy(alpha = .55f), Color.White, Color.White.copy(alpha = .55f)), x - size.width * .3f, x + size.width * .3f) else SolidColor(Color.White.copy(alpha = if (live) 1f else .5f))
        for ((sx, sy) in listOf(1f to 1f, -1f to 1f, 1f to -1f, -1f to -1f)) withTransform({ if (sx < 0) translate(size.width, 0f); if (sy < 0) translate(0f, size.height) }) {
            val p = Path().apply { moveTo(0f, sy * (r + arm * .5f)); lineTo(0f, sy * r); quadraticTo(0f, 0f, sx * r, 0f); lineTo(sx * (r + arm * .5f), 0f) }; drawPath(p, pen, style = Stroke(w, cap = StrokeCap.Round)) }
        if (!live && cover) { for ((part, line) in listOf(.40f to 2f, .33f to 1f, .26f to 1f, .13f to 2f)) drawCircle(Color.White, size.minDimension * part, style = Stroke(line.dp.toPx()), alpha = .26f) }
        else if (!live) { val k = size.width * .86f / LuvCode.WIDTH.toFloat(); withTransform({ translate(size.width * .07f, (size.height - LuvCode.HEIGHT.toFloat() * k) / 2) }) { drawIntoCanvas { c -> val n = c.nativeCanvas; val save = n.save(); n.scale(k, k); paint(n, shape.first, shape.second, 1f, Color.White.copy(alpha = .34f)); n.restoreToCount(save) } } }
    })
}

/** The camera, only while this is on screen. CameraX itself stops it when the app goes to the background. */
@Composable private fun Finder(ready: (Camera?) -> Unit, failed: () -> Unit, read: (LuvPayload) -> Unit, shown: Array<PreviewView?>) {
    val context = LocalContext.current; val owner = LocalLifecycleOwner.current
    val view = remember { PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    val onRead by rememberUpdatedState(read)
    DisposableEffect(owner) {
        shown[0] = view; val worker = Executors.newSingleThreadExecutor(); val main = ContextCompat.getMainExecutor(context)
        val preview = Preview.Builder().build().apply { surfaceProvider = view.surfaceProvider }
        val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(ResolutionStrategy(Frame(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()).build()
        var gone = false; var last = 0L
        analysis.setAnalyzer(worker) { frame ->
            frame.use {
                val now = System.nanoTime()
                // At most eight frames a second.
                if (now - last < 125_000_000) return@use
                last = now
                LuvCode.decodeImage(upright(it), 250)?.let { code -> main.execute { if (!gone) onRead(code) } }
            }
        }
        var provider: ProcessCameraProvider? = null
        val coming = ProcessCameraProvider.getInstance(context)
        coming.addListener({
            if (!gone) runCatching { coming.get().also { provider = it }.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis) }.onSuccess(ready).onFailure { failed() }
        }, main)
        onDispose { gone = true; shown[0] = null; ready(null); analysis.clearAnalyzer(); provider?.unbind(preview, analysis); worker.shutdown() }
    }
    AndroidView({ view }, Modifier.fillMaxSize())
}

/** The frame's brightness, turned the way the phone is held so bars run the way the listener sees them. */
private fun upright(frame: ImageProxy): GreyImage {
    val plane = frame.planes[0]; val w = frame.width; val h = frame.height; val buffer = plane.buffer
    val raw = ByteArray(w * h)
    for (y in 0 until h) {
        if (plane.pixelStride == 1) { buffer.position(y * plane.rowStride); buffer.get(raw, y * w, w) }
        else for (x in 0 until w) raw[y * w + x] = buffer.get(y * plane.rowStride + x * plane.pixelStride)
    }
    val turn = frame.imageInfo.rotationDegrees
    if (turn != 90 && turn != 270) return GreyImage(raw, w, h)
    val out = ByteArray(w * h)
    for (y in 0 until h) for (x in 0 until w) out[if (turn == 90) x * h + (h - 1 - y) else (w - 1 - x) * h + y] = raw[y * w + x]
    return GreyImage(out, h, w)
}

/** A chosen photo, shrunk to what the reader needs. */
private fun picture(context: Context, uri: Uri): GreyImage? {
    fun open(options: BitmapFactory.Options) = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }; open(bounds)
    var sample = 1; while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 1800) sample *= 2
    val bitmap = open(BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
    val px = IntArray(bitmap.width * bitmap.height); bitmap.getPixels(px, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
    return grey(px, bitmap.width, bitmap.height)
}

private sealed interface Answer {
    data class OneSong(val song: Song) : Answer
    data class Playlist(val shared: Share.Shared) : Answer
    data class Failed(val title: String, val text: String, val again: Boolean) : Answer
}

@Composable private fun Result(code: LuvPayload, another: () -> Unit) {
    val app = LocalApp.current; var turn by remember(code) { mutableStateOf(0) }; var answer by remember(code) { mutableStateOf<Answer?>(null) }
    LaunchedEffect(code, turn) {
        answer = null
        val gone = Answer.Failed("That’s gone", if (code !is LuvPayload.ListCode)"This song isn’t in the catalog any more." else "This playlist isn’t shared any more.", false)
        answer = try {
            when (code) {
                is LuvPayload.SongCode -> app.api.songs(listOf(code.id)).firstOrNull()?.let(Answer::OneSong) ?: gone
                is LuvPayload.ListCode -> Answer.Playlist(app.share.shared(code.code))
                is LuvPayload.YouTubeCode -> com.peterish8.luvlyrics.yt.YTMusic.song(code.id)?.let(Answer::OneSong) ?: gone
            }
        } catch (e: ApiProblem) {
            when { e.offline -> Answer.Failed("No connection", "The code was read. Connect to the internet to see what it is.", true); e.code == 404 -> gone; else -> Answer.Failed("This didn’t load", e.text, true) }
        } catch (_: java.io.IOException) {
            // YouTube is asked straight from the phone, so its failures are plain ones.
            Answer.Failed("This didn’t load", "The code was read. Check your connection and try again.", true)
        }
    }
    // The code that was read is the first thing to see: it beats while its song is looked up, and makes room when that is here.
    val moves = LocalMoves.current; val drawn = remember(code) { LuvCode.layout(LuvCode.encode(code)!!).let { it to mark(it) } }; val beat = remember(code) { Animatable(if (moves.calm) 1f else 0f) }
    LaunchedEffect(code) { beat.animateTo(1f, tween(780, easing = LinearEasing)) }
    val art = when (val a = answer) { is Answer.OneSong -> a.song.art(500); is Answer.Playlist -> a.shared.cover ?: a.shared.songs.firstOrNull()?.art(500).orEmpty(); else -> "" }; val light = Glow.light(art.ifEmpty { null }); val glow by animateFloatAsState(if (light != null) 1f else 0f, moves.fade(), label = "glow")
    val small by animateFloatAsState(if (answer == null) 1f else .62f, moves.open(), label = "small"); val wide = LocalConfiguration.current.run { screenWidthDp > screenHeightDp }
    val read: @Composable () -> Unit = { Box(Modifier.widthIn(max = 420.dp).fillMaxWidth(small).aspectRatio((LuvCode.WIDTH / LuvCode.HEIGHT).toFloat()).semantics { contentDescription = "Code read" }.drawBehind { drawIntoCanvas { c -> val n = c.nativeCanvas; val save = n.save(); val k = size.width / LuvCode.WIDTH.toFloat(); n.scale(k, k); paint(n, drawn.first, drawn.second, beat.value, Ink.text, Ink.ground); n.restoreToCount(save) } }) }
    val rest: @Composable () -> Unit = {
        when (val a = answer) {
            null -> Say("Looking it up", Type.meta)
            is Answer.Failed -> Empty(a.title, a.text, if (a.again) "Try again" else null) { turn++ }
            is Answer.OneSong -> { val s = a.song; val saved = app.library.songs.orEmpty().any { it.ref == s.ref }
                Named(s.name, s.by)
                Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp)) { Pill("Play", main = true, icon = Glyph.play) { app.player.play(s, "Scanned"); app.nav.deck(Deck.Player) }
                    Pill(if (saved) "Saved" else "Save", icon = if (saved) Glyph.tick else Glyph.plus, enabled = !saved) { app.library.save(listOf(s)); app.say("Saved to Library") { app.library.save(listOf(s), false) } } }
            }
            is Answer.Playlist -> { val l = a.shared; var saved by remember { mutableStateOf(false) }
                Named(l.name, "By ${l.by} · ${countOf(l.songs.size, "song")}")
                Row(Modifier.padding(top = 4.dp), Arrangement.spacedBy(8.dp)) { Pill("Open", main = true) { app.nav.push(Place(Kind.SharedPlaylist, l.code)) }
                    if (l.songs.isNotEmpty()) Pill(if (saved) "Saved" else "Save", icon = if (saved) Glyph.tick else Glyph.plus, enabled = !saved) { val id = app.library.create(l.name, l.songs); saved = true; app.say("Saved to your playlists") { app.library.delete(id); saved = false } } }
            }
        }
        Pill("Scan another", icon = Glyph.scan, onClick = another)
    }
    Box(Modifier.fillMaxSize().drawBehind { if (light != null) { val r = minOf(size.width, size.height) * .8f; val up = 160.dp.toPx(); drawRect(Brush.radialGradient(listOf(light.main.copy(alpha = .40f * glow), Color.Transparent), Offset(size.width * (if (wide) .2f else .5f), size.height * .28f), r), Offset(0f, -up), Size(size.width, size.height + up)) } }.verticalScroll(rememberScrollState()).padding(Gap.gutter).padding(bottom = LocalEdges.current.bottom).semantics { liveRegion = LiveRegionMode.Polite }) {
        // On its side the phone has no room under the cover, so the words stand beside it.
        if (wide && art.isNotEmpty()) Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(24.dp), Alignment.CenterVertically) { Risen(art, 184.dp); Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) { rest() } }
        else Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) { read(); if (art.isNotEmpty()) Risen(art, 208.dp); rest() }
    }
}
/** The cover a code stood for. It comes up from the code with a little spring. */
@Composable private fun Risen(art: String, size: Dp) { val moves = LocalMoves.current; val up = remember(art) { Animatable(if (moves.calm) 1f else 0f) }; LaunchedEffect(art) { up.animateTo(1f, moves.release()) }
    Cover(art, size, Modifier.graphicsLayer { val k = up.value; scaleX = .82f + .18f * k; scaleY = scaleX; translationY = -28.dp.toPx() * (1 - k); alpha = (k * 1.6f).coerceIn(0f, 1f) }, corner = Bend.card) }
@Composable private fun Named(name: String, under: String) { Title(name, Modifier.padding(top = 6.dp), Type.page.copy(textAlign = TextAlign.Center)); Say(under, Type.meta.copy(textAlign = TextAlign.Center), lines = 2) }
