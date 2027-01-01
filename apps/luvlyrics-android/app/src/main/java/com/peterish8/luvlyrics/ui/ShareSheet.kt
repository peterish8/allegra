package com.peterish8.luvlyrics.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path as NativePath
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.R
import com.peterish8.luvlyrics.share.GreyImage
import com.peterish8.luvlyrics.share.LuvCode
import com.peterish8.luvlyrics.share.LuvPayload
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Ways to send a song or a playlist to somebody, with its scannable code when it has one. */
@OptIn(ExperimentalLayoutApi::class) @Composable fun ShareSheet(s: Sheet.Share) {
    val app = LocalApp.current; val payload = remember(s.code) { LuvCode.of(s.code) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            if (s.art.isNotEmpty()) Cover(s.art, 60.dp); Column(Modifier.weight(1f)) { Title(s.title); if (s.text.isNotEmpty()) Say(s.text, Type.meta, Modifier.padding(top = 2.dp), 3) } }
        if (payload != null) CodeCard(payload, s)
        Pill("Send link", Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 10.dp), main = true, icon = Glyph.share) { app.nav.show(null); app.share.text(s.title, "${s.title}\n${s.link}") }
        FlowRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp), maxItemsInEachRow = if (LocalDensity.current.fontScale >= 1.3f) 1 else 2) {
            Pill("Copy link", Modifier.weight(1f), icon = Glyph.link) { app.nav.show(null); app.share.copy(s.link) }
            // The app's scope, because the sheet is gone by the time the picture is ready.
            if (payload != null) Pill("Send picture", Modifier.weight(1f), icon = Glyph.scan) { app.nav.show(null); app.scope.launch { sendPicture(app, payload, s) } } }
    }
}

/**
 * The code, lit from behind by the cover it stands for. The heart lands first, then its beat runs out through the bars, each one
 * springing up from the middle line. It ends as plain white on near black, which is what a camera needs.
 */
@Composable private fun CodeCard(payload: LuvPayload, s: Sheet.Share) {
    val drawn = remember(payload) { LuvCode.layout(LuvCode.encode(payload)!!).let { it to mark(it) } }; val moves = LocalMoves.current; val beat = remember(payload) { Animatable(if (moves.calm) 1f else 0f) }; val light = Glow.light(s.art.ifEmpty { null })
    LaunchedEffect(payload) { delay(120); beat.animateTo(1f, tween(780, easing = LinearEasing)) }
    val glow by animateFloatAsState(if (light != null) 1f else 0f, moves.fade(), label = "glow")
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(Bend.card)).background(Ink.deep).drawBehind { if (light != null) { val r = size.width * .7f; val k = glow * (.5f + .5f * beat.value)
            drawRect(Brush.radialGradient(listOf(light.main.copy(alpha = .34f * k), Color.Transparent), Offset(size.width * .12f, 0f), r)); drawRect(Brush.radialGradient(listOf(light.other.copy(alpha = .26f * k), Color.Transparent), Offset(size.width, size.height), r * .8f)) } }.rim(Bend.card)
        .padding(horizontal = 12.dp, vertical = 18.dp).semantics(true) { contentDescription = "LuvLyrics code for ${s.title}. A friend can scan it in LuvLyrics to open it." }, Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio((LuvCode.WIDTH / LuvCode.HEIGHT).toFloat()).drawBehind {
            val canvas = drawContext.canvas.nativeCanvas
            val save = canvas.save(); val k = size.width / LuvCode.WIDTH.toFloat(); canvas.scale(k, k)
            paint(canvas, drawn.first, drawn.second, beat.value); canvas.restoreToCount(save)
        })
        Say("Scan it in LuvLyrics", Type.meta.copy(textAlign = TextAlign.Center))
    }
}

internal fun mark(layout: LuvCode.Layout): NativePath = PathParser().parsePathString(layout.heart).toPath().asAndroidPath()

/** How far one part has come at [p] of the whole: it starts at [from], goes a little past its size and settles. */
internal fun beat(p: Float, from: Float): Float { val t = ((p - from) / (1f - .62f)).coerceIn(0f, 1f); if (t >= 1f) return 1f; val u = t - 1; return 1f + 2.4f * u * u * u + 1.4f * u * u }

