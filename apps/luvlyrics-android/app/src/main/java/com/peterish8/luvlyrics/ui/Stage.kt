package com.peterish8.luvlyrics.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color as Argb
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.min
import kotlin.math.roundToInt

/** Four colours of a cover: a deep one, its own, a light one and a second. White text reads on all but the light one. */
class Tones(val deep: Int, val main: Int, val light: Int, val other: Int) {
    companion object {
        val plain = Tones(0xFF000000.toInt(), 0xFF242424.toInt(), Argb.WHITE, 0xFF121212.toInt())
        fun of(b: Bitmap): Tones {
            val p = Palette.from(b).maximumColorCount(12).generate()
            val main = p.vibrantSwatch ?: p.darkVibrantSwatch ?: p.dominantSwatch ?: return plain; val deep = p.darkMutedSwatch ?: p.darkVibrantSwatch ?: p.dominantSwatch ?: return plain
            val light = p.lightVibrantSwatch ?: p.vibrantSwatch ?: main; val other = p.mutedSwatch ?: p.darkVibrantSwatch ?: p.lightMutedSwatch ?: main
            return Tones(held(deep.rgb, .01f, .025f, .3f), held(main.rgb, .34f, .48f, .55f), held(light.rgb, .62f, .84f, 0f), held(other.rgb, .30f, .46f, .45f))
        }
        /** A grey cover stays grey; a coloured one is lifted to a colour that can be seen. */
        private fun held(c: Int, low: Float, high: Float, sat: Float): Int { val hsl = FloatArray(3); ColorUtils.colorToHSL(c, hsl); if (hsl[1] > .12f) hsl[1] = max(hsl[1], sat); hsl[2] = hsl[2].coerceIn(low, high); return ColorUtils.HSLToColor(hsl) }
    }
}

/** A cover ready to be drawn anywhere in the player: sharp, as the blurred room around it, and as four colours. */
class Art(val url: String, val image: ImageBitmap, val room: ImageBitmap, val tones: Tones, val haze: ImageBitmap? = null,
    /** How much the top of the cover has to be deepened for the clock and the handle to be seen on it. Nothing on most covers. */ val crown: Float = 0f,
    /** The same for its lower half, where the words lie. */ val foot: Float = 0f)

object Arts {
    private val kept = android.util.LruCache<String, Art>(6)
    operator fun get(url: String?): Art? = url?.let { kept.get(it) }
    private val shelf = android.util.LruCache<String, Art>(20)
    /** The picture in any size, if it is here already. */
    fun near(url: String): Art? = kept.get(url) ?: shelf.get(url)
    /** Small enough to keep a shelf of them: the picture and its colours, with no room around it. */
    suspend fun small(context: Context, url: String): Art? { shelf.get(url)?.let { return it }
        val r = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).size(420).allowHardware(false).build()) as? SuccessResult ?: return null
        return withContext(Dispatchers.Default) { val b = r.image.toBitmap(); val i = b.asImageBitmap(); Art(url, i, i, Tones.of(b)) }.also { shelf.put(url, it) } }
    suspend fun load(context: Context, url: String): Art? {
        if (url.isEmpty()) return null; kept.get(url)?.let { return it }
        val r = SingletonImageLoader.get(context).execute(ImageRequest.Builder(context).data(url).size(1080).allowHardware(false).build()) as? SuccessResult ?: return null
        val m = context.resources.displayMetrics
        return withContext(Dispatchers.Default) { val b = r.image.toBitmap(); Art(url, b.asImageBitmap(), room(b, m.widthPixels / m.density, m.heightPixels / m.density).asImageBitmap(), Tones.of(b), haze(b).asImageBitmap(), shade(b, 0f, .14f, .20f), shade(b, .5f, .5f, .15f)) }.also { kept.put(url, it) }
    }

    /** The lower part of the cover, softer and softer towards its foot, so a title can lie on it. The top of it is clear. */
    private fun haze(b: Bitmap): Bitmap { val w = 96; val h = (w * (1 - StageMath.HAZE) * b.height / b.width).roundToInt().coerceAtLeast(2); val y = (b.height * StageMath.HAZE).toInt(); val small = Bitmap.createScaledBitmap(Bitmap.createBitmap(b, 0, y, b.width, (b.height - y).coerceAtLeast(1)), w, h, true)
        val px = IntArray(w * h); small.getPixels(px, 0, w, 0, 0, w, h); StageMath.blur(px, w, h, 6); for (i in px.indices) { val k = ((i / w) / (h * .55f)).coerceIn(0f, 1f); val a = (255 * k * k * (3 - 2 * k)).toInt(); px[i] = (a shl 24) or (px[i] and 0xFFFFFF) }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888) }
    /** The brighter part of a strip of the cover, as the shade that brings it down to [to], where white can be read. A dark cover needs none. */
    private fun shade(b: Bitmap, from: Float, tall: Float, to: Float): Float { val px = IntArray(96); Bitmap.createScaledBitmap(Bitmap.createBitmap(b, 0, (b.height * from).toInt(), b.width, (b.height * tall).toInt().coerceAtLeast(1)), 12, 8, true).getPixels(px, 0, 12, 0, 0, 12, 8); return StageMath.shade(px.map(StageMath::light).sortedDescending()[14], to) }
    /** The cover cropped to the screen, very small and very soft. Stretched over the screen it is all light and no picture. */
    private fun room(b: Bitmap, wide: Float, tall: Float): Bitmap {
        val w = StageMath.ROOM; val h = max(1, (tall * w / wide).roundToInt()); val c = StageMath.crop(b.width, b.height, w.toFloat(), h.toFloat())
        val cut = Bitmap.createBitmap(b, c.left.roundToInt(), c.top.roundToInt(), c.width.roundToInt().coerceIn(1, b.width), c.height.roundToInt().coerceIn(1, b.height)); val small = Bitmap.createScaledBitmap(cut, w, h, true)
        val px = IntArray(w * h); small.getPixels(px, 0, w, 0, 0, w, h); StageMath.blur(px, w, h, ceil(StageMath.BLUR * w / wide).toInt()); for (i in px.indices) px[i] = StageMath.calm(px[i])
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
    }
}

