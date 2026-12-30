package com.peterish8.luvlyrics.canvas

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.peterish8.luvlyrics.BuildConfig
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.data.answer
import com.peterish8.luvlyrics.data.http
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * The moving cover of the song that is playing. Three public sources are asked in turn, the ones the first LuvLyrics used, and
 * only the song's name, artist and album are sent. A song without one simply keeps its cover.
 */
class CanvasStore(private val scope: CoroutineScope) {
    /** The video for the song called [of]. */
    var url by mutableStateOf<String?>(null); private set
    var of by mutableStateOf<String?>(null); private set
    private class Kept(val url: String?, val until: Long)
    private val kept = LinkedHashMap<String, Kept>()
    private var job: Job? = null

    fun want(s: Song) {
        if (of == s.ref && (url != null || job?.isActive == true)) return
        job?.cancel(); of = s.ref; val now = System.currentTimeMillis(); val had = kept[s.ref]?.takeIf { it.until > now }; url = had?.url; if (had != null) return
        job = scope.launch { val found = withContext(Dispatchers.Default) { find(s) }; if (of != s.ref) return@launch
            // A miss is asked again sooner: a new song often gets its video later.
            kept[s.ref] = Kept(found, System.currentTimeMillis() + if (found != null) DAY else DAY / 48); if (kept.size > 200) kept.remove(kept.keys.first()); url = found }
    }

    private suspend fun find(s: Song): String? {
        val w = Wanted(CanvasMatch.plain(s.name), s.artist, s.album, s.duration); if (w.title.isBlank() || w.artist.isBlank()) return null
        // A second try with the lead artist alone: catalogs spell long credits their own way.
        for (x in listOf(w, w.copy(artist = s.leadArtist)).distinct()) for (ask in if (LOCAL) listOf(::echo) else listOf(::echo, ::apple, ::archive)) {
            val hit = try { withTimeoutOrNull(25_000) { ask(x) } } catch (e: CancellationException) { throw e } catch (_: Exception) { null }
            if (hit != null) return hit
        }
        return null
    }

    private suspend fun get(url: String, pass: String? = null): String? {
        val r = Request.Builder().url(url).header("User-Agent", AGENT).apply { if (pass != null) { header("Authorization", "Bearer $pass"); header("Origin", APPLE); header("Referer", "$APPLE/") } }.build()
        val (code, text) = http.answer(r); if (pass != null && (code == 401 || code == 403)) token = null; return text.takeIf { code in 200..299 }
    }

    private var list: JSONArray? = null; private var listAt = 0L
    /** Hand-picked loops, one public list for everybody. */
    private suspend fun echo(w: Wanted): String? {
        if (list == null || System.currentTimeMillis() - listAt > 600_000) get(if (LOCAL) "${BuildConfig.API_URL}/canvas.json" else "https://canvas.echomusic.fun/canvas.json")?.let { list = JSONObject(it).optJSONArray("items"); listAt = System.currentTimeMillis() }
        return list.objects().firstOrNull { CanvasMatch.near(w.title, it.optString("song")) && CanvasMatch.near(w.artist, it.optString("artist")) }?.optString("url")?.ifEmpty { null }?.let { if (LOCAL && it.startsWith("/")) BuildConfig.API_URL + it else it }
    }

    private suspend fun archive(w: Wanted): String? {
        val o = JSONObject(get(CanvasMatch.query("https://artwork-archivetune.koiiverse.cloud/", "s" to w.title, "a" to w.artist, "al" to w.album, "d" to w.seconds.takeIf { it > 0 })) ?: return null)
        val by = o.optString("artist"); if (by.isNotEmpty() && !CanvasMatch.sameArtist(w.artist, by)) return null
        return o.optString("animated").ifEmpty { o.optString("videoUrl") }.ifEmpty { null }
    }

    private var token: String? = null; private var tokenEnds = 0L; private val one = Mutex()
    /** The public pass Apple's web player reads its own catalog with. It changes, so it is read from the page each time it runs out. */
    private suspend fun token(): String? = one.withLock {
        token?.takeIf { tokenEnds > System.currentTimeMillis() } ?: run {
            val path = get(PLAYER)?.let(CanvasMatch::bundlePath) ?: return null; val t = get(PLAYER + path)?.let(CanvasMatch::pass) ?: return null
            tokenEnds = minOf(CanvasMatch.ends(t) ?: Long.MAX_VALUE, System.currentTimeMillis() + DAY / 2); token = t; t }
    }
    private suspend fun apple(w: Wanted): String? {
        val pass = token() ?: return null; val shop = Locale.getDefault().country.lowercase().ifEmpty { "us" }.takeIf { it.length == 2 } ?: "us"; val base = "https://amp-api.music.apple.com/v1/catalog/$shop"
        var term = if (CanvasMatch.near(w.title, w.artist)) w.title else "${w.artist} ${w.title}"; if (!w.album.isNullOrBlank() && !CanvasMatch.near(term, w.album)) term += " ${w.album}"
        val found = JSONObject(get(CanvasMatch.query("$base/search", "term" to term, "types" to "songs", "limit" to 10, "include" to "albums", "extend" to "editorialVideo"), pass) ?: return null)
        val songs = found.optJSONObject("results")?.optJSONObject("songs")?.optJSONArray("data").objects().mapNotNull { o -> val a = o.optJSONObject("attributes") ?: return@mapNotNull null
            if (CanvasMatch.isCollection(a.optString("name"), a.optString("albumName"))) null else CanvasMatch.score(w, a.optString("name"), a.optString("artistName"), a.optString("albumName"))?.takeIf { it >= CanvasMatch.ENOUGH }?.let { o to it } }.sortedByDescending { it.second }
        val tried = HashSet<String>()
        for ((o, _) in songs) {
            val a = o.getJSONObject("attributes"); CanvasMatch.video(a.optJSONObject("editorialVideo"))?.let { return it }
            val id = o.optJSONObject("relationships")?.optJSONObject("albums")?.optJSONArray("data").objects().firstOrNull()?.optString("id")?.ifEmpty { null } ?: CanvasMatch.albumId(a.optString("url")) ?: continue
            if (id.startsWith("pl.") || !tried.add(id)) continue; if (tried.size > 3) return null
            val album = JSONObject(get(CanvasMatch.query("$base/albums/$id", "extend" to "editorialVideo"), pass) ?: continue).optJSONArray("data").objects().firstOrNull()?.optJSONObject("attributes") ?: continue
            if (!CanvasMatch.isCollection(album.optString("name"))) CanvasMatch.video(album.optJSONObject("editorialVideo"))?.let { return it }
        }
        return null
    }

    private companion object {
        const val DAY = 86_400_000L; const val APPLE = "https://music.apple.com"; const val PLAYER = "https://beta.music.apple.com"
        const val AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36"
        /** A build that talks to the private test server never asks anybody else. */
        val LOCAL = BuildConfig.API_URL.startsWith("http://")
    }
}
