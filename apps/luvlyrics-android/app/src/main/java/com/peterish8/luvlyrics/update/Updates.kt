package com.peterish8.luvlyrics.update

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.Signature
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.BuildConfig
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.strings
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.data.answer
import com.peterish8.luvlyrics.data.http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** This app's own release channel. */
private const val RELEASE = "https://api.github.com/repos/peterish8/allegra/releases/tags/luvlyrics-android-latest"
private const val APK_ASSET = "luvlyrics.apk"
private const val ABOUT_ASSET = "luvlyrics.json"
private const val QUIET_MS = 6L * 60 * 60 * 1000

data class Notes(val version: String, val date: String, val items: List<String>)

/** A published build: what luvlyrics.json says, with where and how large the APK is. */
data class Release(val version: String, val code: Long, val sha256: String, val size: Long, val url: String, val notes: List<Notes>)

/** The two files of a release: where they are, and how large the APK is. */
data class Assets(val apk: String, val size: Long, val about: String)

/** Null when the release lacks one of the two files, or one is not on GitHub over https. */
fun assetsOf(release: String): Assets? {
    val all = runCatching { JSONObject(release).optJSONArray("assets") }.getOrNull().objects()
    fun named(name: String) = all.firstOrNull { it.optString("name") == name && it.optString("browser_download_url").startsWith("https://github.com/") }
    val apk = named(APK_ASSET) ?: return null; val about = named(ABOUT_ASSET) ?: return null
    return Assets(apk.optString("browser_download_url"), apk.optLong("size"), about.optString("browser_download_url")).takeIf { it.size > 0 }
}

/** Null when the description cannot be trusted to name one exact file. */
fun releaseOf(about: String, assets: Assets): Release? {
    val o = runCatching { JSONObject(about) }.getOrNull() ?: return null
    val version = o.optString("version"); val code = o.optLong("versionCode"); val sha = o.optString("sha256").lowercase()
    if (version.isBlank() || code <= 0 || !sha.matches(Regex("[0-9a-f]{64}"))) return null
    val notes = o.optJSONArray("notes").objects().map { Notes(it.optString("version"), it.optString("date"), it.optJSONArray("items").strings()) }.filter { it.version.isNotBlank() && it.items.isNotEmpty() }.take(4)
    return Release(version, code, sha, assets.size, assets.apk, notes)
}

/** Android only installs over a lower version code. */
fun isNewer(code: Long, installed: Long) = code > installed

/** A background check is due six hours after the last one that worked, or when the clock has gone backwards. */
fun isDue(last: Long, now: Long) = last <= 0 || now < last || now - last >= QUIET_MS

/**
 * Finds a newer LuvLyrics, downloads it and hands it to Android's installer. Nothing is installed without the listener saying
 * so there, and the file must first prove it is this app, newer, and signed by the same key.
 */
class Updates(private val app: App) {
    enum class Step { Idle, Checking, Found, Loading, Ready }

    var step by mutableStateOf(Step.Idle); private set
    /** The newest published build, newer than this one or not: its notes say what is new. */
    var latest by mutableStateOf<Release?>(null); private set
    var progress by mutableFloatStateOf(0f); private set
    /** A short sentence under the button. */
    var say by mutableStateOf(""); private set
    val installed: String = BuildConfig.VERSION_NAME
    /** A newer version is there to be had. */
    val waiting get() = step == Step.Found || step == Step.Ready

    private val prefs = app.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val work by lazy { WorkManager.getInstance(app) }

    init {
        val about = prefs.getString("about", null); val apk = prefs.getString("apk", null)
        if (about != null && apk != null) latest = releaseOf(about, Assets(apk, prefs.getLong("size", 0), ""))
        rest()
        app.scope.launch { work.getWorkInfosForUniqueWorkFlow(WORK).collect { it.lastOrNull()?.let(::follow) } }
    }

    /** Where the button stands when nothing is running. An installed update's file is removed. */
    private fun rest() {
        val r = latest
        step = when {
            r == null || !isNewer(r.code, BuildConfig.VERSION_CODE.toLong()) -> { app.scope.launch(Dispatchers.IO) { folder(app).deleteRecursively() }; Step.Idle }
            file(app, r.code).length() == r.size -> Step.Ready
            else -> Step.Found
        }
    }