/** The sizes and fades of the player's room, kept apart from the drawing so they can be tested. */
object StageMath {
    const val ROOM = 48; const val BLUR = 70f; const val HERO = .65f
    /** Where a cover that fills the player starts to go soft. */
    const val HAZE = .52f
    /** Where the sharp cover dissolves into the room below it. */
    val MASK_AT = floatArrayOf(0f, .75f, .92f, 1f); val MASK = floatArrayOf(1f, 1f, .4f, 0f)

    /** The centre of a picture that fills [w] by [h] without stretching. */
    fun crop(iw: Int, ih: Int, w: Float, h: Float): Rect { val r = w / h; return if (iw.toFloat() / ih > r) { val cw = ih * r; Rect(Offset((iw - cw) / 2, 0f), Size(cw, ih.toFloat())) } else { val ch = iw / r; Rect(Offset(0f, (ih - ch) / 2), Size(iw.toFloat(), ch)) } }

    /** The same colour, no brighter than white words can be read on (4.5 to 1 and a little over, for second lines are not quite white). Darker colours are left alone. */
    fun calm(c: Int): Int { val l = light(c); if (l <= READ) return c; val k = (READ / l).toDouble().pow(1 / 2.2).toFloat(); return (255 shl 24) or ((c shr 16 and 255) * k).toInt().shl(16) or ((c shr 8 and 255) * k).toInt().shl(8) or ((c and 255) * k).toInt() }
    fun light(c: Int): Float { fun one(v: Int): Double { val x = v / 255.0; return if (x <= .04045) x / 12.92 else ((x + .055) / 1.055).pow(2.4) }; return (.2126 * one(c shr 16 and 255) + .7152 * one(c shr 8 and 255) + .0722 * one(c and 255)).toFloat() }
    private const val READ = .14f
    /** How much black over a light of [l] leaves [to] of it. Measured in light, drawn in the screen's own steps. */
    fun shade(l: Float, to: Float) = if (l <= to) 0f else 1f - (to / l).toDouble().pow(1 / 2.2).toFloat()

