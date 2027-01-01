package com.peterish8.luvlyrics.canvas

import android.graphics.Bitmap
import android.graphics.Matrix
import android.view.TextureView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import com.peterish8.luvlyrics.ui.Standard
import com.peterish8.luvlyrics.ui.melting
import com.peterish8.luvlyrics.ui.quiet
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.min
import kotlin.math.roundToInt

/** The colours of the moving picture, read a few times a second and eased between readings, as light for the room under it. */
class Wash {
    private val sample: Bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); private val shown: Bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); val image = shown.asImageBitmap()
    private val px = IntArray(W * H); private val goal = FloatArray(W * H * 3); private val now = FloatArray(W * H * 3); private val spare = FloatArray(W * H * 3)
    var drawn by mutableIntStateOf(0); private set
    var any = false; private set

    /** Reads the video's own surface: no second decoder, and the video is left alone. True once there is light in the picture. */
    fun read(v: TextureView): Boolean { if (!v.isAvailable || v.width == 0) return false; if (runCatching { v.getBitmap(sample) }.isFailure) return false; sample.getPixels(px, 0, W, 0, 0, W, H); val lit = CanvasReveal.lit(px); if (lit || any) take(px); return lit }
    fun take(p: IntArray) {
        // The lower half is what sits next to the controls, so that is what lights them.
        for (y in 0 until H) for (x in 0 until W) { val c = p[(H / 2 + y / 2).coerceAtMost(H - 1) * W + x]; val i = (y * W + x) * 3; goal[i] = (c shr 16 and 255).toFloat(); goal[i + 1] = (c shr 8 and 255).toFloat(); goal[i + 2] = (c and 255).toFloat() }
        repeat(3) { for (y in 0 until H) for (x in 0 until W) for (c in 0..2) { var s = 0f; var n = 0; for (dy in -1..1) for (dx in -1..1) { val yy = y + dy; val xx = x + dx; if (yy in 0 until H && xx in 0 until W) { s += goal[(yy * W + xx) * 3 + c]; n++ } }; spare[(y * W + x) * 3 + c] = s / n }; spare.copyInto(goal) }
        // Light, but a room and not a lamp.
        for (i in 0 until W * H) { val j = i * 3; val top = maxOf(goal[j], goal[j + 1], goal[j + 2]); if (top > MOST) for (c in 0..2) goal[j + c] *= MOST / top }
        if (!any) { goal.copyInto(now); any = true; paint() }
    }
    /** One frame closer to the last reading. False when it is there. */
    fun ease(dt: Float): Boolean { if (!any) return false; val k = min(1f, dt * 4f); var moving = false; for (i in now.indices) { val d = goal[i] - now[i]; if (d > .5f || d < -.5f) { now[i] += d * k; moving = true } else now[i] = goal[i] }; if (moving) paint(); return moving }
    private fun paint() { for (i in 0 until W * H) { val j = i * 3; px[i] = (255 shl 24) or (now[j].toInt() shl 16) or (now[j + 1].toInt() shl 8) or now[j + 2].toInt() }; shown.setPixels(px, 0, W, 0, 0, W, H); drawn++ }
    fun forget() { any = false }
    companion object { const val W = 16; const val H = 24; const val MOST = 118f }
}

/** What the player shows of a moving cover: how much of it is up, and its light. */
class Moving { val up = Animatable(0f); val wash = Wash() }

/**
 * The moving cover itself, silent and looping where the still one is. It stays unseen until it really has a picture, fades in
 * once, and pauses with the song. [melt] and the corner follow the still cover's.
 */