    private fun follow(info: WorkInfo) {
        val r = latest ?: return
        when (info.state) {
            WorkInfo.State.ENQUEUED, WorkInfo.State.RUNNING, WorkInfo.State.BLOCKED -> { step = Step.Loading; progress = info.progress.getFloat(PART, progress) }
            WorkInfo.State.SUCCEEDED -> if (step == Step.Loading) { rest(); if (step == Step.Ready) say = "Downloaded. Install it when you like." }
            WorkInfo.State.FAILED -> if (step == Step.Loading) { rest(); say = info.outputData.getString(WHY) ?: "The download didn’t finish. Try again." }
            WorkInfo.State.CANCELLED -> if (step == Step.Loading) { step = if (isNewer(r.code, BuildConfig.VERSION_CODE.toLong())) Step.Found else Step.Idle }
        }
    }

    /** The check the app makes by itself. It says nothing when it fails. */
    fun auto() {
        if (app.settings.checkUpdates && app.online && isDue(prefs.getLong("checked", 0), System.currentTimeMillis())) look(quiet = true)
    }
    fun check() = look(quiet = false)

    private fun look(quiet: Boolean) {
        if (step == Step.Checking || step == Step.Loading) return
        step = Step.Checking; if (!quiet) say = ""
        app.scope.launch {
            try {
                val (code, body) = get(RELEASE)
                if (code == 404) { checked(); forget(); if (!quiet) say = "No updates have been published yet."; return@launch }
                val assets = if (code == 200) assetsOf(body) else null
                val (aboutCode, about) = if (assets != null) get(assets.about) else 0 to ""
                val r = if (assets != null && aboutCode == 200) releaseOf(about, assets) else null
                if (r == null) { rest(); if (!quiet) say = if (code == 403 || code == 429) "GitHub is busy. Try again in an hour." else "Couldn’t read the latest release. Try again later."; return@launch }
                latest = r; checked()
                prefs.edit().putString("about", about).putString("apk", r.url).putLong("size", r.size).apply()
                rest(); if (step == Step.Idle && !quiet) say = "You have the newest version."
            } catch (e: ApiProblem) {
                rest(); if (!quiet) say = "Couldn’t check. Look at your connection and try again."
            }
        }
    }
    private suspend fun get(url: String) = http.answer(Request.Builder().url(url).header("Accept", "application/vnd.github+json, application/json").build())
    /** Only a check that got an answer counts. */
    private fun checked() = prefs.edit().putLong("checked", System.currentTimeMillis()).apply()
    private fun forget() { latest = null; prefs.edit().remove("about").remove("apk").remove("size").apply(); rest() }

