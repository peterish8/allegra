package com.peterish8.luvlyrics.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Size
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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.share.GreyImage
import com.peterish8.luvlyrics.share.LuvCode
import com.peterish8.luvlyrics.share.LuvPayload
import com.peterish8.luvlyrics.share.Share
import com.peterish8.luvlyrics.core.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/** Reads a LuvLyrics code with the camera or from a photo, then shows what it stands for. */
@Composable fun ScanPage(p: Place) {
    val app = LocalApp.current; val permit = LocalPermit.current; val context = LocalContext.current; val run = rememberCoroutineScope()
    fun granted() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var allowed by remember { mutableStateOf(granted()) }; var refused by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<LuvPayload?>(null) }; var missed by remember { mutableStateOf<String?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }; var broken by remember { mutableStateOf(false) }; var torch by remember { mutableStateOf(false) }
    // They may come back from the phone's settings having allowed it.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { allowed = granted() }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) run.launch {
            missed = null
            val code = withContext(Dispatchers.Default) { runCatching { picture(context, uri)?.let { LuvCode.decodeImage(it, 4_000) } }.getOrNull() }
            if (code != null) found = code else missed = "No LuvLyrics code found in that photo."
        }
    }
    val live = allowed && found == null && app.nav.deck == Deck.Closed
    val lit = camera?.takeIf { live && it.cameraInfo.hasFlashUnit() }

    Column(Modifier.fillMaxSize().padding(bottom = LocalEdges.current.bottom)) {
        Head("Scan a code") { IconKey(Glyph.close, "Close scanner") { app.nav.back() } }
        val code = found
        if (code != null) Result(code) { found = null; missed = null }
        else {
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = Gap.gutter).clip(RoundedCornerShape(16.dp)).background(Ink.deep), Alignment.Center) {
                if (!allowed) Empty("Scan with the camera", if (refused) "LuvLyrics isn’t allowed to use the camera. You can change that in the phone’s settings, or choose a photo of the code." else "Point the camera at a LuvLyrics code. Nothing is recorded.", if (refused) "Open settings" else "Allow camera") {
                    if (refused) app.openSettings() else permit(Manifest.permission.CAMERA) { allowed = it; refused = !it }
                }
                else if (broken) Empty("The camera didn’t start", "Choose a photo of the code instead.")
                else if (live) {
                    Finder({ camera = it; torch = false }, { broken = true }) { found = it }
                    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).aspectRatio(3.4f).border(2.dp, Ink.text, RoundedCornerShape(12.dp)))
                }
            }
            Say(missed ?: "Line up the bars inside the frame.", Type.meta.copy(textAlign = TextAlign.Center), Modifier.fillMaxWidth().padding(horizontal = Gap.gutter, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }, 2)
            Row(Modifier.fillMaxWidth().padding(horizontal = Gap.gutter), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                Pill("Choose a photo") { photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                if (lit != null) Pill(if (torch) "Torch off" else "Torch on", main = torch) { torch = !torch; lit.cameraControl.enableTorch(torch) }
            }
        }
    }
}

/** The camera, only while this is on screen. CameraX itself stops it when the app goes to the background. */
@Composable private fun Finder(ready: (Camera?) -> Unit, failed: () -> Unit, read: (LuvPayload) -> Unit) {
    val context = LocalContext.current; val owner = LocalLifecycleOwner.current
    val view = remember { PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    val onRead by rememberUpdatedState(read)
    DisposableEffect(owner) {
        val worker = Executors.newSingleThreadExecutor(); val main = ContextCompat.getMainExecutor(context)
        val preview = Preview.Builder().build().apply { surfaceProvider = view.surfaceProvider }
        val analysis = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setResolutionSelector(ResolutionSelector.Builder().setResolutionStrategy(ResolutionStrategy(Size(1280, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()).build()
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
        onDispose { gone = true; ready(null); analysis.clearAnalyzer(); provider?.unbind(preview, analysis); worker.shutdown() }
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
        val gone = Answer.Failed("That’s gone", if (code is LuvPayload.SongCode) "This song isn’t in the catalog any more." else "This playlist isn’t shared any more.", false)
        answer = try {
            when (code) {
                is LuvPayload.SongCode -> app.api.songs(listOf(code.id)).firstOrNull()?.let(Answer::OneSong) ?: gone
                is LuvPayload.ListCode -> Answer.Playlist(app.share.shared(code.code))
            }
        } catch (e: ApiProblem) {
            when { e.offline -> Answer.Failed("No connection", "The code was read. Connect to the internet to see what it is.", true); e.code == 404 -> gone; else -> Answer.Failed("This didn’t load", e.text, true) }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Gap.gutter).semantics { liveRegion = LiveRegionMode.Polite }, Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        when (val a = answer) {
            null -> Waiting(1)
            is Answer.Failed -> { Empty(a.title, a.text, if (a.again) "Try again" else null) { turn++ } }
            is Answer.OneSong -> {
                val s = a.song
                Found(s.art(500), s.name, s.by)
                Pill("Play", main = true, icon = Glyph.play) { app.player.play(s, "Scanned"); app.nav.deck(Deck.Player) }
                Pill("Save", icon = Glyph.plus) { app.library.save(listOf(s)); app.say("Saved to Library") }
            }
            is Answer.Playlist -> {
                val l = a.shared
                Found(l.cover ?: l.songs.firstOrNull()?.art(500).orEmpty(), l.name, "By ${l.by} · ${countOf(l.songs.size, "song")}")
                Pill("Open", main = true) { app.nav.push(Place(Kind.SharedPlaylist, l.code)) }
                if (l.songs.isNotEmpty()) Pill("Save", icon = Glyph.plus) { app.library.create(l.name, l.songs); app.say("Saved to your playlists") }
            }
        }
        Pill("Scan another", icon = Glyph.scan, onClick = another)
    }
}
@Composable private fun Found(art: String, name: String, under: String) {
    Cover(art, 196.dp, corner = 12.dp); Title(name, style = Type.section.copy(textAlign = TextAlign.Center)); Say(under, Type.meta)
}
