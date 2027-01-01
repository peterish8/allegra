package com.peterish8.luvlyrics.data

import com.peterish8.luvlyrics.BuildConfig
import com.peterish8.luvlyrics.core.Album
import com.peterish8.luvlyrics.core.ArtistPage
import com.peterish8.luvlyrics.core.Face
import com.peterish8.luvlyrics.core.LyricSearch
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Words
import com.peterish8.luvlyrics.core.baseTitle
import com.peterish8.luvlyrics.core.identityKey
import com.peterish8.luvlyrics.luvs.credits
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.strings
import com.peterish8.luvlyrics.core.text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Whether this phone has a network, as Android says it. The app keeps it: a request that failed cannot tell a dead server from a dead connection. */
object Net { @Volatile var on = true }

/** [text] is what the listener may read. [code] is 0 when no answer came at all. */
class ApiProblem(val code: Int, val text: String, /** This phone has no connection, so nothing else is to blame. */ val offline: Boolean = code == 0 && !Net.on) : IOException(text) {
    /** Nobody answered, or the server is not well. It may be different in a moment, and it says nothing about what was asked for. */
    val away get() = code == 0 || code == 402 || code >= 500
}
/** The network is there and the server is not. Never blame the listener's Wi-Fi for that. */
const val AWAY = "LuvLyrics isn’t answering right now. What’s on this phone still plays."

private val JUNK_ALBUM = Regex("""\b(karaoke|tribute|covers?|remix(es)?|instrumental|lo-?fi)\b""", RegexOption.IGNORE_CASE)

/** One client for everything, so connections are shared: search warms the line the song then uses. */
val http: OkHttpClient by lazy { OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).callTimeout(30, TimeUnit.SECONDS).build() }

/** Puts a picture at the address the server signed for it. False when it did not arrive. */
suspend fun sendPicture(url: String, jpeg: ByteArray): Boolean = try { http.answer(Request.Builder().url(url).put(jpeg.toRequestBody("image/jpeg".toMediaType())).build()).first in 200..299 } catch (_: IOException) { false }

/** Sends [r]. Cancelling the coroutine drops the connection's work at once. */
suspend fun OkHttpClient.answer(r: Request): Pair<Int, String> = withContext(Dispatchers.IO) {
    suspendCancellableCoroutine { go ->
        val call = newCall(r); go.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (go.isActive) go.resumeWithException(ApiProblem(0, if (Net.on) "LuvLyrics didn’t answer. Try again in a moment." else "You’re offline. Connect and try again.")) }
            override fun onResponse(call: Call, response: Response) {
                response.use { val body = try { it.body?.string().orEmpty() } catch (e: IOException) { return onFailure(call, e) }; if (go.isActive) go.resume(it.code to body) }
            }
        })
    }
}
fun JSONObject.body() = toString().toRequestBody("application/json".toMediaType())

/** Who is signed in, as the API needs to know it. */
interface Identity {
    /** The account's id, or "" for a guest. Personal rows are kept under it. */
    val owner: String
    suspend fun token(fresh: Boolean = false): String?
    object Guest : Identity { override val owner = ""; override suspend fun token(fresh: Boolean): String? = null }
}

/** What a listener is told. Our own API writes a sentence for them; whoever stands in front of it, like the host when the site is off, answers with codes, and those are not for reading. */
internal fun told(code: Int, o: JSONObject?): String = (o?.opt("error") as? String)?.ifBlank { null } ?: if (code == 402 || code >= 500) AWAY else if (code == 429) "That was a lot at once. Try again in a minute." else "That didn’t load. Try again."

/** Allegra's API. docs/api-contract.md is the contract. */
class Api(private val who: () -> Identity) {
    /** The `data` of a JSON route, or an [ApiProblem]. [own] routes need an account. */
    suspend fun ask(path: String, query: Map<String, String?> = emptyMap(), body: JSONObject? = null, own: Boolean = false, method: String? = null): Any? {
        val url = (BuildConfig.API_URL + path).toHttpUrl().newBuilder().apply { query.forEach { (k, v) -> if (!v.isNullOrBlank()) addQueryParameter(k, v) } }.build()
        for (turn in 0..1) {
            val token = who().token(fresh = turn == 1); if (own && token == null) throw ApiProblem(401, "Sign in first.")
            val (code, text) = http.answer(Request.Builder().url(url).header("Accept", "application/json").apply {
                if (token != null) header("Authorization", "Bearer $token")
                when { method != null -> method(method, body?.body() ?: if (method == "GET" || method == "DELETE") null else "".toRequestBody()); body != null -> post(body.body()) }
            }.build())
            if (code == 401 && token != null && turn == 0) continue
            if (code == 204) return null
            val o = runCatching { JSONObject(text) }.getOrNull()
            if (code !in 200..299 || o == null || !o.optBoolean("success")) throw ApiProblem(code, told(code, o))
            return o.opt("data")
        }
        throw ApiProblem(401, "Sign in again.")
    }
    private suspend fun obj(path: String, query: Map<String, String?> = emptyMap(), own: Boolean = false) = ask(path, query, own = own) as? JSONObject ?: JSONObject()
    /** A name as one URL path segment. */
    fun seg(name: String): String = URLEncoder.encode(name, "UTF-8").replace("+", "%20")

