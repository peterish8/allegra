package com.peterish8.luvlyrics.ui

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.graphics.text.LineBreaker
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.R
import com.peterish8.luvlyrics.core.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Random

/**
 * A few lines of a song as a still picture on that song's light: large words, the cover and the name under them. The same drawing is
 * shown here small and sent large, so what is sent is what was seen. [light] is where the slow liquid of [Flow] is stopped.
 */
class VersePicture(context: Context, private val song: Song, private val lines: List<String>, private val art: Art?, private val tall: Int) {
    private val bold = context.resources.getFont(R.font.geist_bold); private val half = context.resources.getFont(R.font.geist_semibold); private val plain = context.resources.getFont(R.font.geist_regular)
    private val flow = Flow(); private val colors = Flow.colors(art?.tones ?: Tones.plain); private val soft = Bitmap.createBitmap(Flow.W, Flow.H, Bitmap.Config.ARGB_8888); private val pen = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    /** Made smaller by halves, so nothing in the small cover is ragged. */
    private val cover = art?.image?.asAndroidBitmap()?.let { b -> var x = b; while (minOf(x.width, x.height) > COVER * 2) x = Bitmap.createScaledBitmap(x, x.width / 2, x.height / 2, true); x }
    /** The faintest grain. A large soft light in 8 bits shows steps without it, above all once a messenger has squeezed the picture. */
    private val grain = Paint().apply { val r = Random(7); val n = 256; shader = BitmapShader(Bitmap.createBitmap(IntArray(n * n) { val v = r.nextInt(256); (9 shl 24) or (v shl 16) or (v shl 8) or v }, n, n, Bitmap.Config.ARGB_8888), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT) }
    private var gap = 0f; private val words = fit(); private val high get() = words.sumOf { it.height } + gap * (words.size - 1)

    /** The largest size at which the words fill their part of the picture and no more. */
    private fun fit(): List<StaticLayout> { val room = tall - TOP - FOOT; var size = 116f; while (true) { val l = lines.map { lay(it, size) }; gap = size * .34f; if (l.sumOf { it.height } + gap * (l.size - 1) <= room || size <= 40f) return l; size -= 4f } }
    private fun lay(text: String, size: Float): StaticLayout { val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = -1; textSize = size; typeface = bold; letterSpacing = -.02f }
        return StaticLayout.Builder.obtain(text, 0, text.length, p, WIDE - 2 * SIDE).setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(size * .10f, 1f).setIncludePad(false).setBreakStrategy(LineBreaker.BREAK_STRATEGY_BALANCED).build() }

    fun draw(c: Canvas, light: Float) { val w = WIDE.toFloat(); val h = tall.toFloat()
        flow.fill(light, colors); soft.setPixels(flow.px, 0, Flow.W, 0, 0, Flow.W, Flow.H); pen.shader = null; pen.alpha = 255
        c.drawBitmap(soft, Rect(1, 1, Flow.W - 1, Flow.H - 1), RectF(0f, 0f, w, h), pen)
        pen.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(0x26000000, 0x00000000, 0x52000000), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP); c.drawRect(0f, 0f, w, h, pen); pen.shader = null; c.drawRect(0f, 0f, w, h, grain)
        // The words stand a little above the middle of their part, where the eye rests.
        val room = tall - TOP - FOOT; c.save(); c.translate(SIDE.toFloat(), TOP + (room - high) * .42f); for (l in words) { l.draw(c); c.translate(0f, l.height + gap) }; c.restore()
        val y = h - 96f - COVER; cover?.let { b -> val at = RectF(SIDE.toFloat(), y, SIDE + COVER, y + COVER); c.save(); c.clipPath(Path().apply { addRoundRect(at, 30f, 30f, Path.Direction.CW) }); val s = minOf(b.width, b.height); c.drawBitmap(b, Rect((b.width - s) / 2, (b.height - s) / 2, (b.width + s) / 2, (b.height + s) / 2), at, pen); c.restore() }
        val x = SIDE + if (art != null) COVER + 32f else 0f; val name = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = -1; textSize = 40f; typeface = half }; val by = TextPaint(name).apply { textSize = 33f; typeface = plain; alpha = 220 }; val mark = TextPaint(by).apply { textSize = 28f; typeface = half; alpha = 190 }
        val own = mark.measureText("LuvLyrics"); val free = w - SIDE - x - own - 36f
        c.drawText(TextUtils.ellipsize(song.name, name, w - SIDE - x, TextUtils.TruncateAt.END).toString(), x, y + COVER / 2 - 8f, name); c.drawText(TextUtils.ellipsize(song.by, by, free, TextUtils.TruncateAt.END).toString(), x, y + COVER / 2 + 40f, by); c.drawText("LuvLyrics", w - SIDE - own, y + COVER / 2 + 40f, mark) }

    fun save(to: File, light: Float) { val b = Bitmap.createBitmap(WIDE, tall, Bitmap.Config.ARGB_8888); draw(Canvas(b), light); to.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; b.recycle() }
    companion object { const val WIDE = 1080; const val POST = 1350; const val STORY = 1920; private const val SIDE = 88; private const val TOP = 130; private const val COVER = 124f; private const val FOOT = 300 }
}

