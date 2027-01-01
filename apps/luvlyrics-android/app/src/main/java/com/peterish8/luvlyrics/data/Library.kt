package com.peterish8.luvlyrics.data

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.room.withTransaction
import com.peterish8.luvlyrics.core.Exit
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.Words
import com.peterish8.luvlyrics.core.text
import com.peterish8.luvlyrics.play.Listen
import com.peterish8.luvlyrics.taste.Heard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import org.json.JSONArray
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.UUID

data class Playlist(val id: String, val name: String, val description: String?, val cover: String?, val songs: Int, val seconds: Int, val offline: Boolean, val updatedAt: Long)

/** What came in with a [Crate]. */
data class Brought(val songs: Int, val likes: Int, val playlists: Int)

/**
 * The listener's own things: saved songs, likes, playlists, follows, searches and what was played. Screens read the state;
 * every change is written here, together with the note that tells the account about it.
 *
 * Songs only this phone has never leave it. Follows and saved songs are this phone's too: the account has no place for them.
 */
/** What a guest's library does when they sign in: both together, the account's, or this phone's. */
enum class Join { Both, Account, Phone }
data class Made(val likes: Int, val lists: Int)

@OptIn(ExperimentalCoroutinesApi::class)
class Library(private val db: Db, private val scope: CoroutineScope, first: String) {
    private val shown = MutableStateFlow(first)
    /** Each change of [owner]. */
    val owners: StateFlow<String> get() = shown
    /** The account whose rows are shown, or "" for a guest. */
    val owner: String get() = shown.value

    /** Null until the first read, so a page can wait instead of claiming there is nothing. */
    var songs by mutableStateOf<List<Song>?>(null); private set
    var liked by mutableStateOf<List<Song>?>(null); private set
    var likedRefs by mutableStateOf<Set<String>>(emptySet()); private set
    var playlists by mutableStateOf<List<Playlist>?>(null); private set
    var downloaded by mutableStateOf<List<Song>>(emptyList()); private set
    var hidden by mutableStateOf<List<Song>>(emptyList()); private set
    private var played by mutableStateOf<List<Song>>(emptyList())
    private var cloud by mutableStateOf<List<Song>?>(null)
    private var gone by mutableStateOf<Set<String>>(emptySet())
    val recent by derivedStateOf { recentShown(cloud, played, gone) }
    var searches by mutableStateOf<List<SearchRow>>(emptyList()); private set
    var follows by mutableStateOf<List<FollowRow>>(emptyList()); private set
    /** Where each downloaded song is, for the player. */
    var files by mutableStateOf<Map<String, String>>(emptyMap()); private set
    /** The listener paused learning: plays and searches are not kept while it is on. */
    var learning = true
    /** Something is waiting for the account. */
    var onChange: () -> Unit = {}
    /** A signed-in listener liked a song the account cannot hold. */
    var onStaysHere: () -> Unit = {}
    private val writes = Mutex()

    init {
        watch({ db.songs().library().map { it.songs() } }) { songs = it }
        watch({ o -> db.songs().likedSongs(o).map { it.songs() } }) { list -> liked = list; likedRefs = list.mapTo(HashSet()) { it.ref } }
        watch({ o -> db.playlists().all(o).map { rows -> rows.map { Playlist(it.row.id, it.row.name, it.row.description, it.row.cover, it.songs, it.seconds, it.row.offline, it.row.updatedAt) } } }) { playlists = it }
        watch({ db.songs().downloaded() }) { rows -> downloaded = rows.songs(); files = rows.mapNotNull { r -> r.file?.let { r.ref to it } }.toMap() }
        watch({ db.songs().hidden().map { it.songs() } }) { hidden = it }
        watch({ o -> db.history().recent(o, 60).map { it.songs() } }) { played = it }
        watch({ o -> db.history().searches(o) }) { searches = it }
        watch({ o -> db.songs().follows(o) }) { follows = it }
        // The last account list is kept, so Recently played opens as it was left, offline too.
        scope.launch { owners.collectLatest { who ->
            if (who.isEmpty()) return@collectLatest
            val kept = db.jobs().meta("recent:$who"); val removed = db.jobs().meta("gone:$who")?.split('\n')?.filter { it.isNotEmpty() }.orEmpty()
            if (owner == who) { gone = gone + removed; if (cloud == null && kept != null) cloud = Song.restoreList(JSONArray(kept)) }
        } }
    }
    private fun <T> watch(from: (String) -> Flow<T>, show: (T) -> Unit) { scope.launch { owners.flatMapLatest(from).flowOn(Dispatchers.Default).collect { show(it) } } }
    private fun List<SongRow>.songs() = map(SongRow::song)