    /** The configured music server first. When the listener pointed the app at their own Worker, it is the only one asked. */
    private suspend fun <T> ext(block: suspend () -> T): Result<T> = try { Result.success(block()) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { Result.failure(e) }
    private fun <T> onlyMine(r: Result<T>): T? = if (ExtensionServer.custom) r.getOrThrow() else r.getOrNull()

    /** The server's songs and YouTube Music's, asked at once. YouTube failing costs nothing but its songs. */
    private suspend fun both(q: String, serverLimit: Int, youtubeLimit: Int): Pair<List<Song>, List<Song>> = kotlinx.coroutines.coroutineScope {
        val youtube = async { ext { com.peterish8.luvlyrics.yt.YTMusic.searchSongs(q, youtubeLimit) }.getOrElse { emptyList() } }
        val server = ext { ExtensionServer.search(q, serverLimit) }.getOrElse { emptyList() }
        server to youtube.await()
    }

    suspend fun suggest(q: String, limit: Int = 8): List<Song> {
        if (ExtensionServer.custom) return ExtensionServer.search(q, limit)
        val (server, youtube) = both(q, limit, 5)
        val merged = mergeSearch(q, server, youtube, 3, (limit - 3).coerceAtLeast(1))
        if (merged.isNotEmpty()) return merged.take(limit)
        return Song.list(obj("/api/search/suggest", mapOf("q" to q, "limit" to "$limit")).optJSONArray("results"))
    }

    suspend fun search(q: String, limit: Int = 30, page: Int = 0): List<Song> {
        val all = limit * (page + 1)
        if (ExtensionServer.custom) return ExtensionServer.search(q, all).drop(page * limit).take(limit)
        // Later pages are the server's alone: YouTube's songs were all on the first.
        if (page > 0) ext { ExtensionServer.search(q, all) }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it.drop(page * limit).take(limit) }
        else {
            val (server, youtube) = both(q, limit, 10)
            val merged = mergeSearch(q, server, youtube, 10)
            if (merged.isNotEmpty()) return merged
        }
        return Song.list(obj("/api/search", mapOf("q" to q, "limit" to "$limit", "page" to "$page")).optJSONArray("results"))
    }

    suspend fun searchAlbums(q: String, limit: Int = 12): List<Album> {
        val fromExt = onlyMine(ext { ExtensionServer.albums(q, limit) })
        if (fromExt != null && fromExt.isNotEmpty()) return fromExt
        if (ExtensionServer.custom) return fromExt.orEmpty()
        return albums(obj("/api/search/albums", mapOf("q" to q, "limit" to "$limit")).optJSONArray("results"))
    }

    suspend fun similar(s: Song, limit: Int = 25): List<Song> = radio(s).bySource.values.flatten().filter { it.ref != s.ref }.distinctBy { it.ref }.take(limit)

    suspend fun songs(refs: List<String>): List<Song> {
        val out = ArrayList<Song>()
        val saavn = refs.mapNotNull { r -> when { r.startsWith("saavn:") -> r.removePrefix("saavn:"); ':' !in r -> r; else -> null } }
        if (saavn.isNotEmpty()) onlyMine(ext { ExtensionServer.songs(saavn) })?.let { out.addAll(it) }
        if (ExtensionServer.custom) return out
        val missing = refs.filter { r -> out.none { it.ref == "saavn:$r" || it.ref == r } && !r.startsWith("yt:") }
        if (missing.isNotEmpty()) out.addAll(Song.list(ask("/api/songs", mapOf("ids" to missing.chunked(40).joinToString(","))) as? JSONArray))
        return out
    }