    /** Three box passes, close to a true Gaussian. The edges repeat themselves, so nothing darkens toward them. */
    fun blur(px: IntArray, w: Int, h: Int, r: Int) { if (r < 1) return; val out = IntArray(px.size)
        fun pass(a: IntArray, b: IntArray, n: Int, lines: Int, step: Int, jump: Int) { val size = 2 * r + 1
            for (l in 0 until lines) { val o = l * jump; var rs = 0; var gs = 0; var bs = 0
                for (i in -r..r) { val c = a[o + i.coerceIn(0, n - 1) * step]; rs += c shr 16 and 255; gs += c shr 8 and 255; bs += c and 255 }
                for (i in 0 until n) { b[o + i * step] = (255 shl 24) or (rs / size shl 16) or (gs / size shl 8) or bs / size
                    val x = a[o + min(i + r + 1, n - 1) * step]; val y = a[o + max(i - r, 0) * step]; rs += (x shr 16 and 255) - (y shr 16 and 255); gs += (x shr 8 and 255) - (y shr 8 and 255); bs += (x and 255) - (y and 255) } } }
        repeat(3) { pass(px, out, w, h, 1, w); pass(out, px, h, w, w, 1) } }

    /** A sharp cover loses up to 60% as a sideways swipe takes it away. */
    fun swiped(shift: Float, w: Float) = 1f - .6f * (if (w <= 0) 1f else abs(shift) / w).coerceIn(0f, 1f)
    /** Whether a sideways swipe means the next song: past a quarter of the width, counting where the finger was heading. */
    fun commits(shift: Float, speed: Float, w: Float) = abs(shift + speed * .12f) > w * .26f && (shift + speed * .12f) * shift >= 0
    /** Nothing further that way: the cover gives a little and no more. */
    fun rubber(x: Float, most: Float) = if (most <= 0) 0f else x / (1 + abs(x) / most)
    fun mix(a: Rect, b: Rect, t: Float) = Rect(lerp(a.left, b.left, t), lerp(a.top, b.top, t), lerp(a.right, b.right, t), lerp(a.bottom, b.bottom, t))
}

val Morph = CubicBezierEasing(.32f, .72f, 0f, 1f)
val Standard = CubicBezierEasing(.4f, 0f, .2f, 1f)

/** The covers on stage: the one that is playing, the one that is leaving, and how far a finger has moved them. */
class Stage {
    var now by mutableStateOf<Art?>(null); private set
    var last by mutableStateOf<Art?>(null); private set
    /** The room changes slowly. The sharp cover arrives at once when a finger brought it. */
    val room = Animatable(1f); val cover = Animatable(1f); val shift = Animatable(0f)

    suspend fun show(a: Art?, calm: Boolean, carried: Boolean = false) {
        if (a != null && a.url == now?.url) return
        // A quick run of skips keeps the cover that was leaving and hurries on.
        val quick = room.value < 1f && last != null; val first = now == null; if (!quick) last = now; now = a
        if (carried) { cover.snapTo(1f); shift.snapTo(0f) }
        if (first || calm) { room.snapTo(1f); cover.snapTo(1f); last = null; return }
        val ms = if (quick) 700 else 1200; room.snapTo(0f); if (!carried) cover.snapTo(0f)
        coroutineScope { launch { room.animateTo(1f, tween(ms, easing = Standard)) }; if (!carried) launch { cover.animateTo(1f, tween(ms / 2, easing = Standard)) } }; last = null
    }
}

/** The room: the cover as light, with the shade that keeps white text readable. */
fun DrawScope.room(s: Stage, alpha: Float) {
    if (alpha <= 0f) return; val t = (s.now ?: s.last)?.tones ?: Tones.plain
    drawRect(Brush.linearGradient(listOf(Color(t.deep), Color(t.main), Color(t.other)), Offset.Zero, Offset(size.width, size.height)), alpha = alpha); drawRect(Color.Black, alpha = .35f * alpha)
    val k = s.room.value; val out = 120.dp.toPx()
    fun one(a: Art, on: Float, grow: Float) { if (on <= 0f) return; val w = (size.width + 2 * out) * grow; val h = (size.height + 2 * out) * grow
        drawImage(a.room, dstOffset = IntOffset(((size.width - w) / 2).roundToInt(), ((size.height - h) / 2).roundToInt()), dstSize = IntSize(w.roundToInt(), h.roundToInt()), alpha = on * alpha, filterQuality = FilterQuality.Low) }
    s.last?.let { one(it, 1f, 1f) }; s.now?.let { one(it, if (s.last == null) 1f else k, 1f + .04f * (1 - k)) }
    shade(alpha)
}
private fun DrawScope.shade(alpha: Float) = drawRect(Brush.verticalGradient(listOf(Color(0x0D000000), Color(0x66000000))), alpha = alpha)

