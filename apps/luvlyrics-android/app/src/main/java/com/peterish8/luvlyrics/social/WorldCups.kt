package com.peterish8.luvlyrics.social

import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.text
import com.peterish8.luvlyrics.data.Api
import com.peterish8.luvlyrics.data.ApiProblem
import org.json.JSONObject

/** A song in a Cup. [id] is the Cup's own name for it, which votes use; [song] is what plays. */
data class Entrant(val id: String, val song: Song)
data class Battle(val id: String, val round: String, val number: Int, val count: Int, val sides: List<Entrant>, val winner: String?)
/** A line in the list of Cups. */
data class CupLine(val id: String, val name: String, val quick: Boolean, val state: String, val songs: Int, val rounds: Int, val votes: Int, val battles: Int, val round: String?, val updatedAt: Long)
data class Cup(val id: String, val name: String, val about: String, val quick: Boolean, val state: String, val revision: Int, val entrants: List<Entrant>, val votes: Int, val total: Int, val rounds: Int, val current: Battle?, val battles: List<Battle>, val podium: List<Entrant>) {
    val ready get() = state == "ready"
    val playing get() = state == "playing"
    val done get() = state == "complete"
}
/** What a new Cup is made from. [pool] is one of [WorldCups.POOLS]. */
data class CupPlan(val size: Int = 8, val pool: String = "surprise", val playlist: String? = null, val artist: String = "", val language: String = "")

/** Where a Cup is kept and played: the account ([WorldCups]) or only this phone ([HomeCups]). */
interface CupRoom {
    suspend fun get(id: String): Cup
    /** "start", "undo", "restart" or "reshuffle". */
    suspend fun act(c: Cup, what: String): Cup
    suspend fun vote(c: Cup, battle: Battle, winner: Entrant): Cup
    suspend fun replace(c: Cup, out: Entrant, into: Song): Cup
    /** Saves the best [size] songs, or all of them when null, and returns the playlist's name. */
    suspend fun save(c: Cup, size: Int?): String
}

/** The Music World Cup: songs meet two at a time until one is left. The server keeps every Cup, so it goes on from the website too. */
class WorldCups(private val api: Api) : CupRoom {
    suspend fun list(archived: Boolean = false, before: Long? = null): List<CupLine> = (api.ask(ROOT, mapOf("archived" to if (archived) "1" else "0", "before" to before?.toString()), own = true) as? org.json.JSONArray).objects().map(::line)
    override suspend fun get(id: String): Cup = cup(api.ask("$ROOT/${api.seg(id)}", own = true))
    suspend fun make(p: CupPlan): Cup = cup(api.ask("$ROOT/quick", body = JSONObject().put("size", p.size).put("pool", p.pool).putOpt("playlistId", p.playlist?.takeIf { p.pool == "playlist" }).putOpt("artist", p.artist.trim().ifEmpty { null }).putOpt("language", p.language.trim().ifEmpty { null }), own = true))
    override suspend fun act(c: Cup, what: String): Cup = send(c, JSONObject().put("action", what))
    override suspend fun vote(c: Cup, battle: Battle, winner: Entrant): Cup = send(c, JSONObject().put("action", "vote").put("battleId", battle.id).put("winnerId", winner.id))
    override suspend fun replace(c: Cup, out: Entrant, into: Song): Cup = send(c, JSONObject().put("action", "replace").put("songId", out.id).put("replacementId", into.apiId))
    override suspend fun save(c: Cup, size: Int?): String = (api.ask("$ROOT/${api.seg(c.id)}/playlist", body = JSONObject().put("size", size ?: "all"), own = true) as? JSONObject)?.optString("name").orEmpty()
    /** Songs the votes point to, once there are enough of them. */
    suspend fun mix(): Pair<String, List<Song>>? = (api.ask("$ROOT/mix", own = true) as? JSONObject)?.let { it.optString("title") to Song.list(it.optJSONArray("songs")) }?.takeIf { it.second.isNotEmpty() }

    private suspend fun send(c: Cup, body: JSONObject) = cup(api.ask("$ROOT/${api.seg(c.id)}/action", body = body.put("revision", c.revision), own = true))

    companion object {
        private const val ROOT = "/api/world-cup"
        val SIZES = listOf(8, 16, 32, 64)
        val POOLS = listOf("surprise" to "Surprise me", "library" to "My library", "liked" to "Liked songs", "history" to "What I played", "artists" to "My artists", "languages" to "My languages", "playlist" to "A playlist")

        fun line(o: JSONObject) = CupLine(o.optString("id"), o.optString("name"), o.optString("mode") == "quick", o.optString("status"), o.optInt("participantCount"), o.optInt("rounds"), o.optInt("votes"), o.optInt("totalBattles"), o.text("currentRound"), o.optLong("updatedAt"))
        fun cup(v: Any?): Cup {
            val o = v as? JSONObject ?: throw ApiProblem(502, "This Cup didn’t load. Try again.")
            return Cup(o.optString("id"), o.optString("name"), o.optString("description"), o.optString("mode") == "quick", o.optString("status"), o.optInt("revision"), o.optJSONArray("songs").objects().map(::entrant), o.optJSONArray("votes")?.length() ?: 0,
                o.optInt("totalBattles"), o.optInt("rounds"), o.optJSONObject("current")?.let(::battle), o.optJSONArray("battles").objects().map(::battle), o.optJSONArray("podium").objects().map(::entrant))
        }
        private fun battle(o: JSONObject) = Battle(o.optString("id"), o.optString("roundName"), o.optInt("number"), o.optInt("count"), o.optJSONArray("songs").objects().map(::entrant), o.text("winnerId"))
        private fun entrant(o: JSONObject): Entrant {
            val id = o.optString("id"); val gaana = o.optString("source") == "Gaana"; val bare = id.removePrefix("gaana:")
            return Entrant(id, Song(if (gaana) "gaana:$bare" else "saavn:$bare", o.optString("title"), o.optString("artist"), artwork = o.optString("artwork"), stream = "/api/stream/" + if (gaana) "gaana:$bare" else bare, duration = o.optInt("duration"), language = o.text("language")))
        }
    }
}
