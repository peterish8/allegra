package com.peterish8.luvlyrics.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.util.UUID

/** Pictures the listener chose. Each is a small copy of the app's own, so it stays when the photo or the network goes. */
object Covers {
    private const val SIDE = 800
    private const val FACE = 512

    /** True for a picture the listener chose, which a download must never replace or remove. */
    fun picked(path: String?) = path?.contains("/covers/") == true

    /** Pictures chosen before, the newest first, so the same one can go on another song or playlist. */
    suspend fun recent(context: Context, n: Int = 12): List<String> = withContext(Dispatchers.IO) { File(context.filesDir, "covers").listFiles().orEmpty().filter { it.isFile }.sortedByDescending { it.lastModified() }.take(n).map { "file://${it.path}" } }

    /** Copies a photo. Null when it can't be read. */
    suspend fun keep(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching { save(context, read(context, uri)) }.getOrNull()
    }
    /** Copies a picture from the web. */
    suspend fun fetch(context: Context, url: String): String? = withContext(Dispatchers.IO) {
        runCatching { http.newCall(Request.Builder().url(url).build()).execute().use { r -> if (!r.isSuccessful) null else save(context, scaled(r.body!!.bytes())) } }.getOrNull()
    }
    /** The middle of a photo as a small square, for a profile picture. It is drawn anew, so nothing the camera wrote into the file, like the place, goes with it. */
    suspend fun face(context: Context, uri: Uri): ByteArray? = withContext(Dispatchers.IO) { runCatching { square(read(context, uri)) }.getOrNull() }
    internal fun square(b: Bitmap): ByteArray { val side = minOf(b.width, b.height); val to = minOf(side, FACE)
        val out = Bitmap.createBitmap(to, to, Bitmap.Config.ARGB_8888); android.graphics.Canvas(out).apply { drawColor(android.graphics.Color.WHITE); val x = (b.width - side) / 2; val y = (b.height - side) / 2
            drawBitmap(b, android.graphics.Rect(x, y, x + side, y + side), android.graphics.Rect(0, 0, to, to), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }
        return java.io.ByteArrayOutputStream().also { out.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray() }
    private fun read(context: Context, uri: Uri) = if (Build.VERSION.SDK_INT >= 28) decode(ImageDecoder.createSource(context.contentResolver, uri)) else scaled(context.contentResolver.openInputStream(uri)!!.use { it.readBytes() })
    @androidx.annotation.RequiresApi(28)
    private fun decode(source: ImageDecoder.Source) = ImageDecoder.decodeBitmap(source) { d, info, _ ->
        d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; val k = SIDE.toFloat() / maxOf(info.size.width, info.size.height)
        if (k < 1) d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1))
    }
    private fun scaled(data: ByteArray): Bitmap {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }; BitmapFactory.decodeByteArray(data, 0, data.size, o)
        o.inSampleSize = 1; while (maxOf(o.outWidth, o.outHeight) / (o.inSampleSize * 2) >= SIDE) o.inSampleSize *= 2
        o.inJustDecodeBounds = false; return BitmapFactory.decodeByteArray(data, 0, data.size, o)!!
    }
    private fun save(context: Context, b: Bitmap): String {
        val dir = File(context.filesDir, "covers").apply { mkdirs() }; val f = File(dir, "${UUID.randomUUID()}.jpg")
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 88, it) }; b.recycle(); return "file://${f.path}"
    }
}
