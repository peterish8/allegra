package com.peterish8.luvlyrics.ui

import android.content.ComponentName
import android.content.Intent
import android.os.Looper
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsOwner
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.work.Configuration
import androidx.work.WorkManager
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.Clock
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.core.Rescue
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.play.PlayService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/** One broken page: the real app, a page that throws, and the same player going on behind a fresh screen. */
@RunWith(RobolectricTestRunner::class) @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE) @Config(sdk = [34], qualifiers = "w411dp-h914dp-xhdpi")
class TroubleTest {
    init { com.peterish8.luvlyrics.booth.nativeFirst() }
    private lateinit var sound: org.robolectric.android.controller.ServiceController<PlayService>
    private val before = Thread.getDefaultUncaughtExceptionHandler()
    /** Nothing is measured here until it is drawn somewhere. */
    private val paper = android.graphics.Canvas(android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888))
    private lateinit var c: org.robolectric.android.controller.ActivityController<MainActivity>
    private val app get() = RuntimeEnvironment.getApplication() as App
    private val song = Song("saavn:one", "Twice", "Nobody", duration = 200)
    /** The same song twice under one key is what a wrong answer from a server looks like, and a list cannot be drawn from it. */
    private val broken = Place(Kind.Mix, "", "Broken", listOf(song, song))

    @Before fun prepare() {
        Clock.wake()
        runCatching { WorkManager.initialize(app, Configuration.Builder().build()) }; app.settings.checkUpdates(false)
        sound = Robolectric.buildService(PlayService::class.java).create(); val service = sound.get()
        shadowOf(app).setComponentNameAndServiceForBindService(ComponentName(app, PlayService::class.java), service.onBind(Intent("androidx.media3.session.MediaSessionService")))
        app.nav.open(Tab.Library)
    }
    @After fun restore() { sound.destroy(); Rescue.stay = null; Thread.setDefaultUncaughtExceptionHandler(before) }

    /** Lets time pass. What leaves the phone's loop is handed over as Android would, and the loop goes on. */
    private fun pass(ms: Long) { var t = 0L
        while (t < ms) { t += 16; try { shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS); if (!c.get().isDestroyed) c.get().window.decorView.draw(paper) } catch (e: Throwable) { if (!Rescue.held(app, e)) throw e } } }
    private fun owner(a: MainActivity): SemanticsOwner { fun find(v: android.view.View): Any? = if (v.javaClass.name.endsWith("AndroidComposeView")) v else (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
        val view = find(a.window.decorView)!!; return view.javaClass.getMethod("getSemanticsOwner").invoke(view) as SemanticsOwner }
    private fun nodes(a: MainActivity): List<SemanticsNode> { val all = ArrayList<SemanticsNode>(); fun walk(n: SemanticsNode) { all += n; n.children.forEach(::walk) }; walk(owner(a).unmergedRootSemanticsNode); return all }
    private fun says(a: MainActivity, text: String) = nodes(a).any { n -> n.config.getOrNull(SemanticsProperties.Text)?.any { text in it.text } == true }
    private fun press(a: MainActivity, name: String) { nodes(a).mapNotNull { it.config.getOrNull(SemanticsActions.OnClick) }.first { it.label == name }.action!!.invoke() }

    @Test fun `a page that breaks is replaced by a way on, and the player is the same one`() {
        c = Robolectric.buildActivity(MainActivity::class.java).setup(); pass(600)
        val player = app.player; val first = c.get(); player.preview(song, 12f)
        app.nav.push(broken); pass(1_200)
        val now = c.get()
        assertNotSame("a fresh screen", first, now); assertSame(player, app.player); assertEquals("Twice", app.player.song?.name)
        assertEquals("Library/Mix:=Broken", app.trouble.page); assertTrue(says(now, "This page tripped"))
        assertTrue("the details are kept", Rescue.details(app)!!.contains("IllegalArgumentException")); assertFalse("and it does not count as a crash", Rescue.trapped(app))
        // Still broken: asked again, it says so again, however often.
        repeat(4) { press(c.get(), "Try again"); pass(1_200); assertTrue(says(c.get(), "This page tripped")) }
        // Another place works, and the page is tried afresh from there.
        press(c.get(), "Go back"); pass(900)
        assertNull(app.trouble.page); assertNull(app.nav.top); assertFalse(says(c.get(), "This page tripped"))
        app.nav.push(Place(Kind.Mix, "", "Broken", listOf(song))); pass(900)
        assertTrue(says(c.get(), "Twice")); assertFalse(says(c.get(), "This page tripped"))
    }

    @Test fun `what lies on top is closed first, then the page, then it is a crash`() {
        val nav = Nav(); var at = 0L; val said = ArrayList<String>(); val t = Trouble { at }
        nav.push(Place(Kind.About)); nav.show(Sheet.Sleep)
        assertTrue(t.met(nav, said::add)); assertNull(nav.sheet); assertNull(t.page)
        nav.deck(Deck.Player); assertTrue(t.met(nav, said::add)); assertEquals(Deck.Closed, nav.deck); assertNull(t.page)
        assertTrue(t.met(nav, said::add)); assertEquals("Stream/About:", t.page); assertEquals(2, said.size)
        assertFalse("a fourth in ten seconds helps nobody", t.met(nav, said::add))
        at += 20_000; assertTrue(t.met(nav, said::add))
    }

    @Test fun `trouble outside the screen is left to Android`() {
        Rescue.stay = { true }
        assertFalse(Rescue.held(app, IllegalStateException("from the player"))); assertFalse(Rescue.held(app, OutOfMemoryError()))
        assertNotNull(Rescue.stay)
    }
}
