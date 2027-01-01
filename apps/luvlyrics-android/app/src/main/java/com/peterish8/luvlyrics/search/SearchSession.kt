package com.peterish8.luvlyrics.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.peterish8.luvlyrics.core.Album
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Words
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.data.Known
import com.peterish8.luvlyrics.data.OwnAlbum
import com.peterish8.luvlyrics.data.OwnArtist
import com.peterish8.luvlyrics.data.Playlist
import com.peterish8.luvlyrics.data.OwnShelves
import com.peterish8.luvlyrics.data.fitting
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** What the results are narrowed to. */
enum class Scope(val label: String) { All("All"), Songs("Songs"), Artists("Artists"), Albums("Albums"), Library("Library") }

/** Where the live answer stands. Rows on screen are never taken away because of it. */
enum class Live { Idle, Asking, Done, Offline, Failed }

/** Where results come from. The API in the app, a script in the tests. */
interface SearchSource {
    suspend fun quick(query: String): List<Song>
    suspend fun full(query: String): List<Song>
    suspend fun albums(query: String): List<Album>
}

/**
 * One search, owned here from the first letter to coming back tomorrow. The text field, the rows and the network all go through it.
 *
 * Rules it keeps:
 *  - Typing is drawn at once and never replaced by a late restore or answer.
 *  - Exact answers seen before come back in the same frame.
 *  - An answer is used only for the text it was asked for.
 *  - While a finger is on the list nothing under it moves; the newest answer waits until it lifts.
 *  - A failure keeps whatever is on screen.
 */
class SearchSession(private val scope: CoroutineScope, private val source: SearchSource, private val now: () -> Long = System::currentTimeMillis) {
    var field by mutableStateOf(TextFieldValue()); private set
    /** The field is being used: recents before typing, results after. Off means the discovery page. */
    var open by mutableStateOf(false); private set
    var filter by mutableStateOf(Scope.All); private set
    var songs by mutableStateOf<List<Song>>(emptyList()); private set
    var albums by mutableStateOf<List<Album>>(emptyList()); private set
    /** Matches on this phone, which need no network. */
    var own by mutableStateOf<List<Song>>(emptyList()); private set
    /** The listener's own artists, albums and playlists that fit. They are there with the letter that found them. */
    var ownArtists by mutableStateOf<List<OwnArtist>>(emptyList()); private set
    var ownAlbums by mutableStateOf<List<OwnAlbum>>(emptyList()); private set
    var ownLists by mutableStateOf<List<Playlist>>(emptyList()); private set
    var live by mutableStateOf(Live.Idle); private set
    /** Why the last search has no answer, for [Live.Failed]. */
    var problem by mutableStateOf(""); private set
    var prediction by mutableStateOf<String?>(null); private set
    /** Set by the screen's owner: this listener's past searches, newest first, and their library. */
    var searched: List<String> = emptyList()
    var library: List<Song> = emptyList(); set(v) { val first = field.isEmpty(); field = v; index = null; if (query.isNotBlank()) mine(query, first) }
    var shelves = OwnShelves(); set(v) { val first = field.artists.isEmpty() && field.albums.isEmpty() && field.lists.isEmpty(); field = v; if (query.isNotBlank()) mine(query, first) }
    /** Music files on this phone that are not in the library. They are found here too. */
    var phone: List<Song> = emptyList(); set(v) { field = v; index = null; placed = null; if (query.isNotBlank()) mine(query) }

    val query: String get() = this.field.text
    val typing: Boolean get() = open && query.isNotBlank()

    private val seenSongs = Typeahead<Song>(text = { "${it.title} ${it.artist} ${it.album.orEmpty()}" })
    private val seenAlbums = Typeahead<Album>(80) { "${it.name} ${it.artist}" }
    /** Queries whose full answer is in [seenSongs], not only the quick one. */
    private val whole = HashSet<String>()
    private var index: List<Known<Song>>? = null
    private var asking: Job? = null
    /** Grows with every change the listener makes; a restore or an answer from before it is ignored. */
    var turn = 0; private set
    private var touching = false
    private var waiting: (() -> Unit)? = null

