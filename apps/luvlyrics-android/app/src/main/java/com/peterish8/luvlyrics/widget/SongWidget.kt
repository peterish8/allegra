package com.peterish8.luvlyrics.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.R
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.text
import com.peterish8.luvlyrics.data.Playlist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The home screen widget. Its buttons come here as broadcasts, so they work when the app's process is gone: the broadcast
 * starts it, the saved queue is put back through [com.peterish8.luvlyrics.play.Player], and only then is the button obeyed.
 */
class SongWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action !in ACTIONS) return super.onReceive(context, intent)
        val app = context.applicationContext as App
        later(app) { withTimeoutOrNull(8_000) { act(app, action!!, intent.data?.lastPathSegment) } }
    }
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) { val app = context.applicationContext as App; later(app) { WidgetSync.draw(app) } }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) { val app = context.applicationContext as App; later(app) { WidgetSync.draw(app) } }

    /** Keeps the process until [run] is done. */
    private fun later(app: App, run: suspend () -> Unit) { val pending = goAsync(); app.scope.launch { try { run() } finally { pending.finish() } } }

    private suspend fun act(app: App, action: String, playlist: String?) {
        // In this order: once started, the app no longer puts the last screen back.
        app.restore(); app.start(); WidgetSync.start(app)
        val saved = withContext(Dispatchers.IO) { app.files.read("queue.json") } != null
        // The saved queue arrives a moment after the service answers. A button pressed before that would replace it.
        if (saved) withTimeoutOrNull(5_000) { snapshotFlow { app.player.item?.id }.first { it != null && it != "preview" } }
        when (action) {
            PLAY -> app.player.toggle()
            NEXT -> app.player.next()
            BACK -> app.player.back()
            LIKE -> { snapshotFlow { app.library.liked }.first { it != null }; app.player.song?.let(app.library::toggleLike) }
            PIN -> {
                val id = playlist ?: return
                val songs = app.library.songsOf(id).first()
                val name = snapshotFlow { app.library.playlists }.first { it != null }?.firstOrNull { it.id == id }?.name.orEmpty()
                app.player.play(songs, 0, name)
            }
        }
        // Long enough for the service to take the command and the widget to be drawn again.
        delay(900)
    }

    internal companion object {
        const val PLAY = "com.peterish8.luvlyrics.widget.PLAY"
        const val NEXT = "com.peterish8.luvlyrics.widget.NEXT"
        const val BACK = "com.peterish8.luvlyrics.widget.BACK"
        const val LIKE = "com.peterish8.luvlyrics.widget.LIKE"
        const val PIN = "com.peterish8.luvlyrics.widget.PIN"
        private val ACTIONS = setOf(PLAY, NEXT, BACK, LIKE, PIN)
    }
}

/** Keeps the widget matching the app. What it last showed is kept, so it can be drawn again by a process that knows nothing. */
object WidgetSync {
    private data class Pin(val id: String, val name: String, val songs: Int)
    private data class Shown(val ref: String = "", val title: String = "", val artist: String = "", val art: String = "", val playing: Boolean = false, val liked: Boolean = false, val pins: List<Pin> = emptyList())
    /** What the app holds right now. A null part has not loaded yet. */
    private data class Seen(val ref: String?, val title: String, val artist: String, val art: String, val playing: Boolean, val liked: Boolean?, val pins: List<Pin>?)

    private const val PREFS = "widget"
    private const val COVER = "widget-cover.png"
    private const val EDGE = 256
    private var started = false
    private val turn = Mutex()

    fun start(app: App) {
        if (started) return; started = true
        announceWrites()
        app.scope.launch { snapshotFlow { see(app) }.distinctUntilChanged().collectLatest { keep(app, it) } }
    }

    /** Signed out: nothing of the account stays on the home screen. */
    fun clear(app: App) {
        prefs(app).edit().clear().apply()
        app.scope.launch { withContext(Dispatchers.IO) { File(app.filesDir, COVER).delete() }; draw(app) }
    }

    /** Snapshot state only tells its watchers when somebody says so. A screen does that; a process started by a button has none. */
    private fun announceWrites() {
        val main = Handler(Looper.getMainLooper()); var due = false
        Snapshot.registerGlobalWriteObserver { if (!due) { due = true; main.post { due = false; Snapshot.sendApplyNotifications() } } }
    }

