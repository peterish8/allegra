package com.peterish8.luvlyrics.widget

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.work.Configuration
import androidx.work.WorkManager
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.R
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.json
import com.peterish8.luvlyrics.play.PlayService
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.android.controller.ServiceController
import java.util.concurrent.TimeUnit

/** The widget while the app is closed: what its buttons do, what it says, and that every size can really be shown by a launcher. */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(sdk = [34])
class SongWidgetTest {
    init { com.peterish8.luvlyrics.booth.nativeFirst() }
    private val app get() = RuntimeEnvironment.getApplication() as App
    private lateinit var sound: ServiceController<PlayService>
    private val songs = listOf(Song("saavn:a1", "First", "One", duration = 100), Song("saavn:a2", "மழை வரும் நேரம் ஒரு நீண்ட தலைப்பு", "கவின் அருள்", duration = 90))

    @Before fun closed() {
        runCatching { WorkManager.initialize(app, Configuration.Builder().build()) }; app.settings.checkUpdates(false); app.settings.autoplay(false)
        sound = Robolectric.buildService(PlayService::class.java).create()
        shadowOf(app).setComponentNameAndServiceForBindService(ComponentName(app, PlayService::class.java), sound.get().onBind(Intent("androidx.media3.session.MediaSessionService")))
        app.files.write("queue.json", JSONObject().put("v", 1).put("owner", "").put("items", JSONArray().also { a -> songs.forEachIndexed { i, s -> a.put(s.json().put("id", "q$i")) } }).put("index", 0).put("second", 12.0).put("from", "Yesterday").toString())
    }
    @After fun over() { sound.destroy() }

