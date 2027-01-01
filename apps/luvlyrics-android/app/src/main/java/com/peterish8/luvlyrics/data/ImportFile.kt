package com.peterish8.luvlyrics.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.strings
import com.peterish8.luvlyrics.core.text
import com.peterish8.luvlyrics.restore.SafeFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest
import java.text.Normalizer
import java.util.zip.ZipInputStream

/** A Spotify "Download your data" file or a CSV, read on this phone. The same rules as packages/shared/import*.ts. */
object ImportFile {
    data class Track(val title: String, val artist: String, val album: String? = null, val seconds: Double? = null)
    data class Listed(val name: String, val sourceId: String?, val tracks: List<Track>) { val identity get() = sourceId ?: name }
    data class Bundle(val source: String, val liked: List<Track> = emptyList(), val playlists: List<Listed> = emptyList(), val skipped: Int = 0, val truncated: Boolean = false) {
        val empty get() = liked.isEmpty() && playlists.all { it.tracks.isEmpty() }
    }
    /** Why a file was turned away, in words the listener may read. */
    class Refused(val text: String) : IOException(text)
    data class Match(val song: Song?, val close: Boolean, val accepted: Boolean, val retryable: Boolean = false)
    class Reply(val index: Int, val song: Song?, val confidence: String, val retryable: Boolean = false)

    private const val TRACKS = 10_000
    private const val LISTS = 200
    private const val TEXT = 200
    private const val ZIP = 20 shl 20
    private const val ENTRY = 5 shl 20
    private const val EXPANDED = 30 shl 20
    private const val ENTRIES = 250
    private const val PLAIN = 5 shl 20
    const val BATCH = 50

    private fun tooLarge() = Refused("That file is too large to import")
    private fun unreadable() = Refused("That file can’t be read. Choose a Spotify ZIP or JSON, or a CSV.")

    fun limit(name: String) = if (name.endsWith(".zip", true)) ZIP else PLAIN

    /** At most [limit] bytes: a file that has more is refused before it fills the memory. */
    fun bytes(from: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream(); val b = ByteArray(64 * 1024)
        while (true) { val n = from.read(b); if (n < 0) return out.toByteArray(); out.write(b, 0, n); if (out.size() > limit) throw tooLarge() }
    }

    fun read(name: String, data: ByteArray): Bundle {
        if (data.size > limit(name)) throw tooLarge()
        val lower = name.lowercase()
        // What the file holds counts for more than its name, which a phone, a mail or a listener may have changed.
        fun starts(vararg b: Int) = data.size >= b.size && b.indices.all { data[it] == b[it].toByte() }
        val packed = starts(0x50, 0x4b, 3, 4); val words = if (packed) "" else text(data).trimStart()
        val bundle = try {
            when {
                packed || lower.endsWith(".zip") -> spotify(unzip(data).ifEmpty { throw Refused("There are no liked songs or playlists in that file") })
                lower.endsWith(".json") || words.startsWith("{") || words.startsWith("[") -> {
                    val json = parse(words)
                    spotify(listOf((if (wanted(name)) name else "YourLibrary.json") to json)).let { if (it.empty) spotify(listOf("Playlist1.json" to json)) else it }
                }
                lower.endsWith(".csv") -> csv(words)
                // A table under another name. Anything else has no title and artist at its top.
                else -> csv(words).takeUnless { it.liked.isEmpty() } ?: throw unreadable()
            }
        } catch (e: Refused) { throw e } catch (e: Exception) { throw unreadable() }
        if (bundle.empty) throw Refused("There are no songs in that file")
        return bundle
    }