    fun change(owner: String) { if (owner != owners.value) { cloud = null; gone = emptySet() }; shown.value = owner }

    /** Reads the account's Recently played, so what was played on another device is here too. [fetch] may fail: the last list stays. */
    suspend fun pull(fetch: suspend () -> List<Song>) {
        val who = owner; if (who.isEmpty()) return
        val got = try { fetch() } catch (e: ApiProblem) { return }
        if (owner == who) { cloud = got; keepRecent() }
    }
    private fun keepRecent() { val o = owner; val list = cloud ?: return; if (o.isEmpty()) return
        scope.launch { writes.withLock { db.jobs().setMeta(MetaRow("recent:$o", JSONArray(list.take(25).map { it.json() }).toString())) } } }
    /** The account has no way to remove one, so this phone remembers what not to show. */
    private fun hideRecent(change: (Set<String>) -> Set<String>) { gone = change(gone); val kept = gone.joinToString("\n"); write { o -> db.jobs().setMeta(MetaRow("gone:$o", kept)) } }

    /* ---------- reading one thing ---------- */

    fun isLiked(s: Song) = s.ref in likedRefs
    fun playlist(id: String): Flow<Playlist?> = combine(db.playlists().one(id), db.playlists().songs(id)) { p, s -> p?.let { Playlist(it.id, it.name, it.description, it.cover, s.size, s.sumOf(SongRow::duration), it.offline, it.updatedAt) } }
    fun songsOf(id: String): Flow<List<Song>> = db.playlists().songs(id).map { it.songs() }.flowOn(Dispatchers.Default)
    fun holding(s: Song): Flow<List<String>> = db.playlists().holding(owner, s.ref)
    /** When each song joined the playlist. */
    fun addedIn(id: String): Flow<Map<String, Long>> = db.playlists().watchRows(id).map { rows -> rows.associate { it.ref to it.addedAt } }
    suspend fun row(ref: String): SongRow? = db.songs().one(ref)

    /* ---------- songs ---------- */

