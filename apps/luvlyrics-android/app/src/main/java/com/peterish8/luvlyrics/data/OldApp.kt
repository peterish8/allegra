package com.peterish8.luvlyrics.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.peterish8.luvlyrics.core.Lyrics
import com.peterish8.luvlyrics.core.Exit
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Words
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.strings
import com.peterish8.luvlyrics.core.text
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.time.Instant

/**
 * What the React Native LuvLyrics left behind, for the build that is installed over it. Nothing the listener made is ever written,
 * moved or deleted: the databases are read from copies, and downloads stay where they are and are pointed at. Its choices come along
 * where the listener had made one, its queue comes back paused, and only its two caches are cleared once everything has arrived:
 * songs it had streamed, up to 2 GB that this app cannot read and that Android may clear at any time.
 */
class OldApp(private val context: Context, private val library: Library, private val settings: Settings) {
    /** What was playing there: the songs, which one, its second and the name of the list. */
    class Left(val songs: List<Song>, val at: Int, val second: Float)
    class Result(val songs: Int, val likes: Int, val playlists: Int, val problem: String? = null)

    private val database = File(context.filesDir, "SQLite/lyricflow.db")
    private val storage = context.getDatabasePath("RKStorage")
    private val state = context.getSharedPreferences("oldapp", Context.MODE_PRIVATE)
    private val turn = Mutex()
    private var left: Left? = null

    var busy by mutableStateOf(false); private set
    var last by mutableStateOf<Result?>(null); private set
    /** There is something to bring, and it has not all arrived yet. */
    val waiting: Boolean get() = !state.getBoolean("done", false) && database.exists()

    /** Safe to call again: the library only takes what it does not have yet. Done is written only once everything is found in it. */
    suspend fun bring(resume: (Left) -> Unit = {}): Result = turn.withLock {
        busy = true
        try {
            left = null
            val (result, kept) = withContext(Dispatchers.IO) { carry() }
            // Settings and the queue are screen state, so they are set back on the caller's thread.
            if (result.problem == null) {
                apply(kept); left?.let(resume); state.edit().putBoolean("done", true).putBoolean("streamed", !storage.exists() || kept.isNotEmpty()).apply()
                withContext(Dispatchers.IO) { for (name in listOf("stream-cache", "luvs-http")) File(context.cacheDir, name).deleteRecursively() }
            }
            last = result; result
        } finally { busy = false }
    }

    /** The result, and the old app's stored settings for [apply]. */
    private suspend fun carry(): Pair<Result, Map<String, String>> {
        val work = File(context.cacheDir, "oldapp")
        return try {
            work.deleteRecursively(); work.mkdirs()
            val kept = if (storage.exists()) runCatching { copy(storage, work).use(::pairs) }.getOrNull().orEmpty() else emptyMap()
            val crate = copy(database, work).use { read(it, kept) }
            library.bring(crate)
            val here = library.pack()
            val songs = crate.songs.count { library.row(it.ref) != null }
            val liked = here.likes.mapTo(HashSet()) { it.first }; val likes = crate.likes.count { it.first in liked }
            val lists = crate.lists.count { l -> here.lists.any { (it.id == l.id || it.name == l.name) && it.refs.containsAll(l.refs) } }
            if (songs < crate.songs.size || likes < crate.likes.size || lists < crate.lists.size) {
                val missing = listOfNotNull("songs".takeIf { songs < crate.songs.size }, "likes".takeIf { likes < crate.likes.size }, "playlists".takeIf { lists < crate.lists.size }).joinToString(", ")
                Result(songs, likes, lists, "Some $missing didn’t arrive. LuvLyrics will try again.") to kept
            } else Result(songs, likes, lists) to kept
        } catch (e: IOException) { failed() } catch (e: android.database.SQLException) { failed() } finally { work.deleteRecursively() }
    }
    private fun failed() = Result(0, 0, 0, "Your old library couldn’t be read. Free some space on the phone and try again.") to emptyMap<String, String>()

    /** The database and what SQLite keeps beside it, so changes not yet folded in are read too. */
    private fun copy(from: File, into: File): SQLiteDatabase {
        if (!from.exists()) throw IOException("Nothing to read")
        for (tail in listOf("", "-wal", "-shm", "-journal")) File(from.path + tail).takeIf { it.exists() }?.copyTo(File(into, from.name + tail), true)
        // The default answer to a damaged file is to delete it; this one only reports it.
        return SQLiteDatabase.openDatabase(File(into, from.name).path, null, SQLiteDatabase.OPEN_READWRITE) { }
    }