/** The foot of a picture, out of focus: words that lie on it lie on colour and not on detail. */
private fun DrawScope.haze(a: Art, at: Rect, c: Rect, alpha: Float) { a.haze?.let { z -> val kx = at.width / c.width; val ky = at.height / c.height; val top = a.image.height * StageMath.HAZE; clipRect(at.left, at.top, at.right, at.bottom) { drawImage(z, dstOffset = IntOffset((at.left - c.left * kx).roundToInt(), (at.top + (top - c.top) * ky).roundToInt()), dstSize = IntSize((a.image.width * kx).roundToInt(), ((a.image.height - top) * ky).roundToInt()), alpha = alpha, filterQuality = FilterQuality.Medium) } } }
/**
 * The one cover, in [at]. At [melt] 1 its lower edge dissolves into the room, at 0 it is a plain card, so the same picture can
 * be the mini player's square, the whole top of the screen and the thumbnail beside the title, and everything between. [words] is how far
 * down the title lies: from there on a bright cover is deepened until it can be read, and its hue stays.
 */
fun DrawScope.cover(a: Art, at: Rect, corner: Float, melt: Float, alpha: Float, words: Float = Float.MAX_VALUE, lean: Float = 1f, under: Float = 0f) {
    if (alpha <= 0f || at.width < 1f || at.height < 1f || at.right < 0 || at.left > size.width) return
    // [lean] looks a little closer into the picture; the frame stays.
    val c = StageMath.crop(a.image.width, a.image.height, at.width, at.height).let { if (lean == 1f) it else it.inflate2(1 / lean) }
    fun picture(x: Float) = drawImage(a.image, IntOffset(c.left.roundToInt(), c.top.roundToInt()), IntSize(c.width.roundToInt(), c.height.roundToInt()), IntOffset(at.left.roundToInt(), at.top.roundToInt()), IntSize(at.width.roundToInt(), at.height.roundToInt()), x, filterQuality = FilterQuality.Medium)
    if (melt <= .001f) { clipPath(Path().apply { addRoundRect(RoundRect(at, CornerRadius(corner))) }) { picture(alpha); if (under > 0f) haze(a, at, c, under * alpha) }; return }
    drawIntoCanvas { it.saveLayer(at, Paint()) }
    if (corner > .5f) clipPath(Path().apply { addRoundRect(RoundRect(at, CornerRadius(corner))) }) { picture(alpha) } else picture(alpha)
    // The foot of the picture goes out of focus before it dissolves, so the title lies on colour and not on detail.
    haze(a, at, c, melt * alpha)
    drawRect(Brush.verticalGradient(listOf(Color(0x0D000000), Color(0x40000000)), at.top, at.bottom), at.topLeft, at.size, alpha = melt, blendMode = BlendMode.SrcAtop)
    if (a.foot > 0f && words < at.bottom) drawRect(Brush.verticalGradient(0f to Color.Transparent, .55f to Color.Black.copy(alpha = a.foot * .55f), 1f to Color.Black.copy(alpha = a.foot), startY = words - at.height * .34f, endY = words), at.topLeft, at.size, alpha = melt, blendMode = BlendMode.SrcAtop)
    if (a.crown > 0f) drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = a.crown), .5f to Color.Black.copy(alpha = a.crown * .55f), 1f to Color.Transparent, startY = at.top, endY = at.top + at.height * .2f), at.topLeft, Size(at.width, at.height * .2f), alpha = melt, blendMode = BlendMode.SrcAtop)
    drawRect(melting(at.top, at.bottom, melt), at.topLeft, at.size, blendMode = BlendMode.DstIn)
    drawIntoCanvas { it.restore() }
}
private fun Rect.inflate2(k: Float) = Rect(center - Offset(width * k / 2, height * k / 2), Size(width * k, height * k))
fun melting(top: Float, bottom: Float, melt: Float = 1f) = Brush.verticalGradient(*Array(4) { i -> StageMath.MASK_AT[i] to Color.Black.copy(alpha = 1f - (1f - StageMath.MASK[i]) * melt) }, startY = top, endY = bottom)
