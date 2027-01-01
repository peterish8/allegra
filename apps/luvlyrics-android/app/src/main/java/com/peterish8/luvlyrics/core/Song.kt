package com.peterish8.luvlyrics.core

import com.peterish8.luvlyrics.BuildConfig
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

/**
 * One track. [ref] is its only identity in this app and across devices: "saavn:<id>", "gaana:<id>", "local:<MediaStore id>"
 * for a song found on the phone, or "file:<old id>" for one brought over from the previous LuvLyrics. [duration] is in seconds.
 */
data class Song(
    val ref: String, val title: String, val artist: String, val album: String? = null, val albumId: String? = null,
    val artwork: String = "", val stream: String = "", val duration: Int = 0, val language: String? = null,
    /** The web picture, kept when [artwork] is a file on this phone: other devices can only load this one. */
    val web: String = "",
) {
    /** "Badass (From "Leo")" is the song Badass. */
    val name: String by lazy(LazyThreadSafetyMode.NONE) { title.replace(FROM, "").trim().ifEmpty { title } }
    /** The song without what this recording of it is: "Something (Acoustic)" is looked for as Something. */
    val bare: String get() = name.replace(ASIDE, "").trim().ifEmpty { name }
    /** At most two artists, for a row. */
    val by: String by lazy(LazyThreadSafetyMode.NONE) { artist.split(", ").let { if (it.size > 2) it.take(2).joinToString(", ") else artist }.ifBlank { "Unknown artist" } }
    val leadArtist: String get() = artist.substringBefore(", ").substringBefore(" & ").trim()
    /** Only this phone has it: it never goes to the server and other devices cannot play it. */
    val onPhone: Boolean get() = ref.startsWith("local:") || ref.startsWith("file:")
    /** The id Allegra's API takes: bare for Saavn, qualified for anyone else. */
    val apiId: String get() = ref.removePrefix("saavn:")
    val url: String get() = absolute(stream)
    fun art(size: Int): String = if (".mzstatic.com/" in artwork) artwork.replace(STORE, if (size <= 150) "/200x200bb." else "/600x600bb.") else absolute(artwork.replace(SIZE, if (size <= 150) "-150x150." else "-500x500."))

    fun json(): JSONObject = JSONObject().put("ref", ref).put("title", title).put("artist", artist).putOpt("album", album).putOpt("albumId", albumId)
        .put("artwork", artwork).put("stream", stream).put("duration", duration).putOpt("language", language)
        .putOpt("web", web.ifEmpty { null })

    /** The cover anyone else can load, or "". */
    val sharedArtwork: String get() = shareable(artwork, web)

    /** What another device needs to show and find this song. Never call it for a song only this phone has. */
    fun snapshot(): JSONObject = JSONObject().put("ref", ref).put("title", title).put("artist", artist).putOpt("album", album)
        .put("artwork", sharedArtwork).put("duration", duration)

    companion object {
        private val FROM = Regex("""\s*[(\[]\s*from\s[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
        private val ASIDE = Regex("""\s*(?:\([^)]*\)|\[[^\]]*])""")
        /** The same hosts and rule as packages/shared/artwork.ts: these serve https as well, so an http link to one is upgraded. */
        private val UPGRADABLE = Regex("""^http://(?:[a-z0-9-]+\.)*(?:saavncdn\.com|gaanacdn\.com|ytimg\.com|googleusercontent\.com|mzstatic\.com)/""", RegexOption.IGNORE_CASE)
        private val LINK = Regex("""^https://[^/?#@]+(?:[/?#].*)?$""", RegexOption.IGNORE_CASE)
        private fun shareable(vararg covers: String): String = covers.map { c -> c.trim().let { if (UPGRADABLE.containsMatchIn(it)) "https" + it.substring(4) else it } }
            .firstOrNull { it.length <= 2048 && it.none(Char::isWhitespace) && LINK.matches(it) }.orEmpty()
        private val SIZE =Regex("""-(?:50|150|500)x(?:50|150|500)\.""")
        /** Apple's image host names the size last. */
        private val STORE = Regex("""/\d+x\d+bb\.""")
        private fun absolute(path: String) = if (path.startsWith("/api/") || path.startsWith("/art/")) BuildConfig.API_URL + path else path

        /** Saavn songs play through the Worker: old relay links (/api/stream/...) become js:<id>, with the song's name for a YouTube fallback. */
        private fun workerStream(ref: String, stream: String, title: String = "", artist: String = ""): String {
            if (!ref.startsWith("saavn:")) return stream
            val id = ref.removePrefix("saavn:")
            if (!(stream.isEmpty() || stream.startsWith("/api/stream/"))) return stream
            val q = listOf(title, artist.substringBefore(',')).joinToString(" ").trim()
            return "js:$id" + if (q.isNotEmpty()) "?q=" + URLEncoder.encode(q, "UTF-8") else ""
        }

        /** A row from the server. Only our own stream route is ever played. */
        fun of(o: JSONObject): Song? {
            val id = o.optString("id"); val stream = o.optString("streamUrl")
            if (id.isEmpty() || !stream.startsWith("/api/stream/")) return null
            val ref = if (':' in id) id else "${o.optString("source", "Saavn").lowercase()}:$id"
            val title = o.optString("title"); val artist = o.optString("artist")
            return Song(ref, title, artist, o.text("album"), o.text("albumId"), o.optString("artwork"), workerStream(ref, stream, title, artist), seconds(o), o.text("language"))
        }

        /** A row this phone wrote itself. */
        fun restore(o: JSONObject): Song? {
            val ref = o.optString("ref"); if (ref.isEmpty()) return null
            val title = o.optString("title"); val artist = o.optString("artist")
            return Song(ref, title, artist, o.text("album"), o.text("albumId"), o.optString("artwork"), workerStream(ref, o.optString("stream"), title, artist), seconds(o), o.text("language"), o.optString("web"))
        }

        /** What another device or the account said about a song. Saavn plays through the Worker; others keep our route. */
        fun fromSnapshot(o: JSONObject): Song? {
            val ref = o.optString("ref"); val provider = ref.substringBefore(':', ""); val id = ref.substringAfter(':', "")
            if ((provider !in CATALOGS && provider != "yt") || id.isEmpty()) return null
            val title = o.optString("title"); val artist = o.optString("artist")
            return Song(ref, title, artist, o.text("album"), null, o.optString("artwork"),
                when (provider) { "saavn" -> workerStream(ref, "", title, artist); "yt" -> ref; else -> "/api/stream/$ref" }, seconds(o))
        }

        fun list(a: JSONArray?): List<Song> = a.objects().mapNotNull(::of)
        fun restoreList(a: JSONArray?): List<Song> = a.objects().mapNotNull(::restore)
        private fun seconds(o: JSONObject) = o.optDouble("duration", 0.0).let { if (it.isFinite() && it > 0) it.toInt() else 0 }
        private val CATALOGS = setOf("saavn", "gaana")
    }
}

fun List<Song>.json(): JSONArray = JSONArray().also { a -> forEach { a.put(it.json()) } }
fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).ifEmpty { null }
fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)
fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else (0 until length()).map(::optString).filter(String::isNotEmpty)

/** 214 → "3:34". */
fun clock(seconds: Int): String { val s = seconds.coerceAtLeast(0); return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }
/** 1 song, 12 songs. */
fun countOf(n: Int, one: String): String = if (n == 1) "1 $one" else "$n ${one}s"

/** A catalog album: as a list shows it, or whole with its songs. */
data class Album(val id: String, val name: String, val artist: String, val artwork: String, val year: String?, val songs: List<Song> = emptyList())
/** An artist as a face. */
data class Face(val name: String, val image: String?)
data class ArtistPage(val name: String, val image: String?, val followers: Long?, val bio: String?, val songs: List<Song>, val albums: List<Album>, val similar: List<Face>)
