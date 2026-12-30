package com.peterish8.luvlyrics.luvs

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Words
import com.peterish8.luvlyrics.core.artistKey
import com.peterish8.luvlyrics.core.creditedArtists
import com.peterish8.luvlyrics.core.identityKey
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.strings
import com.peterish8.luvlyrics.data.Api
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.data.Library
import com.peterish8.luvlyrics.data.Settings
import com.peterish8.luvlyrics.restore.SafeFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

/* ---------- the rules, none of which needs a phone ---------- */

/** Kept out of Luvs unless the listener has searched for this kind of music themselves. */
val DEVOTIONAL = listOf("devotional", "bhakti", "bhajan", "aarti", "mantra", "chant", "gospel", "spirit", "prayer", "krishna", "ram", "hanuman",
    "ganesh", "shiva", "durga", "amritwani", "chalisa", "kirtan", "stotram", "sahib", "waheguru", "jesus", "allah", "katha", "satsang")
/** Edits of somebody else's song. A preview should be the song itself. */
val REMAKES = listOf("hardstyle", "sped up", "slowed", "reverb", "bass boosted", "mashup", "8d", "nightcore", "daycore", "lofi flip")

/** Whole words only, so "ram" does not catch "Rambo". */
private fun says(text: String, list: List<String>): Boolean { val all = " ${Words.of(text).joinToString(" ")} "; return list.any { " $it " in all } }
fun devotional(text: String) = says(text, DEVOTIONAL)
fun unwanted(s: Song, allowDevotional: Boolean): Boolean { val text = "${s.title} ${s.artist}"; return says(text, REMAKES) || (!allowDevotional && devotional(text)) }

/** About a third in, where the hook tends to be. Short or unmeasured songs start at the top. */
fun previewStart(seconds: Int): Int = if (seconds < 90) 0 else (seconds / 3).coerceIn(25, 70)

fun lead(artist: String): String = artistKey(creditedArtists(artist).firstOrNull() ?: artist)

/** Whether [name] is credited. "Anirudh" finds "Anirudh Ravichander", never a different artist. */
fun credits(artist: String, name: String): Boolean {
    val want = Words.of(name).joinToString(" "); if (want.isEmpty()) return false
    return creditedArtists(artist).map { Words.of(it).joinToString(" ") }.any { it.isNotEmpty() && (it == want || it.startsWith("$want ") || want.startsWith("$it ")) }
}

/** What the [jobs] found, without waiting for a slow one: once [enough] things are here the rest have [grace] ms more. In the order of the jobs. */
suspend fun <T> soon(jobs: List<Deferred<List<T>>>, grace: Long, enough: Int = 8): List<List<T>> {
    val left = jobs.toMutableList(); var have = 0
    while (left.isNotEmpty() && have < enough) { val (job, found) = select { left.forEach { d -> d.onAwait { d to it } } }; left -= job; have += found.size }
    withTimeoutOrNull(grace) { left.joinAll() }
    return jobs.map { if (it.isCompleted) it.await() else { it.cancel(); emptyList() } }
}
/** One from each list in turn, so every source is near the top. */
fun <T> interleave(lists: List<List<T>>): List<T> = (0 until (lists.maxOfOrNull { it.size } ?: 0)).flatMap { i -> lists.mapNotNull { it.getOrNull(i) } }

/** Keeps the order, except that the same artist is not heard twice in a row while anyone else is waiting. [after] came just before. */
fun spread(songs: List<Song>, after: Song? = null): List<Song> {
    val left = songs.toMutableList(); val out = ArrayList<Song>(songs.size); var last = after?.let { lead(it.artist) }
    while (left.isNotEmpty()) { val next = left.removeAt(left.indexOfFirst { lead(it.artist) != last }.coerceAtLeast(0)); out += next; last = lead(next.artist) }
    return out
}

/** What may join a lane. [have] is what it already holds. Heard songs come back only when there is next to nothing else. */
fun keep(songs: List<Song>, have: List<Song>, seen: Set<String>, hidden: Set<String>, languages: List<String>, allowDevotional: Boolean, avoid: Set<String> = emptySet()): List<Song> {
    val keys = have.mapTo(HashSet()) { identityKey(it.title, it.artist) }; val refs = have.mapTo(HashSet()) { it.ref }
    val good = songs.filter { s ->
        s.stream.isNotEmpty() && s.ref !in hidden && !unwanted(s, allowDevotional) && lead(s.artist) !in avoid &&
            (languages.isEmpty() || s.language == null || s.language.lowercase() in languages) && refs.add(s.ref) && keys.add(identityKey(s.title, s.artist))
    }
    val (heard, new) = good.partition { it.ref in seen }
    return if (new.size >= 3) new else new + heard
}

