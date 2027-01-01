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
import android.graphics.RadialGradient
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.core.graphics.ColorUtils
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.lyricflow.app.widget.NowPlaying
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.R
import com.peterish8.luvlyrics.core.countOf
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.text
import com.peterish8.luvlyrics.data.Playlist
import com.peterish8.luvlyrics.ui.Tones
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
open class SongWidget : AppWidgetProvider() {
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

    /** This app's widget, and the old app's two for those who placed one before the update. */
    private val KINDS = listOf(SongWidget::class.java, NowPlaying::class.java, com.lyricflow.app.widget.Playlist::class.java)
    private const val PREFS = "widget"
    private const val COVER = "widget-cover.png"
    private const val EDGE = 256
    private var started: App? = null
    private val turn = Mutex()

    fun start(app: App) {
        if (started === app) return; started = app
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
        val ids = KINDS.flatMap { manager.getAppWidgetIds(ComponentName(app, it)).toList() }.toIntArray()
        if (ids.isEmpty()) return@withLock
        val art = read(app).art; val cover = cover(app, art)
        // Read again: the song may have changed, or been cleared, while its cover loaded.
        val shown = read(app)
        val here = cover.takeIf { shown.art == art }; val tones = here?.let { c -> withContext(Dispatchers.Default) { Tones.of(c) } }
        for (id in ids) manager.updateAppWidget(id, sized(app, shown, here, tones, manager.getAppWidgetOptions(id)))
    }

