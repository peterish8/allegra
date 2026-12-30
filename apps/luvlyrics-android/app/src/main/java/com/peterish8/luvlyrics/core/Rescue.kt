package com.peterish8.luvlyrics.core

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.peterish8.luvlyrics.BuildConfig
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.restore.SafeFiles
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * What goes wrong on screen stays on screen: when a page cannot be built, drawn or touched, [stay] opens a fresh room around the
 * same player, and the music plays on. Any other crash is written down and Android finishes it as usual. One small file stays on
 * this phone and is never sent anywhere.
 * Two crashes right after opening lead to [RescueActivity], so a bad saved screen cannot lock the listener out.
 */
object Rescue {
    private const val FILE = "crash.txt"
    const val EARLY_MS = 10_000L
    const val RELEASES = "https://github.com/peterish8/allegra/releases/tag/luvlyrics-android-latest"
    private var installed = false
    private var opened = 0L
    /** Set by the screen that is up: puts a fresh one in its place and says whether it could. */
    var stay: (() -> Boolean)? = null

    fun install(context: Context) {
        opened = SystemClock.elapsedRealtime()
        if (installed) return
        installed = true
        val app = context.applicationContext; val next = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            if (thread === Looper.getMainLooper().thread && held(app, e)) return@setDefaultUncaughtExceptionHandler goOn(app, thread, next)
            write(app, e); next?.uncaughtException(thread, e)
        }
    }

    /** True when the trouble was the screen's own and a fresh screen is on its way. Its details are kept as for a crash. */
    internal fun held(app: Context, e: Throwable): Boolean {
        if (e !is Exception || !(drawing(e) || drawing(Throwable()))) return false
        if (!runCatching { stay?.invoke() == true }.getOrDefault(false)) return false
        runCatching { File(app.filesDir, FILE).writeText(report(e, early(read(app)), System.currentTimeMillis(), BuildConfig.VERSION_NAME, Build.VERSION.SDK_INT)) }
        return true
    }
    /** Every way into a page (a frame, a touch, a key) goes through these classes. Their names are kept in the small build too, see proguard-rules.pro. */
    private fun drawing(e: Throwable?): Boolean = generateSequence(e) { it.cause }.take(4).any { x -> x.stackTrace.any { it.className.startsWith("androidx.compose.ui.platform.") } }

    /**
     * A page that failed while it was put together is reported from inside the phone's running loop, so there is nothing to do.
     * One that failed while it was laid out, drawn or touched has already left that loop: it is started again here, for good.
     */
    private fun goOn(app: Context, thread: Thread, next: Thread.UncaughtExceptionHandler?) {
        if (Throwable().stackTrace.any { it.className == "android.os.Handler" && it.methodName == "dispatchMessage" }) return
        while (true) try { Looper.loop(); return } catch (e: Throwable) { if (!held(app, e)) { write(app, e); next?.uncaughtException(thread, e); return } }
    }

    private fun write(app: Context, e: Throwable) { runCatching {
        val early = if (SystemClock.elapsedRealtime() - opened < EARLY_MS) early(read(app)) + 1 else 0
        File(app.filesDir, FILE).writeText(report(e, early, System.currentTimeMillis(), BuildConfig.VERSION_NAME, Build.VERSION.SDK_INT))
    } }

    private fun read(context: Context): String? = File(context.filesDir, FILE).let { f -> if (!f.exists()) null else runCatching { f.readText() }.getOrNull() }

    /** Kinds and places only. Messages are left out: they can carry what was searched or a song's name. */
    fun report(e: Throwable, early: Int, at: Long, version: String, sdk: Int): String = buildString {
        append("early $early\n").append("LuvLyrics $version · Android API $sdk · ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date(at))}\n")
        var cause: Throwable? = e; var depth = 0
        while (cause != null && depth < 4) {
            append(if (depth == 0) "" else "Caused by ").append(cause.javaClass.name).append('\n')
            cause.stackTrace.take(30).forEach { append("  at ").append(it).append('\n') }
            cause = cause.cause; depth++
        }
    }.take(8000)

    /** How many times in a row the app has crashed just after opening. */
    fun early(text: String?): Int = text?.lineSequence()?.firstOrNull()?.removePrefix("early ")?.toIntOrNull() ?: 0
    fun trapped(context: Context) = early(read(context)) >= 2
    /** The app stayed up, so the count starts again. The details are kept. */
    fun settle(context: Context) { val text = read(context) ?: return; if (early(text) > 0) runCatching { File(context.filesDir, FILE).writeText("early 0\n" + text.substringAfter('\n')) } }
    fun details(context: Context): String? = read(context)?.substringAfter('\n')?.ifBlank { null }

    /** False when the rescue screen cannot be opened, so the app starts as usual. */
    fun show(context: Context): Boolean = runCatching { context.startActivity(Intent(context, RescueActivity::class.java)) }.isSuccess
}

/** Plain Android views in a process of their own, so nothing that may have crashed the app is loaded here. */
class RescueActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val d = resources.displayMetrics.density
        fun dp(n: Int) = (n * d).toInt()
        val page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setBackgroundColor(Color.BLACK); setPadding(dp(32), dp(32), dp(32), dp(32)) }
        fun words(text: String, size: Float, color: Int) = page.addView(TextView(this).apply { this.text = text; textSize = size; setTextColor(color); gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(12)) })
        fun button(text: String, run: () -> Unit) = page.addView(Button(this).apply { this.text = text; isAllCaps = false; minHeight = dp(48); setOnClickListener { run() } }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        words("LuvLyrics keeps closing", 22f, Color.WHITE)
        words("Your music, playlists and downloads are safe. Try opening it again. If it closes again, start on a fresh screen.", 16f, Color.LTGRAY)
        button("Open again") { again() }
        button("Start fresh screen") { SafeFiles(filesDir).drop("screen.json"); again() }
        button("Copy details") { getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("LuvLyrics", Rescue.details(this).orEmpty())) }
        button("Get the latest version") { runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(Rescue.RELEASES))) } }
        setContentView(page)
    }

    private fun again() {
        Rescue.settle(this)
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        finish(); Process.killProcess(Process.myPid())
    }
}