    /** Calling the result puts the song back where it was among the likes. */
    fun toggleLike(s: Song): () -> Unit {
        val on = !isLiked(s); val at = now(); var was: Long? = null
        // The heart answers the finger; the database follows.
        likedRefs = if (on) likedRefs + s.ref else likedRefs - s.ref
        if (on && owner.isNotEmpty() && !s.onPhone && mine(s.ref)) onStaysHere()
        write { o ->
            if (on) { db.songs().learn(listOf(s)); db.songs().like(LikeRow(o, s.ref, at)) } else { was = db.songs().likedAt(o, s.ref); db.songs().unlike(o, s.ref) }
            if (!s.onPhone) tell(o, if (on) SyncPlan.likeOp(s.ref, s.snapshot(), at) else SyncPlan.unlikeOp(s.ref, at))
        }
        if (on) return { if (isLiked(s)) toggleLike(s) }
        return { likedRefs = likedRefs + s.ref; write { o -> db.songs().learn(listOf(s)); db.songs().like(LikeRow(o, s.ref, was ?: at)); if (!s.onPhone) tell(o, SyncPlan.likeOp(s.ref, s.snapshot(), now())) } }
    }
    /** Puts songs in the Library or takes them out. A song that comes back later is new again; calling the result puts everything as it was. */
    fun save(list: List<Song>, on: Boolean = true): () -> Unit {
        var was: List<SongRow> = emptyList()
        write { db.songs().learn(list); was = list.map { it.ref }.chunked(900).flatMap { db.songs().some(it) }; val at = now(); val had = was.associateBy { it.ref }; list.forEachIndexed { i, s -> if (had[s.ref]?.saved != on) db.songs().save(s.ref, on, at - i) } }
        return { write { was.forEach { if (it.saved != on) db.songs().saved(it.ref, it.saved, it.addedAt) } } }
    }
    fun hide(s: Song, on: Boolean) = write { db.songs().learn(listOf(s)); db.songs().hide(s.ref, on) }
    /** The listener's own names for a song. The catalog never writes over them. */
    fun rename(s: Song, title: String, artist: String, album: String?): () -> Unit { var was: SongRow? = null; var named = false; val key = "named:${s.ref}"
        write { db.songs().learn(listOf(s)); was = db.songs().one(s.ref); named = db.jobs().meta(key) != null; db.songs().rename(s.ref, title.trim().ifEmpty { s.title }, artist.trim(), album?.trim()?.ifEmpty { null }); db.jobs().setMeta(MetaRow(key, "1")); tellNew(s.ref) }
        return { write { was?.let { db.songs().rename(it.ref, it.title, it.artist, it.album) }; if (!named) db.jobs().dropMeta(key); tellNew(s.ref) } } }
    fun cover(s: Song, uri: String?): () -> Unit { var was: String? = null; write { db.songs().learn(listOf(s)); was = db.songs().one(s.ref)?.cover; db.songs().cover(s.ref, uri); tellNew(s.ref) }; return { write { db.songs().cover(s.ref, was); tellNew(s.ref) } } }
    /** Told when a song has a new name or picture, so the one that plays shows it too. */
    var onNew: (Song) -> Unit = {}
    private suspend fun tellNew(ref: String) { db.songs().one(ref)?.song()?.let { s -> scope.launch { onNew(s) } } }
    /** How often this listener has really heard a song, counted as in the stats. */
    suspend fun timesPlayed(s: Song): Int = db.history().times(owner, s.ref)
    /** Songs deleted since the app started, so a page that read the phone's files knows to read them again. */
    var removed by mutableStateOf(0); private set

