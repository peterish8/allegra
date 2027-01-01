package com.peterish8.luvlyrics.data

import com.peterish8.luvlyrics.core.Album
import com.peterish8.luvlyrics.core.ArtistPage
import com.peterish8.luvlyrics.core.Face
import com.peterish8.luvlyrics.core.Song
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * The JioSaavn extension server (Echo Music's 320kbps extension on Cloudflare Workers).
 * It answers Echo's small API: `/search?q=` gives tracks and `/stream/:id` gives the file's address.
 * The listener can point it at their own deployment in Settings; until then the shared one is used.
 */
object ExtensionServer {
    const val DEFAULT = "https://song-320-get.fitsync-ojt.workers.dev"
    @Volatile var base: () -> String = { DEFAULT }
    val baseUrl: String get() = base().trim().trimEnd('/').ifEmpty { DEFAULT }
    /** The listener pointed the app at their own Worker, so nothing else may answer for it. */
    val custom: Boolean get() = baseUrl != DEFAULT

    /** Accepts what a listener pastes: no scheme, trailing slash, or a copied /search or /stream link. */
    fun normalize(raw: String): String? {
        var s = raw.trim().trim('"', '\'', '<', '>')
        if (s.isEmpty()) return null
        if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) s = "https://$s"
        val url = s.toHttpUrlOrNull() ?: return null
        if (url.host.isBlank()) return null
        var path = url.encodedPath.trimEnd('/')
        path = path.replace(Regex("/(search|stream|api)(/.*)?$", RegexOption.IGNORE_CASE), "")
        val clean = url.newBuilder().encodedPath(if (path.isEmpty()) "/" else path).query(null).fragment(null).build().toString()
        return clean.trimEnd('/').ifEmpty { null }
    }

    /** Asks the server for one search, to show the listener whether it answers. Returns how many songs came back. */
    fun testBlocking(): Int {
        val tracks = JSONObject(ask("/search?q=${q("believer")}")).optJSONArray("tracks")
            ?: throw ApiProblem(502, "This server didn't answer like a music server")
        return tracks.length()
    }

    suspend fun test(): Int = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { testBlocking() }

    private val client by lazy {
        okhttp3.OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).callTimeout(30, TimeUnit.SECONDS).build()
    }

    private fun q(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Set when the app starts. Without it every call goes to the server. */
    @Volatile var cache: AnswerCache? = null

    /** Stream addresses are kept for 6 hours, searches for 12, and pages of songs, albums and artists for 2 days. */
    private fun get(path: String): String {
        val held = cache ?: return ask(path)
        val stream = path.startsWith("/stream/")
        val hours = if (stream) 6 else if (path.startsWith("/search")) 12 else 48
        return held.get(baseUrl + path, hours * AnswerCache.HOUR, oldWill = !stream) { ask(path) }
    }

    private fun ask(path: String): String {
        val req = okhttp3.Request.Builder().url(baseUrl + path).header("Accept", "application/json").header("User-Agent", "LuvLyrics").build()
        client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw ApiProblem(r.code, "The music server answered ${r.code}")
            return r.body?.string().orEmpty()
        }
    }

    private fun bestImage(images: JSONArray?): String {
        if (images == null) return ""
        var art = ""
        var area = -1
        for (i in 0 until images.length()) {
            val im = images.optJSONObject(i) ?: continue
            val u = im.optString("url"); val m = Regex("^(\\d+)x(\\d+)$").find(im.optString("quality"))
            val a = m?.let { it.groupValues[1].toInt() * it.groupValues[2].toInt() } ?: 0
            if (u.isNotEmpty() && a > area) { area = a; art = u }
        }
        return art
    }

    /** The Worker's playable address for a song, carrying its name so YouTube can stand in if the Worker is busy. */
    private fun streamOf(id: String, title: String, artist: String): String {
        val text = listOf(title, artist.substringBefore(',')).joinToString(" ").trim()
        return "js:$id" + if (text.isNotEmpty()) "?q=${q(text)}" else ""
    }

    private fun songOf(o: JSONObject, id: String): Song {
        val artists = o.optJSONObject("artists")?.optJSONArray("primary")?.let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("name")?.ifBlank { null } }
        }.orEmpty()
        val artist = artists.joinToString(", ").ifBlank { o.optString("primaryArtists").ifBlank { o.optString("artist") } }
        val art = bestImage(o.optJSONArray("image"))
        val album = o.optJSONObject("album")?.optString("name")?.ifBlank { null } ?: o.optString("album").ifBlank { null }
        val name = o.optString("name").ifBlank { o.optString("title") }
        return Song("saavn:$id", name, artist, album,
            o.optJSONObject("album")?.optString("id")?.ifBlank { null }, art.ifEmpty { o.optString("artworkURL") },
            streamOf(id, name, artist), o.optInt("duration", 0), o.optString("language").ifBlank { null })
    }

    fun searchBlocking(query: String, limit: Int = 30): List<Song> {
        val tracks = JSONObject(get("/search?q=${q(query)}")).optJSONArray("tracks") ?: return emptyList()
        val out = ArrayList<Song>(minOf(limit, tracks.length()))
        for (i in 0 until tracks.length()) {
            val t = tracks.optJSONObject(i) ?: continue
            val id = t.optString("id"); if (id.isEmpty()) continue
            val title = t.optString("title"); val artist = t.optString("artist")
            out.add(Song("saavn:$id", title, artist, artwork = t.optString("artworkURL"), stream = streamOf(id, title, artist), duration = t.optInt("duration", 0)))
            if (out.size >= limit) break
        }
        return out
    }

    suspend fun search(query: String, limit: Int = 30): List<Song> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { searchBlocking(query, limit) }

    fun songsBlocking(ids: List<String>): List<Song> {
        if (ids.isEmpty()) return emptyList()
        val arr = JSONObject(get("/api/songs?ids=${q(ids.joinToString(","))}")).optJSONArray("data") ?: return emptyList()
        val out = ArrayList<Song>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id"); if (id.isNotEmpty()) out.add(songOf(o, id))
        }
        return out
    }

    suspend fun songs(ids: List<String>): List<Song> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { songsBlocking(ids) }

    fun albumsBlocking(query: String, limit: Int = 12): List<Album> {
        val arr = JSONObject(get("/api/search/albums?query=${q(query)}&limit=$limit")).optJSONObject("data")?.optJSONArray("results") ?: return emptyList()
        val out = ArrayList<Album>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id"); if (id.isEmpty()) continue
            val artist = o.optJSONObject("artists")?.optJSONArray("primary")?.let { a ->
                (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("name")?.ifBlank { null } }
            }.orEmpty().joinToString(", ")
            out.add(Album(id, o.optString("name"), artist, bestImage(o.optJSONArray("image")), o.optString("year").ifBlank { null }))
            if (out.size >= limit) break
        }
        return out
    }

    suspend fun albums(query: String, limit: Int = 12): List<Album> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { albumsBlocking(query, limit) }

    /** An album with its tracks, from the Worker's own album route. */
    fun albumBlocking(id: String): Album {
        val d = JSONObject(get("/api/albums?id=${q(id)}")).optJSONObject("data") ?: throw ApiProblem(404, "Album not found")
        val artist = d.optJSONObject("artists")?.optJSONArray("primary")?.let { a ->
            (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("name")?.ifBlank { null } }
        }.orEmpty().joinToString(", ")
        val arr = d.optJSONArray("songs"); val songs = ArrayList<Song>()
        if (arr != null) for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val sid = o.optString("id"); if (sid.isNotEmpty()) songs.add(songOf(o, sid))
        }
        return Album(d.optString("id").ifBlank { id }, d.optString("name"), artist, bestImage(d.optJSONArray("image")), d.optString("year").ifBlank { null }, songs)
    }

    suspend fun album(id: String): Album = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { albumBlocking(id) }

    /** An artist's page built from what the Worker answers: search for the name, then its songs and albums by search. */
    fun artistBlocking(name: String): ArtistPage {
        val wanted = name.trim()
        val rows = ArrayList<JSONObject>()
        runCatching {
            val arr = JSONObject(get("/api/search/artists?query=${q(wanted)}&limit=8")).optJSONObject("data")?.optJSONArray("results")
            if (arr != null) for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { rows.add(it) }
        }
        val hit = rows.firstOrNull { it.optString("name").equals(wanted, true) } ?: rows.firstOrNull()
        val id = hit?.optString("id").orEmpty()
        var detail: JSONObject? = null
        if (id.isNotEmpty()) runCatching { detail = JSONObject(get("/api/artists?id=${q(id)}")).optJSONObject("data") }
        val pageName = detail?.optString("name")?.ifBlank { null } ?: hit?.optString("name")?.ifBlank { null } ?: wanted
        val image = bestImage(detail?.optJSONArray("image")).ifEmpty { bestImage(hit?.optJSONArray("image")) }
        val followers = detail?.optLong("followerCount")?.takeIf { it > 0 }
        // The bio comes as parts, each with its own text.
        val bio = detail?.optJSONArray("bio")?.let { a -> (0 until a.length()).joinToString("\n\n") { a.optJSONObject(it)?.optString("text") ?: a.optString(it) } }?.let(::mend)?.ifEmpty { null }
        val songs = runCatching { artistSongs(pageName) }.getOrElse { emptyList() }
        val albums = runCatching { artistAlbums(pageName) }.getOrElse { emptyList() }
        // The server's search only finds other spellings of the same name, so it has no "similar" to offer.
        return ArtistPage(pageName, image.ifEmpty { null }, followers, bio, songs, albums, emptyList())
    }

    /** Quote marks and dashes the source stored in the wrong encoding, put back. */
    private fun mend(s: String) = s.replace("\u00e2\u20ac\u0153", "\u201c").replace("\u00e2\u20ac\u2122", "\u2019").replace("\u00e2\u20ac\u02dc", "\u2018")
        .replace("\u00e2\u20ac\u201c", "\u2013").replace(Regex("\u00e2\u20ac[^\\s\\p{L}\\p{N},.;:]{0,2}"), "\u201d").replace("\r", "").trim()

    private fun artistSongs(name: String): List<Song> {
        val arr = JSONObject(get("/api/search/songs?query=${q(name)}&limit=30")).optJSONObject("data")?.optJSONArray("results") ?: return emptyList()
        val key = name.substringBefore(' ').trim()
        val out = ArrayList<Song>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id"); if (id.isEmpty()) continue
            val s = songOf(o, id)
            if (key.isEmpty() || s.artist.contains(key, true) || s.artist.contains(name, true)) out.add(s)
        }
        return out
    }

    private fun artistAlbums(name: String): List<Album> {
        val arr = JSONObject(get("/api/search/albums?query=${q(name)}&limit=20")).optJSONObject("data")?.optJSONArray("results") ?: return emptyList()
        val out = ArrayList<Album>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id"); if (id.isEmpty()) continue
            val names = o.optJSONObject("artists")?.optJSONArray("primary")?.let { a -> (0 until a.length()).map { a.optJSONObject(it)?.optString("name").orEmpty() } }.orEmpty()
            if (names.isNotEmpty() && names.none { it.contains(name, true) || name.contains(it, true) }) continue
            out.add(Album(id, o.optString("name"), names.joinToString(", "), bestImage(o.optJSONArray("image")), o.optString("year").ifBlank { null }))
        }
        return out
    }

    suspend fun artist(name: String): ArtistPage = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { artistBlocking(name) }

    fun streamBlocking(id: String): String {
        var last: Throwable? = null
        for (attempt in 0..1) {
            try {
                val url = JSONObject(get("/stream/${q(id)}")).optString("url")
                if (url.isNotEmpty()) return url
                last = ApiProblem(404, "No stream for this song")
            } catch (e: Throwable) { last = e }
            if (attempt == 0) Thread.sleep(250)
        }
        throw (last ?: ApiProblem(404, "No stream for this song"))
    }

    suspend fun stream(id: String): String = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { streamBlocking(id) }
}