/** Downloaded songs as a lane, mixed, no artist twice in a row. */
fun fromPhone(downloaded: List<Song>, hidden: Set<String>, random: java.util.Random = java.util.Random()): List<Song> = spread(downloaded.filter { it.ref !in hidden && !it.onPhone }.distinctBy { it.ref }.shuffled(random))

/** What the listener did with a preview, and how much it says. */
enum class Signal(val weight: Double) { Liked(3.0), FullPlay(2.5), Watched(1.5), Passed(0.0), QuickSkip(-1.0) }

/** Leaving a preview. A quick skip only counts when they moved on from sound they had actually heard. */
fun judge(heard: Float, length: Float, moved: Boolean): Signal? = when {
    heard <= 0f -> null
    length > 0f && heard >= length * .6f -> Signal.Watched
    !moved -> null
    heard < 3f -> Signal.QuickSkip
    else -> Signal.Passed
}

data class Liking(val name: String, val score: Double = 0.0, val shows: Int = 0, val skips: Int = 0)

fun learn(taste: Map<String, Liking>, artist: String, signal: Signal): Map<String, Liking> {
    val out = LinkedHashMap(taste)
    creditedArtists(artist).forEachIndexed { i, name ->
        val key = artistKey(name); val was = out.remove(key) ?: Liking(name)
        out[key] = was.copy(score = (was.score * .9 + signal.weight * if (i == 0) 1.0 else .5).coerceIn(-10.0, 20.0), shows = was.shows + 1, skips = was.skips + if (signal == Signal.QuickSkip) 1 else 0)
    }
    while (out.size > 150) out.remove(out.keys.first())
    return out
}
/** Artists they skip more often than not. */
fun avoided(taste: Map<String, Liking>): Set<String> = taste.filterValues { it.shows >= 2 && it.skips > it.shows * .6 && it.score < 0 }.keys
/** Liked artists move up and disliked ones down. Ties keep their order. */
fun rank(songs: List<Song>, taste: Map<String, Liking>): List<Song> = songs.sortedByDescending { taste[lead(it.artist)]?.score ?: 0.0 }

/** What Luvs remembers for one listener. */
data class Memory(val owner: String, val seen: List<String> = emptyList(), val taste: Map<String, Liking> = emptyMap()) {
    fun saw(ref: String) = if (ref in seen) this else copy(seen = (seen + ref).takeLast(SEEN))
    fun json(): JSONObject = JSONObject().put("owner", owner).put("seen", JSONArray(seen))
        .put("artists", JSONArray().also { a -> taste.values.forEach { a.put(JSONObject().put("name", it.name).put("score", it.score).put("shows", it.shows).put("skips", it.skips)) } })

    companion object {
        const val SEEN = 500
        /** Somebody else's file counts as no file. */
        fun of(o: JSONObject?, owner: String): Memory {
            if (o == null || o.optString("owner") != owner) return Memory(owner)
            return Memory(owner, o.optJSONArray("seen").strings().takeLast(SEEN),
                o.optJSONArray("artists").objects().associate { artistKey(it.optString("name")) to Liking(it.optString("name"), it.optDouble("score", 0.0), it.optInt("shows"), it.optInt("skips")) })
        }
    }
}

/* ---------- the feed ---------- */

enum class LaneKind { ForYou, Artist, Language }

/** One taste. It keeps its own songs and its own place in them. */
class Lane(val kind: LaneKind, val arg: String, val title: String) {
    val id = "${kind.name}:${arg.lowercase()}"
    var songs by mutableStateOf<List<Song>>(emptyList()); internal set
    var at by mutableIntStateOf(0); private set
    var loading by mutableStateOf(false); internal set
    var problem by mutableStateOf<String?>(null); internal set
    internal var round = 0
    /** The listener has gone past the last song there is. */
    var over by mutableStateOf(false); private set
    /** These come from this phone, because the network was away. More are fetched when it is back. */
    var home by mutableStateOf(false); internal set
    fun moveTo(i: Int) { at = i.coerceIn(0, (songs.size - 1).coerceAtLeast(0)); over = songs.isNotEmpty() && i >= songs.size }
}

