package com.peterish8.luvlyrics.data

import com.peterish8.luvlyrics.BuildConfig
import com.peterish8.luvlyrics.core.Album
import com.peterish8.luvlyrics.core.ArtistPage
import com.peterish8.luvlyrics.core.Face
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.strings
import com.peterish8.luvlyrics.core.text
import kotlinx.coroutines.Dispatchers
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

/** One client for everything, so connections are shared: search warms the line the song then uses. */
val http: OkHttpClient by lazy { OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).callTimeout(30, TimeUnit.SECONDS).build() }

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

    suspend fun suggest(q: String, limit: Int = 8) = Song.list(obj("/api/search/suggest", mapOf("q" to q, "limit" to "$limit")).optJSONArray("results"))
    suspend fun search(q: String, limit: Int = 30, page: Int = 0) = Song.list(obj("/api/search", mapOf("q" to q, "limit" to "$limit", "page" to "$page")).optJSONArray("results"))
    suspend fun searchAlbums(q: String, limit: Int = 12) = albums(obj("/api/search/albums", mapOf("q" to q, "limit" to "$limit")).optJSONArray("results"))
    suspend fun similar(s: Song, limit: Int = 25) = Song.list(ask("/api/songs/${seg(s.apiId)}/suggestions", mapOf("limit" to "$limit")) as? JSONArray)
    suspend fun songs(refs: List<String>): List<Song> = refs.chunked(40).flatMap { Song.list(ask("/api/songs", mapOf("ids" to it.joinToString(","))) as? JSONArray) }

    class Shelves(val trending: List<Song>, val forYou: List<Song>, val more: List<Song>)
    suspend fun home(languages: List<String>): Shelves = obj("/api/home", mapOf("languages" to languages.joinToString(","))).let { o ->
        Shelves(Song.list(o.optJSONArray("trending")), Song.list(o.optJSONArray("madeForYou")), Song.list(o.optJSONArray("recommended")))
    }

    /** Songs that could follow [s], by where they came from, and what the account likes when it is known. */
    class Pool(val bySource: Map<String, List<Song>>, val artists: List<Pair<String, Double>>, val languages: List<String>)
    suspend fun radio(s: Song, languages: List<String> = emptyList()): Pool {
        val o = obj("/api/radio/${seg(s.apiId)}", mapOf("languages" to languages.joinToString(","))); val by = LinkedHashMap<String, MutableList<Song>>()
        for (c in o.optJSONArray("candidates").objects()) c.optJSONObject("song")?.let(Song::of)?.let { by.getOrPut(c.optString("source")) { ArrayList() } += it }
        val t = o.optJSONObject("taste")
        return Pool(by, t?.optJSONArray("artists").objects().map { it.optString("name") to it.optDouble("score", 0.0) }, t?.optJSONArray("languages").strings())
    }

    /** The raw /api/lyrics body, so it can be kept. Null when nobody has words for it. A song only this phone has is asked for by name. */
    suspend fun lyrics(s: Song): JSONObject? = try {
        val about = mapOf("title" to s.title, "artist" to s.artist, "album" to s.album, "duration" to "${s.duration}")
        (ask("/api/lyrics", if (s.onPhone) about else about + mapOf("songId" to s.apiId, "ref" to s.ref, "language" to s.language)) as? JSONObject)?.takeIf { (it.optJSONArray("lines")?.length() ?: 0) > 0 }
    } catch (e: ApiProblem) { if (e.code == 404) null else throw e }
    suspend fun lyricsChoices(s: Song): List<JSONObject> = when (val d = ask("/api/lyrics/alternatives", mapOf("title" to s.title, "artist" to s.artist, "album" to s.album, "duration" to "${s.duration}", "ref" to if (s.onPhone) null else s.ref))) {
        is JSONArray -> d.objects(); is JSONObject -> (d.optJSONArray("alternatives") ?: d.optJSONArray("results")).objects(); else -> emptyList()
    }

    suspend fun artist(name: String): ArtistPage {
        val o = obj("/api/artists/${seg(name)}")
        return ArtistPage(o.optString("name", name), o.text("image"), if (o.isNull("followerCount")) null else o.optLong("followerCount"), o.text("bio"),
            Song.list(o.optJSONArray("songs")), albums(o.optJSONArray("albums")), o.optJSONArray("similar").objects().map(::face).filter { it.name.isNotEmpty() })
    }
    suspend fun faces(names: List<String>): List<Face> = if (names.isEmpty()) emptyList() else (ask("/api/artists/faces", mapOf("names" to names.take(12).joinToString(","))) as? JSONArray).objects().map(::face)
    suspend fun album(id: String): Album = album(obj("/api/albums/${seg(id)}"))

    private fun face(o: JSONObject) = Face(o.optString("name"), o.text("image"))
    private fun album(o: JSONObject) = Album(o.optString("id"), o.optString("name"), o.optString("artist"), o.text("artwork") ?: o.text("image").orEmpty(), o.text("year"), Song.list(o.optJSONArray("songs")))
    private fun albums(a: JSONArray?) = a.objects().map(::album).filter { it.id.isNotEmpty() }
}