    class Shelves(val trending: List<Song>, val forYou: List<Song>, val more: List<Song>)
    suspend fun home(languages: List<String>): Shelves {
        val lang = languages.firstOrNull()?.lowercase().orEmpty()
        val queries = listOf("top songs", if (lang.isNotBlank()) "$lang hit songs" else "hindi hit songs", "trending songs", "latest songs")
        val lists = ArrayList<List<Song>>(); var failure: Throwable? = null
        for (q in queries) {
            val r = ext { ExtensionServer.search(q, 20) }
            r.getOrNull()?.let { lists.add(it) } ?: run { failure = failure ?: r.exceptionOrNull() }
            if (ExtensionServer.custom && failure != null) break
        }
        lists.replaceAll { legit("", it) }
        val trending = lists.getOrElse(0) { emptyList() }; val forYou = lists.getOrElse(1) { emptyList() }
        val more = (lists.getOrElse(2) { emptyList() } + lists.getOrElse(3) { emptyList() }).distinctBy { it.ref }
        if (trending.isNotEmpty() || forYou.isNotEmpty()) return Shelves(trending, forYou, more)
        if (ExtensionServer.custom) { failure?.let { throw it }; return Shelves(emptyList(), emptyList(), emptyList()) }
        return obj("/api/home", mapOf("languages" to languages.joinToString(","))).let { o ->
            Shelves(Song.list(o.optJSONArray("trending")), Song.list(o.optJSONArray("madeForYou")), Song.list(o.optJSONArray("recommended")))
        }
    }

    /** Songs that could follow [s], by where they came from, and what the account likes when it is known. */
    class Pool(val bySource: Map<String, List<Song>>, val artists: List<Pair<String, Double>>, val languages: List<String>)
    suspend fun radio(s: Song, languages: List<String> = emptyList()): Pool {
        // YouTube's own radio comes first: it knows what follows a song. The music server's search stands in when it has nothing,
        // and a listener who set their own server hears only that one.
        if (!ExtensionServer.custom) {
            val fromYt = legit(s.title, ext { ytRadio(s) }.getOrDefault(emptyList())).filter { !Words.sameRecording(it, s) }
            if (fromYt.isNotEmpty()) return Pool(mapOf("yt" to fromYt), emptyList(), languages)
        }
        val fromExt = onlyMine(ext { extensionRadio(s) })
        if (fromExt != null && fromExt.isNotEmpty()) return Pool(mapOf("saavn" to fromExt), emptyList(), languages)
        if (ExtensionServer.custom) return Pool(emptyMap(), emptyList(), languages)
        val o = obj("/api/radio/${seg(s.apiId)}", mapOf("languages" to languages.joinToString(","))); val by = LinkedHashMap<String, MutableList<Song>>()
        for (c in o.optJSONArray("candidates").objects()) c.optJSONObject("song")?.let(Song::of)?.let { by.getOrPut(c.optString("source")) { ArrayList() } += it }
        val t = o.optJSONObject("taste")
        return Pool(by, t?.optJSONArray("artists").objects().map { it.optString("name") to it.optDouble("score", 0.0) }, t?.optJSONArray("languages").strings())
    }

    /** More like [s], from the music server itself: its search for the song's name and artist. */
    private suspend fun extensionRadio(s: Song): List<Song> {
        val found = ExtensionServer.search("${s.title} ${s.leadArtist}".trim(), 25)
        return legit(s.title, found).filter { it.ref != s.ref }.distinctBy { it.ref }
    }

    private suspend fun ytRadio(s: Song): List<Song> {
        if (s.ref.startsWith("yt:")) return com.peterish8.luvlyrics.yt.YTMusic.radio(s.ref.removePrefix("yt:"))
        val seed = runCatching { com.peterish8.luvlyrics.yt.YTMusic.searchSongs("${s.title} ${s.leadArtist}".trim(), 5) }.getOrElse { emptyList() }.firstOrNull()
        val videoId = seed?.ref?.removePrefix("yt:") ?: return emptyList()
        return com.peterish8.luvlyrics.yt.YTMusic.radio(videoId)
    }