@Composable fun CanvasVideo(url: String?, playing: Boolean, moving: Moving, melt: () -> Float, corner: () -> Float, alpha: () -> Float, modifier: Modifier) {
    val context = LocalContext.current; var player by remember { mutableStateOf<ExoPlayer?>(null) }; var view by remember { mutableStateOf<TextureView?>(null) }
    var size by remember { mutableStateOf(VideoSize.UNKNOWN) }; var drew by remember { mutableLongStateOf(0L) }; var failed by remember { mutableStateOf<String?>(null) }
    val want = url?.takeIf { it != failed }
    LaunchedEffect(want) {
        if (want == null) { moving.up.animateTo(0f, tween(260, easing = Standard)); player?.run { stop(); clearMediaItems() }; moving.wash.forget(); delay(1_000); player?.release(); player = null; return@LaunchedEffect }
        moving.up.snapTo(0f); moving.wash.forget(); drew = 0; size = VideoSize.UNKNOWN
        // The player for it is a heavy thing to make. It waits until the big player has come to rest and nothing else is to be done.
        if (player == null) { delay(500); quiet() }
        val p = player ?: ExoPlayer.Builder(context).setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(4_000, 12_000, 500, 1_000).build()).build().also { x ->
            x.volume = 0f; x.repeatMode = Player.REPEAT_MODE_ONE; x.videoScalingMode = C.VIDEO_SCALING_MODE_SCALE_TO_FIT
            // No sound is ever fetched, and nothing sharper than the screen can show.
            x.trackSelectionParameters = TrackSelectionParameters.Builder(context).setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true).setMaxVideoSize(1080, 1440).setMaxVideoBitrate(4_000_000).build()
            x.addListener(object : Player.Listener { override fun onVideoSizeChanged(v: VideoSize) { size = v }; override fun onRenderedFirstFrame() { drew = android.os.SystemClock.uptimeMillis() }
                override fun onPlayerError(e: PlaybackException) { failed = x.currentMediaItem?.localConfiguration?.uri?.toString() } }); player = x }
        view?.let(p::setVideoTextureView); p.setMediaItem(MediaItem.fromUri(want)); p.prepare()
        var lit = false
        while (moving.up.value == 0f) { delay(80); val v = view ?: continue; if (drew == 0L) continue; lit = lit || moving.wash.read(v); if (CanvasReveal.ready(p.currentPosition, size.width > 0, lit, android.os.SystemClock.uptimeMillis() - drew)) { launch { moving.up.animateTo(1f, tween(700, easing = Standard)) }; break } }
    }
    LaunchedEffect(player, playing, want) { player?.playWhenReady = playing && want != null }
    // The light under the controls follows the picture only while there is one moving.
    LaunchedEffect(player, playing, want) { if (!playing || want == null) return@LaunchedEffect; var read = 0L; var before = 0L; while (true) { val ns = withFrameNanos { it }; if (moving.up.value > 0f && ns - read > 250_000_000L) { read = ns; view?.let(moving.wash::read) }; moving.wash.ease(if (before == 0L) 0f else min(.1f, (ns - before) / 1e9f)); before = ns } }
    DisposableEffect(Unit) { onDispose { player?.release(); player = null } }
    val shown by remember { derivedStateOf { moving.up.value > 0f } }; if (want == null && !shown) return
    AndroidView({ c -> TextureView(c).also { it.isOpaque = false; view = it; it.addOnLayoutChangeListener { v, l, t, r, b, ol, ot, or, ob -> if (r - l != or - ol || b - t != ob - ot) (v.tag as? VideoSize)?.let { s -> fit(v as TextureView, s) } }; player?.setVideoTextureView(it) } }, modifier.graphicsLayer { this.alpha = moving.up.value * alpha(); compositingStrategy = CompositingStrategy.Offscreen; val c = corner(); if (c > .5f) { shape = androidx.compose.foundation.shape.RoundedCornerShape(c); clip = true } }
        .drawWithContent { drawContent()
            // Words lie on the lower part, whatever the picture is doing there.
            drawRect(Brush.verticalGradient(.42f to Color.Transparent, .72f to Color.Black.copy(alpha = .46f), 1f to Color.Black.copy(alpha = .5f)), alpha = melt(), blendMode = BlendMode.SrcAtop); drawRect(melting(0f, this.size.height, melt()), blendMode = BlendMode.DstIn) }, onRelease = { v -> player?.clearVideoTextureView(v); view = null }) { v -> v.tag = size; fit(v, size) }
}
/** Fills the frame from the middle, like the still cover, whatever the video's shape. */
private fun fit(v: TextureView, s: VideoSize) { v.post { if (s.width == 0 || v.width == 0) return@post; val w = v.width.toFloat(); val h = v.height.toFloat(); val r = s.width * s.pixelWidthHeightRatio / s.height; val box = w / h
    v.setTransform(Matrix().apply { if (r > box) setScale(r / box, 1f, w / 2, h / 2) else setScale(1f, box / r, w / 2, h / 2) }) } }

/** The room under the moving cover, in the picture's own colours. It melts in from the top, where the picture melts out. */
@Composable fun WashLight(moving: Moving, alpha: () -> Float, modifier: Modifier) = Box(modifier.drawBehind {
    moving.wash.drawn; val a = moving.up.value * alpha(); if (a <= 0f || !moving.wash.any) return@drawBehind; val all = Rect(Offset.Zero, size)
    drawIntoCanvas { it.saveLayer(all, Paint().apply { this.alpha = a }) }
    val x = size.width / Wash.W; val y = size.height / Wash.H; drawImage(moving.wash.image, dstOffset = IntOffset((-x).roundToInt(), (-y).roundToInt()), dstSize = IntSize((size.width + 2 * x).roundToInt(), (size.height + 2 * y).roundToInt()), filterQuality = FilterQuality.Low)
    drawRect(Brush.verticalGradient(listOf(Color(0x40000000), Color(0x66000000)))); drawRect(Brush.verticalGradient(0f to Color.Transparent, .3f to Color(0xC8000000), .5f to Color.Black), size = Size(size.width, size.height), blendMode = BlendMode.DstIn)
    drawIntoCanvas { it.restore() }
})
