package com.peterish8.luvlyrics.data

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.peterish8.luvlyrics.core.Face
import com.peterish8.luvlyrics.core.Pick
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Words
import com.peterish8.luvlyrics.core.json
import com.peterish8.luvlyrics.restore.SafeFiles
import com.peterish8.luvlyrics.social.WorldCups
import com.peterish8.luvlyrics.taste.TasteStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * What Stream and Search offer before anyone asks. The last page is kept on the phone, so it is there at once and offline; the
 * network only refreshes it. It reads the listener's own plays, and never takes anything from the Luvs feed.
 */
class Discover(private val scope: CoroutineScope, private val api: Api, private val library: Library, private val files: SafeFiles, private val languages: () -> List<String>, private val taste: TasteStore) {
    /** One picked list with a true reason for it. */
    data class Feature(val title: String, val why: String, val songs: List<Song>)
    data class Suggestion(val text: String, val why: String, val art: String, val artist: Boolean)

    var trending by mutableStateOf<List<Song>>(emptyList()); private set
    private var offered by mutableStateOf<List<Song>>(emptyList())
    /** The day's suggestions in this listener's own order, worked out on the phone. */
    val picks: List<Pick> by derivedStateOf { taste.rank(offered + trending + more + library.liked.orEmpty(), 24) }
    val forYou: List<Song> get() = picks.map { it.song }
    var more by mutableStateOf<List<Song>>(emptyList()); private set
    var artists by mutableStateOf<List<Face>>(emptyList()); private set
    /** What this listener's World Cup votes point to, with its name. Null until there are enough votes. */
    var cup by mutableStateOf<Pair<String, List<Song>>?>(null); private set
    var problem by mutableStateOf<String?>(null); private set
    /** The kept page has been read, so an empty one is really empty. */
    var ready by mutableStateOf(false); private set
    private val faces = mutableStateMapOf<String, String>()
    private var at = 0L; var loading by mutableStateOf(false); private set; private var said = emptyList<String>()

    val feature: Feature? get() {
        val loved = library.liked.orEmpty()
        return when {
            loved.size >= 6 -> Feature("From songs you love", "Picked from your Liked songs", loved.shuffled(kotlin.random.Random(at / DAY)).take(30))
            forYou.size >= 3 -> Feature("Made for you", if (library.recent.isEmpty()) "A good place to start" else "Close to what you play", forYou)
            trending.size >= 3 -> Feature("What people play now", "Popular today", trending)
            else -> null
        }
    }
    val suggestions: List<Suggestion> get() = buildList {
        for (s in library.recent.take(12).distinctBy { it.leadArtist }.take(4)) if (s.leadArtist.isNotBlank()) add(Suggestion(s.leadArtist, "You played ${s.name}", face(s.leadArtist) ?: s.art(150), true))
        for (p in picks.take(6)) add(Suggestion(p.song.name, p.why.ifEmpty { p.song.by }, p.song.art(150), false))
    }.distinctBy { Words.key(it.text) }
    fun face(name: String): String? = faces[Words.key(name)]
    fun cover(mood: String): String { val all = (trending + forYou + more); return if (all.isEmpty()) "" else all[Math.floorMod(mood.hashCode(), all.size)].art(150) }

    fun load(force: Boolean = false) {
        if (loading) return; loading = true
        scope.launch {
            try {
                if (!ready) { withContext(Dispatchers.IO) { files.read(FILE) }?.let(::show); ready = true }
                val now = languages(); if (!force && now == said && System.currentTimeMillis() - at < HOUR) return@launch
                val s = api.home(now); trending = s.trending; offered = s.forYou; more = s.more; at = System.currentTimeMillis(); said = now; problem = null
                cup = try { WorldCups(api).mix() } catch (_: ApiProblem) { null }
                val names = (taste.book?.topArtists.orEmpty().take(8).map { it.first } + library.recent.map { it.leadArtist } + library.follows.map { it.name } + (s.forYou + s.trending).map { it.leadArtist }).filter { it.isNotBlank() }.distinct().take(12)
                artists = api.faces(names); artists.forEach { f -> f.image?.let { faces[Words.key(f.name)] = it } }
                val o = JSONObject().put("at", at).put("languages", said.joinToString(",")).put("trending", trending.json()).put("forYou", offered.json()).put("more", more.json()).put("faces", JSONObject().also { j -> artists.forEach { j.put(it.name, it.image.orEmpty()) } })
                withContext(Dispatchers.IO) { runCatching { files.write(FILE, o.toString()) } }
            } catch (e: ApiProblem) { problem = if (e.offline) "You’re offline" else e.text } finally { loading = false }
        }
    }
    private fun show(o: JSONObject) {
        trending = Song.restoreList(o.optJSONArray("trending")); offered = Song.restoreList(o.optJSONArray("forYou")); more = Song.restoreList(o.optJSONArray("more")); at = o.optLong("at"); said = o.optString("languages").split(",").filter { it.isNotEmpty() }
        artists = o.optJSONObject("faces")?.let { f -> f.keys().asSequence().map { Face(it, f.optString(it).ifEmpty { null }) }.toList() }.orEmpty(); artists.forEach { f -> f.image?.let { faces[Words.key(f.name)] = it } }
    }
    companion object {
        private const val FILE = "discover.json"; private const val HOUR = 3_600_000L; private const val DAY = 86_400_000L
        /** A name and what it asks the catalog for. */
        val MOODS = listOf("Calm" to "calm soothing songs", "Drive" to "road trip songs", "Party" to "party hits", "Focus" to "lofi focus", "Heartbreak" to "sad love songs", "Romance" to "romantic hits", "Workout" to "workout songs", "Devotional" to "devotional songs", "Tamil" to "tamil hits", "Hindi" to "hindi hits", "Malayalam" to "malayalam hits", "Telugu" to "telugu hits", "Punjabi" to "punjabi hits", "English" to "english pop hits")
    }
}
