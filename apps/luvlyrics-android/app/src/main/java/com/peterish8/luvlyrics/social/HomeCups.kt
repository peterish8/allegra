package com.peterish8.luvlyrics.social

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.identityKey
import com.peterish8.luvlyrics.core.json
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.data.SyncPlan
import com.peterish8.luvlyrics.restore.SafeFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/* ---------- the rules, the same as packages/shared/worldCup.ts ---------- */

/** What a list of picks makes of a draw: every battle so far, the open one, and the first three once it is over. */
object Bracket {
    class Played(val battles: List<Battle>, val current: Battle?, val podium: List<Entrant>)
    fun name(left: Int) = when (left) { 8 -> "Quarter-finals"; 4 -> "Semi-finals"; 2 -> "Final"; else -> "Round of $left" }

    /** [picks] is battle id to winner id. The two who lose a semi-final meet for third place before the final. */
    fun of(id: String, songs: List<Entrant>, picks: Map<String, String>, name: (Int) -> String = ::name): Played {
        val battles = ArrayList<Battle>(); var left = songs; val beaten = ArrayList<Entrant>(); var third: Entrant? = null; var second: Entrant? = null
        fun meet(sides: List<Entrant>, round: String, title: String, number: Int, count: Int): Entrant? {
            val key = "$id:$round:$number"; val won = sides.firstOrNull { it.id == picks[key] }; battles += Battle(key, title, number, count, sides, won?.id); return won }
        while (left.size > 1) {
            if (left.size == 2 && beaten.size == 2) third = meet(beaten, "third", "Third-place battle", 1, 1) ?: break
            val on = ArrayList<Entrant>()
            for ((i, pair) in left.chunked(2).withIndex()) { val won = meet(pair, "${left.size}", name(left.size), i + 1, left.size / 2) ?: continue; val lost = pair.first { it.id != won.id }; if (left.size == 4) beaten += lost; if (left.size == 2) second = lost; on += won }
            if (on.size != left.size / 2) break; left = on
        }
        val open = battles.firstOrNull { it.winner == null }
        return Played(battles, open, if (open == null && left.size == 1) listOfNotNull(left[0], second, third) else emptyList())
    }

    /** Everybody from first to last: who went further is ahead, and of two who left in the same round, the one beaten by the better song. */
    fun ranked(c: Cup): List<Entrant> {
        if (c.podium.isEmpty()) return emptyList(); val out = ArrayList(c.podium); val seen = c.podium.mapTo(HashSet()) { it.id }
        fun put(e: Entrant?) { if (e != null && seen.add(e.id)) out += e }
        c.battles.firstOrNull { ":third:" in it.id }?.let { b -> put(b.sides.firstOrNull { it.id != b.winner }) }
        // Backwards through the rounds, and within one in the order of the winners.
        var size = c.entrants.size; val rounds = ArrayList<Int>(); while (size > 1) { rounds += size; size /= 2 }
        for (r in rounds.reversed()) { val round = c.battles.filter { ":$r:" in it.id }; for (w in out.toList()) round.firstOrNull { it.winner == w.id }?.let { b -> put(b.sides.firstOrNull { it.id != w.id }) } }
        return out
    }
    /** The songs one song met and beat, in order. */
    fun beaten(c: Cup, who: Entrant): List<Entrant> = c.battles.filter { it.winner == who.id }.mapNotNull { b -> b.sides.firstOrNull { it.id != who.id } }

    /** The Cup as it will be once the server has taken this pick, so the next two songs do not wait for the network. */
    fun after(c: Cup, battle: Battle, winner: Entrant): Cup {
        val picks = c.battles.mapNotNull { b -> b.winner?.let { b.id to it } }.toMap() + (battle.id to winner.id); val names = c.battles.filterNot { ":third:" in it.id }.associate { it.sides.size * it.count to it.round }
        val p = of(c.id, c.entrants, picks) { names[it] ?: name(it) }
        return c.copy(state = if (p.podium.isEmpty()) "playing" else "complete", votes = picks.size, current = p.current, battles = p.battles, podium = p.podium)
    }
    /** The sizes that [songs] songs can fill. */
    fun sizes(songs: Int) = WorldCups.SIZES.filter { it <= songs }
    /** Songs that may meet each other: playable, and each one once however many copies there are. */
    fun fit(songs: List<Song>): List<Song> = songs.filter { it.stream.isNotEmpty() && !SyncPlan.isPlaceholder(it) }.distinctBy { it.ref }.distinctBy { identityKey(it.title, it.artist) }
}