    /** Takes a song out of everything this listener has. A file that was only this phone's loses its row too; its bytes are the caller's job. */
    fun forget(s: Song) = write { o ->
        if (db.songs().likedAt(o, s.ref) != null) { db.songs().unlike(o, s.ref); if (!s.onPhone) tell(o, SyncPlan.unlikeOp(s.ref, now())) }
        for (id in db.playlists().holds(o, s.ref)) { db.playlists().take(id, s.ref); if (!s.onPhone) tell(o, SyncPlan.removeOp(id, s.ref, now())) }
        db.songs().save(s.ref, false, 0); if (s.onPhone) db.songs().delete(s.ref)
        removed++
    }
    /** Puts [next] wherever [old] was: liked songs, every playlist at the same place, and the Library. Calling the result puts [old] back in all of them. */
    fun replace(old: Song, next: Song): () -> Unit {
        if (old.ref == next.ref) return { }
        var liked: Long? = null; var had = false; var rows: List<PlaylistSongRow> = emptyList(); var new: Set<String> = emptySet(); var kept: SongRow? = null; var nextRow: SongRow? = null
        write { o ->
            db.songs().learn(listOf(old, next)); val at = now(); kept = db.songs().one(old.ref); nextRow = db.songs().one(next.ref); had = db.songs().likedAt(o, next.ref) != null
            liked = db.songs().likedAt(o, old.ref)?.also { day ->
                db.songs().unlike(o, old.ref); db.songs().like(LikeRow(o, next.ref, day))
                if (!old.onPhone) tell(o, SyncPlan.unlikeOp(old.ref, at)); if (!next.onPhone) tell(o, SyncPlan.likeOp(next.ref, next.snapshot(), at))
            }
            val put = HashSet<String>()
            rows = db.playlists().holds(o, old.ref).mapNotNull { id ->
                val all = db.playlists().rows(id); val was = all.firstOrNull { it.ref == old.ref } ?: return@mapNotNull null
                db.playlists().take(id, old.ref); if (!old.onPhone) tell(o, SyncPlan.removeOp(id, old.ref, at))
                if (all.none { it.ref == next.ref }) { put += id; db.playlists().putSongs(listOf(was.copy(ref = next.ref))); if (!next.onPhone) tell(o, SyncPlan.addOp(id, next.ref, next.snapshot(), at)) }
                was
            }
            new = put; kept?.takeIf { it.saved }?.let { db.songs().saved(next.ref, true, it.addedAt); db.songs().save(old.ref, false, 0) }
        }
        return { write { o -> val at = now()
            liked?.let { db.songs().like(LikeRow(o, old.ref, it)); if (!old.onPhone) tell(o, SyncPlan.likeOp(old.ref, old.snapshot(), at)); if (!had) { db.songs().unlike(o, next.ref); if (!next.onPhone) tell(o, SyncPlan.unlikeOp(next.ref, at)) } }
            for (r in rows) { if (r.playlistId in new) { db.playlists().take(r.playlistId, next.ref); if (!next.onPhone) tell(o, SyncPlan.removeOp(r.playlistId, next.ref, at)) }; db.playlists().putSongs(listOf(r)); if (!old.onPhone) tell(o, SyncPlan.addOp(r.playlistId, old.ref, old.snapshot(), at)) }
            kept?.takeIf { it.saved }?.let { db.songs().saved(old.ref, true, it.addedAt); nextRow?.let { n -> db.songs().saved(n.ref, n.saved, n.addedAt) } }
        } }
    }
    /** A picture for a playlist, kept on this phone; null goes back to its songs' covers. */
    fun playlistCover(id: String, uri: String?): () -> Unit { var was: PlaylistRow? = null
        write { o -> was = mine(o, id); was?.let { db.playlists().put(it.copy(cover = uri, updatedAt = now())) } }
        return { write { o -> mine(o, id)?.let { db.playlists().put(it.copy(cover = was?.cover, updatedAt = was?.updatedAt ?: it.updatedAt)) } } } }
    private suspend fun mine(o: String, id: String) = db.owners().playlists(o).firstOrNull { it.id == id }
    fun toggleFollow(name: String, image: String?) = write { o -> if (follows.any { it.name.equals(name, true) }) db.songs().unfollow(o, follows.first { it.name.equals(name, true) }.name) else db.songs().follow(FollowRow(o, name, image, now())) }

    /* ---------- playlists ---------- */

