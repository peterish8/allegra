package com.peterish8.luvlyrics.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.R
import com.peterish8.luvlyrics.share.GreyImage
import com.peterish8.luvlyrics.share.LuvCode
import com.peterish8.luvlyrics.share.LuvPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import android.graphics.Path as NativePath

/** Ways to send a song or a playlist to somebody, with its scannable code when it has one. */
@Composable fun ShareSheet(s: Sheet.Share) {
    val app = LocalApp.current; val payload = remember(s.code) { LuvCode.of(s.code) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        SheetTitle(s.title, s.text)
        if (payload != null) CodeCard(payload, s.title)
        Act(Glyph.share, "Send link") { app.share.text(s.title, "${s.title}\n${s.link}") }
        Act(Glyph.link, "Copy link") { app.share.copy(s.link) }
        // The app's scope, because the sheet is gone by the time the picture is ready.
        if (payload != null) Act(Glyph.scan, "Send picture", "The code, for someone to scan") { app.scope.launch { sendPicture(app, payload, s.title) } }
    }
}

@Composable private fun CodeCard(payload: LuvPayload, name: String) {
    val drawn = remember(payload) { LuvCode.layout(LuvCode.encode(payload)!!).let { it to mark(it) } }
    Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Ink.deep).padding(12.dp).semantics(true) { contentDescription = "LuvLyrics code for $name" },
        Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().aspectRatio((LuvCode.WIDTH / LuvCode.HEIGHT).toFloat()).drawBehind {
            val canvas = drawContext.canvas.nativeCanvas
            val save = canvas.save(); val k = size.width / LuvCode.WIDTH.toFloat(); canvas.scale(k, k)
            paint(canvas, drawn.first, drawn.second); canvas.restoreToCount(save)
        })
        Say(name, Type.rowOn.copy(textAlign = TextAlign.Center))
    }
}

private fun mark(layout: LuvCode.Layout): NativePath = PathParser().parsePathString(layout.heart).toPath().asAndroidPath()

/** The code in its own 400 x 100 units: a disc with the heart cut out of it, then the bars. */
private fun paint(canvas: Canvas, layout: LuvCode.Layout, heart: NativePath) {
    val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Ink.text.toArgb() }
    canvas.drawCircle(layout.cx.toFloat(), layout.cy.toFloat(), layout.r.toFloat(), pen)
    for (b in layout.bars) { val r = (b.width / 2).toFloat(); canvas.drawRoundRect(b.x.toFloat(), b.y.toFloat(), (b.x + b.width).toFloat(), (b.y + b.height).toFloat(), r, r, pen) }
    pen.color = Ink.deep.toArgb(); canvas.drawPath(heart, pen)
}

private suspend fun sendPicture(app: App, payload: LuvPayload, name: String) {
    val file = withContext(Dispatchers.Default) { runCatching { picture(app, payload, name) }.getOrNull() }
    if (file == null) app.say("Couldn’t make the picture. Send the link instead.") else app.share.file(file, "image/png")
}

/** A PNG of the card, read back before it leaves: a picture that does not scan is never sent. */
private fun picture(app: App, payload: LuvPayload, name: String): File? {
    val w = 1200; val h = 630
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val canvas = Canvas(bitmap); canvas.drawColor(Ink.deep.toArgb())
    val layout = LuvCode.layout(LuvCode.encode(payload) ?: return null)
    val save = canvas.save(); canvas.translate(50f, 130f); canvas.scale(2.75f, 2.75f); paint(canvas, layout, mark(layout)); canvas.restoreToCount(save)
    val words = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = Ink.text.toArgb(); textSize = 48f; textAlign = Paint.Align.CENTER; typeface = font(app, R.font.geist_bold) }
    canvas.drawText(TextUtils.ellipsize(name, words, w - 120f, TextUtils.TruncateAt.END).toString(), w / 2f, 500f, words)
    words.apply { color = Ink.soft.toArgb(); textSize = 30f; typeface = font(app, R.font.geist_regular) }
    canvas.drawText("Scan it in LuvLyrics", w / 2f, 560f, words)

    val px = IntArray(w * h); bitmap.getPixels(px, 0, w, 0, 0, w, h)
    if (LuvCode.decodeImage(grey(px, w, h)) != payload) return null
    val dir = File(app.cacheDir, "share").apply { mkdirs() }; dir.listFiles()?.forEach { it.delete() }
    return File(dir, "luvlyrics-code-${System.currentTimeMillis()}.png").also { f -> f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
}
private fun font(app: App, id: Int): Typeface = app.resources.getFont(id)

/** Screen colours as the reader's greys. */
fun grey(px: IntArray, width: Int, height: Int) = GreyImage(ByteArray(width * height) { val c = px[it]; (((c shr 16 and 255) * 77 + (c shr 8 and 255) * 150 + (c and 255) * 29) shr 8).toByte() }, width, height)
