package com.peterish8.luvlyrics.restore

import com.peterish8.luvlyrics.core.Album
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.json
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.text
import com.peterish8.luvlyrics.search.Scope
import com.peterish8.luvlyrics.ui.Deck
import com.peterish8.luvlyrics.ui.Kind
import com.peterish8.luvlyrics.ui.Place
import com.peterish8.luvlyrics.ui.Tab
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Where a list was: the row at its top and how far that row had moved. The row's key wins over its number, since lists change. */
data class Spot(val key: String?, val index: Int, val offset: Int)

/**
 * Everything the first frame needs to look like the last one. Small on purpose, since it is read before anything is drawn.
 * It holds no secrets, no microphone state and no links that expire.
 */
data class Snapshot(
    val owner: String = "", val tab: Tab = Tab.Stream, val stacks: Map<Tab, List<Place>> = emptyMap(), val spots: Map<String, Spot> = emptyMap(),
    val query: String = "", val from: Int = 0, val to: Int = 0, val searching: Boolean = false, val scope: Scope = Scope.All,
    val songs: List<Song> = emptyList(), val albums: List<Album> = emptyList(), val answeredAt: Long = 0,
    /** The song in the mini player and its second, so it is there before the player is. */
    val song: Song? = null, val second: Float = 0f, val deck: Deck = Deck.Closed,
) {
    /** Whether [who] may be shown this. */
    fun of(who: String) = owner == who || owner.isEmpty()
    fun json(): JSONObject = JSONObject().put("v", VERSION).put("owner", owner).put("tab", tab.name)
        .put("stacks", JSONObject().also { o -> stacks.forEach { (t, places) -> o.put(t.name, JSONArray().also { a -> places.forEach { p -> a.put(p.json()) } }) } })
        .put("spots", JSONObject().also { o -> spots.forEach { (k, s) -> o.put(k, JSONObject().putOpt("key", s.key).put("index", s.index).put("offset", s.offset)) } })
        .put("query", query).put("from", from).put("to", to).put("searching", searching).put("scope", scope.name).put("songs", songs.take(ROWS).json())
        .put("albums", JSONArray().also { a -> albums.take(12).forEach { a.put(JSONObject().put("id", it.id).put("name", it.name).put("artist", it.artist).put("artwork", it.artwork).putOpt("year", it.year)) } })
        .put("answeredAt", answeredAt).putOpt("song", song?.json()).put("second", second.toDouble()).put("deck", deck.name)

    companion object {
        /** Raise it when a field changes meaning. An older or newer file is ignored, never guessed at. */
        const val VERSION = 1
        const val ROWS = 40

        fun of(o: JSONObject): Snapshot? {
            if (o.optInt("v") != VERSION) return null
            val stacks = o.optJSONObject("stacks"); val spots = o.optJSONObject("spots")
            return Snapshot(o.optString("owner"), tab(o.optString("tab")) ?: Tab.Stream,
                stacks?.keys()?.asSequence()?.mapNotNull { k -> tab(k)?.let { t -> t to stacks.optJSONArray(k).objects().mapNotNull(Place::of) } }?.toMap().orEmpty(),
                spots?.keys()?.asSequence()?.mapNotNull { k -> spots.optJSONObject(k)?.let { k to Spot(it.text("key"), it.optInt("index"), it.optInt("offset")) } }?.toMap().orEmpty(),
                o.optString("query"), o.optInt("from"), o.optInt("to"), o.optBoolean("searching"), Scope.entries.firstOrNull { it.name == o.optString("scope") } ?: Scope.All,
                Song.restoreList(o.optJSONArray("songs")), o.optJSONArray("albums").objects().map { Album(it.optString("id"), it.optString("name"), it.optString("artist"), it.optString("artwork"), it.text("year")) },
                o.optLong("answeredAt"), o.optJSONObject("song")?.let(Song::restore), o.optDouble("second", 0.0).toFloat(), Deck.entries.firstOrNull { it.name == o.optString("deck") } ?: Deck.Closed)
        }
        private fun tab(name: String) = Tab.entries.firstOrNull { it.name == name }
    }
}

/** Writes whole files or nothing, so a crash half-way leaves the last good one. */
class SafeFiles(private val dir: File) {
    fun write(name: String, text: String) {
        val tmp = File(dir, "$name.tmp"); tmp.writeText(text)
        Files.move(tmp.toPath(), File(dir, name).toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }
    /** The file as JSON, or null when it is missing or damaged. */
    fun read(name: String): JSONObject? = runCatching { JSONObject(File(dir, name).readText()) }.getOrNull()
    fun drop(name: String) { File(dir, name).delete() }
}

/**
 * Keeps the last [Snapshot]. One belonging to somebody else is never shown. A guest's is nobody's: whoever signs in on this phone goes
 * on from it, so the invite a guest opened is still there when the app was closed between signing in and joining.
 */
class SnapshotStore(private val files: SafeFiles) {
    fun read(): Snapshot? = files.read(NAME)?.let { runCatching { Snapshot.of(it) }.getOrNull() }
    fun load(owner: String): Snapshot? = read()?.takeIf { it.of(owner) }
    fun save(s: Snapshot) = files.write(NAME, s.json().toString())
    fun drop() = files.drop(NAME)
    private companion object { const val NAME = "screen.json" }
}