    /** The words of a file in whatever way they were written down: with a mark in front as Windows does, in two bytes each, or in the old Western letters. */
    fun text(data: ByteArray): String {
        fun at(i: Int) = data.getOrElse(i) { 1 }.toInt() and 0xff
        val twice = when { at(0) == 0xff && at(1) == 0xfe -> Charsets.UTF_16LE; at(0) == 0xfe && at(1) == 0xff -> Charsets.UTF_16BE; at(0) != 0 && at(1) == 0 && at(3) == 0 -> Charsets.UTF_16LE; at(0) == 0 && at(1) != 0 && at(2) == 0 -> Charsets.UTF_16BE; else -> null }
        val s = if (twice != null) String(data, twice) else try { Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(data)).toString() } catch (_: java.nio.charset.CharacterCodingException) { String(data, charset("windows-1252")) }
        return s.removePrefix("\uFEFF")
    }
    /** Brackets inside brackets: no real export has more than ten, and thousands would run the reader out of room. */
    private fun deep(t: String): Boolean { var d = 0; var quoted = false; var i = 0
        while (i < t.length) { when (val c = t[i]) { '\\' -> if (quoted) i++; '"' -> quoted = !quoted; '{', '[' -> if (!quoted && ++d > 40) return true; '}', ']' -> if (!quoted) d-- ; else -> Unit }; i++ }
        return false
    }
    private fun parse(text: String): Any {
        val t = text.removePrefix("\uFEFF").trim(); if (!t.startsWith("{") && !t.startsWith("[") || deep(t)) throw unreadable()
        return JSONTokener(t).nextValue()
    }
    private fun wanted(name: String): Boolean { val base = name.replace('\\', '/').substringAfterLast('/').lowercase(); return base == "yourlibrary.json" || PLAYLIST_FILE.matches(base) }

    /** Entries are only read into memory, never written to a path. Every byte that comes out counts, wanted or not. */
    private fun unzip(data: ByteArray): List<Pair<String, Any>> {
        // Without its closing record the archive was cut off, and the stream reader would not say so.
        if ((maxOf(0, data.size - 65_557)..data.size - 22).none { data[it] == 0x50.toByte() && data[it + 1] == 0x4b.toByte() && data[it + 2] == 5.toByte() && data[it + 3] == 6.toByte() }) throw unreadable()
        val found = ArrayList<Pair<String, Any>>(); var total = 0L; var count = 0; val b = ByteArray(64 * 1024)
        ZipInputStream(ByteArrayInputStream(data)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break; if (++count > ENTRIES) throw tooLarge()
                val keep = if (wanted(entry.name)) ByteArrayOutputStream() else null; var size = 0L
                while (true) {
                    val n = zip.read(b); if (n < 0) break
                    size += n; total += n; if (total > EXPANDED || (keep != null && size > ENTRY)) throw tooLarge()
                    keep?.write(b, 0, n)
                }
                if (keep != null) found += entry.name to parse(text(keep.toByteArray()))
            }
        }
        return found
    }

    /* ---------- Spotify's own files ---------- */

    private val PLAYLIST_FILE = Regex("playlist(\\d+)\\.json")
    private val PLAYLIST_URI = Regex("spotify:playlist:[A-Za-z0-9]+")
    private val PLAYLIST_ID = Regex("[A-Za-z0-9]{16,}")

    private fun value(v: Any?): String? = (v as? String)?.trim()?.take(TEXT)?.ifEmpty { null }
    private fun artists(v: Any?): String? = value(v)?.let { value(it.split(';').map(String::trim).filter(String::isNotEmpty).joinToString(", ")) }
    private fun marked(o: JSONObject) = !o.isNull("episode") || !o.isNull("localTrack")
    private fun seconds(v: Any?, divide: Double): Double? {
        val n = when (v) { is Number -> v.toDouble(); is String -> v.trim().toDoubleOrNull(); else -> null } ?: return null
        return (n / divide).takeIf { it.isFinite() && it >= 0 && it <= 7200 }
    }
    private fun track(o: JSONObject?): Track? {
        if (o == null || marked(o)) return null
        val title = value(o.opt("trackName")) ?: return null; val artist = artists(o.opt("artistName")) ?: return null
        return Track(title, artist, value(o.opt("albumName")), seconds(o.opt("duration_ms"), 1000.0))
    }

    /** [files] are the export's JSON files by their path: YourLibrary.json and Playlist1.json, Playlist2.json… */
    fun spotify(files: List<Pair<String, Any>>): Bundle {
        val named = files.map { it.first.replace('\\', '/').lowercase() to it.second }
        var skipped = 0; var truncated = false; val liked = ArrayList<Track>(); val lists = ArrayList<Listed>()
        named.firstOrNull { it.first.substringAfterLast('/') == "yourlibrary.json" }?.let { (_, json) ->
            val tracks = (json as? JSONObject)?.optJSONArray("tracks")
            if (tracks == null) skipped++ else for (i in 0 until tracks.length()) {
                val t = track(tracks.optJSONObject(i))
                if (t == null) skipped++ else if (liked.size >= TRACKS) truncated = true else liked += t
            }
        }
        var count = liked.size
        val playlistFiles = named.mapNotNull { f -> PLAYLIST_FILE.matchEntire(f.first.substringAfterLast('/'))?.let { (it.groupValues[1].toLongOrNull() ?: 0L) to f } }.sortedBy { it.first }.map { it.second }
        for ((path, json) in playlistFiles) {
            val all = (json as? JSONObject)?.optJSONArray("playlists"); if (all == null) { skipped++; continue }
            for (i in 0 until all.length()) {
                val p = all.optJSONObject(i); val name = value(p?.opt("name"))
                if (p == null || name == null) { skipped++; continue }
                if (lists.size >= LISTS) { truncated = true; continue }
                val items = p.optJSONArray("items"); if (items == null) skipped++
                val tracks = ArrayList<Track>()
                for (j in 0 until (items?.length() ?: 0)) {
                    val item = items?.optJSONObject(j); val t = if (item == null || marked(item)) null else track(item.optJSONObject("track"))
                    if (t == null) skipped++ else if (count >= TRACKS) truncated = true else { count++; tracks += t }
                }
                val uri = listOf("uri", "playlistUri").firstNotNullOfOrNull { k -> (p.opt(k) as? String)?.takeIf(PLAYLIST_URI::matches) } ?: (p.opt("id") as? String)?.takeIf(PLAYLIST_ID::matches)?.let { "spotify:playlist:$it" }
                // Spotify often leaves the address out; the file and the place in it tell equal names apart.
                lists += Listed(name, uri ?: "spotify-export:$path:$i", tracks)
            }
        }
        return Bundle("spotify-export", liked, lists, skipped, truncated)
    }

    /* ---------- CSV ---------- */

    private class Row(val cells: List<String>, val valid: Boolean)
    private fun rows(text: String, comma: Char): List<Row> {
        val rows = ArrayList<Row>(); var cells = ArrayList<String>(); val field = StringBuilder()
        var quoted = false; var afterQuote = false; var valid = true; var touched = false
        fun finishField() { cells.add(field.toString()); field.setLength(0); afterQuote = false }
        fun finishRow() {
            finishField(); if (touched || cells.any { it.isNotEmpty() } || !valid) rows += Row(cells, valid)
            cells = ArrayList(); quoted = false; valid = true; touched = false
        }
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (quoted) {
                if (c != '"') field.append(c) else if (text.getOrNull(i + 1) == '"') { field.append('"'); i++ } else { quoted = false; afterQuote = true }
            } else if (c == comma) { finishField(); touched = true }
            else if (c == '\r' || c == '\n') { finishRow(); if (c == '\r' && text.getOrNull(i + 1) == '\n') i++ }
            else if (c == '"') { if (field.isEmpty() && !afterQuote) { quoted = true; touched = true } else { valid = false; field.append(c) } }
            else { if (afterQuote && !c.isWhitespace()) valid = false; field.append(c); if (!c.isWhitespace()) touched = true }
            i++
        }
        if (quoted) valid = false
        if (touched || field.isNotEmpty() || cells.isNotEmpty() || !valid) finishRow()
        return rows
    }
    private val SPACES = Regex("\\s+")
    private fun header(s: String) = s.trim().lowercase().replace(SPACES, " ")

    fun csv(text: String): Bundle {
        // Spreadsheets of some countries, and a table copied out of one, part their cells otherwise.
        val top = text.lineSequence().firstOrNull().orEmpty(); val rows = rows(text.removePrefix("\uFEFF"), listOf(',', ';', '\t').maxBy { c -> top.count { it == c } }); val head = rows.firstOrNull()?.takeIf { it.valid }?.cells?.map(::header) ?: return Bundle("csv", skipped = 1)
        fun column(vararg names: String) = head.indexOfFirst { it in names }
        val title = column("title", "track name", "name"); val artist = column("artist", "artist name(s)", "artists")
        val album = column("album", "album name"); val length = column("duration", "duration (ms)")
        if (title < 0 || artist < 0) return Bundle("csv", skipped = 1)
        val millis = head.getOrNull(length).orEmpty().let { "(ms)" in it || it == "duration ms" }
        val liked = ArrayList<Track>(); var skipped = 0; var truncated = false
        for (row in rows.drop(1)) {
            if (row.cells.all { it.isBlank() }) continue
            val t = value(row.cells.getOrNull(title)); val a = artists(row.cells.getOrNull(artist))
            if (!row.valid || t == null || a == null) skipped++ else if (liked.size >= TRACKS) truncated = true
            else liked += Track(t, a, value(row.cells.getOrNull(album)), row.cells.getOrNull(length)?.takeIf { it.isNotBlank() }?.let { seconds(it, if (millis) 1000.0 else 1.0) })
        }
        return Bundle("csv", liked, skipped = skipped, truncated = truncated)
    }

    /* ---------- which songs, and matching them ---------- */

    private val LABEL = Regex("""[(\[]\s*(?:from\s+|official\s+(?:video|audio)|lyrics?\b)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    private val CREDITS = Regex(""",|&| feat\.? | ft\.? | x """, RegexOption.IGNORE_CASE)
    private val MARKS = Regex("[^\\p{L}\\p{M}\\p{N}]+")
    private fun flat(s: String) = Normalizer.normalize(s, Normalizer.Form.NFKC).lowercase().replace(MARKS, " ").trim()
    fun credited(artist: String): List<String> = artist.split(CREDITS).map(String::trim).filter(String::isNotEmpty).distinctBy { it.lowercase() }
    fun key(title: String, artist: String) = flat(title.replace(LABEL, " ")) + "|" + credited(artist).map(::flat).sorted().joinToString(",")

    /** The tracks the choice covers, one per identity, liked songs first. */
    fun chosen(bundle: Bundle, liked: Boolean, lists: Set<String>): LinkedHashMap<String, Track> {
        val out = LinkedHashMap<String, Track>()
        fun add(t: Track) { out.getOrPut(key(t.title, t.artist)) { t } }
        if (liked) bundle.liked.forEach(::add)
        bundle.playlists.filter { it.identity in lists }.forEach { it.tracks.forEach(::add) }
        return out
    }

    fun playlistId(source: String, name: String, sourceId: String?) =
        "import-" + MessageDigest.getInstance("SHA-256").digest("$source:${sourceId ?: name}".toByteArray()).joinToString("") { "%02x".format(it) }.take(12)

    /** What the accepted matches add to the library. Bringing the same file again fills the same playlists. */
    fun crate(bundle: Bundle, liked: Boolean, lists: Set<String>, results: Map<String, Match>, now: Long): Crate {
        fun found(t: Track): Song? = results[key(t.title, t.artist)]?.takeIf { it.accepted && !it.retryable }?.song
        val likes = if (liked) bundle.liked.mapNotNull(::found).distinctBy { it.ref } else emptyList()
        val playlists = bundle.playlists.filter { it.identity in lists }.map { p -> p to p.tracks.mapNotNull(::found).distinctBy { it.ref } }.filter { it.second.isNotEmpty() }
        return Crate(
            songs = (likes + playlists.flatMap { it.second }).distinctBy { it.ref }.map { SongRow.of(it) },
            likes = likes.map { it.ref to now },
            // The library lists the newest first, so the file's first playlist is made last.
            lists = playlists.mapIndexed { i, (p, songs) -> Crate.Listed(playlistId(bundle.source, p.name, p.sourceId), p.name.take(100), null, null, now - i * 1000L, false, songs.map { it.ref }) },
        )
    }

    /**
     * Sends [keys] in batches. A refusal for going too fast is waited out, and rows the catalog could not look up just then are
     * asked for twice more. False when the server can't be reached: what was matched is kept.
     */
    suspend fun match(
        keys: List<String>, tracks: Map<String, Track>, send: suspend (List<Track>) -> List<Reply>,
        onBatch: suspend (Map<String, Match>) -> Unit, sleep: suspend (Long) -> Unit = { delay(it) },
    ): Boolean {
        for (batch in keys.chunked(BATCH)) {
            val asked = batch.map { tracks.getValue(it) }; var replies: List<Reply>? = null; var attempt = 0
            while (replies == null) {
                try { replies = send(asked) } catch (e: ApiProblem) { if (e.code != 429 || ++attempt >= 5) return false; sleep(10_000) }
            }
            val by = replies.associateBy { it.index }.toMutableMap()
            fun waiting() = batch.indices.filter { by[it]?.retryable == true }
            var turn = 0
            while (turn < 2 && waiting().isNotEmpty()) {
                val again = waiting(); sleep(500L * ++turn)
                try { for (r in send(again.map { asked[it] })) again.getOrNull(r.index)?.let { by[it] = Reply(it, r.song, r.confidence, r.retryable) } }
                catch (e: ApiProblem) { if (e.code != 429) break }
            }
            onBatch(batch.indices.associate { i ->
                val r = by[i]; val exact = r?.song != null && r.confidence == "exact"
                batch[i] to Match(r?.song, r?.song != null && !exact, exact && r?.retryable != true, r?.retryable == true)
            })
        }
        return true
    }

    fun replies(data: JSONObject?): List<Reply> = data?.optJSONArray("results").objects().map { o ->
        Reply(o.optInt("index", -1), o.optJSONObject("song")?.let(Song::fromSnapshot), o.optString("confidence"), o.optBoolean("retryable"))
    }
    fun body(tracks: List<Track>): JSONObject = JSONObject().put("tracks", JSONArray().also { a -> tracks.forEach { a.put(json(it)) } })

    /* ---------- keeping a job ---------- */

    private fun json(t: Track) = JSONObject().put("title", t.title).put("artist", t.artist).putOpt("album", t.album).putOpt("durationSec", t.seconds)
    private fun trackOf(o: JSONObject) = Track(o.optString("title"), o.optString("artist"), o.text("album"), if (o.has("durationSec")) o.optDouble("durationSec") else null)
    private fun array(tracks: List<Track>) = JSONArray().also { a -> tracks.forEach { a.put(json(it)) } }
    fun json(b: Bundle): JSONObject = JSONObject().put("source", b.source).put("skipped", b.skipped).put("truncated", b.truncated).put("liked", array(b.liked))
        .put("playlists", JSONArray().also { a -> b.playlists.forEach { a.put(JSONObject().put("name", it.name).putOpt("sourceId", it.sourceId).put("tracks", array(it.tracks))) } })
    fun bundleOf(o: JSONObject) = Bundle(o.optString("source"), o.optJSONArray("liked").objects().map(::trackOf),
        o.optJSONArray("playlists").objects().map { Listed(it.optString("name"), it.text("sourceId"), it.optJSONArray("tracks").objects().map(::trackOf)) }, o.optInt("skipped"), o.optBoolean("truncated"))
    fun json(results: Map<String, Match>): JSONArray = JSONArray().also { a -> results.forEach { (k, m) -> a.put(JSONObject().put("k", k).putOpt("song", m.song?.json()).put("close", m.close).put("accepted", m.accepted).put("retryable", m.retryable)) } }
    fun resultsOf(a: JSONArray?): Map<String, Match> = a.objects().associate { it.optString("k") to Match(it.optJSONObject("song")?.let(Song::restore), it.optBoolean("close"), it.optBoolean("accepted"), it.optBoolean("retryable")) }
}

/**
 * The file import as a job of the app, so leaving the page does not stop it. What was read and what was matched are written
 * after every batch, under the account that began it. The file itself never leaves the phone.
 */
class Importer(private val context: Context, private val scope: CoroutineScope, private val api: Api, private val library: Library, private val files: SafeFiles, private val who: () -> String) {
    enum class Step { Choose, Preview, Matching, Review, Saving, Done }
    var step by mutableStateOf(Step.Choose); private set
    var bundle by mutableStateOf<ImportFile.Bundle?>(null); private set
    var liked by mutableStateOf(true); private set
    var lists by mutableStateOf<Set<String>>(emptySet()); private set
    var results by mutableStateOf<Map<String, ImportFile.Match>>(emptyMap()); private set
    var done by mutableStateOf(0); private set
    var total by mutableStateOf(0); private set
    var problem by mutableStateOf<String?>(null); private set
    var reading by mutableStateOf(false); private set
    var brought by mutableStateOf<Brought?>(null); private set
    private var tracks: Map<String, ImportFile.Track> = emptyMap()
    private var owner: String? = null
    private var job: Job? = null
    private val disk = Dispatchers.IO.limitedParallelism(1)

    /** Songs the choice covers. */
    val wanted: Int get() = bundle?.let { ImportFile.chosen(it, liked, lists).size } ?: 0
    fun track(key: String): ImportFile.Track? = tracks[key]

    /** Shows the job of whoever is signed in now, and nobody else's. */
    fun look() {
        val now = who(); if (now == owner) return
        job?.cancel(); clear(); owner = now; if (now.isEmpty()) return
        job = scope.launch {
            val saved = withContext(disk) {
                val head = files.read(FILE)?.takeIf { it.optString("owner") == now } ?: return@withContext null
                val state = files.read(STATE)?.takeIf { it.optString("owner") == now }
                Triple(ImportFile.bundleOf(head.getJSONObject("bundle")), state, ImportFile.resultsOf(state?.optJSONArray("results")))
            } ?: return@launch
            val (b, state, r) = saved
            bundle = b; liked = state?.optBoolean("liked", true) ?: true
            lists = state?.optJSONArray("lists")?.strings()?.toSet() ?: b.playlists.mapTo(HashSet()) { it.identity }
            tracks = ImportFile.chosen(b, liked, lists); results = r
            total = tracks.size; done = tracks.keys.count { r[it]?.retryable == false }
            step = if (state?.optBoolean("reviewing") == true) Step.Review else Step.Preview
        }
    }

    fun open(uri: Uri) {
        look(); val mine = owner; job?.cancel(); problem = null; reading = true
        job = scope.launch {
            try {
                val b = withContext(Dispatchers.IO) {
                    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: uri.lastPathSegment.orEmpty()
                    val data = (context.contentResolver.openInputStream(uri) ?: throw IOException()).use { ImportFile.bytes(it, ImportFile.limit(name)) }
                    ImportFile.read(name, data)
                }
                if (mine != who()) return@launch
                bundle = b; liked = b.liked.isNotEmpty(); lists = b.playlists.mapTo(HashSet()) { it.identity }; results = emptyMap(); brought = null; step = Step.Preview
                withContext(disk) { files.drop(STATE); files.write(FILE, JSONObject().put("owner", mine).put("bundle", ImportFile.json(b)).toString()) }
            } catch (e: ImportFile.Refused) { problem = e.text } catch (e: IOException) { problem = "That file can’t be opened" } catch (e: SecurityException) { problem = "That file can’t be opened" }
        }.also { j -> j.invokeOnCompletion { if (job === j) reading = false } }
    }

    fun toggleLiked() { liked = !liked }
    fun toggleList(identity: String) { lists = if (identity in lists) lists - identity else lists + identity }
    fun toggle(key: String) { val m = results[key] ?: return; results = results + (key to m.copy(accepted = !m.accepted)); scope.launch { keep(true) } }
    fun acceptAll() { results = results.mapValues { (_, m) -> if (m.song != null && !m.retryable) m.copy(accepted = true) else m }; scope.launch { keep(true) } }

    fun match() {
        val b = bundle ?: return; if (step == Step.Matching || who() != owner) return
        tracks = ImportFile.chosen(b, liked, lists); if (tracks.isEmpty()) return
        results = results.filterKeys { it in tracks }
        val missing = tracks.keys.filter { results[it]?.retryable != false }
        total = tracks.size; done = total - missing.size; problem = null; step = Step.Matching
        job = scope.launch {
            keep(false)
            val ok = ImportFile.match(missing, tracks, { batch -> ImportFile.replies(api.ask("/api/import/match", body = ImportFile.body(batch), own = true) as? JSONObject) }, { found ->
                results = results + found; done += found.size; keep(false)
            })
            if (ok) { step = Step.Review; keep(true) } else { step = Step.Preview; problem = "Matching paused. What was found is kept here; continue when your connection is back." }
        }
    }
    fun stop() { if (step != Step.Matching) return; job?.cancel(); step = Step.Preview }

    fun save() {
        val b = bundle ?: return; if (step != Step.Review || who() != owner) return
        step = Step.Saving; problem = null
        val crate = ImportFile.crate(b, liked, lists, results, System.currentTimeMillis())
        job = scope.launch {
            try { brought = library.bring(crate) } catch (e: android.database.SQLException) { step = Step.Review; problem = "That couldn’t be saved. Check the phone’s free space and try again."; return@launch }
            step = Step.Done
            withContext(disk) { files.drop(FILE); files.drop(STATE) }
            seed(crate)
        }
    }
    /** Tells the account which artists the import was full of, so suggestions start somewhere. It can be lost without harm. */
    private suspend fun seed(crate: Crate) {
        val counts = crate.songs.mapNotNull { ImportFile.credited(it.artist).firstOrNull()?.take(200) }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(500)
        if (counts.isEmpty()) return
        try { api.ask("/api/me/taste/import-seed", body = JSONObject().put("artists", JSONArray().also { a -> counts.forEach { a.put(JSONObject().put("name", it.key).put("count", it.value)) } }), own = true) } catch (_: ApiProblem) { }
    }

    fun startOver() { job?.cancel(); clear(); scope.launch(disk) { files.drop(FILE); files.drop(STATE) } }

    private fun clear() { step = Step.Choose; bundle = null; results = emptyMap(); tracks = emptyMap(); problem = null; brought = null; reading = false; done = 0; total = 0 }
    private suspend fun keep(reviewing: Boolean) {
        val o = owner ?: return; val r = results; val l = liked; val p = lists
        withContext(disk) { runCatching { files.write(STATE, JSONObject().put("owner", o).put("liked", l).put("lists", JSONArray(p.toList())).put("reviewing", reviewing).put("results", ImportFile.json(r)).toString()) } }
    }

    private companion object { const val FILE = "import-file.json"; const val STATE = "import-state.json" }
}
