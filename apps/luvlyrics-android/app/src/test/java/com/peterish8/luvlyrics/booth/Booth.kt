package com.peterish8.luvlyrics.booth

import android.graphics.Bitmap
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
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.geometry.Offset
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.MainActivity
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Opens the real app on this computer, without an emulator, and takes pictures of it: every page, or every frame of a movement.
 * It runs only when BOOTH holds steps, see tools/booth.sh. It shows how things look and move, never how fast they are.
 */
@RunWith(RobolectricTestRunner::class) @org.robolectric.annotation.Config(sdk = [35]) @GraphicsMode(GraphicsMode.Mode.NATIVE)
class Booth {
    init { nativeFirst() }
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val out = File(System.getenv("BOOTH_OUT") ?: "build/booth").apply { mkdirs() }
    private val app get() = rule.activity.application as App

    init { System.getenv("BOOTH_PHONE")?.let { RuntimeEnvironment.setQualifiers(it) } ?: RuntimeEnvironment.setQualifiers("w411dp-h914dp-normal-long-notround-any-420dpi-keyshidden-nonav") ; System.getenv("BOOTH_TEXT")?.let { RuntimeEnvironment.setFontScale(it.toFloat()) }
        if (System.getenv("BOOTH") != null) sound() }
    /** A reel keeps every 60th of a second of a whole walk, for a smooth film: tools/reel.sh. A picture is 5 MB, so few may wait to be written. */
    private val reel = System.getenv("BOOTH_REEL")?.let { File(it).apply { mkdirs() } }; private var shots = -1; private val every = System.getenv("BOOTH_EVERY")?.toInt() ?: 1; private var rest = 900L; private val pens = java.util.concurrent.ThreadPoolExecutor(2, 2, 1, TimeUnit.MINUTES, java.util.concurrent.ArrayBlockingQueue(4), java.util.concurrent.ThreadPoolExecutor.CallerRunsPolicy())
     private val fingers = org.json.JSONArray(); private var finger: org.json.JSONArray? = null
    private val sec get() = shots / 60.0; private val unit get() = root().fetchSemanticsNode().size.run { minOf(width, height) } / 1080f
    private fun land(x: Float, y: Float) { if (shots >= 0) { finger = org.json.JSONArray(); fingers.put(org.json.JSONArray().put(sec).put(finger)); trace(x, y) } }
    private fun trace(x: Float, y: Float) { finger?.let { f -> f.put(org.json.JSONArray().put(x.toDouble()).put(y.toDouble()).put(((sec - fingers.getJSONArray(fingers.length() - 1).getDouble(0)) * 1000).toInt())) } }
    @Before fun open() { assumeTrue("BOOTH is not set", System.getenv("BOOTH") != null) }