    /**
     * The raw /api/lyrics body, so it can be kept. Null when nobody has words for it. A song only this phone has is asked for by name.
     * When the listed name finds nothing, simpler ones are tried: the first artist alone, the name without "mashup" and the like.
     * [timed] asks only for words that keep time, for a song whose untimed ones are already on screen.
     */
    suspend fun lyrics(s: Song, timed: Boolean = false): JSONObject? {
        val about = mapOf("title" to s.title, "artist" to s.artist, "album" to s.album, "duration" to "${s.duration}", "syncedOnly" to if (timed) "true" else null)
        val song = if (s.onPhone) emptyMap() else mapOf("songId" to s.apiId, "ref" to s.ref, "language" to s.language)
        words(about + song)?.let { return it }
        for (t in LyricSearch.retries(s.title, s.artist)) {
            // Timing made for the original runs wrong against a remade recording, so only its words are taken.
            if (t.altered && timed) continue
            val got = words(about + song + mapOf("title" to t.title, "artist" to t.artist, "album" to null, "duration" to if (t.altered) null else "${s.duration}")) ?: continue
            return if (t.altered) got.put("type", "plain") else got
        }
        return null
    }
    private suspend fun words(about: Map<String, String?>): JSONObject? = try {
        (ask("/api/lyrics", about) as? JSONObject)?.takeIf { (it.optJSONArray("lines")?.length() ?: 0) > 0 }
    } catch (e: ApiProblem) { if (e.code == 404) null else throw e }
    suspend fun lyricsChoices(s: Song): List<JSONObject> {
        suspend fun choices(title: String, artist: String, album: String?, duration: String?) = when (val d = ask("/api/lyrics/alternatives", mapOf("title" to title, "artist" to artist, "album" to album, "duration" to duration, "ref" to if (s.onPhone) null else s.ref))) {
            is JSONArray -> d.objects(); is JSONObject -> (d.optJSONArray("alternatives") ?: d.optJSONArray("results")).objects(); else -> emptyList()
        }.filter { it.optJSONArray("lines").objects().isNotEmpty() }
        var got = choices(s.title, s.artist, s.album, "${s.duration}")
        for (t in LyricSearch.retries(s.title, s.artist)) {
            if (got.isNotEmpty()) break
            got = choices(t.title, t.artist, null, if (t.altered) null else "${s.duration}")
            if (t.altered) got.forEach { it.put("type", "plain") }
        }
        return got
    }

    /** The server's page for an artist, led by their own songs and albums from YouTube Music. Only what they are on is kept. */
    suspend fun artist(name: String): ArtistPage {
        if (ExtensionServer.custom) return ExtensionServer.artist(name)
        val (fromExt, youtube) = kotlinx.coroutines.coroutineScope {
            val youtube = async { ext { com.peterish8.luvlyrics.yt.YTMusic.searchSongs(name, 40) }.getOrElse { emptyList() } }
            ext { ExtensionServer.artist(name) }.getOrNull() to youtube.await()
        }
        val originals = legit(name, youtube).filter { credits(it.artist, name) }
        val songs = (originals + legit(name, fromExt?.songs.orEmpty()).filter { credits(it.artist, name) }).distinctBy { identityKey(it.title, it.leadArtist) }
        val official = originals.filter { it.albumId != null }.distinctBy { it.albumId }.map { Album(it.albumId!!, it.album.orEmpty(), name, it.artwork, null) }
        val albums = (official + fromExt?.albums.orEmpty().filter { credits(it.artist, name) && !JUNK_ALBUM.containsMatchIn(it.name) }).distinctBy { it.name.lowercase() }
        if (songs.isNotEmpty() || albums.isNotEmpty()) return ArtistPage(fromExt?.name ?: name, fromExt?.image, fromExt?.followers, fromExt?.bio, songs, albums, emptyList())
        val o = obj("/api/artists/${seg(name)}")
        return ArtistPage(o.optString("name", name), o.text("image"), if (o.isNull("followerCount")) null else o.optLong("followerCount"), o.text("bio"),
            Song.list(o.optJSONArray("songs")), albums(o.optJSONArray("albums")), o.optJSONArray("similar").objects().map(::face).filter { it.name.isNotEmpty() })
    }
    /** The album a song came from: the one it names, or the one YouTube Music has it on. Null when neither knows one. */
    suspend fun albumOf(s: Song): String? = s.albumId ?: com.peterish8.luvlyrics.yt.YTMusic.searchSongs("${s.bare} ${s.leadArtist}", 10)
        .firstOrNull { it.albumId != null && baseTitle(it.title) == baseTitle(s.name) && credits(it.artist, s.leadArtist) }?.albumId
    suspend fun faces(names: List<String>): List<Face> = if (names.isEmpty() || ExtensionServer.custom) emptyList() else try {
        (ask("/api/artists/faces", mapOf("names" to names.take(12).joinToString(","))) as? JSONArray).objects().map(::face)
    } catch (_: ApiProblem) { emptyList() }
    suspend fun album(id: String): Album {
        if (id.startsWith("yt:")) return com.peterish8.luvlyrics.yt.YTMusic.album(id.removePrefix("yt:"))
        val fromExt = ext { ExtensionServer.album(id) }
        if (ExtensionServer.custom) return fromExt.getOrThrow()
        fromExt.getOrNull()?.takeIf { it.songs.isNotEmpty() }?.let { return it }
        return album(obj("/api/albums/${seg(id)}"))
    }

    private fun face(o: JSONObject) = Face(o.optString("name"), o.text("image"))
    private fun album(o: JSONObject) = Album(o.optString("id"), o.optString("name"), o.optString("artist"), o.text("artwork") ?: o.text("image").orEmpty(), o.text("year"), Song.list(o.optJSONArray("songs")))
    private fun albums(a: JSONArray?) = a.objects().map(::album).filter { it.id.isNotEmpty() }
}
