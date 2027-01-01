package com.peterish8.luvlyrics.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.R
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.countOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** A download as a row shows it. */
data class Download(val ref: String, val state: State, val progress: Float, val error: String?) { enum class State { Queued, Running, Paused, Failed }
    companion object { fun of(r: DownloadRow) = Download(r.ref, when (r.state) { "running" -> State.Running; "failed" -> State.Failed; "paused" -> State.Paused; else -> State.Queued }, if (r.total > 0) (r.done.toFloat() / r.total).coerceIn(0f, 1f) else 0f, r.error) } }

/**
 * Songs kept on the phone. The list of what to fetch is in the database and [DownloadWorker] works through it, so closing the
 * app, losing the network or a restart only pauses it. A file counts as downloaded only when it is whole.
 */
class Downloads(private val context: Context, private val db: Db, private val scope: CoroutineScope, private val settings: Settings) {
    /** What is still to come, oldest first. Finished songs are in [Library.files]. */
    var waiting by mutableStateOf<List<Download>>(emptyList()); private set
    private val dir = File(context.filesDir, "downloads")

    init { scope.launch { db.jobs().downloads().collect { rows -> waiting = rows.map(Download::of) } }
        // What was put aside for Undo when the app closed is of no use any more.
        scope.launch(Dispatchers.IO) { dir.listFiles { f -> f.name.endsWith(GONE) }?.forEach(File::delete) } }
    fun of(s: Song): Download? = waiting.firstOrNull { it.ref == s.ref }

    /** A playlist kept offline fetches what is added to it while the app runs, from this phone or the account. */
    init { scope.launch {
        var had: Set<String>? = null
        db.playlists().offline().collect { places ->
            val fresh = had?.let { places.toSet() - it }.orEmpty(); had = places.toSet()
            if (fresh.isNotEmpty()) add(fresh.map { it.substringAfter(' ') }.distinct().chunked(900).flatMap { db.songs().some(it) }.filter { it.file == null }.map { it.song() })
        }
    } }

    /** Old downloads to delete once the version replacing them has arrived. */
    private val replacing = java.util.concurrent.ConcurrentHashMap<String, Song>()
    fun swap(old: Song, next: Song) { scope.launch { if (db.songs().one(next.ref)?.file != null) remove(old) else { replacing[next.ref] = old; add(listOf(next)) } } }
    /** The swap was taken back. */
    fun unswap(old: Song, next: Song) { replacing.remove(next.ref); scope.launch { if (db.songs().one(next.ref)?.file != null) remove(next) else cancel(next.ref); if (db.songs().one(old.ref)?.file == null) add(listOf(old)) } }
    fun arrived(ref: String) { replacing.remove(ref)?.let(::remove) }

    fun add(songs: List<Song>) {
        val list = songs.filter { !it.onPhone && !SyncPlan.isPlaceholder(it) }; if (list.isEmpty()) return
        scope.launch {
            db.songs().learn(list); val at = System.currentTimeMillis()
            for ((i, s) in list.distinctBy { it.ref }.withIndex()) if (db.songs().one(s.ref)?.file == null && db.jobs().download(s.ref)?.state != "running") db.jobs().put(DownloadRow(s.ref, "queued", queuedAt = at + i))
            go()
        }
    }
    fun retry(ref: String) { scope.launch { db.jobs().state(ref, "queued"); go() } }
    /** Keeps what has arrived. [retry] goes on from there. */
    fun pause(ref: String) { scope.launch { db.jobs().state(ref, "paused") } }
    fun pauseAll() { scope.launch { db.jobs().all(listOf("queued", "running"), "paused") } }
    fun resumeAll() { scope.launch { db.jobs().all(listOf("paused", "failed"), "queued"); go() } }
    fun cancel(ref: String) { scope.launch { db.jobs().drop(ref); withContext(Dispatchers.IO) { part(dir, ref).delete() } } }
    /** Takes the file away. It is put aside for a moment first, so calling the result brings it back without asking the network. */
    fun remove(s: Song): () -> Unit {
        var was: SongRow? = null; val files = listOf("audio", "jpg").map { File(dir, "${name(s.ref)}.$it") }; var other: File? = null
        val first = scope.launch {
            val row = db.songs().one(s.ref); was = row; db.jobs().drop(s.ref); db.songs().file(s.ref, null, 0, null); if (!Covers.picked(row?.cover)) db.songs().cover(s.ref, null)
            // Only files this app wrote are deleted, never one that merely plays from somewhere else.
            other = row?.file?.let { File(it.removePrefix("file://")) }?.takeIf { it !in files && it.canonicalPath.startsWith(context.filesDir.canonicalPath) }
            withContext(Dispatchers.IO) { (files + listOfNotNull(other)).forEach { it.renameTo(File(it.path + GONE)) }; File(dir, "${name(s.ref)}.part").delete() }
        }
        val sweep = scope.launch { first.join(); delay(UNDO_MS); withContext(Dispatchers.IO) { (files + listOfNotNull(other)).forEach { File(it.path + GONE).delete() } } }
        return { sweep.cancel(); scope.launch { first.join(); val row = was ?: return@launch; if (row.file == null) return@launch
            val there = withContext(Dispatchers.IO) { (files + listOfNotNull(other)).forEach { File(it.path + GONE).renameTo(it) }; File(row.file.removePrefix("file://")).isFile || !row.file.startsWith("file:") }
            if (there) { db.songs().file(s.ref, row.file, row.bytes, row.cover); db.songs().cover(s.ref, row.cover) } else add(listOf(s)) } }
    }
    /** The song's picture, kept beside its sound. Null when it can't be had now. */
    suspend fun picture(s: Song): String? = if (s.artwork.isEmpty() || s.artwork.startsWith("file:")) null else withContext(Dispatchers.IO) { runCatching { dir.mkdirs(); http.newCall(Request.Builder().url(s.art(500)).build()).execute().use { r -> if (!r.isSuccessful) null else File(dir, "${name(s.ref)}.jpg").let { f -> f.writeBytes(r.body!!.bytes()); "file://${f.path}" } } }.getOrNull() }
    suspend fun bytes(): Long = withContext(Dispatchers.IO) { listOf(dir, File(context.filesDir, "music")).sumOf { d -> d.walk().filter { it.isFile }.sumOf(File::length) } }