    /** Makes a playlist and returns its id at once. */
    fun create(name: String, with: List<Song> = emptyList(), description: String? = null, cover: String? = null, id: String = newId()): String {
        val at = now(); val clean = name.trim().take(100).ifEmpty { "New playlist" }
        write { o ->
            db.playlists().put(PlaylistRow(id, o, clean, description, cover, at, at, -(at / 1000).toInt()))
            tell(o, SyncPlan.playlistOp(id, clean, description, at)); put(o, id, with, at + 1)
        }
        return id
    }
    fun renamePlaylist(id: String, name: String, description: String?): () -> Unit { var was: PlaylistRow? = null
        write { o -> val p = mine(o, id) ?: return@write; was = p; val clean = name.trim().take(100).ifEmpty { p.name }; val at = now()
            db.playlists().put(p.copy(name = clean, description = description, updatedAt = at)); tell(o, SyncPlan.playlistOp(id, clean, description, at)) }
        return { was?.let { w -> write { o -> mine(o, id)?.let { db.playlists().put(it.copy(name = w.name, description = w.description, updatedAt = w.updatedAt)); tell(o, SyncPlan.playlistOp(id, w.name, w.description, now())) } } } }
    }
    /** Deletes a playlist. The songs stay in the Library. Calling the result puts it back, at the same place and with every song where it was. */
    fun delete(id: String): () -> Unit {
        var was: PlaylistRow? = null; var held: List<Song> = emptyList(); var rows: List<PlaylistSongRow> = emptyList()
        write { o -> was = mine(o, id) ?: return@write; held = db.owners().songs(id).songs(); rows = db.playlists().rows(id); db.playlists().remove(id); tell(o, SyncPlan.playlistDeleteOp(id, now())) }
        return { write { o -> val p = was ?: return@write; val at = now(); db.playlists().put(p); db.playlists().putSongs(rows); tell(o, SyncPlan.playlistOp(p.id, p.name, p.description, at)); held.filter { !it.onPhone }.forEachIndexed { i, s -> tell(o, SyncPlan.addOp(id, s.ref, s.snapshot(), at + 1 + i)) } } }
    }
    /** Adds what is not there yet. Calling the result takes exactly those out again. */
    fun addTo(id: String, list: List<Song>): () -> Unit { var fresh: List<Song> = emptyList(); var was = 0L
        write { o -> was = mine(o, id)?.updatedAt ?: 0L; fresh = put(o, id, list, now()); if (fresh.isNotEmpty()) db.playlists().touch(id, now()) }
        return { write { o -> for (s in fresh) { db.playlists().take(id, s.ref); if (!s.onPhone) tell(o, SyncPlan.removeOp(id, s.ref, now())) }; if (fresh.isNotEmpty()) db.playlists().touch(id, was) } } }
    private suspend fun put(o: String, id: String, list: List<Song>, at: Long): List<Song> {
        if (list.isEmpty()) return list
        val have = db.playlists().rows(id).mapTo(HashSet()) { it.ref }; val fresh = list.distinctBy { it.ref }.filter { it.ref !in have }
        db.songs().learn(fresh); db.playlists().append(id, fresh.map { it.ref }, at)
        fresh.filter { !it.onPhone }.forEachIndexed { i, s -> tell(o, SyncPlan.addOp(id, s.ref, s.snapshot(), at + i)) }
        return fresh
    }
    /** Takes a song out. Calling the result puts it back where it was. */
    fun takeFrom(id: String, s: Song): () -> Unit = takeFrom(id, listOf(s))
    fun takeFrom(id: String, list: List<Song>): () -> Unit {
        var rows: List<PlaylistSongRow> = emptyList()
        write { o -> rows = db.playlists().rows(id); for (s in list) { db.playlists().take(id, s.ref); if (!s.onPhone) tell(o, SyncPlan.removeOp(id, s.ref, now())) } }
        return { write { o -> val gone = list.associateBy { it.ref }; val was = rows.filter { it.ref in gone }; if (was.isEmpty()) return@write; db.playlists().putSongs(was); db.playlists().order(id, rows.map { it.ref })
            for (r in was) { val s = gone.getValue(r.ref); if (!s.onPhone) tell(o, SyncPlan.addOp(id, s.ref, s.snapshot(), now())) } } }
    }
    /** The order is this phone's: the account keeps the order songs were added in. */
    fun reorder(id: String, refs: List<String>) = write { db.playlists().order(id, refs) }
    fun keepOffline(id: String, on: Boolean) = write { o -> db.owners().playlists(o).firstOrNull { it.id == id }?.let { db.playlists().put(it.copy(offline = on)) } }

    /* ---------- what they did ---------- */

    fun heard(l: Listen) { if (!learning || l.heardSec < 1) return
        if (l.heardSec >= 5) { cloud = cloud?.let { c -> listOf(l.song) + c.filter { it.ref != l.song.ref } }; if (l.song.ref in gone) hideRecent { it - l.song.ref }; keepRecent() }
        write { o -> db.songs().learn(listOf(l.song)); db.history().played(PlayRow(owner = o, ref = l.song.ref, startedAt = l.startedAt, heardSec = l.heardSec, positionSec = l.positionSec, durationSec = l.song.duration, exit = l.exit.word, from = l.from)) } }
    /** Remembers a search the listener acted on, not every letter on the way to it. */
    fun searched(text: String) {
        val key = Words.key(text); if (!learning || Words.letters(key) < 2) return
        write { o -> val was = db.history().search(o, key); db.history().putSearch(SearchRow(o, key, text.trim(), now(), (was?.count ?: 0) + 1)) }
    }
    fun forgetSearch(key: String): () -> Unit { var was: SearchRow? = null; write { o -> was = db.history().search(o, key); db.history().forgetSearch(o, key) }; return { write { was?.let { db.history().putSearch(it) } } } }
    fun forgetSearches(): () -> Unit { var was: List<SearchRow> = emptyList(); write { o -> was = db.owners().searches(o); db.history().forgetSearches(o) }; return { write { was.forEach { db.history().putSearch(it) } } } }
    fun forgetPlays() { hideRecent { g -> g + cloud.orEmpty().map { it.ref } }; write { o -> db.history().forgetPlays(o) } }
    /** Every listen of one song: it leaves "recently played" and the numbers. Calling the result brings them back. */
    fun forgetPlays(s: Song): () -> Unit { var was: List<PlayRow> = emptyList(); hideRecent { it + s.ref }; write { o -> was = db.history().playsOf(o, s.ref); db.history().forgetPlaysOf(o, s.ref) }; return { hideRecent { it - s.ref }; write { db.history().playedAll(was) } } }
    suspend fun plays(sinceDays: Int): List<PlayRow> = db.history().plays(owner, now() - sinceDays * 86_400_000L)