    private fun see(app: App): Seen {
        val s = app.player.song
        val lists: List<Playlist>? = app.library.playlists
        val pins = lists?.let { all -> app.settings.pinned.mapNotNull { id -> all.firstOrNull { it.id == id }?.let { Pin(it.id, it.name, it.songs) } } }
        return Seen(s?.ref, s?.name.orEmpty(), s?.by.orEmpty(), s?.art(500).orEmpty(), app.player.playing, s?.let { x -> app.library.liked?.let { app.library.isLiked(x) } }, pins)
    }

    private suspend fun keep(app: App, seen: Seen) {
        val was = read(app)
        // Parts that have not loaded keep what was there: a start must not blank the widget.
        val song = if (seen.ref == null) was.copy(playing = false) else was.copy(ref = seen.ref, title = seen.title, artist = seen.artist, art = seen.art, playing = seen.playing, liked = seen.liked ?: (was.liked && was.ref == seen.ref))
        val now = song.copy(pins = seen.pins ?: was.pins)
        if (now == was) return
        write(app, now); draw(app)
    }

    /** Draws every widget there is from what was last kept. */
    suspend fun draw(app: App) = turn.withLock {
        val manager = AppWidgetManager.getInstance(app) ?: return@withLock
        val ids = manager.getAppWidgetIds(ComponentName(app, SongWidget::class.java))
        if (ids.isEmpty()) return@withLock
        val art = read(app).art; val cover = cover(app, art)
        // Read again: the song may have changed, or been cleared, while its cover loaded.
        val shown = read(app)
        for (id in ids) manager.updateAppWidget(id, sized(app, shown, cover.takeIf { shown.art == art }, manager.getAppWidgetOptions(id)))
    }

    private fun sized(app: App, s: Shown, cover: Bitmap?, options: Bundle): RemoteViews {
        fun strip() = views(app, R.layout.widget_strip, s, cover, 0)
        fun card(rows: Int) = views(app, R.layout.widget_card, s, cover, rows)
        if (Build.VERSION.SDK_INT >= 31) return RemoteViews(mapOf(SizeF(180f, 50f) to strip(), SizeF(220f, 120f) to card(0), SizeF(220f, 180f) to card(1), SizeF(220f, 230f) to card(2)))
        // Older phones say one size: in portrait, the narrowest width and the tallest height.
        val height = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        return when { height in 1 until 120 -> strip(); height >= 230 -> card(2); height >= 180 -> card(1); else -> card(0) }
    }

    private fun views(app: App, layout: Int, s: Shown, cover: Bitmap?, rows: Int): RemoteViews {
        val v = RemoteViews(app.packageName, layout); val song = s.ref.isNotEmpty(); val card = layout == R.layout.widget_card
        val open = open(app, song)
        v.setOnClickPendingIntent(android.R.id.background, open)
        if (cover != null) v.setImageViewBitmap(R.id.widget_cover, cover) else v.setImageViewResource(R.id.widget_cover, R.drawable.ic_note)
        v.setTextViewText(R.id.widget_title, if (song) s.title else "Nothing playing")
        v.setTextViewText(R.id.widget_artist, if (song) s.artist else "Tap to open LuvLyrics")
        val show = if (song) View.VISIBLE else View.GONE
        v.setViewVisibility(R.id.widget_play, show); v.setViewVisibility(R.id.widget_next, show)
        v.setImageViewResource(R.id.widget_play, if (s.playing) R.drawable.widget_ic_pause else R.drawable.widget_ic_play)
        v.setContentDescription(R.id.widget_play, if (s.playing) "Pause" else "Play")
        v.setOnClickPendingIntent(R.id.widget_play, tell(app, SongWidget.PLAY))
        v.setOnClickPendingIntent(R.id.widget_next, tell(app, SongWidget.NEXT))
        if (!card) return v
        v.setViewVisibility(R.id.widget_transport, show); v.setViewVisibility(R.id.widget_like, show)
        v.setImageViewResource(R.id.widget_like, if (s.liked) R.drawable.widget_ic_liked else R.drawable.widget_ic_heart)
        v.setContentDescription(R.id.widget_like, if (s.liked) "Unlike" else "Like")
        v.setOnClickPendingIntent(R.id.widget_like, tell(app, SongWidget.LIKE))
        v.setOnClickPendingIntent(R.id.widget_back, tell(app, SongWidget.BACK))
        v.setViewVisibility(R.id.widget_pins_top, if (rows >= 1 && s.pins.isNotEmpty()) View.VISIBLE else View.GONE)
        v.setViewVisibility(R.id.widget_pins_bottom, if (rows >= 2 && s.pins.size > 2) View.VISIBLE else View.GONE)
        listOf(R.id.widget_pin_0, R.id.widget_pin_1, R.id.widget_pin_2, R.id.widget_pin_3).forEachIndexed { i, id ->
            val pin = s.pins.getOrNull(i)
            v.setViewVisibility(id, if (pin == null) View.INVISIBLE else View.VISIBLE)
            if (pin != null) {
                v.setTextViewText(id, pin.name)
                v.setContentDescription(id, if (pin.songs == 0) "${pin.name}, no songs yet" else "Play ${pin.name}, ${countOf(pin.songs, "song")}")
                // An empty playlist has nothing to play, so its tile opens the app instead.
                v.setOnClickPendingIntent(id, if (pin.songs == 0) open else tell(app, SongWidget.PIN, pin.id))
            }
        }
        return v
    }