    /** Continues what an earlier run left, including rows a crashed or replaced worker left marked running. */
    fun resume() { scope.launch { db.jobs().requeueCutOff(); if (db.jobs().next() != null) go() } }
    /** Appended, never replaced: a song added while the last one finishes still gets its turn. */
    private suspend fun go() {
        val work = WorkManager.getInstance(context)
        val running = work.getWorkInfosForUniqueWorkFlow(WORK).first().any { it.state == WorkInfo.State.RUNNING }
        work.enqueueUniqueWork(WORK, if (running) ExistingWorkPolicy.APPEND_OR_REPLACE else ExistingWorkPolicy.REPLACE, request())
    }
    /** The Wi-Fi choice changed: what waits is asked for again under the new rule. */
    fun rules() { scope.launch { if (db.jobs().next() != null || waiting.any { it.state == Download.State.Running }) { ruling = true; WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request()); delay(2_000); ruling = false } } }
    /** The work is being replaced by the app itself, not stopped by the listener. */
    @Volatile var ruling = false; private set
    private fun request() = OneTimeWorkRequestBuilder<DownloadWorker>().setConstraints(Constraints.Builder().setRequiredNetworkType(if (settings.wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED).setRequiresStorageNotLow(true).build()).setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST).build()

    companion object {
        const val WORK = "downloads"; private const val GONE = ".gone"
        /** A little longer than a message with Undo stays. */
        private const val UNDO_MS = 10_000L
        /** A file name made from the ref, never from a title. */
        fun name(ref: String) = MessageDigest.getInstance("SHA-256").digest(ref.toByteArray()).joinToString("") { "%02x".format(it) }.take(24)
        fun part(dir: File, ref: String) = File(dir, "${name(ref)}.part")
    }
}