    /** Listens of the last [days], with the songs they were of. */
    suspend fun history(days: Int): List<Heard> = withContext(Dispatchers.Default) { val rows = db.history().plays(owner, now() - days * 86_400_000L); val songs = rows.map { it.ref }.distinct().chunked(900).flatMap { db.songs().some(it) }.associate { it.ref to it.song() }
        rows.mapNotNull { r -> songs[r.ref]?.let { s -> Heard(s, r.startedAt, r.heardSec, r.positionSec, Exit.entries.firstOrNull { it.word == r.exit } ?: Exit.Lost) } } }
    /** A small thing remembered for this listener only. */
    suspend fun note(key: String): JSONObject? = db.jobs().meta("note:$key:$owner")?.let { runCatching { JSONObject(it) }.getOrNull() }
    fun note(key: String, value: JSONObject) { val o = owner; scope.launch { db.jobs().setMeta(MetaRow("note:$key:$o", value.toString())) } }

    /* ---------- packing and unpacking ---------- */

    /** Everything this listener has, for a backup. */
    suspend fun pack(): Crate = withContext(Dispatchers.Default) { val o = owner; val who = db.owners()
        val likes = who.likeRows(o); val lists = who.playlists(o).map { p -> Crate.Listed(p.id, p.name, p.description, p.cover, p.createdAt, p.offline, db.playlists().rows(p.id).map { it.ref }) }; val plays = db.history().plays(o, 0)
        val refs = (likes.map { it.ref } + lists.flatMap { it.refs } + plays.map { it.ref }).toSet(); val songs = (who.savedSongs() + refs.chunked(900).flatMap { db.songs().some(it) }).distinctBy { it.ref }
        Crate(songs, likes.map { it.ref to it.at }, lists, plays, who.searches(o), who.follows(o), who.picked()) }

    /** Adds a [Crate]. What is already here wins, so bringing the same one twice changes nothing. */
    suspend fun bring(c: Crate): Brought = writes.withLock {
        val o = owner; var likes = 0; var lists = 0; var added = 0; val told = ArrayList<JSONObject>()
        db.withTransaction {
            added = db.songs().add(c.songs).count { it != -1L }; val about = c.songs.associateBy { it.ref }
            for (s in c.songs) { if (s.saved && db.songs().one(s.ref)?.saved != true) db.songs().save(s.ref, true, s.addedAt.takeIf { it > 0 } ?: now()); if (s.file != null && db.songs().one(s.ref)?.file == null) db.songs().file(s.ref, s.file, s.bytes, s.cover) }
            val had = db.owners().likedRefs(o).toHashSet()
            for ((ref, at) in c.likes) if (ref !in had && ref in about) { db.songs().like(LikeRow(o, ref, at.takeIf { it > 0 } ?: now())); likes++; about[ref]?.song()?.takeIf { !it.onPhone }?.let { told += SyncPlan.likeOp(ref, it.snapshot(), at.takeIf { t -> t > 0 } ?: now()) } }
            for (p in c.lists) {
                val here = db.owners().anyPlaylist(p.id); val id = if (here == null || here.owner == o) p.id else newId(); val at = now()
                if (here == null || here.owner != o) { val made = p.createdAt.takeIf { it > 0 } ?: at; db.playlists().put(PlaylistRow(id, o, p.name, p.description, p.cover, made, at, -(made / 1000).toInt(), p.offline)); lists++; told += SyncPlan.playlistOp(id, p.name, p.description, at) }
                val have = db.playlists().rows(id).mapTo(HashSet()) { it.ref }; val fresh = p.refs.distinct().filter { it !in have && it in about }; db.playlists().append(id, fresh, at)
                fresh.forEachIndexed { i, ref -> about[ref]?.song()?.takeIf { !it.onPhone }?.let { told += SyncPlan.addOp(id, ref, it.snapshot(), at + 1 + i) } }
            }
            db.history().playedAll(c.plays.filter { it.ref in about }.map { it.copy(id = 0, owner = o) })
            for (s in c.searches) if (db.history().search(o, s.key) == null) db.history().putSearch(s.copy(owner = o))
            for (f in c.follows) db.songs().follow(f.copy(owner = o)); for (l in c.lyrics) if (db.songs().lyrics(l.ref)?.picked != true) db.songs().putLyrics(l)
            told.forEach { tell(o, it) }
        }
        Brought(added, likes, lists)
    }.also { if (owner.isNotEmpty()) onChange() }