    private fun pairs(db: SQLiteDatabase): Map<String, String> = buildMap { db.each("SELECT key, value FROM catalystLocalStorage") { val k = str("key"); val v = str("value"); if (k != null && v != null) put(k, v) } }
    private fun Map<String, String>.json(key: String): JSONObject? = get(key)?.let { runCatching { JSONObject(it) }.getOrNull() }
    /** A zustand store is kept as {"state":…,"version":n}. */
    private fun Map<String, String>.stored(key: String): JSONObject? = json(key)?.optJSONObject("state")

    private fun delay(kept: Map<String, String>): Double {
        val saved = kept.json("lyricflow-settings") ?: return 0.0; val d = saved.optJSONObject("state")?.optDouble("lyricsDelay", 0.0) ?: 0.0
        // -1.2 was once the default; before version 5 it was never a choice.
        return if (!d.isFinite() || (saved.optInt("version") < 5 && kotlin.math.abs(d + 1.2) < 1e-6)) 0.0 else d.coerceIn(-15.0, 15.0)
    }

    private fun apply(kept: Map<String, String>) {
        // The old app had no quality or Wi-Fi choice to bring.
        kept.stored("lyricflow-settings")?.let {
            if (it.has("lyricsSize")) settings.lyricSize(it.optInt("lyricsSize"))
            if (it.has("lyricsAlign")) settings.lyricsCentred(it.optString("lyricsAlign") == "center")
            // Only what the listener had changed there. What was the old app's own idea stays this app's own idea.
            if (!it.optBoolean("autoScrollPlainLyrics", true)) settings.plainScroll(false); if (!it.optBoolean("keepScreenOn", true)) settings.stayOn(false)
            if (!it.optBoolean("autoQueueRefill", true)) settings.autoplay(false); if (!it.optBoolean("listeningStats", true)) settings.learning(false)
            if (!it.optBoolean("hapticsEnabled", true)) settings.haptics(false); if (!it.optBoolean("canvasEnabled", true)) settings.canvas(false)
            if (it.optString("reduceEffects") == "on") settings.lessMotion(true); it.text("libraryStartTab")?.takeIf { t -> t != "Songs" }?.let(settings::libraryShelf)
            it.text("libraryHoldPlaylistId")?.let(settings::holdPlaylist); it.optJSONArray("widgetPinnedPlaylistIds").strings().takeIf { l -> l.isNotEmpty() }?.let(settings::pinned)
            KEEP[it.optString("streamCacheLimitMb")]?.let(settings::cacheMb)
            // The permission belongs to the app's name on this phone, so it outlives the change of app. Without it the folder means nothing.
            it.text("downloadDirectoryUri")?.takeIf { f -> context.contentResolver.persistedUriPermissions.any { p -> "${p.uri}" == f && p.isWritePermission } }?.let(settings::folder)
        }
        val languages = kept.json("@reels_preferences")?.optJSONArray("preferredLanguages") ?: return
        val chosen = (0 until languages.length()).mapNotNull { i ->
            val o = languages.optJSONObject(i)
            if (o == null) languages.optString(i) else o.optString("language").takeIf { o.optInt("weight") > 0 }
        }.map { it.lowercase() }.filter { it in Settings.LANGUAGES }
        if (chosen.isNotEmpty()) settings.languages(chosen)
    }

    /* ---------- reading ---------- */

    private class Old(val id: String, val ref: String, val modified: Long)

