package com.peterish8.luvlyrics.taste

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.peterish8.luvlyrics.core.Exit
import com.peterish8.luvlyrics.core.Pick
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Taste
import com.peterish8.luvlyrics.core.artistKey
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.strings
import com.peterish8.luvlyrics.core.verdict
import com.peterish8.luvlyrics.data.Api
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.data.Library
import com.peterish8.luvlyrics.data.Settings
import com.peterish8.luvlyrics.play.Listen
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * Keeps [Book] up to date and gives the listener charge of it: pause learning, hear less of somebody, or start again. It works
 * without a connection. Signed in, the account's taste joins in, so what they play elsewhere counts here.
 */
class TasteStore(private val scope: CoroutineScope, private val api: Api, private val library: Library, private val settings: Settings) {
    var book by mutableStateOf<Book?>(null); private set
    var less by mutableStateOf<Set<String>>(emptySet()); private set
    var moods by mutableStateOf(MoodMemory()); private set
    private var account = emptyList<Pair<String, Double>>(); private var languages = emptyList<Pair<String, Double>>(); private var askedFor = ""

    @OptIn(FlowPreview::class) fun start() {
        // A burst of changes, such as a first sync, is worked through once.
        scope.launch { snapshotFlow { listOf(library.owner, library.recent.firstOrNull()?.ref, library.liked?.size, library.follows.size) }.debounce(400).collect { load() } }
    }
    private suspend fun load() {
        val who = library.owner
        if (who != askedFor) {
            askedFor = who; account = emptyList(); languages = emptyList(); val kept = library.note(KEY)
            less = kept?.optJSONArray("less").strings().toSet(); moods = MoodMemory(kept?.optJSONObject("moods"))
            if (who.isNotEmpty()) scope.launch { try { val o = api.ask("/api/me/taste", own = true) as? JSONObject
                if (o != null && library.owner == who) { account = scores(o, "topArtists"); languages = scores(o, "languages"); build() } } catch (_: ApiProblem) {} }
        }
        build()
    }
    private fun scores(o: JSONObject, k: String) = o.optJSONArray(k).objects().map { it.optString("name") to it.optDouble("score", 0.0) }
    private suspend fun build() {
        val who = library.owner; val plays = library.history(120); val liked = library.liked.orEmpty(); val follows = library.follows.map { it.name }; val now = System.currentTimeMillis()
        val b = withContext(Dispatchers.Default) { Book.of(plays, liked, follows, account, languages, less, now, ::hourOf) }; if (library.owner == who) book = b
    }

    fun rank(from: List<Song>, n: Int = 20): List<Pick> { val b = book?.takeIf { !it.empty } ?: return from.take(n).map { Pick(it, "") }; val now = System.currentTimeMillis(); return b.pick(from, n, settings.adventure, now, Book.partOf(hourOf(now))) }
    /** The account's taste with this phone's, for the radio. */
    fun blend(artists: List<Pair<String, Double>>, spoken: List<String>): Taste {
        val mine = book?.topArtists.orEmpty().take(30); val top = (mine.maxOfOrNull { it.second } ?: 1.0).coerceAtLeast(1.0); val theirs = (artists.maxOfOrNull { it.second } ?: 1.0).coerceAtLeast(1.0); val all = LinkedHashMap<String, Pair<String, Double>>()
        for ((n, v) in artists) all[artistKey(n)] = n to v / theirs; for ((n, v) in mine) all.merge(artistKey(n), n to v / top) { a, b -> if (b.second > a.second) b else a }
        return Taste(all.filterKeys { it !in less }.values.toList(), (spoken + settings.languages + book?.languages.orEmpty().filter { it.value > 1 }.keys).distinct())
    }

    fun heard(l: Listen) { val m = Mood.entries.firstOrNull { it.label == l.from } ?: return; if (!settings.learning || l.exit == Exit.Lost) return; moods.record(m, l.song.leadArtist, verdict(l.heardSec, l.exit, l.positionSec, l.song.duration.toDouble())); keep() }
    fun lessOf(artist: String, on: Boolean) { val k = artistKey(artist); less = if (on) less + k else less - k; keep(); scope.launch { build() } }
    /** Turns learning on or off, here and in the account. The account forgets what it learned when it is turned off. */
    suspend fun learn(on: Boolean) { settings.learning(on); if (library.owner.isNotEmpty()) { api.ask("/api/me/settings", body = JSONObject().put("personalization", on), own = true, method = "PATCH"); if (!on) { account = emptyList(); languages = emptyList(); build() } } }
    /** Starts again: plays, moods and choices go. Songs, likes and playlists stay. */
    suspend fun reset() {
        library.forgetPlays(); less = emptySet(); moods = MoodMemory(); account = emptyList(); languages = emptyList(); keep()
        // The account has no "forget" of its own: turning learning off erases what it knows, and on starts clean.
        if (library.owner.isNotEmpty()) { api.ask("/api/me/settings", body = JSONObject().put("personalization", false), own = true, method = "PATCH"); if (settings.learning) api.ask("/api/me/settings", body = JSONObject().put("personalization", true), own = true, method = "PATCH") }
        build()
    }
    private fun keep() = library.note(KEY, json())
    fun json(): JSONObject = JSONObject().put("less", JSONArray(less.toList())).put("moods", moods.json())
    fun restore(o: JSONObject) { less = less + o.optJSONArray("less").strings(); o.optJSONObject("moods")?.let { if (moods.moods.isEmpty()) moods = MoodMemory(it) }; keep(); scope.launch { build() } }
    private fun hourOf(at: Long) = Calendar.getInstance().apply { timeInMillis = at }.get(Calendar.HOUR_OF_DAY)
    private companion object { const val KEY = "taste" }
}
