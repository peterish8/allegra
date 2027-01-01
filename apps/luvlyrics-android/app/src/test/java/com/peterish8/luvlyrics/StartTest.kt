package com.peterish8.luvlyrics

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.work.WorkManager
import com.peterish8.luvlyrics.core.Rescue
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.play.PlayService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit

/** What opening the app costs before the first picture is on the glass. */
@RunWith(RobolectricTestRunner::class) @Config(sdk = [34]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class StartTest {
    init { com.peterish8.luvlyrics.booth.nativeFirst() }
    private val app get() = RuntimeEnvironment.getApplication() as App
    private fun made() = App::class.java.declaredFields.filter { it.name.endsWith("\$delegate") }.filter { it.isAccessible = true; (it.get(app) as? Lazy<*>)?.isInitialized() == true }.map { it.name.removeSuffix("\$delegate") }.toSet()

    private lateinit var sound: ServiceController<PlayService>
    @Before fun prepare() {
        Clock.wake()
        // Another test of the same process may have woken it: it is one for the whole process, not one for each test's app.
        for (one in listOf("sDelegatedInstance", "sDefaultInstance")) Class.forName("androidx.work.impl.WorkManagerImpl").getDeclaredField(one).apply { isAccessible = true }.set(null, null)
        app.settings.checkUpdates(false); sound = Robolectric.buildService(PlayService::class.java).create()
        shadowOf(app).setComponentNameAndServiceForBindService(ComponentName(app, PlayService::class.java), sound.get().onBind(Intent("androidx.media3.session.MediaSessionService")))
    }
    @After fun close() { sound.destroy(); Rescue.stay = null }

    @Test fun `the first picture needs no player's service, no room, no widget and no WorkManager`() {
        val c = Robolectric.buildActivity(MainActivity::class.java).create(); var at: Set<String>? = null; var jobs = false
        // Said by the room itself, once it has been drawn, and just before the rest of the app starts.
        c.get().fullyDrawnReporter.addOnReportDrawnListener { jobs = WorkManager.isInitialized(); at = made(); assertFalse(app.started) }
        c.start().postCreate(null).resume().visible()
        val paper = Canvas(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)); var left = 60
        while (at == null && left-- > 0) { shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS); c.get().window.decorView.draw(paper) }
        // Nothing else has a reason to exist yet. A new name here is a part the first screen has started to pay for.
        val asked = setOf("files", "snapshots", "settings", "account", "api", "db", "library", "player", "taste", "discover", "cups", "http")
        assertEquals("made before the first picture without a need", emptySet<String>(), at!! - asked)
        assertFalse("WorkManager waits for a job", jobs)

        // The queue the old app left is taken up once this app knows that it has none of its own: paused, at its second.
        fun pass() = repeat(40) { shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS); c.get().window.decorView.draw(paper) }
        val songs = listOf(Song("saavn:a", "First", "One", duration = 200), Song("saavn:b", "Second", "Two", duration = 200))
        app.player.adopt(songs, 1, 42f); pass()
        assertEquals(songs, app.player.queue.map { it.song }); assertEquals("Second", app.player.song?.name); assertEquals(42f, app.player.ownPosition(), .5f); assertFalse(app.player.playing)
        app.player.adopt(listOf(songs[0]), 0, 0f); pass(); assertEquals("a queue that is here stays", 2, app.player.queue.size)
    }
}