    /* ---------- the account's side ---------- */

    /** How many likes and playlists [who] has here, or null for none. "" is the guest. */
    suspend fun made(who: String): Made? { val likes = db.owners().likedRefs(who).size; val lists = db.owners().playlists(who).size; return if (likes + lists == 0) null else Made(likes, lists) }

    /** A guest signed in. Their plays and searches always come along; [how] is their answer for likes and playlists. Songs that are only on this phone stay whatever they choose. */
    suspend fun join(user: String, how: Join = Join.Both) = writes.withLock {
        db.withTransaction {
            if (how == Join.Account) {
                for (ref in db.owners().likedRefs("")) if (!mine(ref)) db.songs().unlike("", ref)
                for (p in db.owners().playlists("")) if (db.playlists().rows(p.id).none { mine(it.ref) }) db.playlists().remove(p.id)
                for (p in db.owners().playlists("")) tell(user, SyncPlan.playlistOp(p.id, p.name, p.description, now()))
                db.owners().move("", user); return@withTransaction
            }
            val likes = db.owners().likes("").map { it.song() }.filter { !it.onPhone }.map { it.ref to it.snapshot() }
            val lists = db.owners().playlists("").map { p -> SyncPlan.MergeList(p.id, p.name, p.description, db.owners().songs(p.id).map { it.song() }.filter { !it.onPhone }.map { it.ref to it.snapshot() }) }
            for (op in SyncPlan.mergeOps(likes, lists, now())) tell(user, op)
            if (how == Join.Phone) {
                val had = db.owners().likedRefs(user).filterNot(::mine); val lists0 = db.owners().playlists(user).map { it.id }
                for (op in SyncPlan.removeOps(had, lists0, likes.mapTo(HashSet()) { it.first }, lists.mapTo(HashSet()) { it.id }, now() + likes.size + lists.sumOf { it.items.size + 1 })) { tell(user, op); if (op.optString("op") == "unlike") db.songs().unlike(user, op.optString("ref")) else db.playlists().remove(op.optString("playlistId")) }
            }
            db.owners().move("", user)
        }
    }
    suspend fun leave(user: String) = writes.withLock { db.withTransaction { db.owners().drop(user); db.jobs().dropMeta(rev(user)); db.jobs().dropMeta("recent:$user"); db.jobs().dropMeta("gone:$user"); db.jobs().dropNotes("note:%:$user") } }

    suspend fun revision(user: String) = db.jobs().meta(rev(user))?.toLongOrNull() ?: 0L
    suspend fun waiting(user: String) = db.jobs().waiting(user, SyncPlan.BATCH)
    suspend fun sent(ids: List<String>) = db.jobs().sent(ids)