    private fun sized(app: App, s: Shown, cover: Bitmap?, tones: Tones?, options: Bundle): RemoteViews {
        fun face(w: Int, h: Int) = views(app, w, h, s, cover, tones)
        // From Android 12 on the launcher picks among these by itself, also while the widget is being resized.
        if (Build.VERSION.SDK_INT >= 31) return RemoteViews(FACES.associate { (w, h) -> SizeF(w.toFloat(), h.toFloat()) to face(w, h) })
        // Older phones say one size: in portrait, the narrowest width and the tallest height.
        val w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH); val h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        return if (w <= 0 || h <= 0) face(250, 120) else face(w, h)
    }
    /** What fits: a line, a square, or a card with none, two or four playlists. */
    internal enum class Face(val layout: Int, val rows: Int = 0) { Strip(R.layout.widget_strip), Square(R.layout.widget_square), Card(R.layout.widget_card), Card2(R.layout.widget_card, 1), Card4(R.layout.widget_card, 2) }
    internal fun face(w: Int, h: Int) = if (h < 115) Face.Strip else if (w < 220) (if (h >= 156) Face.Square else Face.Strip) else if (h >= 236) Face.Card4 else if (h >= 184) Face.Card2 else Face.Card
    private val FACES = listOf(110 to 50, 160 to 50, 220 to 50, 110 to 156, 136 to 156, 220 to 115, 220 to 184, 220 to 236)
    /** One widget as it is drawn at [w] by [h] dp, for the booth and the tests. */
    internal suspend fun sample(app: App, w: Int, h: Int): RemoteViews { val s = read(app); val c = cover(app, s.art); return views(app, w, h, s, c, c?.let(Tones::of)) }

    private fun views(app: App, w: Int, h: Int, s: Shown, cover: Bitmap?, tones: Tones?): RemoteViews {
        val face = face(w, h); val v = RemoteViews(app.packageName, face.layout); val song = s.ref.isNotEmpty(); val narrow = w < (if (face == Face.Strip) 220 else 136)
        val open = open(app, song)
        v.setOnClickPendingIntent(android.R.id.background, open); v.setContentDescription(android.R.id.background, if (song) "${s.title}, ${s.artist}. Open the player" else "Nothing playing. Open LuvLyrics")
        if (cover != null) v.setImageViewBitmap(R.id.widget_cover, cover) else v.setImageViewResource(R.id.widget_cover, R.drawable.ic_note)
        if (tones != null && song) v.setImageViewBitmap(R.id.widget_light, light(app, tones, w, h)) else v.setImageViewResource(R.id.widget_light, android.R.color.transparent)
        v.setTextViewText(R.id.widget_title, if (song) s.title else app.getString(R.string.widget_quiet))
        v.setTextViewText(R.id.widget_artist, if (song) s.artist else app.getString(R.string.widget_open))
        // On the light the second line needs more than the app's grey to stay readable.
        v.setTextColor(R.id.widget_artist, if (tones != null && song) 0xFFCFCFCF.toInt() else 0xFFA3A3A3.toInt())
        // Words grow with the phone's text size as far as a widget of fixed height has room for.
        val big = app.resources.configuration.fontScale; val k = big.coerceAtMost(1.35f)
        v.setTextViewTextSize(R.id.widget_title, TypedValue.COMPLEX_UNIT_DIP, 15 * k); v.setTextViewTextSize(R.id.widget_artist, TypedValue.COMPLEX_UNIT_DIP, 12 * k)
        // In two narrow cells there is room for the cover and the one button that matters.
        if (face == Face.Strip) v.setViewVisibility(R.id.widget_words, if (w < 160) View.GONE else View.VISIBLE)
        // Large words: the title stays whole and the artist makes room for it.
        v.setViewVisibility(R.id.widget_artist, if (song && k > 1.2f && (face == Face.Strip || face == Face.Square)) View.GONE else View.VISIBLE)
        val show = if (song) View.VISIBLE else View.GONE
        v.setViewVisibility(R.id.widget_play, show); v.setViewVisibility(R.id.widget_next, if (narrow) View.GONE else show)
        v.setImageViewResource(R.id.widget_play, if (s.playing) R.drawable.widget_ic_pause else R.drawable.widget_ic_play)
        v.setContentDescription(R.id.widget_play, if (s.playing) "Pause" else "Play")
        v.setOnClickPendingIntent(R.id.widget_play, tell(app, SongWidget.PLAY))
        v.setOnClickPendingIntent(R.id.widget_next, tell(app, SongWidget.NEXT))
        if (face == Face.Strip) return v
        v.setViewVisibility(R.id.widget_transport, show); v.setViewVisibility(R.id.widget_like, show)
        v.setImageViewResource(R.id.widget_like, if (s.liked) R.drawable.widget_ic_liked else R.drawable.widget_ic_heart)
        v.setContentDescription(R.id.widget_like, if (s.liked) "Unlike ${s.title}" else "Like ${s.title}")
        v.setOnClickPendingIntent(R.id.widget_like, tell(app, SongWidget.LIKE))
        if (face == Face.Square) return v
        v.setOnClickPendingIntent(R.id.widget_back, tell(app, SongWidget.BACK))
        v.setViewVisibility(R.id.widget_pins_top, if (face.rows >= 1 && s.pins.isNotEmpty()) View.VISIBLE else View.GONE)
        v.setViewVisibility(R.id.widget_pins_bottom, if (face.rows >= 2 && s.pins.size > 2) View.VISIBLE else View.GONE)
        listOf(R.id.widget_pin_0, R.id.widget_pin_1, R.id.widget_pin_2, R.id.widget_pin_3).forEachIndexed { i, id ->
            val pin = s.pins.getOrNull(i)
            v.setViewVisibility(id, if (pin == null) View.INVISIBLE else View.VISIBLE)
            if (pin != null) {
                v.setTextViewText(id, pin.name)
                v.setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_DIP, 13 * k); v.setInt(id, "setMaxLines", if (k > 1.1f) 1 else 2)
                v.setContentDescription(id, if (pin.songs == 0) "${pin.name}, no songs yet. Open LuvLyrics" else "Play ${pin.name}, ${countOf(pin.songs, "song")}")
                // An empty playlist has nothing to play, so its tile opens the app instead.
                v.setOnClickPendingIntent(id, if (pin.songs == 0) open else tell(app, SongWidget.PIN, pin.id))
            }
        }
        return v
    }

    /**
     * What the cover throws on the card around it: its colour behind the picture and a breath of its second one in the far corner.
     * One dot for each dp is plenty for light this soft; the corners are cut into it for launchers that cannot do that themselves.
     */
    private fun light(app: App, t: Tones, w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val canvas = Canvas(b); val r = app.resources.getDimension(R.dimen.widget_inner) / app.resources.displayMetrics.density
        fun pool(x: Float, y: Float, far: Float, c: Int, a: Float) = canvas.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), r, r, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(x, y, far, intArrayOf(ColorUtils.setAlphaComponent(c, (255 * a).toInt()), ColorUtils.setAlphaComponent(c, (255 * a * .42f).toInt()), ColorUtils.setAlphaComponent(c, 0)), floatArrayOf(0f, .45f, 1f), Shader.TileMode.CLAMP) })
        // A yellow or lime cover shines brighter than words can bear, so its light is deepened first.
        val main = ColorUtils.calculateLuminance(t.main).let { if (it > .28) ColorUtils.blendARGB(t.main, android.graphics.Color.BLACK, ((it - .28) * 1.1).toFloat().coerceAtMost(.6f)) else t.main }
        pool(34f, 30f, maxOf(w * .72f, h * .9f), main, .60f); pool(w.toFloat(), h.toFloat(), w * .55f, t.other, .34f); return b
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
        canvas.drawRoundRect(0f, 0f, edge.toFloat(), edge.toFloat(), edge * .26f, edge * .26f, paint)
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
