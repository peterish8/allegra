package com.peterish8.luvlyrics.booth

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.geometry.Offset
import androidx.work.Configuration
import androidx.work.WorkManager
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.play.PlayService
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Opens the real app on this computer, without an emulator, and takes pictures of it: every page, or every frame of a movement.
 * It runs only when BOOTH holds steps, see tools/booth.sh. It shows how things look and move, never how fast they are.
 */
@RunWith(RobolectricTestRunner::class) @org.robolectric.annotation.Config(sdk = [35]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class Booth {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val out = File(System.getenv("BOOTH_OUT") ?: "build/booth").apply { mkdirs() }
    private val app get() = rule.activity.application as App

    init { System.getenv("BOOTH_PHONE")?.let { RuntimeEnvironment.setQualifiers(it) } ?: RuntimeEnvironment.setQualifiers("w411dp-h914dp-normal-long-notround-any-420dpi-keyshidden-nonav") ; System.getenv("BOOTH_TEXT")?.let { RuntimeEnvironment.setFontScale(it.toFloat()) }
        if (System.getenv("BOOTH") != null) sound() }
    /** The app's own player service, handed out when the app asks for it. */
    private fun sound() { val context = RuntimeEnvironment.getApplication(); runCatching { WorkManager.initialize(context, Configuration.Builder().build()) }
        val net = context.getSystemService(ConnectivityManager::class.java); val can = ShadowNetworkCapabilities.newInstance(); shadowOf(can).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET); shadowOf(net).setNetworkCapabilities(net.activeNetwork, can)
        val name = ComponentName(context, PlayService::class.java); val service = Robolectric.buildService(PlayService::class.java).create().get()
        shadowOf(context).setComponentNameAndServiceForBindService(name, service.onBind(Intent("androidx.media3.session.MediaSessionService"))) }
    @Before fun open() { assumeTrue("BOOTH is not set", System.getenv("BOOTH") != null) }

    /** Lets [ms] of the app's own time pass, frame by frame, while real work (network, files) gets real time to finish. */
    private fun pass(ms: Long, each: ((Int) -> Unit)? = null) { var at = 0L; var i = 0; while (at < ms) { rule.mainClock.advanceTimeByFrame(); at += 16; if (each != null) each(i++) else if (at % 32 == 0L) Thread.sleep(12); shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS) } }

    @Test fun walk() {
        rule.mainClock.autoAdvance = false; pass(2_500)
        var missed = 0
        for (step in System.getenv("BOOTH")!!.split(";").map { it.trim() }.filter { it.isNotEmpty() }) {
            val k = step.substringBefore(':'); val v = step.substringAfter(':', "")
            try { if (!act(k, v)) { missed++; println("NOT FOUND $v") } } catch (e: Throwable) { missed++; println("STEP FAILED $step: ${e.javaClass.simpleName} ${e.message?.lineSequence()?.firstOrNull()}") }
        }
        println("booth: $missed missed"); check(missed == 0) { "$missed steps missed" }
    }

    private fun act(k: String, v: String): Boolean {
        when (k) {
            "tap", "hold" -> { val at = find(v) ?: return false; root().performTouchInput { down(at) }; pass(if (k == "tap") 48 else 700); root().performTouchInput { up() }; pass(900) }
            "xy" -> { val (x, y) = v.split(",").map { it.toFloat() }; root().performTouchInput { down(Offset(x, y)) }; pass(48); root().performTouchInput { up() }; pass(900) }
            // swipe:x1,y1,x2,y2,ms   the last frame can be kept with "film" around it
            "swipe" -> { drag(v) { }; pass(900) }
            "text" -> { rule.onNode(hasSetTextAction()).performTextInput(v); pass(1_200) }
            "clear" -> { rule.onNode(hasSetTextAction()).performTextClearance(); pass(600) }
            "back" -> { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; pass(900) }
            "wait" -> pass((v.toFloat() * 1000).toLong())
            "rot" -> { RuntimeEnvironment.setQualifiers(if (v == "1") "+land" else "+port"); pass(900) }
            "shot" -> shot(v)
            // film:name|frames|every|tap:Calm   keeps every n-th frame of what the step sets off
            "film" -> { val (name, frames, every, then) = v.split("|", limit = 4); film(name, frames.toInt(), every.toInt(), then) }
            "scale" -> rule.runOnUiThread { app.settings.scale(v.toFloat()) }
            "list" -> println(nodes().mapNotNull { said(it) }.distinct())
            "app" -> { rule.runOnUiThread { Tricks.run(app, v) }; pass(1_200) }
            else -> error("unknown step $k")
        }
        return true
    }
    private fun drag(v: String, each: (Int) -> Unit) { val n = v.split(",").map { it.toFloat() }; val frames = ((n.getOrNull(4) ?: 220f) / 16).toInt().coerceAtLeast(2); root().performTouchInput { down(Offset(n[0], n[1])) }
        for (i in 1..frames) { val p = i / frames.toFloat(); root().performTouchInput { moveTo(Offset(n[0] + (n[2] - n[0]) * p, n[1] + (n[3] - n[1]) * p), 16) }; pass(16); each(i) }; root().performTouchInput { up() } }
    private fun film(name: String, frames: Int, every: Int, then: String) { val dir = File(out, name).apply { deleteRecursively(); mkdirs() }; var n = 0; fun keep(i: Int) { if (i % every == 0) save(File(dir, "%03d.png".format(n++)), .5f) }
        val k = then.substringBefore(':'); val v = then.substringAfter(':', "")
        when (k) { "tap" -> { val at = find(v) ?: error("not found $v"); root().performTouchInput { down(at) }; pass(48); root().performTouchInput { up() } }; "xy" -> { val (x, y) = v.split(",").map { it.toFloat() }; root().performTouchInput { down(Offset(x, y)) }; pass(48); root().performTouchInput { up() } }; "back" -> rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; "swipe" -> drag(v, ::keep); "app" -> rule.runOnUiThread { Tricks.run(app, v) }; else -> { } }
        pass(frames * 16L, ::keep) }

    private fun root(): SemanticsNodeInteraction = rule.onAllNodes(androidx.compose.ui.test.isRoot()).let { all -> all[all.fetchSemanticsNodes().lastIndex] }
    private fun nodes(): List<SemanticsNode> { val all = ArrayList<SemanticsNode>(); fun walk(n: SemanticsNode) { all += n; n.children.forEach(::walk) }; rule.onAllNodes(androidx.compose.ui.test.isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEach(::walk); return all }
    private fun said(n: SemanticsNode): String? = n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: n.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: n.config.getOrNull(SemanticsProperties.EditableText)?.text ?: n.config.getOrNull(SemanticsActions.OnClick)?.label
    /** The middle of what is called [name]. 'Play#1' is the second one, 'Calm~Drive' the first of these that is there. */
    private fun find(name: String): Offset? { val size = root().fetchSemanticsNode().size.toSize()
        for (one in name.split("~")) { val t = one.substringBefore('#'); val i = one.substringAfter('#', "0").toInt()
            val all = nodes().filter { it.boundsInRoot.run { width > 0 && height > 0 && center.y in 0f..size.height && center.x in 0f..size.width } }; val hit = all.filter { said(it) == t }.ifEmpty { all.filter { said(it)?.contains(t, true) == true } }
            hit.distinctBy { it.boundsInRoot }.getOrNull(i)?.let { return it.boundsInRoot.center } }
        return null }

    private fun shot(name: String) = save(File(out, "$name.png"), 1f)
    private fun save(to: File, scale: Float) { val w = rule.activity.window; val v = w.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); val done = CountDownLatch(1)
        PixelCopy.request(w, b, { done.countDown() }, Handler(Looper.getMainLooper())); shadowOf(Looper.getMainLooper()).idle(); done.await(5, TimeUnit.SECONDS)
        val small = if (scale == 1f) b else Bitmap.createScaledBitmap(b, (b.width * scale).toInt(), (b.height * scale).toInt(), true); to.outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 90, it) } }
}
