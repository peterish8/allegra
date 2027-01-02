package com.peterish8.luvlyrics.ui

import android.os.Looper
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.text.TextLayoutResult
import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.MainActivity
import com.peterish8.luvlyrics.booth.Contrast
import com.peterish8.luvlyrics.booth.sound
import com.peterish8.luvlyrics.core.Exit
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.json
import com.peterish8.luvlyrics.play.Listen
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Can everybody use every page? Opens each one with a library somebody has lived in, on a usual phone and on a narrow one with the
 * largest text, and fails for what a listener with TalkBack, big fingers or weak eyes would stumble over.
 * What is known and not mended yet stands in src/test/resources/easy-known.txt. That list only gets shorter.
 */
@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
abstract class Easy(private val large: Boolean, private val bright: Boolean = false) {
    private val speaker: org.robolectric.android.controller.ServiceController<com.peterish8.luvlyrics.play.PlayService>
    init { songs = JSONArray(File("../tools/fixtures/library.json").readText()).let { a -> List(a.length()) { i -> a.getJSONObject(i).run { Song("saavn:" + getString("id"), if (i == 0) "Paper Lantern Sky over the Harbour on a Very Long Night" else getString("title"), getString("artist"), getString("album"), "al-" + getString("album").hashCode(), if (!bright) "" else "file://" + cover(COVERS[i % 3], 500), "/api/stream/x", getInt("durationSec"), "english") } } }
        // The drawing library looks this class up the first time it is needed. From a thread of its own that failed now and then and took the whole test process with it.
        com.peterish8.luvlyrics.booth.nativeFirst()
        offline(); speaker = sound(); if (large) { RuntimeEnvironment.setQualifiers("w360dp-h740dp-normal-long-notround-any-420dpi-keyshidden-nonav"); RuntimeEnvironment.setFontScale(2f) } else RuntimeEnvironment.setQualifiers("w411dp-h914dp-normal-long-notround-any-420dpi-keyshidden-nonav")
        File(RuntimeEnvironment.getApplication().filesDir, "discover.json").writeText(JSONObject().put("at", System.currentTimeMillis()).put("languages", "").put("trending", songs.take(14).json()).put("forYou", songs.drop(6).take(14).json()).put("more", songs.drop(12).take(12).json()).put("faces", JSONObject().put(songs[0].leadArtist, "").put(songs[9].leadArtist, "")).toString()) }
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val app get() = rule.activity.application as App
    private val found = sortedSetOf<String>()
    @After fun quiet() { ui { app.player.pause() }; speaker.destroy() }

    private fun pass(ms: Long) { var at = 0L; while (at < ms) { rule.mainClock.advanceTimeByFrame(); at += 16; if (at % 48 == 0L) Thread.sleep(4); shadowOf(Looper.getMainLooper()).idleFor(16, TimeUnit.MILLISECONDS) } }
    private fun <T> ui(run: () -> T): T { var r: T? = null; rule.runOnUiThread { r = run() }; @Suppress("UNCHECKED_CAST") return r as T }

    @Test fun `every page can be read, heard and touched by everybody`() {
        rule.mainClock.autoAdvance = false; ui { app.settings.lessMotion(true) }; pass(900); val lib = app.library; val now = System.currentTimeMillis()
        // A new listener's Library has words of its own, on the same bright light.
        if (bright) { ui { app.player.play(songs.take(14), 0, "Made for you"); app.nav.open(Tab.Library) }; pass(900); assertTrue("the starter shelf is not there", all(true).any { it.spoken == "Three to start with" }); read("${COVERS[0]} empty Library"); ui { app.nav.reset() } }
        ui { for (i in 0 until 60) lib.heard(Listen(songs[(i * i + i * 3) % 24], now - i * 9 * 3_600_000L, 200.0, 200.0, Exit.Ended, "Made for you")); songs.take(9).forEach(lib::toggleLike); lib.save(songs.take(12)); lib.hide(songs[30], true); lib.create("empty one") }
        val list = ui { lib.create("night drive", songs.drop(3).take(12)) }; ui { app.player.play(songs.take(14), 2, "Made for you") }; pass(700)
        // On a slow computer the library is still being written by now, and a page would change while it is being read.
        fun kept() = lib.liked.orEmpty().size >= 9 && lib.songs.orEmpty().size >= 12 && lib.playlists.orEmpty().size >= 2
        val late = System.currentTimeMillis() + 30_000; while (!kept() && System.currentTimeMillis() < late) pass(160); assertTrue("the library was not filled", kept())
        if (bright) for (c in 0..2) { ui { app.player.play(songs.take(14), c, "Made for you") }; for ((page, open) in pages(list).filter { it.first in BRIGHT }) { ui { app.nav.reset(); open(app) }; pass(900); read("${COVERS[c]} $page") } }
        else for ((page, open) in pages(list)) { ui { app.nav.reset(); open(app) }; pass(420); look(page, true); for (i in 1..3) { if (!lower()) break; pass(80); look(page, false) } }
        // The bar and the mini player stand on every page: what is wrong with them is said once.
        val name = if (bright) "bright" else if (large) "large" else "usual"
        val said = found.groupBy { it.substringAfter(": ") }.flatMap { (what, on) -> if (on.size > 9) listOf("Everywhere: $what") else on }.map { if (name == "usual") it else "$name $it" }.toSortedSet()
        val known = File("src/test/resources/easy-known.txt").readLines().filter { it.isNotBlank() && !it.startsWith("#") && it.substringBefore(' ').takeIf { w -> w == "large" || w == "bright" }.let { w -> w ?: "usual" } == name }.toSortedSet()
        File("build/easy-$name.txt").writeText(said.joinToString("\n")); println("Mended, may leave easy-known.txt: " + (known - said))
        assertTrue("Someone could not use this:\n" + (said - known).joinToString("\n"), (said - known).isEmpty())
    }