    private fun read(db: SQLiteDatabase, kept: Map<String, String>): Crate {
        val songs = LinkedHashMap<String, SongRow>(); val ids = HashMap<String, String>(); val likes = LinkedHashMap<String, Long>(); val own = ArrayList<Old>()
        // The same song can be there as a download and as a streamed row: the one with the file wins.
        fun put(row: SongRow) { val was = songs[row.ref]; if (was == null) songs[row.ref] = row else songs[row.ref] = (if (was.file == null && row.file != null) row else was).copy(saved = was.saved || row.saved, playlistOnly = was.playlistOnly && row.playlistOnly) }

        // Without the songs there is no library to speak of, so this one table may not be skipped.
        db.each("SELECT * FROM songs") {
            val id = str("id") ?: return@each; val row = song(id); ids[id] = row.ref; put(row)
            val modified = time(str("date_modified"))
            own += Old(id, row.ref, modified)
            if (long("is_liked") == 1L) likes.getOrPut(row.ref) { modified }
        }

        /** A song the account knew and this phone never downloaded. */
        fun Cursor.online(): String? {
            val ref = catalog(str("ref")) ?: return null; ids["stream:$ref"] = ref
            if (ref !in songs) put(SongRow.of(Song(ref, str("title").orEmpty(), str("artist").orEmpty(), str("album"), null, str("artwork").orEmpty(), stream(ref), long("duration").toInt())))
            return ref
        }
        optional { db.each("SELECT * FROM liked_online_songs") { val ref = online() ?: return@each; likes.getOrPut(ref) { long("liked_at") } } }

        val offline = kept.stored("lyricflow-settings")?.optJSONArray("offlinePlaylistIds").strings().toSet()
        val lists = ArrayList<Crate.Listed>()
        optional {
            db.each("SELECT * FROM playlists ORDER BY sort_order, date_created") {
                val id = str("id") ?: return@each
                class Item(val id: String, val ref: String, val at: Long)
                val items = ArrayList<Item>()
                optional { db.each("SELECT * FROM playlist_songs WHERE playlist_id = ? ORDER BY sort_order, added_at DESC", id) { val s = str("song_id") ?: return@each; ids[s]?.let { items += Item(s, it, time(str("added_at"))) } } }
                optional { db.each("SELECT * FROM playlist_online_songs WHERE playlist_id = ? ORDER BY added_at", id) { val ref = online() ?: return@each; items += Item("stream:$ref", ref, long("added_at")) } }
                // The old Liked songs list is this app's likes, not a playlist.
                if (long("is_default") == 1L) { for (i in items) likes.getOrPut(i.ref) { i.at }; return@each }
                val order = HashMap<String, Int>()
                optional { db.each("SELECT song_id, position FROM playlist_item_order WHERE playlist_id = ?", id) { str("song_id")?.let { order[it] = long("position").toInt() } } }
                val refs = items.sortedBy { order[it.id] ?: Int.MAX_VALUE }.map { it.ref }.distinct()
                val cover = str("cover_image_uri")?.let { if (it.startsWith("https://")) it else found(it, 1)?.first }
                lists += Crate.Listed(id, str("name").orEmpty().ifBlank { "Playlist" }.take(100), str("description"), cover, time(str("date_created")), id in offline, refs)
            }
        }

        val plays = ArrayList<PlayRow>()
        optional {
            var after = 0L
            do {
                var read = 0
                db.each("SELECT * FROM listen_log WHERE id > ? ORDER BY id LIMIT $CHUNK", "$after") {
                    read++; after = long("id")
                    val id = str("song_id").orEmpty()
                    val ref = catalog(str("ref")) ?: ids[id] ?: catalog(id.removePrefix("stream:").takeIf { id.startsWith("stream:") }) ?: return@each
                    val length = double("duration_sec").toInt()
                    if (ref !in songs) { if (ref.startsWith("file:") || ref.startsWith("local:")) return@each; put(SongRow.of(Song(ref, str("title").orEmpty(), str("artist").orEmpty(), str("album"), null, str("artwork").orEmpty().takeIf { it.startsWith("https://") }.orEmpty(), stream(ref), length))) }
                    val at = long("started_at"); val heard = double("heard_sec")
                    if (at > 0) plays += PlayRow(owner = "", ref = ref, startedAt = at, heardSec = heard, positionSec = heard, durationSec = length, exit = str("exit") ?: "ended", origin = "old")
                }
            } while (read == CHUNK)
        }

        streamed(kept, songs, plays)

        val lyrics = LinkedHashMap<String, LyricsRow>(); val shift = (delay(kept) * 1000).toInt()
        optional {
            for (o in own) {
                if (o.ref in lyrics) continue
                val body = words(db, o.id) ?: continue
                lyrics[o.ref] = LyricsRow(o.ref, body.toString(), true, shift, at = o.modified)
            }
        }

        val searches = kept.stored("luvlyrics-search-history")?.optJSONArray("recent").strings().let { recent ->
            val now = System.currentTimeMillis()
            recent.mapIndexed { i, t -> SearchRow("", Words.key(t), t.trim(), now - i * 1000L, 1) }.filter { it.key.isNotEmpty() }
        }
        val follows = kept.stored("luvlyrics-followed-artists")?.optJSONArray("artists").objects().map { FollowRow("", it.optString("name"), it.text("thumbnail"), it.optLong("followedAt")) }.filter { it.name.isNotEmpty() }
        left = optionally { queue(songs, ids) }
        return Crate(songs.values.toList(), likes.map { it.key to it.value }, lists, plays, searches, follows, lyrics.values.toList())
    }