    /** Lets [ms] of the app's own time pass, frame by frame, while real work (network, files) gets real time to finish. */
    private fun pass(ms: Long, each: ((Int) -> Unit)? = null) { var at = 0L; var i = 0; while (at < ms) { rule.mainClock.advanceTimeByFrame(); at += 16; if (shots >= 0) { if (shots % every == 0) snap() else shots++ }; if (each != null) each(i++) else if (at % 32 == 0L) Thread.sleep(12); shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS) } }

    private var tall = 0 to 0
    /** A phone on its side is laid into the upright picture of the film, or it would be squeezed into it. */
    private fun upright(b: Bitmap): Bitmap { if (tall.first == 0) tall = b.width to b.height; if (b.width == tall.first && b.height == tall.second) return b; val out = Bitmap.createBitmap(tall.first, tall.second, Bitmap.Config.ARGB_8888); val h = b.height * tall.first / b.width
        android.graphics.Canvas(out).apply { drawColor(android.graphics.Color.BLACK); drawBitmap(b, null, android.graphics.Rect(0, (tall.second - h) / 2, tall.first, (tall.second + h) / 2), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)) }; b.recycle(); return out }
    /** The drawing memory of pictures is let go only when Java tidies up, which it would rarely do by itself. */
    private fun snap() { if (shots % 120 == 0) System.gc(); val b = upright(picture()); val to = File(reel, "%06d.jpg".format(shots / every)).also { shots++ }
        pens.execute { to.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 92, it) }; b.recycle() } }
    /** The steps of tools/emulator/walks.py, one a line: "what|seconds to keep after it|caption". Everything before "film" is not kept. */
    private fun round(v: String, each: (Int) -> Unit) { val n = v.split(",").map { it.toFloat() }; val frames = (n[5] / 16).toInt().coerceAtLeast(2); fun at(p: Float): Offset { val a = Math.toRadians((n[3] + (n[4] - n[3]) * p).toDouble()); return Offset(n[0] + n[2] * kotlin.math.cos(a).toFloat(), n[1] + n[2] * kotlin.math.sin(a).toFloat()) }
        root().performTouchInput { down(at(0f)) }; for (i in 1..frames) { root().performTouchInput { moveTo(at(i / frames.toFloat()), 16) }; pass(16); each(i) }; root().performTouchInput { up() } }
    private fun film(lines: List<String>): Int { var missed = 0; val marks = org.json.JSONArray(); rest = 0
        val from = lines.indexOf("film"); lines.forEachIndexed { i, line -> if (i == from) { shots = 0; return@forEachIndexed }; val (what, keep, words) = (line.split("|") + listOf("", "")).take(3); val at = sec
            val ok = try { act(what.substringBefore(':'), what.substringAfter(':', "")) } catch (e: Throwable) { println("STEP FAILED $what: ${e.message?.lineSequence()?.firstOrNull()}"); false }
            if (!ok) { missed++; println("NOT FOUND $what") } else { pass(((keep.toFloatOrNull() ?: if (i < from) .5f else 1.2f) * 1000).toLong()); if (i > from) marks.put(org.json.JSONArray().put(at).put(sec).put(words)) } }
        pens.shutdown(); pens.awaitTermination(60, TimeUnit.SECONDS); File(reel, "reel.json").writeText(org.json.JSONObject().put("width", root().fetchSemanticsNode().size.width).put("marks", marks).put("touches", fingers).toString()); return missed }

    @Test fun walk() {
        rule.mainClock.autoAdvance = false; pass(2_500)
        if (reel != null) { val missed = film(File(System.getenv("BOOTH")!!).readLines().filter { it.isNotBlank() }); println("booth: $missed missed, $shots pictures"); return }
        var missed = 0
        for (step in System.getenv("BOOTH")!!.split(";").map { it.trim() }.filter { it.isNotEmpty() }) {
            val k = step.substringBefore(':'); val v = step.substringAfter(':', "")
            try { if (!act(k, v)) { missed++; println("NOT FOUND $v") } } catch (e: Throwable) { missed++; println("STEP FAILED $step: ${e.javaClass.simpleName} ${e.message?.lineSequence()?.firstOrNull()}") }
        }
        println("booth: $missed missed"); check(missed == 0) { "$missed steps missed" }
    }

    private fun act(k: String, v: String): Boolean {
        when (k) {
            "tap", "hold" -> { val at = find(v) ?: return false; press(at, if (k == "tap") 48 else 700) }
            "maybe" -> find(v)?.let { press(it, 48) }
            // to:name scrolls until it stands well above the menu
            "to" -> { val h = root().fetchSemanticsNode().size.height; var was: Offset? = null; for (i in 0..26) { val at = find(v); if (at != null && (at.y < h * .74f && at.y > h * .1f || at == was)) return true; was = at; val by = if (at != null) 260 else 900; drag("540,1500,540,${1500 - by},260") { }; pass(rest + 300) }; return false }
            "end" -> repeat(v.toIntOrNull() ?: 6) { drag("540,1500,540,500,90") { }; pass(300) }
            "drag" -> { val (name, by) = v.split(">"); val at = find(name) ?: return false; val (x, y, ms) = by.split(",").map { it.toFloat() }; val u = unit; drag("${at.x / u},${at.y / u},${at.x / u + x},${at.y / u + y},$ms") { }; pass(rest) }
            // turn:degrees round the click wheel, or turn:x,y,radius,from,to,ms for any other circle, 0 at the right
            "turn" -> if (',' in v) { round(v) { }; pass(rest) } else { val to = v.toInt(); val u = unit; val step = if (to > 0) 6 else -6; fun at(a: Int) = Offset(540 * u + 235 * u * kotlin.math.cos(Math.toRadians(a - 60.0)).toFloat(), 1937 * u + 235 * u * kotlin.math.sin(Math.toRadians(a - 60.0)).toFloat())
                land(at(0).x, at(0).y); root().performTouchInput { down(at(0)) }; for (a in 0..to step step) { root().performTouchInput { moveTo(at(a), 16) }; trace(at(a).x, at(a).y); pass(32) }; root().performTouchInput { up() }; pass(rest) }
            "del" -> { rule.onNode(hasSetTextAction()).performSemanticsAction(SemanticsActions.SetText) { it(androidx.compose.ui.text.AnnotatedString(typed().dropLast(v.toInt()))) }; pass(rest) }
            "look", "open", "kill", "home", "crash", "say" -> { }
            "still" -> { rule.runOnUiThread { app.settings.lessMotion(v == "1") }; pass(rest) }
            // Set for the whole reel by tools/reel.sh, before the app starts.
            "big", "size" -> { }
            "xy" -> { val (x, y) = v.split(",").map { it.toFloat() * unit }; press(Offset(x, y), 48) }
            // swipe:x1,y1,x2,y2,ms,hold   hold is how long the finger rests first   the last frame can be kept with "film" around it
            "swipe" -> { drag(v) { }; pass(rest) }
            "text" -> if (reel == null) { rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput(v); pass(1_200) } else for (c in v) { rule.onAllNodes(hasSetTextAction()).onFirst().performTextInput("$c"); pass(150) }
            "clear" -> { rule.onNode(hasSetTextAction()).performTextClearance(); pass(600) }
            "back" -> { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; pass(rest) }
            "link" -> { rule.runOnUiThread { app.share.open(v) }; pass(rest) }
            "wait" -> pass((v.toFloat() * 1000).toLong())
            "rot" -> { RuntimeEnvironment.setQualifiers(if (v == "1") "+land" else "+port"); pass(900) }
            "shot" -> if (reel == null) shot(v) else save(File(reel, "$v.png"), 1f)
            // film:name|frames|every|tap:Calm   keeps every n-th frame of what the step sets off
            "film" -> { val (name, frames, every, then) = v.split("|", limit = 4); film(name, frames.toInt(), every.toInt(), then) }
            "scale" -> rule.runOnUiThread { app.settings.scale(v.toFloat()) }
            // contrast: says which words cannot be read well enough on what is behind them
            "contrast" -> { val b = picture(); for (n in nodes()) { val t = ArrayList<androidx.compose.ui.text.TextLayoutResult>(); n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(t); val laid = t.firstOrNull() ?: continue; if (n.boundsInRoot.height < n.size.height - 2 || n.boundsInRoot.width < 8) continue
                val k = Contrast.behind(b, n.boundsInRoot, laid) ?: continue; if (k < Contrast.needed(laid)) println("CONTRAST $v “${laid.layoutInput.text.text.take(40)}” has %.1f, needs %.1f".format(k, Contrast.needed(laid))) } }
            "list" -> println(nodes().mapNotNull { said(it) }.distinct())
            "app" -> { rule.runOnUiThread { Tricks.run(app, v) }; pass(1_200) }
            else -> error("unknown step $k")
        }
        return true
    }
    private fun press(at: Offset, ms: Long) { land(at.x, at.y); root().performTouchInput { down(at) }; pass(ms); trace(at.x, at.y); root().performTouchInput { up() }; pass(rest) }
    private fun typed(): String = rule.onNode(hasSetTextAction()).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()
    private fun drag(v: String, each: (Int) -> Unit) { val u = unit; val n = v.split(",").mapIndexed { i, t -> if (i < 4) t.toFloat() * u else t.toFloat() }; land(n[0], n[1]); val frames = ((n.getOrNull(4) ?: 220f) / 16).toInt().coerceAtLeast(2); root().performTouchInput { down(Offset(n[0], n[1])) }; n.getOrNull(5)?.let { pass(it.toLong()) }
        for (i in 1..frames) { val p = i / frames.toFloat(); root().performTouchInput { moveTo(Offset(n[0] + (n[2] - n[0]) * p, n[1] + (n[3] - n[1]) * p), 16) }; trace(n[0] + (n[2] - n[0]) * p, n[1] + (n[3] - n[1]) * p); pass(16); each(i) }; root().performTouchInput { up() } }
    private fun film(name: String, frames: Int, every: Int, then: String) { val dir = File(out, name).apply { deleteRecursively(); mkdirs() }; var n = 0; fun keep(i: Int) { if (i % every == 0) save(File(dir, "%03d.png".format(n++)), .5f) }
        val k = then.substringBefore(':'); val v = then.substringAfter(':', "")
        when (k) { "tap" -> { val at = find(v) ?: error("not found $v"); root().performTouchInput { down(at) }; pass(48); root().performTouchInput { up() } }; "xy" -> { val (x, y) = v.split(",").map { it.toFloat() }; root().performTouchInput { down(Offset(x, y)) }; pass(48); root().performTouchInput { up() } }; "back" -> rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; "swipe" -> drag(v, ::keep); "turn" -> round(v, ::keep); "app" -> rule.runOnUiThread { Tricks.run(app, v) }; else -> { } }
        pass(frames * 16L, ::keep) }

    private fun root(): SemanticsNodeInteraction = rule.onAllNodes(androidx.compose.ui.test.isRoot()).let { all -> all[all.fetchSemanticsNodes().lastIndex] }
    private fun nodes(): List<SemanticsNode> { val all = ArrayList<SemanticsNode>(); fun walk(n: SemanticsNode) { if (!n.layoutInfo.isPlaced) return; all += n; if (!n.config.isClearingSemantics) n.children.forEach(::walk) }; rule.onAllNodes(androidx.compose.ui.test.isRoot(), useUnmergedTree = true).fetchSemanticsNodes().forEach(::walk); return all }
    private fun said(n: SemanticsNode): String? = n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString() ?: n.config.getOrNull(SemanticsProperties.Text)?.joinToString() ?: n.config.getOrNull(SemanticsProperties.EditableText)?.text ?: n.config.getOrNull(SemanticsActions.OnClick)?.label
    /** The middle of what is called [name]. 'Play#1' is the second one, 'Calm~Drive' the first of these that is there. */
    private fun find(name: String): Offset? { val size = root().fetchSemanticsNode().size.toSize()
        for (one in name.split("~")) { val exact = one.startsWith("^"); val t = one.substringBefore('#').removePrefix("^"); val i = one.substringAfter('#', "0").toInt()
            val all = nodes().filter { it.boundsInRoot.run { width > 0 && height > 0 && center.y in 0f..size.height && center.x in 0f..size.width } }; val hit = all.filter { said(it) == t }.ifEmpty { if (exact) emptyList() else all.filter { said(it)?.contains(t, true) == true } }
            hit.distinctBy { it.boundsInRoot }.getOrNull(i)?.let { return it.boundsInRoot.center } }
        return null }

    /** Pictures fade in from the first time they are really drawn, and here that is only when one is taken: so the first is thrown away. */
    private fun shot(name: String) { val to = File(out, "$name.png"); save(to, .1f); Thread.sleep(200); pass(64); save(to, 1f) }
    private fun picture(): Bitmap { val w = org.robolectric.shadows.ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window ?: rule.activity.window; val v = w.decorView; val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888); val done = CountDownLatch(1)
        PixelCopy.request(w, b, { done.countDown() }, Handler(Looper.getMainLooper())); shadowOf(Looper.getMainLooper()).idle(); done.await(5, TimeUnit.SECONDS); return b }
    private fun save(to: File, scale: Float) { val b = picture()
        val small = if (scale == 1f) b else Bitmap.createScaledBitmap(b, (b.width * scale).toInt(), (b.height * scale).toInt(), true); to.outputStream().use { small.compress(Bitmap.CompressFormat.PNG, 90, it) } }
}