    private fun pages(list: String): List<Pair<String, (App) -> Unit>> { val s = songs[2]
        fun go(k: Kind, arg: String = "", title: String = "", with: List<Song> = emptyList()): (App) -> Unit = { it.nav.push(Place(k, arg, title, with)) }
        fun up(sheet: Sheet, deck: Deck = Deck.Closed): (App) -> Unit = { if (deck != Deck.Closed) it.nav.deck(deck); it.nav.show(sheet) }
        return listOf(
            "Stream" to { a -> a.nav.open(Tab.Stream) }, "Search" to { a -> a.nav.open(Tab.Search) }, "Search answers" to { a -> a.nav.open(Tab.Search); a.search.activate(); a.search.type(androidx.compose.ui.text.input.TextFieldValue("pap")) },
            "Library" to { a -> a.nav.open(Tab.Library) }, "Library in three" to { a -> a.settings.libraryView(com.peterish8.luvlyrics.data.LibraryView.Three); a.nav.open(Tab.Library) }, "Library as a list" to { a -> a.settings.libraryView(com.peterish8.luvlyrics.data.LibraryView.List); a.nav.open(Tab.Library) }, "Luvs" to { a -> a.nav.open(Tab.Luvs) },
            "Artist" to go(Kind.Artist, songs[0].leadArtist, songs[0].leadArtist), "Album" to go(Kind.Album, songs[0].albumId!!, songs[0].album!!), "Playlist" to go(Kind.Playlist, list, "night drive"), "Liked" to go(Kind.Liked), "Mood" to go(Kind.Mix, "calm soothing songs", "Calm"),
            "Made for you" to go(Kind.QuickPicks), "Downloads" to go(Kind.Downloads), "On this phone" to go(Kind.Phone), "Hidden songs" to go(Kind.Hidden), "Records" to go(Kind.Records), "Settings" to go(Kind.Settings), "Privacy" to go(Kind.Privacy), "Stats" to go(Kind.Stats),
            "Import" to go(Kind.Import), "Blend" to go(Kind.Blends), "Join a Blend" to go(Kind.BlendJoin, "abc"), "LuvLink" to go(Kind.LuvLink), "Echo" to go(Kind.Echo), "Scan" to go(Kind.Scan), "Lyrics editor" to go(Kind.LyricsEditor, s.ref, s.name, listOf(s)), "Updates" to go(Kind.Updates),
            "World Cup" to go(Kind.WorldCup), "ListenBrainz" to go(Kind.Brainz), "About" to go(Kind.About), "Shared list" to go(Kind.SharedPlaylist, "abc"),
            "Player" to { a -> a.nav.deck(Deck.Player) }, "Lyrics" to { a -> a.nav.deck(Deck.Lyrics) }, "Up next" to { a -> a.nav.deck(Deck.Queue) }, "Player with the wheel" to { a -> a.settings.wheel(true); a.nav.deck(Deck.Player) },
            "Song menu" to { a -> a.settings.wheel(false); up(Sheet.SongMenu(s, list))(a) }, "Add to playlist" to up(Sheet.SaveTo(listOf(s))), "New playlist" to up(Sheet.NewPlaylist()), "Playlist menu" to up(Sheet.PlaylistMenu(list)), "Rename playlist" to up(Sheet.RenamePlaylist(list, "night drive")), "Edit song" to up(Sheet.EditSong(s)), "Song details" to up(Sheet.Details(s)),
            "More" to up(Sheet.Create), "Side bar" to up(Sheet.Me), "Sleep" to up(Sheet.Sleep, Deck.Player), "Speed and pitch" to up(Sheet.Tempo, Deck.Player), "Player tools" to up(Sheet.Tools, Deck.Player), "Devices" to up(Sheet.Devices), "Play on both" to up(Sheet.Both),"What plays next" to up(Sheet.QueueOptions, Deck.Queue), "Allegra" to up(Sheet.Voice), "Sign in" to up(Sheet.SignIn),
            "Picture of words" to up(Sheet.Picture(s, listOf("Every window holds a little weather", "and every bridge a paper boat"))), "Lyrics choices" to up(Sheet.LyricsChoices(s)), "Share" to up(Sheet.Share("Paper Lantern Sky", "by someone", "https://example.org/s/1", "saavn:1")), "Add songs" to up(Sheet.AddSongs(list)), "Cover" to up(Sheet.CoverPick(s)), "Versions" to up(Sheet.Versions(s)), "Delete song" to up(Sheet.DeleteSong(s)),
        ) }