    /** Applies the account's rows together. An edit made here and not sent yet wins over the row it is about. */
    suspend fun apply(user: String, rows: List<JSONObject>, about: Map<String, Song>, whole: Boolean, revision: Long) = writes.withLock {
        db.withTransaction {
            val pending = SyncPlan.pendingTargets(db.jobs().waiting(user, -1).map { JSONObject(it.body) })
            if (whole) drop(user, rows, pending)
            for (row in SyncPlan.order(rows)) {
                if (SyncPlan.blockedByPending(row, pending)) continue
                val ref = row.optString("ref"); val list = row.optString("playlistId")
                when (row.optString("kind")) {
                    "like" -> if (!row.optBoolean("liked")) db.songs().unlike(user, ref) else song(row, about)?.let { db.songs().learn(listOf(it)); db.songs().like(LikeRow(user, ref, row.optLong("likedAt"))) }
                    "playlist" -> if (row.optBoolean("deleted")) db.playlists().remove(list) else {
                        val was = db.owners().playlists(user).firstOrNull { it.id == list }; val made = row.optLong("createdAt")
                        db.playlists().put((was ?: PlaylistRow(list, user, "", createdAt = made, position = -(made / 1000).toInt())).copy(name = row.optString("name"), description = row.text("description"), cover = row.text("coverUrl") ?: was?.cover, updatedAt = row.optLong("updatedAt", made)))
                    }
                    "playlist_item" -> if (row.optBoolean("deleted")) db.playlists().take(list, ref) else if (db.owners().playlists(user).any { it.id == list }) {
                        // A song the catalog lost keeps its place, named as unavailable, so the count stays true.
                        db.songs().learn(listOf(song(row, about) ?: SyncPlan.placeholder(ref))); db.playlists().append(list, listOf(ref), row.optLong("addedAt"))
                    }
                }
            }
            db.jobs().setMeta(MetaRow(rev(user), "$revision"))
        }
    }
    private fun song(row: JSONObject, about: Map<String, Song>) = row.optJSONObject("song")?.let { Song.fromSnapshot(it.put("ref", row.optString("ref"))) } ?: about[row.optString("ref")]
    /** A whole copy of the account arrived: rows it no longer lists go, except this phone's own songs and unsent edits. */
    private suspend fun drop(user: String, rows: List<JSONObject>, pending: Set<String>) {
        val live = rows.filterNot(SyncPlan::isTombstone); fun of(kind: String) = live.filter { it.optString("kind") == kind }
        val likes = of("like").mapTo(HashSet()) { it.optString("ref") }; val lists = of("playlist").mapTo(HashSet()) { it.optString("playlistId") }; val items = of("playlist_item").mapTo(HashSet()) { it.optString("playlistId") + "\n" + it.optString("ref") }
        for (ref in db.owners().likedRefs(user)) if (!mine(ref) && ref !in likes && "like:$ref" !in pending) db.songs().unlike(user, ref)
        for (p in db.owners().playlists(user)) if (p.id in lists || "playlist:${p.id}" in pending) { for (r in db.playlists().rows(p.id)) if (!mine(r.ref) && "${p.id}\n${r.ref}" !in items && "item:${p.id}:${r.ref}" !in pending) db.playlists().take(p.id, r.ref) } else db.playlists().remove(p.id)
    }

    /** Songs only this phone has. */
    /** A song the account cannot hold: only catalog songs are kept there, so a YouTube song or a file is this phone's to keep. */
    private fun mine(ref: String) = !(ref.startsWith("saavn:") || ref.startsWith("gaana:"))
    private suspend fun tell(o: String, op: JSONObject) { val ref = op.optString("ref"); if (o.isNotEmpty() && (ref.isEmpty() || !mine(ref))) db.jobs().queue(OutboxRow(opId = UUID.randomUUID().toString(), owner = o, kind = "library", body = op.toString(), at = op.optLong("at"))) }

    /** Changes run one after another, each whole or not at all, under the listener who made it. */
    private fun write(run: suspend (String) -> Unit) { val o = owner; scope.launch { writes.withLock { db.withTransaction { run(o) } }; if (o.isNotEmpty()) onChange() } }
    private fun now() = System.currentTimeMillis()
    private fun newId() = UUID.randomUUID().toString().replace("-", "").take(20)
    private fun rev(user: String) = "rev:$user"
}