    fun activate() { open = true }
    /** Something else opened Search to type in it: the field takes the keyboard as soon as it is there. */
    var summoned by mutableStateOf(false)
    fun summon() { open = true; summoned = true }

    /** Everything the keyboard does comes through here. Moving the cursor is not a new search. */
    fun type(value: TextFieldValue) {
        val same = value.text == field.text; field = value; open = true
        if (!same) look(quiet = false)
    }

    /** Runs a finished query: a recent search, a suggestion or the prediction's arrow. */
    fun run(text: String) { field = TextFieldValue(text, TextRange(text.length)); open = true; look(quiet = true) }
    fun clear() { field = TextFieldValue(); look(quiet = true) }
    /** Leaves the field for discovery. The text goes with it. */
    fun close() { open = false; clear() }
    fun narrow(to: Scope) { filter = to; if (query.isNotBlank()) look(quiet = true) }
    /** The keyboard's search key: the full answer now. */
    fun submit() { if (query.isNotBlank()) look(quiet = true) }
    fun retry() { if (query.isNotBlank()) look(quiet = true) }

    /** A further page of answers for [forQuery], added under what is there. */
    fun more(forQuery: String, rows: List<Song>) { if (forQuery == query) songs = merge(songs, rows) }

    /** A finger is on the list, or has just left it. */
    fun touch(down: Boolean) { touching = down; if (!down) { waiting?.invoke(); waiting = null } }

    private fun look(quiet: Boolean) {
        turn++; asking?.cancel(); waiting = null
        val q = query; val mineTurn = turn
        mine(q); if (q.isBlank()) { songs = emptyList(); albums = emptyList(); prediction = null; live = Live.Idle; return }
        val known = seenSongs.instant(q); val knownAlbums = seenAlbums.instant(q)
        songs = known?.items.orEmpty(); albums = knownAlbums?.items.orEmpty(); predict(q)
        val key = Words.key(q)
        val fresh = known?.exact == true && key in whole && now() - known.at < FRESH_MS && (filter != Scope.Albums && filter != Scope.All || knownAlbums?.exact == true)
        if (fresh || filter == Scope.Library || Words.letters(q) < MIN_LETTERS) { live = Live.Done; return }
        live = Live.Asking
        asking = scope.launch {
            try {
                if (!quiet) delay(QUICK_MS)
                val wantAlbums = filter == Scope.All || filter == Scope.Albums
                if (known?.exact != true) {
                    // The quick answer is a help. Without it the full one is still asked for.
                    val quick = try { patient { source.quick(q) } } catch (e: ApiProblem) { if (e.offline) throw e; null }
                    if (quick != null) { seenSongs.put(q, quick, now()); whole -= key; land(mineTurn) { songs = quick; predict(q) } }
                    if (!quiet) delay(FULL_MS - QUICK_MS)
                }
                val more = if (wantAlbums) async { runCatching { source.albums(q) }.onFailure { if (it is CancellationException) throw it }.getOrNull() } else null
                // A server that was asleep or a line that was lost answers the second time.
                val full = try { patient { source.full(q) } } catch (e: ApiProblem) { if (e.offline || !e.away || e.code == 402) throw e; delay(AGAIN_MS); patient { source.full(q) } }
                // The quick rows stay where they are and the rest follows, so reading is never interrupted.
                val shown = merge(seenSongs.exact(q)?.items.orEmpty(), full); seenSongs.put(q, shown, now()); whole += key
                land(mineTurn) { songs = shown; predict(q) }
                more?.await()?.let { found -> seenAlbums.put(q, found, now()); land(mineTurn) { albums = found } }
                if (turn == mineTurn) live = Live.Done
            } catch (e: CancellationException) { throw e
            } catch (e: ApiProblem) { if (turn == mineTurn) { problem = e.text; live = if (e.offline) Live.Offline else Live.Failed } }
        }
    }
    private suspend fun <T : Any> patient(ask: suspend () -> T): T = withTimeoutOrNull(PATIENCE_MS) { ask() } ?: throw ApiProblem(0, "Search is taking too long. Try again in a moment.")