    /** What was only streamed is in the old app's Stream history, not in listen_log. Each counts as heard for five seconds: enough to be recent, not enough to be a most played. */
    private fun streamed(kept: Map<String, String>, songs: LinkedHashMap<String, SongRow>, plays: MutableList<PlayRow>) {
        for (e in kept.stored("luvlyrics-stream-history")?.optJSONArray("plays").objects()) {
            val o = e.optJSONObject("song") ?: continue; val at = e.optLong("playedAt"); val id = o.optString("id")
            val ref = catalog(id) ?: catalog("${o.optString("source").lowercase()}:$id") ?: continue
            if (at <= 0) continue
            if (ref !in songs) songs[ref] = SongRow.of(Song(ref, o.optString("title"), o.optString("artist"), o.text("album"), null, o.optString("highResArt"), stream(ref), o.optDouble("duration", 0.0).toInt()))
            plays += PlayRow(owner = "", ref = ref, startedAt = at, heardSec = 5.0, positionSec = 5.0, durationSec = o.optDouble("duration", 0.0).toInt(), exit = Exit.Lost.word, origin = "old")
        }
    }

    /** For somebody who updated before the Stream history came along: brought once, from the files the old app left. */
    suspend fun bringStreamed() = turn.withLock {
        if (!state.getBoolean("done", false) || state.getBoolean("streamed", false) || !storage.exists()) return@withLock
        val ok = withContext(Dispatchers.IO) {
            val work = File(context.cacheDir, "oldapp")
            try {
                work.deleteRecursively(); work.mkdirs()
                val songs = LinkedHashMap<String, SongRow>(); val plays = ArrayList<PlayRow>()
                streamed(copy(storage, work).use(::pairs), songs, plays)
                if (plays.isNotEmpty()) library.bring(Crate(songs.values.toList(), emptyList(), emptyList(), plays, emptyList(), emptyList(), emptyList()))
                true
            } catch (e: IOException) { false } catch (e: android.database.SQLException) { false } finally { work.deleteRecursively() }
        }
        if (ok) state.edit().putBoolean("streamed", true).apply()
    }

    /** The queue as the old player last wrote it down. A song neither in the library nor in the catalog had a link that has long expired. */
    private fun queue(songs: Map<String, SongRow>, ids: Map<String, String>): Left? {
        val file = File(context.filesDir, "native-queue.json").takeIf { it.length() in 1..MOST } ?: return null
        val o = JSONObject(file.readText()); if (o.optInt("v") != 1) return null
        val at = o.optInt("index"); var here = 0; var same = false; val found = ArrayList<Song>()
        o.optJSONArray("items").objects().take(LONGEST).forEachIndexed { i, x ->
            val id = x.optString("id"); val ref = ids[id] ?: catalog(id.removePrefix("stream:"))
            val s = ref?.let { songs[it]?.song() } ?: ref?.takeIf { catalog(it) != null }?.let { Song(it, x.optString("title"), x.optString("artist"), x.text("album"), null, x.optString("artworkUri").takeIf { a -> a.startsWith("https://") }.orEmpty(), stream(it), x.optString("durationSec").toIntOrNull() ?: 0) } ?: return@forEachIndexed
            if (i <= at) { here = found.size; same = i == at }; found += s
        }
        return if (found.isEmpty()) null else Left(found, here, if (same) o.optLong("positionMs").coerceAtLeast(0) / 1000f else 0f)
    }

    /** One `songs` row under the identity the old app synced it as: its catalog ref, a phone file, or its own old id. */
    private fun Cursor.song(id: String): SongRow {
        val audio = str("audio_uri").orEmpty()
        val catalog = catalog(str("origin_id")) ?: catalog(id.removePrefix("stream:").takeIf { id.startsWith("stream:") })
        val media = MEDIA.find(audio)?.groupValues?.get(1)
        val ref = catalog ?: media?.let { "local:$it" } ?: "file:$id"
        val file = if (audio.startsWith("content:") || audio.startsWith("http")) null else found(audio, SMALLEST) ?: found(File(context.filesDir, "music/$id/audio.mp3").path, SMALLEST)
        val picture = str("cover_image_uri").orEmpty()
        val cover = if (picture.startsWith("http") || picture.startsWith("content:")) null else (found(picture, 1) ?: found(File(context.filesDir, "music/$id/cover.jpg").path, 1))?.first
        val artwork = str("cover_remote_uri")?.takeIf { it.startsWith("https://") } ?: picture.takeIf { it.startsWith("https://") || it.startsWith("content:") }.orEmpty()
        val played = long("playlist_only") == 1L
        return SongRow(ref, str("title").orEmpty(), str("artist").orEmpty(), str("album"), null, artwork,
            if (catalog != null) stream(catalog) else if (audio.startsWith("content:")) audio else file?.first.orEmpty(), double("duration").toInt(), null,
            saved = !played, hidden = long("is_hidden") == 1L, file = file?.first, cover = cover, bytes = file?.second ?: 0, addedAt = time(str("date_created")), playlistOnly = played)
    }