/** A Cup kept on this phone: the draw, and every pick in order. All the rest is worked out. */
data class Kept(val id: String, val name: String, val songs: List<Song>, val picks: List<Pair<String, String>> = emptyList(), val started: Boolean = true, val revision: Int = 0, val at: Long = 0) {
    fun cup(): Cup { val all = songs.map { Entrant(it.ref, it) }; val p = Bracket.of(id, all, picks.toMap()); val done = p.podium.isNotEmpty()
        return Cup(id, name, "", true, if (done) "complete" else if (started) "playing" else "ready", revision, all, picks.size, songs.size, Integer.numberOfTrailingZeros(songs.size), if (started && !done) p.current else null, p.battles, p.podium) }
    fun line(): CupLine { val c = cup(); return CupLine(id, name, true, c.state, songs.size, c.rounds, c.votes, c.total, c.current?.round, at) }
    fun json(): JSONObject = JSONObject().put("id", id).put("name", name).put("songs", songs.json()).put("picks", JSONArray().also { a -> picks.forEach { a.put(JSONArray().put(it.first).put(it.second)) } }).put("started", started).put("revision", revision).put("at", at)
    companion object {
        fun of(o: JSONObject): Kept? { val songs = Song.restoreList(o.optJSONArray("songs")); if (songs.size !in WorldCups.SIZES) return null; val a = o.optJSONArray("picks") ?: JSONArray()
            return Kept(o.optString("id"), o.optString("name"), songs, (0 until a.length()).mapNotNull { i -> a.optJSONArray(i)?.let { it.optString(0) to it.optString(1) } }, o.optBoolean("started", true), o.optInt("revision"), o.optLong("at")) }
    }
}

/**
 * Music World Cups on this phone, from the listener's own songs: no account and no network needed. They follow the rules of the
 * website's Cups, so the same page plays both. Kept in one small file, by listener; what a guest played comes along when they sign in.
 */
class HomeCups(private val scope: CoroutineScope, private val files: SafeFiles, private val owner: () -> String, private val keep: (String, List<Song>) -> Unit, private val now: () -> Long = System::currentTimeMillis) : CupRoom {
    var all by mutableStateOf<List<Kept>>(emptyList()); private set
    private var who: String? = null
    private val disk = Dispatchers.IO.limitedParallelism(1)
    /** The Cup to carry on with: the last one touched that has a pick in it and no winner yet. Stream may show it. */
    val going: CupLine? get() = lines().firstOrNull { it.state == "playing" && it.votes > 0 }
    /** Newest first. */
    fun lines(): List<CupLine> = if (who == owner()) all.map { it.line() } else emptyList()

    /** Reads what was kept for whoever is here now. Safe to call as often as wanted. */
    suspend fun open() { val me = owner(); if (who == me) return
        val had = withContext(disk) { files.read(FILE) }?.takeIf { it.optString("owner") == me || it.optString("owner").isEmpty() }?.optJSONArray("cups").objects().mapNotNull(Kept::of)
        if (who != me && owner() == me) { who = me; all = had } }

    /** Draws a new Cup from [songs] and starts it. */
    suspend fun make(name: String, songs: List<Song>, size: Int, random: java.util.Random = java.util.Random()): Cup { open(); val pool = Bracket.fit(songs)
        if (size !in Bracket.sizes(pool.size)) throw ApiProblem(400, "A Cup of $size needs $size different songs.")
        val k = Kept("home:${java.util.UUID.randomUUID()}", name, pool.shuffled(random).take(size), at = now()); put(k); return k.cup() }

    override suspend fun get(id: String): Cup { open(); return find(id).cup() }
    override suspend fun act(c: Cup, what: String): Cup = change(c) { k -> when (what) {
        "start" -> k.copy(started = true); "undo" -> k.copy(picks = k.picks.dropLast(1)); "restart" -> k.copy(picks = emptyList(), started = false); "reshuffle" -> k.copy(songs = k.songs.shuffled()); else -> k } }
    override suspend fun vote(c: Cup, battle: Battle, winner: Entrant): Cup = change(c) { k -> if (k.cup().current?.id == battle.id) k.copy(picks = k.picks + (battle.id to winner.id)) else k }
    override suspend fun replace(c: Cup, out: Entrant, into: Song): Cup = change(c) { k -> if (k.picks.isNotEmpty() || k.songs.any { it.ref == into.ref }) k else k.copy(songs = k.songs.map { if (it.ref == out.id) into else it }) }
    override suspend fun save(c: Cup, size: Int?): String { val best = Bracket.ranked(c).map { it.song }; val name = if (size == null) c.name else "Top $size, ${c.name}"; keep(name, best.take(size ?: best.size)); return name }
    /** Takes a Cup away and hands back the way to undo that. */
    fun drop(id: String): () -> Unit { val at = all.indexOfFirst { it.id == id }; val k = all.getOrNull(at); all = all.filterNot { it.id == id }; write()
        return { if (k != null && all.none { it.id == id }) { all = all.toMutableList().apply { add(at.coerceIn(0, size), k) }; write() } } }
    fun forget() { all = emptyList(); who = null; scope.launch(disk) { files.drop(FILE) } }

    private fun find(id: String) = all.firstOrNull { it.id == id } ?: throw ApiProblem(404, "This Cup isn’t on this phone any more.")
    private suspend fun change(c: Cup, how: (Kept) -> Kept): Cup { open(); val was = find(c.id); val k = how(was); if (k == was) return was.cup(); return k.copy(revision = was.revision + 1, at = now()).also(::put).cup() }
    private fun put(k: Kept) { all = (listOf(k) + all.filterNot { it.id == k.id }).take(MOST); write() }
    private fun write() { val me = who ?: return; val o = JSONObject().put("owner", me).put("cups", JSONArray().also { a -> all.forEach { a.put(it.json()) } }).toString(); scope.launch(disk) { runCatching { files.write(FILE, o) } } }

    companion object { const val FILE = "cups.json"; const val MOST = 40; fun isHome(id: String) = id.startsWith("home:") }
}