class LuvsFeed(private val scope: CoroutineScope, private val api: Api, private val library: Library, private val files: SafeFiles, private val settings: Settings) {
    var lanes by mutableStateOf<List<Lane>>(emptyList()); private set
    var picked by mutableIntStateOf(0); private set
    val lane get() = lanes.getOrNull(picked)

    private var memory = Memory("")
    private var who: String? = null
    private var turns = 0
    private val disk = Dispatchers.IO.limitedParallelism(1)
    val vault = LuvsVault(scope, files, disk) { library.owner }

    /** Called each time Luvs opens. Another listener starts from nothing. */
    fun start() {
        if (who == library.owner) { lane?.let(::load); return }
        val owner = library.owner; who = owner; lanes = emptyList(); picked = 0; memory = Memory(owner); vault.load(owner)
        scope.launch {
            val kept = withContext(disk) { Memory.of(files.read(FILE), owner) }
            // The lanes come from what they like, so give the database a moment to say what that is.
            withTimeoutOrNull(2_000) { snapshotFlow { library.liked != null }.first { it } }
            if (who != owner) return@launch
            memory = kept; build()
        }
    }
    /** New lanes, made from artists further down the list. */
    fun refresh() { turns++; picked = 0; build() }
    /** The song languages changed: the same artists, asked again. Before the first lanes there is nothing to redo. */
    fun relanguage() { if (lanes.isNotEmpty()) { picked = 0; build() } }
    private fun build() {
        val artists = favourites(); val shift = if (artists.isEmpty()) 0 else turns * ARTIST_LANES % artists.size
        val languages = settings.languages.ifEmpty { mine().mapNotNull { it.language?.lowercase() }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key } }
        lanes = listOf(Lane(LaneKind.ForYou, "", "For you")) +
            (artists.drop(shift) + artists.take(shift)).take(ARTIST_LANES).map { Lane(LaneKind.Artist, it, it) } +
            languages.take(2).map { l -> Lane(LaneKind.Language, l, l.replaceFirstChar(Char::uppercase)) }
        lane?.let(::load)
    }

    fun pick(i: Int) { if (i !in lanes.indices) return; picked = i; load(lanes[i]) }
    fun load(lane: Lane) { if (lane.songs.isEmpty()) fetch(lane) }
    /** Grows a lane before the listener reaches its end. */
    fun deepen(lane: Lane) { if (lane.songs.isNotEmpty() && lane.at >= lane.songs.size - 3) fetch(lane) }
    /** The network is back: a lane that made do with downloads grows on, and one that failed tries again. */
    fun back() { lanes.forEach { l -> if (l.home || l === lane && l.problem != null) { l.home = false; fetch(l) } } }
    /** Songs hidden from a menu leave the feed too. */
    fun prune() { val gone = library.hidden.mapTo(HashSet()) { it.ref }; lanes.forEach { l -> if (l.songs.any { it.ref in gone }) { l.songs = l.songs.filterNot { it.ref in gone }; l.moveTo(l.at) } } }

    fun shown(s: Song) { memory = memory.saw(s.ref); save() }
    /** A like, a full play or how a preview was left. It reorders what has not been reached yet. */
    fun heard(s: Song, signal: Signal) {
        if (!settings.learning) return
        memory = memory.copy(taste = learn(memory.taste, s.artist, signal)); save()
        val l = lane ?: return; val done = l.songs.take(l.at + 2); val rest = l.songs.drop(l.at + 2)
        val wanted = if (l.kind == LaneKind.Artist) rest else rest.filterNot { lead(it.artist) in avoided(memory.taste) }
        l.songs = done + spread(rank(wanted, memory.taste), done.lastOrNull())
    }
    private fun save() {
        if (!settings.learning || who != library.owner) return
        val text = memory.json().toString(); scope.launch(disk) { runCatching { files.write(FILE, text) } }
    }

    /* ---------- where songs come from ---------- */

    private fun mine(): List<Song> = library.liked.orEmpty() + library.recent
    /** Their artists, best first: what Luvs learned, then what they like and play. */
    private fun favourites(): List<String> {
        val learned = memory.taste.values.filter { it.score > 0 }.sortedByDescending { it.score }.map { it.name }
        val played = mine().map { it.leadArtist }.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
        val skipped = avoided(memory.taste)
        return (learned + played).filter { it.isNotBlank() && !it.equals("Unknown artist", true) && artistKey(it) !in skipped }.distinctBy(::artistKey)
    }

    private fun fetch(lane: Lane) {
        if (lane.loading) return
        lane.loading = true; lane.problem = null
        val owner = who; val near = lane.songs.getOrNull(lane.at); val round = lane.round++
        scope.launch {
            var failed: ApiProblem? = null
            suspend fun quietly(ask: suspend () -> List<Song>): List<Song> = try { ask() } catch (e: ApiProblem) { failed = e; emptyList() }
            val found = coroutineScope {
                val asks: List<suspend () -> List<Song>> = when (lane.kind) {
                    LaneKind.ForYou -> forYou(near, round)
                    LaneKind.Artist -> artist(lane.arg, near, round)
                    LaneKind.Language -> language(lane.arg, near, round)
                }
                val jobs = asks.map { ask -> async { quietly(ask) } }; if (lane.songs.isEmpty()) soon(jobs, 2_000) else jobs.awaitAll()
            }
            lane.loading = false
            if (who != owner || lane !in lanes) return@launch
            val mixed = interleave(found).let { all -> if (lane.kind == LaneKind.Artist) all.filter { credits(it.artist, lane.arg) } else all }
            val wanted = if (lane.kind == LaneKind.Language) listOf(lane.arg.lowercase()) else if (lane.kind == LaneKind.ForYou) settings.languages else emptyList()
            val fresh = keep(mixed, lane.songs, memory.seen.toHashSet(), library.hidden.mapTo(HashSet()) { it.ref }, wanted, library.searches.any { devotional(it.text) },
                if (lane.kind == LaneKind.Artist) emptySet() else avoided(memory.taste))
            // Without a network, what is on the phone is still worth a swipe.
            val kept = if (fresh.isEmpty() && lane.songs.isEmpty() && failed?.offline == true && lane.kind == LaneKind.ForYou) fromPhone(library.downloaded, library.hidden.mapTo(HashSet()) { it.ref }) else emptyList()
            if (kept.isNotEmpty()) lane.home = true
            lane.songs = lane.songs + kept.ifEmpty { spread(rank(fresh, memory.taste), lane.songs.lastOrNull()) }
            if (lane.songs.isEmpty()) lane.problem = failed?.let { if (it.offline) "You’re offline" else it.text } ?: "Nothing new here yet"
        }
    }

    private fun radio(s: Song): suspend () -> List<Song> = { interleave(api.radio(s, settings.languages).bySource.values.toList()) }
    private fun search(q: String): suspend () -> List<Song> = { api.search(q, 20) }

    private fun forYou(near: Song?, round: Int): List<suspend () -> List<Song>> {
        if (near != null) return listOf(radio(near), { api.similar(near) })
        val seeds = rank(mine().filterNot { it.onPhone }.distinctBy { lead(it.artist) }, memory.taste).take(3)
        val language = settings.languages.randomOrNull().orEmpty()
        return seeds.map(::radio) +
            favourites().take(2).map { search("$it $language ${SUFFIXES[round % SUFFIXES.size]}".replace("  ", " ")) } +
            listOf<suspend () -> List<Song>>({ api.home(settings.languages).let { it.forYou + it.trending + it.more } })
    }
    private fun artist(name: String, near: Song?, round: Int): List<suspend () -> List<Song>> {
        val seed = near ?: mine().firstOrNull { !it.onPhone && credits(it.artist, name) }
        return listOf(search("$name ${SUFFIXES[round % SUFFIXES.size]}")) + listOfNotNull(seed?.let(::radio))
    }
    private fun language(name: String, near: Song?, round: Int): List<suspend () -> List<Song>> =
        if (near == null) listOf({ api.home(listOf(name)).let { it.forYou + it.trending + it.more } }, search("$name ${SUFFIXES[round % SUFFIXES.size]}"))
        else listOf(radio(near), search("$name ${SUFFIXES[round % SUFFIXES.size]}"))

    private companion object {
        const val FILE = "luvs.json"; const val ARTIST_LANES = 3
        /** A different question each time a lane grows, so a deep one keeps finding more. */
        val SUFFIXES = listOf("songs", "hit songs", "latest songs", "melody songs", "best songs")
    }
}