    private fun open(app: App, song: Boolean): PendingIntent {
        val i = Intent(app, MainActivity::class.java).setAction(if (song) MainActivity.OPEN_PLAYER else Intent.ACTION_MAIN)
        return PendingIntent.getActivity(app, if (song) 20 else 21, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
    /** The address tells one playlist's button from another's: extras alone do not. */
    private fun tell(app: App, action: String, id: String = ""): PendingIntent {
        val i = Intent(app, SongWidget::class.java).setAction(action).setData(Uri.parse("widget://button/${Uri.encode(id)}"))
        return PendingIntent.getBroadcast(app, 0, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    /** The cover, small and rounded. The last one is kept as a file for the next time there is no network or no time. */
    private suspend fun cover(app: App, art: String): Bitmap? {
        if (art.isEmpty()) return null
        val file = File(app.filesDir, COVER)
        if (prefs(app).getString("coverOf", null) == art) withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path) }?.let { return it }
        val got = withTimeoutOrNull(4_000) { SingletonImageLoader.get(app).execute(ImageRequest.Builder(app).data(art).size(EDGE).allowHardware(false).build()) } as? SuccessResult ?: return null
        val made = withContext(Dispatchers.IO) { rounded(got.image.toBitmap()).also { b -> runCatching { file.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } } } }
        prefs(app).edit().putString("coverOf", art).apply()
        return made
    }
    /** Old launchers cannot clip a widget's picture, so the corners are cut into it. */
    private fun rounded(from: Bitmap): Bitmap {
        val side = minOf(from.width, from.height); val edge = minOf(side, EDGE)
        val out = Bitmap.createBitmap(edge, edge, Bitmap.Config.ARGB_8888); val canvas = Canvas(out); val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawRoundRect(0f, 0f, edge.toFloat(), edge.toFloat(), edge * .14f, edge * .14f, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        val left = (from.width - side) / 2; val top = (from.height - side) / 2
        canvas.drawBitmap(from, android.graphics.Rect(left, top, left + side, top + side), android.graphics.Rect(0, 0, edge, edge), paint)
        return out
    }

    private fun prefs(app: App) = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun write(app: App, s: Shown) {
        val o = JSONObject().put("ref", s.ref).put("title", s.title).put("artist", s.artist).put("art", s.art).put("playing", s.playing).put("liked", s.liked)
            .put("pins", JSONArray().also { a -> s.pins.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("songs", it.songs)) } })
        prefs(app).edit().putString("shown", o.toString()).apply()
    }
    private fun read(app: App): Shown {
        val o = prefs(app).getString("shown", null)?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return Shown()
        return Shown(o.text("ref").orEmpty(), o.optString("title"), o.optString("artist"), o.optString("art"), o.optBoolean("playing"), o.optBoolean("liked"),
            o.optJSONArray("pins").objects().map { Pin(it.optString("id"), it.optString("name"), it.optInt("songs")) })
    }
}