    /** Puts an answer on screen, or keeps it until the finger lifts. */
    private fun land(forTurn: Int, show: () -> Unit) {
        val go = { if (forTurn == turn) show() }
        if (touching) { val before = waiting; waiting = { before?.invoke(); go() } } else go()
    }

    private fun merge(first: List<Song>, rest: List<Song>): List<Song> {
        if (first.isEmpty()) return rest
        val real = rest.associateBy { it.ref }; val out = ArrayList<Song>(first.map { real[it.ref] ?: it })
        for (s in rest) if (out.none { Words.sameRecording(it, s) }) out += s
        return out
    }

    private fun predict(q: String) { prediction = Prediction.of(q, searched, songs.take(8).flatMap { listOf(it.leadArtist, it.name) }) }

    /** What of the listener's own is on screen for this query. */
    private var placed: HashSet<String>? = null
    /** What the listener has that fits [q], best first. A song saved from its row here stays in that row: with [anew] false nothing joins, things only leave and come back. */
    private fun mine(q: String, anew: Boolean = true) {
        val all = index ?: (library + phone.filter { p -> library.none { it.ref == p.ref } }).map { Known(it, it.name, "${it.title} ${it.artist} ${it.album.orEmpty()}") }.also { index = it }
        val here = if (anew) null else placed; fun stays(key: String) = here == null || key in here
        own = all.fitting(q).filter { stays("s:${it.ref}") }.take(40); ownArtists = shelves.artists.fitting(q).filter { stays("a:${it.name}") }.take(12)
        ownAlbums = shelves.albums.fitting(q).filter { stays("l:${it.id ?: it.name}") }.take(12); ownLists = shelves.lists.fitting(q).filter { stays("p:${it.id}") }
        if (here == null) placed = HashSet<String>().apply { own.mapTo(this) { "s:${it.ref}" }; ownArtists.mapTo(this) { "a:${it.name}" }; ownAlbums.mapTo(this) { "l:${it.id ?: it.name}" }; ownLists.mapTo(this) { "p:${it.id}" } }
    }

    /* ---------- coming back ---------- */

    /** What was on screen, put back without asking anyone. Ignored when the listener has already typed. */
    fun restore(text: String, from: Int, to: Int, wasOpen: Boolean, filter: Scope, rows: List<Song>, albums: List<Album>, at: Long) {
        if (turn != 0) return
        field = TextFieldValue(text, TextRange(from.coerceIn(0, text.length), to.coerceIn(0, text.length))); open = wasOpen; this.filter = filter
        if (text.isBlank()) return
        songs = rows; this.albums = albums; mine(text)
        if (rows.isNotEmpty()) seenSongs.put(text, rows, at)
        if (albums.isNotEmpty()) seenAlbums.put(text, albums, at)
        live = Live.Done
    }
    fun remember(answers: List<Triple<String, List<Song>, Long>>) { for ((q, rows, at) in answers) if (seenSongs.exact(q) == null) seenSongs.put(q, rows, at) }
    fun kept(n: Int = 24) = seenSongs.newest(n)
    /** Another listener, or none: nothing of the last one stays. */
    fun forget() { turn++; asking?.cancel(); seenSongs.clear(); seenAlbums.clear(); whole.clear(); searched = emptyList(); library = emptyList(); shelves = OwnShelves(); close() }

    companion object {
        /** Short enough that every pause in typing is answered. */
        const val QUICK_MS = 90L
        const val FULL_MS = 300L
        const val FRESH_MS = 5 * 60_000L
        const val MIN_LETTERS = 2
        /** How long one question may take before it is asked again. */
        const val PATIENCE_MS = 10_000L
        const val AGAIN_MS = 1_200L
    }
}
