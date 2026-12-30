package com.peterish8.luvlyrics.sight

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.LruCache
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Album
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.voice.Latin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import androidx.core.graphics.scale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlin.coroutines.resume

/** What is known about a photo so far. [offline] says the catalog could not be asked. */
class Seen(val lines: List<Line>, val answer: Verdict.Answer, val done: Boolean, val offline: Boolean = false)

/**
 * From a photo of a cover to the song. The words on it are read on the phone and asked of the catalog; the covers of what comes
 * back, and of the songs this phone already has pictures of, are then looked for in the photo itself. The photo never leaves the
 * phone: only the words that were read do, as a search the listener could have typed.
 */
object CoverSeek {
    private val traces = LruCache<String, Trace>(400)

    fun look(app: App, photo: Bitmap): Flow<Seen> = channelFlow {
        val eye = async { Eye(photo.scaled(200)) }; val lines = Print.useful(read(photo)); val all = LinkedHashMap<String, Guess>(); val lock = Mutex()
        suspend fun tell(done: Boolean, offline: Boolean = false) = lock.withLock { send(Seen(lines, Verdict.of(all.values.toList()), done, offline)) }
        tell(false); val asks = Print.asks(lines, Print.useful(read(photo.scale((photo.width * .6f).toInt().coerceAtLeast(32), (photo.height * .6f).toInt().coerceAtLeast(32)))))
        suspend fun add(songs: List<Song>, near: Boolean, albums: List<Album> = emptyList(), told: List<String> = asks) { val e = eye.await(); val new = weigh(app, e, songs, told, near, albums); lock.withLock { for (g in new) { val k = (if (g.album != null) "album|" else "") + g.song.name.lowercase() + "|" + g.song.leadArtist.lowercase(); val was = all[k]; if (was == null || Verdict.worth(g) > Verdict.worth(was)) all[k] = g } } }
        // The listener's own covers are here already, so a known song is there before the catalog answers, and without a network too.
        val own = launch { add(known(app), true); tell(false) }
        // A few at a time: the likeliest words are answered first and a weak line is not choked.
        val line = Semaphore(4)
        suspend fun over() = lock.withLock { Verdict.of(all.values.toList()).let { it.sure && it.songs[0].album == null && it.songs[0].by } }
        var failed = 0; val whole = withTimeoutOrNull(PATIENCE) { for (q in asks) launch { try { val found = line.withPermit { if (over()) return@launch; app.api.search(q, 8) }; add(found, false); tell(false) } catch (e: ApiProblem) { if (e.offline) failed++ } }
            // The sleeve of a record names the album and none of its songs.
            for (q in asks.take(5)) launch { try { val found = line.withPermit { if (over()) return@launch; app.api.searchAlbums(q, 8) }; add(found.map { Song("album:${it.id}", it.name, it.artist, artwork = it.artwork) }, false, found); tell(false) } catch (_: ApiProblem) { } } }
        own.join()
        val more = if (whole == null) emptyList() else Verdict.again(all.values.toList(), asks, Latin::of); withTimeoutOrNull(PATIENCE / 2) { for (q in more) launch { try { add(app.api.search(q, 8), false, told = asks + q); tell(false) } catch (_: ApiProblem) { } } }
        tell(true, asks.isNotEmpty() && failed == asks.size)
    }.flowOn(Dispatchers.Default)

    private fun known(app: App): List<Song> = (app.library.recent.orEmpty() + app.library.liked.orEmpty() + app.library.songs.orEmpty() + app.discover.trending + app.discover.forYou).filter { it.artwork.isNotEmpty() }.distinctBy { it.art(150) }.take(160)

    /** Songs of the listener's own ([near]) count only when they were seen or read; what the catalog said to these words always does. */
    private suspend fun weigh(app: App, eye: Eye, songs: List<Song>, asks: List<String>, near: Boolean, albums: List<Album>): List<Guess> = coroutineScope {
        songs.mapIndexed { i, s -> async { val trace = trace(app, s.art(150), !near); Guess(s, Verdict.text(s, asks, Latin::of), trace?.let(eye::find), Verdict.credited(s, asks, Latin::of), albums.getOrNull(i)) } }.awaitAll().filter { !near || it.cover >= Verdict.SAME || it.text >= .8f } }

    private suspend fun trace(app: App, url: String, fetch: Boolean): Trace? { if (url.isEmpty()) return null; traces.get(url)?.let { return it }
        val r = SingletonImageLoader.get(app).execute(ImageRequest.Builder(app).data(url).size(96).allowHardware(false).networkCachePolicy(if (fetch) CachePolicy.ENABLED else CachePolicy.DISABLED).build()) as? SuccessResult ?: return null
        return Trace(r.image.toBitmap().pixels()).also { traces.put(url, it) } }

    /** The words in [photo], line by line. Empty when there are none, or they could not be read. */
    private suspend fun read(photo: Bitmap): List<Line> = suspendCancellableCoroutine { c -> val w = photo.width.toFloat(); val h = photo.height.toFloat()
        val reader = runCatching { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }.getOrNull(); if (reader == null) { c.resume(emptyList()); return@suspendCancellableCoroutine }
        reader.process(InputImage.fromBitmap(photo, 0)).addOnCompleteListener { t -> val out = if (t.isSuccessful) t.result.textBlocks.flatMap { it.lines }.mapNotNull { l -> l.boundingBox?.let { b -> Line(l.text, Frame(b.left / w, b.top / h, b.right / w, b.bottom / h)) } } else emptyList(); reader.close(); if (c.isActive) c.resume(out) } }

    private fun Bitmap.scaled(short: Int): Pixels { val k = short / minOf(width, height).toFloat(); return (if (k >= 1) this else Bitmap.createScaledBitmap(this, (width * k).toInt().coerceAtLeast(1), (height * k).toInt().coerceAtLeast(1), true)).pixels() }
    private fun Bitmap.pixels(): Pixels { val b = if (config == Bitmap.Config.HARDWARE) copy(Bitmap.Config.ARGB_8888, false) else this; return Pixels(b.width, b.height, IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }) }

    /** A chosen photo the right way up, no larger than reading needs. */
    fun open(context: Context, uri: Uri): Bitmap? = if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { d, info, _ -> d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE; val k = MOST / maxOf(info.size.width, info.size.height).toFloat(); if (k < 1) d.setTargetSize((info.size.width * k).toInt().coerceAtLeast(1), (info.size.height * k).toInt().coerceAtLeast(1)) }
        else { fun read(o: BitmapFactory.Options) = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }; read(size); var n = 1; while (maxOf(size.outWidth, size.outHeight) / n > MOST) n *= 2; read(BitmapFactory.Options().apply { inSampleSize = n }) }
    private const val MOST = 1800
    /** One slow answer must not keep a listener waiting: after this many ms it is decided with what is here. */
    private const val PATIENCE = 10_000L
}
