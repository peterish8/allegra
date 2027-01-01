package com.peterish8.luvlyrics.data

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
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

    /** Loads, and while there is still nothing to show asks again by itself: a server that slept or a line that was slow answers a little later. */
    suspend fun fill() = keepAsking({ trending.isNotEmpty() || offered.isNotEmpty() }) { load(); snapshotFlow { loading }.first { !it } }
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
            } catch (e: ApiProblem) { problem = if (e.offline) "You’re offline" else if (e.away) "LuvLyrics isn’t answering" else e.text } finally { loading = false }
        }
    }
    private fun show(o: JSONObject) {
        trending = Song.restoreList(o.optJSONArray("trending")); offered = Song.restoreList(o.optJSONArray("forYou")); more = Song.restoreList(o.optJSONArray("more")); at = o.optLong("at"); said = o.optString("languages").split(",").filter { it.isNotEmpty() }
        artists = o.optJSONObject("faces")?.let { f -> f.keys().asSequence().map { Face(it, f.optString(it).ifEmpty { null }) }.toList() }.orEmpty(); artists.forEach { f -> f.image?.let { faces[Words.key(f.name)] = it } }
    }
    /** A World Cup this listener is in the middle of, so Stream can offer to go on. Asked for only by somebody who is signed in. */
    var going by mutableStateOf<com.peterish8.luvlyrics.social.CupLine?>(null); private set
    fun lookAtCups(signedIn: Boolean) { if (!signedIn) { going = null; return }; scope.launch { try { going = WorldCups(api).list().filter { it.state == "playing" }.maxByOrNull { it.updatedAt } } catch (_: ApiProblem) { } } }

    companion object {
        private val AGAIN = listOf(2_000L, 5_000L, 15_000L)
        internal suspend fun keepAsking(there: () -> Boolean, ask: suspend () -> Unit) { ask(); for (pause in AGAIN) { if (there()) return; delay(pause); ask() } }
        private const val FILE = "discover.json"; private const val HOUR = 3_600_000L; private const val DAY = 86_400_000L
        /** A name and what it asks the catalog for. */
        val MOODS = listOf("Calm" to "calm soothing songs", "Drive" to "road trip songs", "Party" to "party hits", "Focus" to "lofi focus", "Heartbreak" to "sad love songs", "Romance" to "romantic hits", "Workout" to "workout songs", "Devotional" to "devotional songs", "Tamil" to "tamil hits", "Hindi" to "hindi hits", "Malayalam" to "malayalam hits", "Telugu" to "telugu hits", "Punjabi" to "punjabi hits", "English" to "english pop hits")
        /** What a mood asks the catalog the [turn]th time: first as it is, then in each language the listener has, then for newer and older songs. */
        fun ask(mood: String, turn: Int, languages: List<String>): String { val more = languages.map { it.lowercase() }.filter { it !in mood }.ifEmpty { listOf("hindi", "tamil", "english") } + listOf("new", "classic"); return if (turn == 0) mood else "$mood ${more[(turn - 1) % more.size]}" }
        private val Asleep = "Sleep" to "sleep lullaby soft songs"
        /**
         * The pills of Stream. What the listener really plays leads: [weights] for feelings, then their top [artists] as pills of
         * their own. Without that, the feelings that suit [hour] are in front. Devotional joins the front only for somebody who
         * plays it; the languages stay at the end, the most heard of [tongues] first.
         */
        fun moods(hour: Int, weekend: Boolean, weights: Map<String, Double> = emptyMap(), tongues: Map<String, Double> = emptyMap(), artists: List<String> = emptyList()): List<Pair<String, String>> {
            val first = when (hour) { in 5..10 -> listOf("Calm", "Focus", "Drive"); in 11..16 -> listOf("Focus", "Drive", "Calm"); in 17..20 -> if (weekend) listOf("Party", "Drive", "Romance") else listOf("Drive", "Romance", "Workout"); else -> listOf("Calm", "Sleep", "Heartbreak") }
            val all = MOODS + Asleep; val now = first.mapNotNull { n -> all.firstOrNull { it.first == n } } + MOODS.filter { it.first !in first }
            val languages = listOf("Tamil", "Hindi", "Malayalam", "Telugu", "Punjabi", "English")
            fun played(name: String) = (weights[name] ?: 0.0) >= 3
            val tail = now.filter { it.first in languages || it.first == "Devotional" && !played(it.first) }
            val front = (now - tail.toSet()).sortedByDescending { if (played(it.first)) weights.getValue(it.first) else 0.0 }.toMutableList()
            // An artist named like a pill would be dropped with it, so the next artist takes the place.
            artists.filter { a -> all.none { it.first.equals(a, ignoreCase = true) } }.take(2).forEachIndexed { i, a -> front.add(minOf(1 + i * 2, front.size), a to "$a hits") }
            return (front + tail.filter { it.first == "Devotional" } + tail.filter { it.first != "Devotional" }.sortedByDescending { tongues[it.first.lowercase()] ?: 0.0 }).distinctBy { it.first }
        }
    }
}