    // ---- What is looked for

    private class On(val n: SemanticsNode, val box: Rect, val spoken: String, val clip: Rect?)
    private fun spoken(n: SemanticsNode): String = listOfNotNull(n.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(), n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text }, n.config.getOrNull(SemanticsProperties.EditableText)?.text).firstOrNull { it.isNotBlank() }.orEmpty()
    private fun touchable(n: SemanticsNode) = n.config.contains(SemanticsActions.OnClick) || n.config.contains(SemanticsProperties.ToggleableState)
    /** Everything of the topmost window that is really on screen. [clip] is the scrolling part it belongs to. */
    private fun all(merged: Boolean): List<On> { val out = ArrayList<On>(); val roots = rule.onAllNodes(isRoot(), !merged).fetchSemanticsNodes()
        val screen = rule.activity.resources.displayMetrics.let { Rect(0f, 0f, it.widthPixels.toFloat(), it.heightPixels.toFloat()) }
        fun walk(n: SemanticsNode, clip: Rect?) { val b = n.boundsInRoot; if (!n.layoutInfo.isPlaced || n.config.contains(SemanticsProperties.InvisibleToUser) || n.config.contains(SemanticsProperties.HideFromAccessibility)) return
            if (b.width > 1 && b.height > 1 && b.overlaps(screen)) out += On(n, b, spoken(n), clip); val inner = if (n.config.contains(SemanticsActions.ScrollBy)) b else clip; if (!n.config.isClearingSemantics) n.children.forEach { walk(it, inner) } }
        roots.last().let { walk(it, null) }; return out }

    /** Scrolls what is on top down by most of a screen. False when there is nothing below. */
    private fun lower(): Boolean { val it = all(true).lastOrNull { o -> o.n.config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)?.let { r -> r.value() < r.maxValue() } == true && o.box.height > 200 && !o.n.config.contains(SemanticsActions.SetText) } ?: return false; ui { it.n.config[SemanticsActions.ScrollBy].action?.invoke(0f, it.box.height * .8f) }; return true }

    /** Can the words be read on a cover as bright as covers get? */
    private fun read(page: String) { val w = rule.activity.window; val v = w.decorView; val shot = android.graphics.Bitmap.createBitmap(v.width, v.height, android.graphics.Bitmap.Config.ARGB_8888); val done = java.util.concurrent.CountDownLatch(1)
        android.view.PixelCopy.request(w, shot, { done.countDown() }, android.os.Handler(Looper.getMainLooper())); shadowOf(Looper.getMainLooper()).idle(); done.await(5, TimeUnit.SECONDS)
        if (System.getenv("EASY_SHOTS") != null) File("build/easy-$page.png").outputStream().use { shot.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it) }
        // What lies under the mini player or behind the open player is not read there, and lyrics that are not sung yet are dim on purpose.
        val on = all(false); val foot = all(true).filter { touchable(it.n) && "Open the player" in it.spoken + it.n.config.getOrNull(SemanticsActions.OnClick)?.label }.minOfOrNull { it.box.top } ?: Float.MAX_VALUE; val said = all(true).filter { it.n.config.contains(SemanticsActions.Dismiss) }.map { it.box }; val deck = app.nav.deck != Deck.Closed
        for (t in on) { val laid = ArrayList<TextLayoutResult>(); t.n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(laid); val l = laid.firstOrNull() ?: continue; val text = l.layoutInput.text.text
            if (t.box.height < t.n.size.height - 2 || t.clip != null && t.box.bottom > foot || t.clip != null && said.any { it.overlaps(t.box) } || deck && text in listOf("Stream", "Search", "Library", "More") || text.startsWith("Streetlight")) continue
            val k = Contrast.behind(shot, t.box, l) ?: continue; if (k < Contrast.needed(l) - .15f) found += "$page: “${text.take(50)}” has %.0f of the 10 it needs".format(10 * k / Contrast.needed(l)) }; shot.recycle() }

    private fun look(page: String, top: Boolean) { val dp = rule.activity.resources.displayMetrics.density * app.settings.scale; fun bad(what: String) { found += "$page: $what" }
        val on = all(true); val touch = on.filter { touchable(it.n) }; val screen = on.first().box
        if (top && on.none { it.n.config.contains(SemanticsProperties.Heading) }) bad("no heading, so TalkBack cannot say where one is")
        // What lies behind the open player or a sheet cannot be seen, so it may not be read out or pressed either.
        if (app.nav.deck != Deck.Closed || app.nav.sheet != null && app.nav.sheet !in listOf(Sheet.Create)) touch.map(::name).filter { it in listOf("Stream", "Search", "Library", "More") }.let { if (it.size > 2) bad("the menu behind it is still read out") }
        if (app.nav.deck == Deck.Queue && app.nav.sheet == null && touch.any { name(it) == "Sleep timer" }) bad("the buttons behind the list are still read out")
        for (t in touch) { val name = name(t)
            if (name.isEmpty()) bad("a button without a name at ${at(t.box, dp)}")
            // Something half scrolled away is allowed to be small.
            val whole = t.clip?.let { t.box.top > it.top + 1 && t.box.bottom < it.bottom - 1 && t.box.left > it.left + 1 && t.box.right < it.right - 1 } != false && t.box.bottom < screen.bottom - 1; val area = t.n.touchBoundsInRoot
            if (whole && (area.width < 48 * dp - 1 || area.height < 48 * dp - 1)) bad("“$name” is ${(area.width / dp).toInt()} × ${(area.height / dp).toInt()} dp, less than 48")
        }
        // The same words for two different things: which is which? Rows of the same song in two shelves do the same, so only controls count.
        touch.filter { it.n.config.getOrNull(SemanticsProperties.ContentDescription) != null || spoken(it.n).isNotEmpty() }.groupBy { name(it) }.filter { (n, v) -> n.isNotEmpty() && n !in SAME && v.size > 1 && songs.none { s -> n.contains(s.name) || n.contains(s.leadArtist) } }.forEach { (n, v) -> bad("different buttons are all called “$n”") }
        // Words that got less room than one line of them needs: a button without its words, for example.
        fun squeezed(n: SemanticsNode) { if (!n.layoutInfo.isPlaced) return; val laid = ArrayList<TextLayoutResult>(); n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(laid); val l = laid.firstOrNull(); val at = n.positionInRoot
            if (l != null && l.layoutInput.text.isNotBlank() && n.size.height < l.getLineBottom(0) - 4 * dp && at.x in 0f..screen.right && at.y in 0f..screen.bottom) bad("“${l.layoutInput.text.text.take(40)}” is squeezed to ${(n.size.height / dp).toInt()} dp"); if (!n.config.isClearingSemantics) n.children.forEach(::squeezed) }
        squeezed(rule.onAllNodes(isRoot(), true).fetchSemanticsNodes().last())
        for (t in all(false)) { val text = t.n.config.getOrNull(SemanticsProperties.Text)?.joinToString { it.text } ?: continue; if (text.isBlank() || theirs(text)) continue
            // The closed player waits below the screen. Whether it has something to say depends on the real server, not on the page.
            if (app.nav.deck == Deck.Closed && com.peterish8.luvlyrics.play.Trouble.entries.any { text == it.title || text == it.text }) continue
            val laid = ArrayList<TextLayoutResult>(); t.n.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(laid); val l = laid.firstOrNull() ?: continue
            if ((0 until l.lineCount).any(l::isLineEllipsized)) bad("“$text” is cut off") else if (l.didOverflowHeight && l.layoutInput.maxLines == Int.MAX_VALUE) bad("“$text” is higher than its box")
            else { val whole = Rect(t.n.positionInRoot, androidx.compose.ui.geometry.Size(t.n.size.width.toFloat(), t.n.size.height.toFloat())); val edge = t.clip ?: whole // what does not scroll may not hide anything
                if (t.clip == null && whole.bottom > screen.bottom + 2 * dp) bad("“$text” runs off the foot of the screen")
                else if (t.box.height < whole.height - 2 && whole.top >= edge.top && whole.bottom <= edge.bottom || t.box.width < whole.width - 2 && whole.left >= edge.left && whole.right <= edge.right) bad("“$text” is hidden in part") }
        }
    }
    private fun name(t: On): String = t.spoken.ifBlank { t.n.config.getOrNull(SemanticsActions.OnClick)?.label.orEmpty() }.let { if (it.length > 60) it.take(57) + "…" else it }
    private fun at(b: Rect, dp: Float) = "${(b.left / dp).toInt()}, ${(b.top / dp).toInt()} dp"
    /** Names of songs and people may be longer than any phone. Their whole name is spoken and stands on their own page. */
    private fun theirs(text: String) = songs.any { s -> listOf(s.title, s.name, s.artist, s.by, s.leadArtist, s.album!!).any { it.length > 2 && text.contains(it) } }

    companion object {
        private lateinit var songs: List<Song>
        /** Nothing in this test reaches the internet: the app's one client answers from here. */
        private fun offline() { val answers = Interceptor { c -> val url = c.request().url; val path = url.encodedPath; val q = url.queryParameter("q").orEmpty()
                val data: Any? = when { path.startsWith("/api/search/albums") -> JSONObject().put("results", JSONArray()); path.startsWith("/api/search") -> JSONObject().put("results", wire(songs.filter { it.title.contains(q, true) }.ifEmpty { songs.take(12) }))
                    path.startsWith("/api/albums/") -> JSONObject().put("id", "al").put("name", songs[0].album).put("artist", songs[0].artist).put("artwork", "").put("year", "2026").put("songs", wire(songs.take(4)))
                    path.startsWith("/api/artists/") -> JSONObject().put("name", songs[0].leadArtist).put("image", "").put("songs", wire(songs.take(6))).put("albums", JSONArray().put(JSONObject().put("id", "al").put("name", songs[0].album).put("artist", songs[0].artist).put("artwork", "").put("year", "2026"))).put("similar", JSONArray())
                    path == "/api/lyrics" -> JSONObject().put("source", "mock").put("type", "synced").put("lines", JSONArray().also { a -> repeat(20) { i -> a.put(JSONObject().put("timestamp", i * 4).put("text", "Streetlight number $i hums").put("lineOrder", i)) } }); else -> null }
                val body = if (data == null) JSONObject().put("success", false).put("error", "We could not find that.") else JSONObject().put("success", true).put("data", data)
                Response.Builder().request(c.request()).protocol(Protocol.HTTP_1_1).code(if (data == null) 404 else 200).message("").body(body.toString().toResponseBody("application/json".toMediaType())).build() }
            val held = Class.forName("com.peterish8.luvlyrics.data.ApiKt").getDeclaredField("http\$delegate").apply { isAccessible = true }.get(null)!!
            held.javaClass.getDeclaredField("_value").apply { isAccessible = true }.set(held, OkHttpClient.Builder().addInterceptor(answers).build()) }
        private val COVERS = listOf("white", "yellow", "lime")
        private val BRIGHT = setOf("Stream", "Library", "Album", "Stats", "Player", "Up next", "Song menu")
/** One plain colour as a picture on this computer, so nothing asks the internet for it. */
        private fun cover(name: String, size: Int): String { for (px in listOf(150, 500)) File("build/easy/$name-${px}x$px.png").apply { parentFile!!.mkdirs(); if (!exists()) { val b = android.graphics.Bitmap.createBitmap(300, 300, android.graphics.Bitmap.Config.ARGB_8888); b.eraseColor(mapOf("white" to 0xFFFFFFFF, "yellow" to 0xFFFFE600, "lime" to 0xFFB6FF00).getValue(name).toInt()); outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } } }; return File("build/easy/$name-${size}x$size.png").absolutePath }
        private fun wire(l: List<Song>) = JSONArray().also { a -> l.forEach { a.put(JSONObject().put("id", it.apiId).put("title", it.title).put("artist", it.artist).put("album", it.album).put("albumId", it.albumId).put("streamUrl", it.stream).put("duration", it.duration).put("source", "Saavn")) } }
        /** Said twice on a page on purpose: both do the same thing. */
        private val SAME = setOf("Pause", "Play", "Try again", "New playlist", "Music")
    }
}

/** A usual phone with the usual text. */
class EasyTest : Easy(false)
/** A narrow phone with the largest text there is. */
class EasyLargeTest : Easy(true)
/** The brightest covers there are, white, yellow and lime: words on them, on their light and on their colours still have to be read. */
class EasyBrightTest : Easy(false, true)