    fun download() {
        val r = latest ?: return
        if (step != Step.Found) return
        step = Step.Loading; progress = 0f; say = ""
        val request = OneTimeWorkRequestBuilder<UpdateWorker>().setInputData(workDataOf(URL to r.url, SHA to r.sha256, SIZE to r.size, CODE to r.code))
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresStorageNotLow(true).build()).build()
        work.enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, request)
    }
    fun stop() { if (step != Step.Loading) return; work.cancelUniqueWork(WORK); step = Step.Found; say = "Download stopped." }

    fun install() {
        val r = latest ?: return
        val apk = file(app, r.code)
        app.scope.launch {
            val problem = withContext(Dispatchers.IO) { runCatching { wrong(apk, r) }.getOrDefault("That update could not be read.") }
            if (problem != null) { withContext(Dispatchers.IO) { apk.delete() }; rest(); say = "$problem Download it again."; return@launch }
            if (!app.packageManager.canRequestPackageInstalls()) {
                say = "Allow LuvLyrics to install apps, then come back and press Install."
                return@launch open(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${app.packageName}")))
            }
            say = ""
            val uri = FileProvider.getUriForFile(app, "${app.packageName}.files", apk)
            open(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        }
    }
    private fun open(intent: Intent) { runCatching { app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { say = "This phone could not open the installer." } }

    /** Why this file must not be installed, or null when it may. */
    private fun wrong(apk: File, r: Release): String? {
        if (apk.length() != r.size || sha256(apk) != r.sha256) return "The file is not the one that was published."
        val pm = app.packageManager
        // Some Android versions leave signingInfo empty for an APK file, so the older field is asked for too.
        @Suppress("DEPRECATION")
        val flags = PackageManager.GET_SIGNATURES or (if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else 0)
        val theirs = pm.getPackageArchiveInfo(apk.path, flags) ?: return "That update could not be read."
        if (theirs.packageName != app.packageName) return "That file is a different app."
        val mine = signers(pm.getPackageInfo(app.packageName, flags))
        if (mine.isEmpty() || signers(theirs) != mine) return "That file is not signed by LuvLyrics’ key."
        @Suppress("DEPRECATION")
        val code = if (Build.VERSION.SDK_INT >= 28) theirs.longVersionCode else theirs.versionCode.toLong()
        return if (isNewer(code, BuildConfig.VERSION_CODE.toLong())) null else "That file is not newer than this app."
    }
    @Suppress("DEPRECATION")
    private fun signers(p: PackageInfo): Set<Signature> = ((if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.apkContentsSigners else null) ?: p.signatures).orEmpty().toSet()

    companion object {
        internal const val WORK = "app-update"
        internal const val URL = "url"
        internal const val SHA = "sha"
        internal const val SIZE = "size"
        internal const val CODE = "code"
        internal const val PART = "part"
        internal const val WHY = "why"
        internal fun folder(context: Context) = File(context.cacheDir, "updates")
        internal fun file(context: Context, code: Long) = File(folder(context), "$code.apk")
        internal fun sha256(f: File): String {
            val d = MessageDigest.getInstance("SHA-256")
            f.inputStream().use { i -> val b = ByteArray(64 * 1024); while (true) { val n = i.read(b); if (n < 0) break; d.update(b, 0, n) } }
            return d.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

/** Fetches one APK. A half-finished file is continued, and only a file of the published size and hash gets the .apk name. */
class UpdateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val client = http.newBuilder().callTimeout(0, TimeUnit.MILLISECONDS).readTimeout(60, TimeUnit.SECONDS).build()

    override suspend fun doWork(): Result {
        val url = inputData.getString(Updates.URL) ?: return Result.failure()
        val sha = inputData.getString(Updates.SHA) ?: return Result.failure()
        val size = inputData.getLong(Updates.SIZE, 0); val apk = Updates.file(applicationContext, inputData.getLong(Updates.CODE, 0))
        val part = File(apk.path + ".part")
        return withContext(Dispatchers.IO) {
            try {
                val folder = Updates.folder(applicationContext).apply { mkdirs() }
                folder.listFiles()?.filter { it != apk && it != part }?.forEach { it.delete() }
                if (apk.length() != size) {
                    if (part.length() > size) part.delete()
                    if (part.length() < size) fetch(url, size, part)
                    if (part.length() != size) throw IOException("short")
                    if (Updates.sha256(part) != sha) { part.delete(); return@withContext failed("The file did not match what was published. Try again.") }
                    if (!part.renameTo(apk)) return@withContext failed("The phone could not save the file.")
                }
                Result.success()
            } catch (e: IOException) {
                // The part stays, so the next try carries on from here.
                if (runAttemptCount < 4) Result.retry() else failed("The download didn’t finish. Try again.")
            }
        }
    }
    private fun failed(why: String) = Result.failure(workDataOf(Updates.WHY to why))

    private suspend fun fetch(url: String, size: Long, part: File) {
        val have = part.length(); val me = currentCoroutineContext()
        client.newCall(Request.Builder().url(url).apply { if (have > 0) header("Range", "bytes=$have-") }.build()).execute().use { r ->
            if (r.code == 416) { part.delete(); throw IOException("range") }
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val on = r.code == 206 && have > 0; val body = r.body ?: throw IOException("empty")
            var done = if (on) have else 0L; var told = done
            FileOutputStream(part, on).use { out -> body.byteStream().use { src ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    me.ensureActive(); val n = src.read(buf); if (n < 0) break
                    done += n; if (done > size) { part.delete(); throw IOException("too large") }
                    out.write(buf, 0, n)
                    if (done - told > size / 50) { told = done; setProgress(workDataOf(Updates.PART to done.toFloat() / size)) }
                }
            } }
        }
    }
}