    /** The file behind a stored path or file:// address, with its size, when it is there and at least [least] bytes. */
    private fun found(at: String, least: Long): Pair<String, Long>? {
        if (at.isEmpty() || at.startsWith("content:")) return null
        val path = at.removePrefix("file://")
        val file = File(path).takeIf { it.isFile } ?: File(Uri.decode(path)).takeIf { it.isFile } ?: return null
        return file.length().takeIf { it >= least }?.let { "file://${file.path}" to it }
    }

    /** The words kept for one song, in the shape /api/lyrics answers. A download with none in the database may have its .lrc. */
    private fun words(db: SQLiteDatabase, id: String): JSONObject? {
        class Kept(val at: Double, val text: String, val words: String?)
        val rows = ArrayList<Kept>()
        db.each("SELECT * FROM lyrics WHERE song_id = ? ORDER BY line_order", id) { rows += Kept(double("timestamp"), str("text").orEmpty(), str("words")) }
        if (rows.isEmpty()) {
            val lrc = File(context.filesDir, "music/$id/lyrics.lrc").takeIf { it.isFile && it.length() in 1..200_000 } ?: return null
            return Lyrics.parse(lrc.readText(), "LuvLyrics").takeIf { it.getJSONArray("lines").length() > 0 }
        }
        // Some were saved in milliseconds: no song's early lines average past a thousand seconds.
        val unit = rows.filter { it.at > 0 }.take(5).let { first -> if (first.isNotEmpty() && first.sumOf { it.at } / first.size > 1000) 1000.0 else 1.0 }
        val lines = JSONArray()
        rows.sortedBy { it.at }.forEachIndexed { i, r ->
            val line = JSONObject().put("timestamp", r.at / unit).put("text", r.text).put("lineOrder", i)
            r.words?.let { w -> runCatching { JSONArray(w) }.getOrNull() }?.let { all ->
                if (unit != 1.0) all.objects().forEach { it.put("start", it.optDouble("start") / unit).put("end", it.optDouble("end") / unit) }
                line.put("words", all)
            }
            lines.put(line)
        }
        return JSONObject().put("source", "LuvLyrics").put("type", if (rows.any { it.at > 0 }) "synced" else "plain").put("lines", lines)
    }

    /* ---------- small things ---------- */

    /** A table an older version never made, or one that is damaged, is left out; the rest still comes. */
    private inline fun optional(run: () -> Unit) { try { run() } catch (_: android.database.SQLException) { } catch (_: IllegalStateException) { } }
    private inline fun <T> optionally(run: () -> T?): T? = try { run() } catch (_: org.json.JSONException) { null } catch (_: IOException) { null }
    private inline fun SQLiteDatabase.each(sql: String, vararg args: String, row: Cursor.() -> Unit) { rawQuery(sql, args).use { while (it.moveToNext()) it.row() } }
    private fun Cursor.str(name: String): String? = getColumnIndex(name).let { if (it < 0 || isNull(it)) null else getString(it) }
    private fun Cursor.long(name: String): Long = getColumnIndex(name).let { if (it < 0 || isNull(it)) 0L else getLong(it) }
    private fun Cursor.double(name: String): Double = getColumnIndex(name).let { if (it < 0 || isNull(it)) 0.0 else getDouble(it) }
    /** ISO as JavaScript writes it, or SQLite's CURRENT_TIMESTAMP. */
    private fun time(text: String?): Long = text?.let { t -> runCatching { Instant.parse(if ('T' in t) t else t.replace(' ', 'T') + "Z").toEpochMilli() }.getOrNull() } ?: 0L
    private fun catalog(ref: String?): String? = ref?.let(CATALOG::matchEntire)?.let { "${it.groupValues[1].lowercase()}:${it.groupValues[2]}" }
    private fun stream(ref: String) = "/api/stream/" + ref.removePrefix("saavn:")

    private companion object {
        const val CHUNK = 1000
        const val MOST = 4L * 1024 * 1024; const val LONGEST = 2_000
        /** The old app's sizes for streamed songs and the nearest here. 512 was its own choice, not the listener's. */
        val KEEP = mapOf("128" to 100, "256" to 300, "1024" to 1000, "2048" to 3000)
        /** Less than this is not a song: a download that was cut off, or an error page saved as one. */
        const val SMALLEST = 16L * 1024
        val CATALOG = Regex("(saavn|gaana):([^:]+)", RegexOption.IGNORE_CASE)
        val MEDIA = Regex("^content://media/.+/audio/media/(\\d+)$")
    }
}