/** The code in its own 400 x 100 units: a disc with the heart cut out of it, then the bars. [p] is how far it has opened. */
internal fun paint(canvas: Canvas, layout: LuvCode.Layout, heart: NativePath, p: Float = 1f, ink: Color = Ink.text, back: Color = Ink.deep) {
    val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ink.toArgb() }; val first = beat(p, 0f); val cx = layout.cx.toFloat(); val cy = layout.cy.toFloat()
    val save = canvas.save(); canvas.scale(first, first, cx, cy); canvas.drawCircle(cx, cy, layout.r.toFloat(), pen); pen.color = back.toArgb(); canvas.drawPath(heart, pen); canvas.restoreToCount(save); pen.color = ink.toArgb()
    layout.bars.forEachIndexed { i, b -> val k = beat(p, .10f + .52f * i / layout.bars.size); if (k > 0f) { val r = (b.width / 2).toFloat(); val mid = (b.y + b.height / 2).toFloat(); val half = maxOf((b.height / 2).toFloat() * k, r * minOf(1f, k * 3)); canvas.drawRoundRect(b.x.toFloat(), mid - half, (b.x + b.width).toFloat(), mid + half, r, r, pen) } }
}

private suspend fun sendPicture(app: App, payload: LuvPayload, s: Sheet.Share) {
    val art = if (s.art.isEmpty()) null else (withTimeoutOrNull(4_000) { SingletonImageLoader.get(app).execute(ImageRequest.Builder(app).data(s.art).size(400).allowHardware(false).build()) } as? SuccessResult)?.image?.toBitmap()
    val file = withContext(Dispatchers.Default) { runCatching { picture(app, payload, s, art) ?: picture(app, payload, s, null) }.getOrNull() }
    if (file == null) app.say("Couldn’t make the picture. Send the link instead.") else app.share.file(file, "image/png")
}

/** A PNG of the card, read back before it leaves: a picture that does not scan is never sent. */
private fun picture(app: App, payload: LuvPayload, s: Sheet.Share, art: Bitmap?): File? {
    val w = 1200; val h = 630
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val canvas = Canvas(bitmap); canvas.drawColor(Ink.deep.toArgb())
    if (art != null) { val t = Tones.of(art); fun pool(x: Float, y: Float, r: Float, c: Int, a: Float) = canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = RadialGradient(x, y, r, Color(c).copy(alpha = a).toArgb(), 0, Shader.TileMode.CLAMP) })
        pool(120f, 0f, 760f, t.main, .42f); pool(w.toFloat(), 80f, 620f, t.other, .28f)
        val at = RectF(56f, 48f, 256f, 248f); val was = canvas.save(); canvas.clipPath(NativePath().apply { addRoundRect(at, 40f, 40f, NativePath.Direction.CW) }); canvas.drawBitmap(art, null, at, Paint(Paint.FILTER_BITMAP_FLAG)); canvas.restoreToCount(was) }
    val layout = LuvCode.layout(LuvCode.encode(payload) ?: return null); val left = if (art != null) 292f else 60f
    val save = canvas.save(); canvas.translate(50f, 280f); canvas.scale(2.75f, 2.75f); paint(canvas, layout, mark(layout)); canvas.restoreToCount(save)
    val words = TextPaint(Paint.ANTI_ALIAS_FLAG); fun say(text: String, y: Float, size: Float, color: Color, font: Int) { words.color = color.toArgb(); words.textSize = size; words.typeface = app.resources.getFont(font); canvas.drawText(TextUtils.ellipsize(text, words, w - left - 60f, TextUtils.TruncateAt.END).toString(), left, y, words) }
    say(s.title, 140f, 58f, Ink.text, R.font.geist_bold); if (s.code?.startsWith("list:") != true) say(s.text, 196f, 34f, Ink.soft, R.font.geist_regular)
    words.textAlign = Paint.Align.CENTER; words.color = Ink.soft.toArgb(); words.textSize = 28f; words.typeface = app.resources.getFont(R.font.geist_regular); canvas.drawText("Scan it in LuvLyrics", w / 2f, 598f, words)

    val px = IntArray(w * h); bitmap.getPixels(px, 0, w, 0, 0, w, h)
    if (LuvCode.decodeImage(grey(px, w, h)) != payload) return null
    val dir = File(app.cacheDir, "share").apply { mkdirs() }; dir.listFiles()?.forEach { it.delete() }
    return File(dir, "luvlyrics-code-${System.currentTimeMillis()}.png").also { f -> f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
}

/** Screen colours as the reader's greys. */
fun grey(px: IntArray, width: Int, height: Int) = GreyImage(ByteArray(width * height) { val c = px[it]; (((c shr 16 and 255) * 77 + (c shr 8 and 255) * 150 + (c and 255) * 29) shr 8).toByte() }, width, height)
