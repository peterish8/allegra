package com.peterish8.luvlyrics.yt

import com.peterish8.luvlyrics.core.Album
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.data.ApiProblem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * YouTube Music over InnerTube, ported from Echo Music's model:
 * search and "up next" come from the WEB_REMIX web client; the audio file is asked of the
 * player endpoint as a TV/VR client (VISIONOS first), whose googlevideo address is played
 * directly with that client's own User-Agent.
 */
object YTMusic {
    private const val API = "https://music.youtube.com/youtubei/v1/"
    private const val UA_WEB = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"
    private const val FILTER_SONGS = "EgWKAQIIAWoKEAkQBRAKEAMQBA=="

    data class Client(
        val name: String, val version: String, val id: String, val userAgent: String,
        val osName: String? = null, val osVersion: String? = null, val make: String? = null,
        val model: String? = null, val sdk: String? = null,
    )
    data class YTStream(val url: String, val headers: Map<String, String>, val expiresAtMs: Long)

    private val web = Client("WEB_REMIX", "1.20260213.01.00", "67", UA_WEB)
    private val visionOs = Client("VISIONOS", "0.1", "101",
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15",
        "visionOS", "1.3.21O771", "Apple", "RealityDevice14,1")
    private val androidVr = Client("ANDROID_VR", "1.65.10", "28",
        "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
        "Android", "12L", "Oculus", "Quest 3", "32")
    private val streamClients = listOf(visionOs, androidVr)

    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(10, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS).callTimeout(30, TimeUnit.SECONDS).build()
    }

    @Volatile private var visitor: String? = null
    private val streams = ConcurrentHashMap<String, YTStream>()
    private val radios = ConcurrentHashMap<String, List<Song>>()

    private fun visitorBlocking(): String {
        visitor?.let { if (it.isNotEmpty()) return it }
        val req = Request.Builder().url("https://music.youtube.com/sw.js_data").header("User-Agent", UA_WEB).build()
        val text = http.newCall(req).execute().use { it.body?.string().orEmpty() }
        val v = Regex("Cg[A-Za-z0-9_%\\-]{30,}").find(text)?.value.orEmpty()
        if (v.isNotEmpty()) visitor = v
        return v
    }

    private fun clientContext(c: Client, visitor: String): JSONObject {
        val client = JSONObject().put("clientName", c.name).put("clientVersion", c.version).put("gl", "IN").put("hl", "en")
        c.osName?.let { client.put("osName", it) }; c.osVersion?.let { client.put("osVersion", it) }
        c.make?.let { client.put("deviceMake", it) }; c.model?.let { client.put("deviceModel", it) }
        c.sdk?.let { client.put("androidSdkVersion", it) }
        if (visitor.isNotEmpty()) client.put("visitorData", visitor)
        return JSONObject().put("client", client)
    }

    private fun post(endpoint: String, c: Client, body: JSONObject, visitor: String): JSONObject {
        val payload = JSONObject().put("context", clientContext(c, visitor)).apply {
            body.keys().forEach { k -> put(k, body.get(k)) }
        }
        val req = Request.Builder().url(API + endpoint + "?prettyPrint=false")
            .header("Content-Type", "application/json")
            .header("X-Goog-Api-Format-Version", "1")
            .header("X-YouTube-Client-Name", c.id)
            .header("X-YouTube-Client-Version", c.version)
            .header("X-Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .header("User-Agent", c.userAgent)
            .header("Accept-Language", "en-IN,en;q=0.9")
            .apply { if (visitor.isNotEmpty()) header("X-Goog-Visitor-Id", visitor) }
            .post(payload.toString().toRequestBody("application/json".toMediaType())).build()
        http.newCall(req).execute().use { r ->
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw ApiProblem(r.code, "YouTube Music answered ${r.code}")
            return runCatching { JSONObject(text) }.getOrElse { JSONObject() }
        }
    }

    private fun collect(node: Any?, key: String, out: MutableList<JSONObject>) {
        when (node) {
            is JSONObject -> {
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next(); val v = node.opt(k)
                    if (k == key && v is JSONObject) out.add(v) else collect(v, key, out)
                }
            }
            is JSONArray -> for (i in 0 until node.length()) collect(node.opt(i), key, out)
        }
    }

    private fun runs(o: JSONObject?, key: String): List<JSONObject> {
        // [key] is either a text's own "runs", or the name of the text that has them.
        val arr = o?.optJSONArray(key) ?: o?.optJSONObject(key)?.optJSONArray("runs") ?: return emptyList()
        val out = ArrayList<JSONObject>(arr.length())
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { out.add(it) }
        return out
    }

    private fun runsText(o: JSONObject?, key: String): String = runs(o, key).joinToString("") { it.optString("text") }

    private fun parseTime(text: String?): Int? {
        if (text.isNullOrBlank()) return null
        val p = text.trim().split(":").mapNotNull { it.toIntOrNull() }
        return when (p.size) { 2 -> p[0] * 60 + p[1]; 3 -> p[0] * 3600 + p[1] * 60 + p[2]; else -> null }
    }

    private fun splitBySeparator(list: List<JSONObject>): List<List<JSONObject>> {
        val out = ArrayList<List<JSONObject>>(); var cur = ArrayList<JSONObject>()
        for (r in list) {
            if (r.optString("text").trim() == "•") { out.add(cur); cur = ArrayList() } else cur.add(r)
        }
        out.add(cur); return out
    }

    private fun even(list: List<JSONObject>): List<JSONObject> = list.filterIndexed { i, _ -> i % 2 == 0 }

    private fun bestThumb(o: JSONObject?): String {
        val thumbs = o?.optJSONObject("musicThumbnailRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails") ?: return ""
        val url = thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty()
        return url.replace(Regex("=w\\d+-h\\d+"), "=w544-h544")
    }

    private fun songFromResponsive(r: JSONObject): Song? {
        val nav = r.optJSONObject("navigationEndpoint")
        if (nav?.optJSONObject("browseEndpoint") != null && nav.optJSONObject("watchEndpoint") == null) return null
        val flex = r.optJSONArray("flexColumns") ?: return null
        val first = flex.optJSONObject(0)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text") ?: return null
        val second = flex.optJSONObject(1)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text") ?: return null
        val firstRuns = runs(first, "runs"); val secondRuns = runs(second, "runs")
        if (firstRuns.isEmpty() || secondRuns.isEmpty()) return null
        val play = r.optJSONObject("overlay")?.optJSONObject("musicItemThumbnailOverlayRenderer")?.optJSONObject("content")
            ?.optJSONObject("musicPlayButtonRenderer")?.optJSONObject("playNavigationEndpoint")?.optJSONObject("watchEndpoint")
        val videoId = r.optJSONObject("playlistItemData")?.optString("videoId")?.ifEmpty { null }
            ?: nav?.optJSONObject("watchEndpoint")?.optString("videoId")?.ifEmpty { null }
            ?: play?.optString("videoId")?.ifEmpty { null }
            ?: firstRuns[0].optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint")?.optString("videoId")?.ifEmpty { null }
            ?: return null
        val title = firstRuns[0].optString("text"); if (title.isEmpty()) return null
        val parts = splitBySeparator(secondRuns)
        val lead = parts.firstOrNull().orEmpty()
        val hasTypeLabel = parts.size > 1 && lead.size == 1 && lead[0].optJSONObject("navigationEndpoint") == null &&
            Regex("^(song|video|episode)$", RegexOption.IGNORE_CASE).matches(lead[0].optString("text"))
        val meta = if (hasTypeLabel) parts.drop(1) else parts
        val artists = even(meta.getOrNull(0).orEmpty()).map { it.optString("text") }.filter { it.isNotEmpty() }
        if (artists.isEmpty()) return null
        val albumRun = meta.getOrNull(1)?.firstOrNull()
        val album = albumRun?.takeIf { it.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint") != null }?.optString("text")
        val fixed = r.optJSONArray("fixedColumns")?.optJSONObject(0)?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")?.optJSONObject("text")?.let { runsText(it, "runs") }
        val duration = parseTime(meta.lastOrNull()?.firstOrNull()?.optString("text")) ?: parseTime(fixed)
        val art = bestThumb(r.optJSONObject("thumbnail"))
        return Song("yt:$videoId", title, artists.joinToString(", "), album, albumId(albumRun), art.ifEmpty { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }, "yt:$videoId", duration ?: 0)
    }

    private fun albumId(run: JSONObject?): String? = run?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")?.takeIf { it.startsWith("MPRE") }?.let { "yt:$it" }

    /** An official album with its tracks. The rows carry no picture or artist of their own: both are the album's. */
    fun albumBlocking(browseId: String): Album {
        val json = post("browse", web, JSONObject().put("browseId", browseId), "")
        val head = ArrayList<JSONObject>().also { collect(json, "musicResponsiveHeaderRenderer", it) }.firstOrNull() ?: throw ApiProblem(404, "Album not found")
        val name = runsText(head.optJSONObject("title"), "runs")
        val artist = even(runs(head.optJSONObject("straplineTextOne"), "runs")).joinToString(", ") { it.optString("text") }
        val year = runs(head.optJSONObject("subtitle"), "runs").lastOrNull()?.optString("text")?.takeIf { it.length == 4 && it.all(Char::isDigit) }
        val art = bestThumb(head.optJSONObject("thumbnail"))
        val rows = ArrayList<JSONObject>().also { collect(json, "musicResponsiveListItemRenderer", it) }
        val songs = rows.mapNotNull { r ->
            val videoId = r.optJSONObject("playlistItemData")?.optString("videoId").orEmpty()
            val title = runsText(r.optJSONArray("flexColumns")?.optJSONObject(0)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text"), "runs")
            val time = parseTime(runsText(r.optJSONArray("fixedColumns")?.optJSONObject(0)?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")?.optJSONObject("text"), "runs"))
            if (videoId.isEmpty() || title.isEmpty()) null else Song("yt:$videoId", title, artist, name, "yt:$browseId", art, "yt:$videoId", time ?: 0)
        }
        return Album("yt:$browseId", name, artist, art, year, songs)
    }
    suspend fun album(browseId: String): Album = withContext(Dispatchers.IO) { albumBlocking(browseId) }

    fun searchSongsBlocking(query: String, limit: Int = 30): List<Song> {
        val json = post("search", web, JSONObject().put("query", query).put("params", FILTER_SONGS), "")
        return songsIn(json, limit)
    }

    /** The songs of a search answer. The rows are read wherever they stand: what YouTube wraps them in has changed before. */
    internal fun songsIn(json: JSONObject, limit: Int = 30): List<Song> {
        val rows = ArrayList<JSONObject>(); collect(json, "musicResponsiveListItemRenderer", rows)
        return rows.asSequence().mapNotNull(::songFromResponsive).distinctBy { it.ref }.take(limit).toList()
    }

    suspend fun searchSongs(query: String, limit: Int = 30): List<Song> = withContext(Dispatchers.IO) { searchSongsBlocking(query, limit) }

    private data class NextPage(val songs: List<Song>, val automix: JSONObject?)

    private fun songFromPanel(r: JSONObject): Song? {
        val videoId = r.optString("videoId"); val title = runsText(r, "title"); if (videoId.isEmpty() || title.isEmpty()) return null
        val byline = runs(r, "longBylineText"); if (byline.isEmpty()) return null
        val parts = splitBySeparator(byline)
        val artists = even(parts.getOrNull(0).orEmpty()).map { it.optString("text") }.filter { it.isNotEmpty() }
        if (artists.isEmpty()) return null
        val albumRun = parts.getOrNull(1)?.firstOrNull()
        val album = albumRun?.takeIf { it.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint") != null }?.optString("text")
        val duration = parseTime(runsText(r, "lengthText"))
        val thumbs = r.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
        val art = if (thumbs != null && thumbs.length() > 0) thumbs.optJSONObject(thumbs.length() - 1)?.optString("url").orEmpty() else ""
        return Song("yt:$videoId", title, artists.joinToString(", "), album, albumId(albumRun), art.ifEmpty { "https://i.ytimg.com/vi/$videoId/hqdefault.jpg" }, "yt:$videoId", duration ?: 0)
    }

    private fun nextBlocking(videoId: String, playlistId: String? = null, params: String? = null): NextPage {
        val body = JSONObject().put("videoId", videoId).put("isAudioOnly", true)
            .put("enablePersistentPlaylistPanel", true).put("tunerSettingValue", "AUTOMIX_SETTING_NORMAL")
        if (playlistId != null) body.put("playlistId", playlistId)
        if (params != null) body.put("params", params)
        val json = post("next", web, body, "")
        val panel = json.optJSONObject("contents")?.optJSONObject("singleColumnMusicWatchNextResultsRenderer")?.optJSONObject("tabbedRenderer")
            ?.optJSONObject("watchNextTabbedResultsRenderer")?.optJSONArray("tabs")?.optJSONObject(0)?.optJSONObject("tabRenderer")
            ?.optJSONObject("content")?.optJSONObject("musicQueueRenderer")?.optJSONObject("content")?.optJSONObject("playlistPanelRenderer")?.optJSONArray("contents")
            ?: json.optJSONObject("continuationContents")?.optJSONObject("playlistPanelContinuation")?.optJSONArray("contents")
            ?: JSONArray()
        val songs = ArrayList<Song>(); var automix: JSONObject? = null
        for (i in 0 until panel.length()) {
            val c = panel.optJSONObject(i) ?: continue
            c.optJSONObject("playlistPanelVideoRenderer")?.let { songFromPanel(it)?.let { s -> songs.add(s) } }
            c.optJSONObject("automixPreviewVideoRenderer")?.optJSONObject("content")?.optJSONObject("automixPlaylistVideoRenderer")
                ?.optJSONObject("navigationEndpoint")?.optJSONObject("watchPlaylistEndpoint")?.let { automix = it }
        }
        return NextPage(songs, automix)
    }

    fun radioBlocking(videoId: String): List<Song> {
        radios[videoId]?.let { return it }
        val first = nextBlocking(videoId)
        var songs = first.songs
        val mix = first.automix
        if (mix != null) {
            val second = nextBlocking(mix.optString("videoId").ifEmpty { videoId }, mix.optString("playlistId").ifEmpty { null }, mix.optString("params").ifEmpty { null })
            songs = songs + second.songs
        } else if (songs.size <= 1) {
            songs = songs + nextBlocking(videoId, "RDAMVM$videoId").songs
        }
        val seen = HashSet<String>(); seen.add(videoId)
        val out = songs.filter { seen.add(it.ref.removePrefix("yt:")) }.distinctBy { it.ref }
        if (out.isNotEmpty()) radios[videoId] = out
        return out
    }

    suspend fun radio(videoId: String): List<Song> = withContext(Dispatchers.IO) { radioBlocking(videoId) }
    /** One song by its id, as it heads its own queue. Null when YouTube no longer has it. */
    suspend fun song(videoId: String): Song? = withContext(Dispatchers.IO) { nextBlocking(videoId).songs.firstOrNull { it.ref == "yt:$videoId" } }

    private fun streamFor(videoId: String, c: Client, visitor: String): YTStream? {
        val json = post("player", c, JSONObject().put("videoId", videoId).put("contentCheckOk", true).put("racyCheckOk", true), visitor)
        if (json.optJSONObject("playabilityStatus")?.optString("status") != "OK") return null
        val streaming = json.optJSONObject("streamingData") ?: return null
        val formats = streaming.optJSONArray("adaptiveFormats") ?: return null
        var best: JSONObject? = null; var bestScore = -1
        for (i in 0 until formats.length()) {
            val f = formats.optJSONObject(i) ?: continue
            if (!f.optString("mimeType").startsWith("audio/")) continue
            val url = f.optString("url"); if (url.isEmpty()) continue
            val bitrate = f.optInt("bitrate", 0)
            val m4a = f.optString("mimeType").startsWith("audio/mp4")
            val score = bitrate + if (m4a) 100_000 else 0
            if (score > bestScore) { bestScore = score; best = f }
        }
        val f = best ?: return null
        val url = f.optString("url")
        val expire = Regex("[?&]expire=(\\d+)").find(url)?.groupValues?.get(1)?.toLongOrNull()
        val expires = expire?.times(1000) ?: (System.currentTimeMillis() + (streaming.optInt("expiresInSeconds", 21600)) * 1000L)
        return YTStream(url, mapOf("User-Agent" to c.userAgent), expires)
    }

    fun streamBlocking(videoId: String): YTStream {
        val visitor = visitorBlocking()
        for (c in streamClients) {
            val s = runCatching { streamFor(videoId, c, visitor) }.getOrNull()
            if (s != null) return s
        }
        throw ApiProblem(503, "YouTube Music didn't give a playable stream")
    }

    fun resolveBlocking(videoId: String): YTStream {
        val c = streams[videoId]
        if (c != null && c.expiresAtMs - System.currentTimeMillis() > 60_000) return c
        val s = streamBlocking(videoId)
        streams[videoId] = s
        return s
    }
}