/** Fetches what is queued, oldest first, [LANES] at a time. */
class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val app get() = applicationContext as App
    private val dir = File(context.filesDir, "downloads").apply { mkdirs() }
    private val client = http.newBuilder().callTimeout(0, TimeUnit.MILLISECONDS).readTimeout(60, TimeUnit.SECONDS).build()

    override suspend fun getForegroundInfo() = note("Saving songs")
    override suspend fun doWork(): Result {
        val jobs = app.db.jobs(); jobs.requeueCutOff()
        val left = app.downloads.waiting.size; runCatching { setForeground(note(if (left > 1) "Saving ${countOf(left, "song")}" else "Saving a song")) }
        var wait = false
        try { coroutineScope { repeat(LANES) { lane -> launch { delay(lane * 50L); while (!wait) { val row = claim() ?: break; if (!fetch(row)) wait = true } } } } }
        catch (e: CancellationException) { withContext(NonCancellable) {
            // "Pause" on the notification: everything waits until the listener goes on. Android stopping the work itself is no such wish.
            if (Build.VERSION.SDK_INT >= 31 && stopReason == WorkInfo.STOP_REASON_CANCELLED_BY_APP && !app.downloads.ruling) jobs.all(listOf("queued", "running"), "paused") else jobs.requeueCutOff() }; throw e }
        // The network went away in the middle: everything unfinished is queued and the system calls again.
        return if (wait) Result.retry() else Result.success()
    }
    private suspend fun claim(): DownloadRow? = lock { app.db.jobs().next()?.also { app.db.jobs().state(it.ref, "running") } }
    private val turn = kotlinx.coroutines.sync.Mutex()
    private suspend fun <T> lock(run: suspend () -> T): T { turn.lock(); try { return run() } finally { turn.unlock() } }

    /** False when the network is the problem and the rest should wait too. */
    private suspend fun fetch(row: DownloadRow): Boolean {
        val jobs = app.db.jobs(); val s = app.db.songs().one(row.ref)?.song() ?: run { jobs.drop(row.ref); return true }
        for (attempt in 0..3) {
            try {
                val file = withContext(Dispatchers.IO) { bytes(s, row) }
                // Cancelled while the last bytes came in: nothing is kept.
                if (jobs.download(s.ref) == null) { file.delete(); return true }
                val cover = if (Covers.picked(app.db.songs().one(s.ref)?.cover)) null else app.downloads.picture(s)
                app.db.songs().file(s.ref, "file://${file.path}", file.length(), cover); jobs.drop(s.ref); app.downloads.arrived(s.ref)
                runCatching { app.words.keep(s) }; app.folder.copy(s, file); return true
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                if (jobs.download(s.ref).let { it == null || it.state == "paused" }) return true
                if (e is Refused || e is IllegalArgumentException) { jobs.state(s.ref, "failed", "This song can’t be downloaded right now"); return true }
                if (!app.online) { jobs.state(s.ref, "queued"); return false }
                if (attempt < 3) delay(1_500L shl attempt)
            }
        }
        jobs.state(s.ref, "failed", "The download didn’t finish"); return true
    }
    private class Refused : IOException("refused")

    /** Continues a half-finished file when the server agrees, and starts again when it does not. */
    private suspend fun bytes(s: Song, row: DownloadRow): File {
        val part = Downloads.part(dir, s.ref); val have = part.length(); val me = currentCoroutineContext()
        val kbps = app.settings.downloadQuality.kbps ?: 320
        // The Worker and YouTube addresses are turned into the real file address first, as playback does.
        val (target, headers) = withContext(Dispatchers.IO) { com.peterish8.luvlyrics.play.MusicResolver.resolveForDownload(s) }
        val legacy = target.contains("/api/stream/")
        val url = if (legacy) "$target${if ('?' in target) "&" else "?"}quality=$kbps" else target
        val request = Request.Builder().url(url).apply { headers.forEach { (k, v) -> header(k, v) }; if (have > 0) header("Range", "bytes=$have-") }.build()
        client.newCall(request).execute().use { r ->
            if (r.code == 416) { part.delete(); throw IOException("range") }
            if (r.code in 400..499 && r.code != 429 && r.code != 408) throw Refused(); if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val on = r.code == 206 && have > 0; val body = r.body ?: throw IOException("empty"); val total = body.contentLength().let { if (it < 0) -1 else it + if (on) have else 0 }
            // A copy of the wrong size would play and then stop short, so the promised length is checked at the end.
            var done = if (on) have else 0L; var told = 0L
            FileOutputStream(part, on).use { out -> body.byteStream().use { src -> val buf = ByteArray(64 * 1024)
                while (true) { me.ensureActive(); val n = src.read(buf); if (n < 0) break; out.write(buf, 0, n); done += n; if (done - told > 256 * 1024) { told = done; if (app.db.jobs().download(row.ref)?.state != "running") throw IOException("stopped"); app.db.jobs().progress(row.ref, done, total.coerceAtLeast(0)) } } } }
            if (done == 0L || (total >= 0 && done != total)) throw IOException("short")
        }
        return File(dir, "${Downloads.name(s.ref)}.audio").also { Files.move(part.toPath(), it.toPath(), StandardCopyOption.REPLACE_EXISTING) }
    }
    private fun note(text: String): ForegroundInfo {
        applicationContext.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(applicationContext, 1, Intent(applicationContext, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(applicationContext, CHANNEL).setSmallIcon(R.drawable.ic_note).setContentTitle(text).setContentIntent(open).setOngoing(true).setSilent(true)
            .addAction(0, if (Build.VERSION.SDK_INT >= 31) "Pause" else "Stop", WorkManager.getInstance(applicationContext).createCancelPendingIntent(id)).build()
        return if (Build.VERSION.SDK_INT >= 29) ForegroundInfo(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else ForegroundInfo(7, n)
    }
    private companion object { const val CHANNEL = "downloads"; const val LANES = 4 }
}