    private fun pass(ms: Long) { var t = 0L; while (t < ms) { t += 50; shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS); Thread.sleep(5) } }
    /** What a launcher would show at [w] by [h] dp. A layout with a view that widgets may not use fails here, as it would there. */
    private fun show(w: Int, h: Int): View { var v: View? = null; app.scope.launch { v = WidgetSync.sample(app, w, h).apply(app, FrameLayout(app)) }; repeat(100) { if (v == null) pass(50) }; val d = app.resources.displayMetrics.density
        return v!!.also { it.measure(View.MeasureSpec.makeMeasureSpec((w * d).toInt(), View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec((h * d).toInt(), View.MeasureSpec.EXACTLY)); it.layout(0, 0, it.measuredWidth, it.measuredHeight) } }
    /** What the widget showed when the app closed. */
    private fun left(s: Song, playing: Boolean = false) { app.getSharedPreferences("widget", Context.MODE_PRIVATE).edit().putString("shown", JSONObject().put("ref", s.ref).put("title", s.name).put("artist", s.by).put("playing", playing).put("liked", true)
        .put("pins", JSONArray("""[{"id":"p1","name":"மழை நேரம்","songs":3},{"id":"p2","name":"a playlist with quite a long name","songs":2},{"id":"p3","name":"empty","songs":0}]""")).toString()).commit() }
    private fun all(v: View): List<View> = listOf(v) + ((v as? ViewGroup)?.let { g -> (0 until g.childCount).flatMap { all(g.getChildAt(it)) } }.orEmpty())
    private fun shownTo(v: View): Boolean { var x: View? = v; while (x != null) { if (x.visibility != View.VISIBLE) return false; x = x.parent as? View }; return true }

    @Test fun `play on the widget starts the queue that was left, with the app closed`() {
        left(songs[0]); val v = show(280, 120); assertFalse("nothing of the app is running yet", app.started)
        assertTrue(v.findViewById<View>(R.id.widget_play).performClick()); var waited = 0; while (!app.player.playing && waited++ < 100) pass(100)
        assertEquals(songs.map { it.name }, app.player.queue.map { it.song.name }); assertTrue(app.player.playing); assertEquals("Yesterday", app.player.from)
        assertEquals("the page the app opens on later is not moved by it", false, app.nav.moved)
        var says: CharSequence? = null; waited = 0; while (says != "Pause" && app.player.playing && waited++ < 30) says = show(280, 120).findViewById<View>(R.id.widget_play).contentDescription; assertEquals(if (app.player.playing) "Pause" else says, says)
        v.findViewById<View>(R.id.widget_next).performClick(); waited = 0; while (app.player.say == null && waited++ < 60) pass(100); assertEquals("no network here, and the next song is not on the phone", "Nothing else is downloaded", app.player.say)
    }
    @Test fun `buttons are quiet when there is nothing to play`() {
        app.files.drop("queue.json"); for (a in listOf(SongWidget.PLAY, SongWidget.NEXT, SongWidget.BACK)) { app.sendBroadcast(Intent(app, SongWidget::class.java).setAction(a)); pass(1_000) }
        assertNull(app.player.song); assertFalse(app.player.playing)
        val v = show(280, 120); assertEquals("Nothing playing. Open LuvLyrics", v.contentDescription); assertFalse(shownTo(v.findViewById(R.id.widget_play)))
    }
    /** A tap on a widget may start the player from the background only as a broadcast or start of this app's own, sent by the launcher's tap itself. */
    @Test fun `every button is this app's own broadcast, and the card opens the app`() {
        left(songs[0]); val before = shadowOf(app).broadcastIntents.size; val v = show(330, 250); val tapped = listOf(R.id.widget_play, R.id.widget_next, R.id.widget_back, R.id.widget_like, R.id.widget_pin_0, R.id.widget_pin_1)
        tapped.forEach { assertTrue(v.findViewById<View>(it).performClick()) }
        val sent = shadowOf(app).broadcastIntents.drop(before).filter { it.action.orEmpty().contains(".widget.") }; assertEquals(tapped.size, sent.size); assertTrue(sent.all { it.component == ComponentName(app, SongWidget::class.java) })
        assertEquals("p2", sent.last().data?.lastPathSegment)
        v.performClick(); assertEquals(MainActivity.OPEN_PLAYER, shadowOf(app).nextStartedActivity.action)
        assertTrue("a playlist without songs opens the app", v.findViewById<View>(R.id.widget_pin_2).performClick()); assertEquals(MainActivity::class.java.name, shadowOf(app).nextStartedActivity.component?.className)
    }
    @Test fun `nothing is cut in any size, in Tamil and with the largest text`() {
        left(songs[1], true)
        for (text in listOf(1f, 2f)) { RuntimeEnvironment.setFontScale(text)
            for ((w, h) in listOf(110 to 50, 160 to 50, 220 to 50, 110 to 156, 150 to 160, 200 to 170, 220 to 115, 330 to 190, 330 to 250)) { val v = show(w, h)
                for (x in all(v)) { if (!shownTo(x) || x.width == 0) continue; val at = android.graphics.Rect(0, 0, x.width, x.height); (v as ViewGroup).offsetDescendantRectToMyCoords(x, at)
                    assertTrue("$w x $h at $text: ${x.javaClass.simpleName} ${(x as? TextView)?.text} $at leaves ${v.width} x ${v.height}", at.left >= 0 && at.top >= 0 && at.right <= v.width && at.bottom <= v.height)
                    if (x is TextView) assertTrue("$w x $h at $text: ${x.text} is ${x.layout.height} high in ${x.height}", x.layout.height <= x.height + 1)
                    if (x.isClickable) assertFalse("$w x $h: a button without a name", x.contentDescription.isNullOrEmpty()) } } }
    }

    @Test fun `the icon and the widgets of the app before this one stay where they were`() {
        val open = app.packageManager.getLaunchIntentForPackage(app.packageName)!!; assertEquals("com.lyricflow.app.MainActivity", open.component!!.className)
        assertEquals(MainActivity::class.java.name, app.packageManager.getActivityInfo(open.component!!, 0).targetActivity)
        left(songs[0]); val manager = shadowOf(android.appwidget.AppWidgetManager.getInstance(app))
        for (kind in listOf(com.lyricflow.app.widget.NowPlaying::class.java, com.lyricflow.app.widget.Playlist::class.java)) {
            val id = manager.createWidget(kind, R.layout.widget_strip); pass(400)
            assertEquals("First", manager.getViewFor(id).findViewById<android.widget.TextView>(R.id.widget_title).text.toString())
        }
    }
}