@OptIn(ExperimentalLayoutApi::class) @Composable fun PictureSheet(s: Song, lines: List<String>) {
    val app = LocalApp.current; val context = LocalContext.current; val moves = LocalMoves.current; val run = rememberCoroutineScope(); var story by remember { mutableStateOf(false) }; var busy by remember { mutableStateOf(false) }
    val art by produceState<Art?>(null, s.ref) { value = Arts.load(context, s.art(500)) }; val tall = if (story) VersePicture.STORY else VersePicture.POST
    val picture = remember(art, tall, lines) { VersePicture(context, s, lines, art, tall) }; val light = remember { Animatable(2f) }; val shape by animateFloatAsState(VersePicture.WIDE / tall.toFloat(), moves.settle(), label = "shape")
    fun other() { run.launch { val to = light.targetValue + 11f; if (moves.calm) light.snapTo(to) else light.animateTo(to, tween(1_100, easing = Standard)) } }
    fun make(then: suspend (File) -> Unit) { if (busy) return; busy = true; val at = light.targetValue
        app.scope.launch { val file = withContext(Dispatchers.Default) { runCatching { val dir = File(app.cacheDir, "share").apply { mkdirs() }; dir.listFiles()?.forEach { it.delete() }; File(dir, "luvlyrics-${System.currentTimeMillis()}.png").also { picture.save(it, at) } }.getOrNull() }; busy = false; if (file == null) app.say("Couldn’t make the picture. Try again.") else then(file) } }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        SheetTitle("A picture of these words")
        Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), Alignment.Center) { Box(Modifier.height(372.dp).width(372.dp * shape).semantics { contentDescription = "Picture with the words ${lines.joinToString(". ")}, from ${s.name} by ${s.by}" }.press("Another light", RoundedCornerShape(Bend.card), give = .985f) { other() }
            .drawBehind { val c = drawContext.canvas.nativeCanvas; val k = size.height / tall; val n = c.save(); c.clipRect(0f, 0f, size.width, size.height); c.translate((size.width - VersePicture.WIDE * k) / 2, 0f); c.scale(k, k); picture.draw(c, light.value); c.restoreToCount(n) }.rim(Bend.card)) }
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp), Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), Arrangement.spacedBy(8.dp)) { Chip("Post", !story, Modifier.align(Alignment.CenterVertically)) { story = false }; Chip("Story", story, Modifier.align(Alignment.CenterVertically)) { story = true }; Pill("Another light", Modifier.align(Alignment.CenterVertically)) { other() } }
        Pill(if (busy) "Making the picture" else "Share", Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp).fillMaxWidth(), true, enabled = !busy, icon = Glyph.share) { make { app.share.file(it, "image/png") } }
        // Before Android 10 a picture could only be put there with leave to read every other one.
        if (Build.VERSION.SDK_INT >= 29) Pill("Save to photos", Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp).fillMaxWidth(), enabled = !busy, icon = Glyph.download) { make { f -> app.nav.show(null); app.say(if (withContext(Dispatchers.IO) { runCatching { photo(app, f, s.name) }.isSuccess }) "Saved to your photos" else "Couldn’t save the picture. Share it instead.") } }
    }
}

private fun photo(context: Context, file: File, name: String) { val all = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY); val r = context.contentResolver
    val to = checkNotNull(r.insert(all, ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, "${com.peterish8.luvlyrics.core.PlayerBits.fileName(name)}.png"); put(MediaStore.MediaColumns.MIME_TYPE, "image/png"); put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/LuvLyrics"); put(MediaStore.MediaColumns.IS_PENDING, 1) }))
    checkNotNull(r.openOutputStream(to)).use { out -> file.inputStream().use { it.copyTo(out) } }; r.update(to, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) }
