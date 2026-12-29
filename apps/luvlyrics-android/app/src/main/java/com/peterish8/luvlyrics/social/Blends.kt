package com.peterish8.luvlyrics.social

import com.peterish8.luvlyrics.BuildConfig
import com.peterish8.luvlyrics.account.Account
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.strings
import com.peterish8.luvlyrics.core.text
import com.peterish8.luvlyrics.data.Api
import com.peterish8.luvlyrics.data.ApiProblem
import org.json.JSONObject
import java.time.LocalDate
import java.time.ZoneOffset

/** A member as the others see them: a name and initials, never a photo or email. */
data class Member(val id: String, val name: String, val initials: String, val isYou: Boolean, val learning: Boolean)
data class Blend(val id: String, val name: String, val count: Int, val members: List<Member>, val builtFor: String?) {
    /** The server counts days in UTC. */
    val today: Boolean get() = builtFor == LocalDate.now(ZoneOffset.UTC).toString()
}
data class BlendTrack(val song: Song, val of: List<String>, val discovery: Boolean)
data class Change(val up: Boolean, val points: Int, val artist: String)
data class BlendDetail(
    val summary: Blend, val match: Int?, val lowConfidence: Boolean, val change: Change?, val tracks: List<BlendTrack>,
    val stale: Boolean, val enough: Boolean,
) {
    val id get() = summary.id
    val name get() = summary.name
    val members get() = summary.members
    val ready get() = enough && members.size >= 2
}
data class Invite(val inviter: String, val full: Boolean)

/** The words listeners read, the same as packages/shared/blendCopy.ts. */
object BlendText {
    const val CONSENT_TITLE = "Blend your taste with a friend"
    const val CONSENT = "Your most-played songs, likes and playlists shape a playlist that everyone in this Blend can see. They see songs and your taste match, never how much you listen. You can leave at any time."
    const val SIGN_IN = "Sign in to make a Blend. Blends need an account so your friend knows it’s you."
    const val FULL = "This Blend is full."
    const val NOT_ENOUGH = "Not enough to blend yet. Like a few songs or keep listening, and it fills in."
    const val LOW = "Early days, estimated from limited taste data"

    fun change(c: Change, tracks: List<BlendTrack>): String {
        val artist = tracks.asSequence().flatMap { it.song.artist.split(",", "&").asSequence() }.map { it.trim() }.firstOrNull { it.equals(c.artist, true) }
            ?: c.artist.split(' ').joinToString(" ") { it.replaceFirstChar(Char::uppercase) }
        return if (c.up) "Up ${c.points} points: your overlap around $artist increased." else "Down ${c.points} points: your overlap around $artist decreased."
    }
    /** Whose taste a song came from. */
    fun from(t: BlendTrack, members: List<Member>): String {
        if (t.discovery) return "A new suggestion for you"
        val names = members.filter { it.id in t.of }.sortedByDescending { it.isYou }.map { if (it.isYou) "You" else it.name }
        return if (names.size > 1) names.dropLast(1).joinToString(", ") + " and " + names.last() else names.firstOrNull().orEmpty()
    }
}

/** Blend over Allegra's API (docs/api-contract.md, "Blend"). Every call throws [ApiProblem] with words to show. */
class Blends(private val api: Api) {
    private suspend fun obj(path: String, body: JSONObject? = null, own: Boolean = true) =
        api.ask(path, body = body, own = own) as? JSONObject ?: throw ApiProblem(500, "That didn’t load. Try again.")
    private fun consent() = JSONObject().put("consent", JSONObject().put("policyVersion", Account.POLICY))
    private fun at(id: String) = "/api/blends/${api.seg(id)}"

    suspend fun list(): List<Blend> = (api.ask("/api/blends", own = true) as? org.json.JSONArray).objects().map(::blend)
    suspend fun create(): Blend = blend(obj("/api/blends", consent()))
    suspend fun leave(id: String) { api.ask("${at(id)}/leave", body = JSONObject(), own = true) }
    /** The live join link. */
    suspend fun invite(id: String): String {
        val o = obj("${at(id)}/invite", JSONObject().put("regenerate", false)); val url = o.optString("url")
        return if (url.startsWith("http")) url else "${BuildConfig.API_URL}/blend/join/${o.optString("code")}"
    }
    /** Anyone with the link may read this, signed in or not. */
    suspend fun preview(code: String): Invite = obj("/api/blend-invites/${api.seg(code)}", own = false).let { Invite(it.optString("inviterName"), it.optBoolean("full")) }
    suspend fun accept(code: String): Blend = blend(obj("/api/blend-invites/${api.seg(code)}/accept", consent()))

    suspend fun get(id: String): BlendDetail {
        val o = obj(at(id)); val members = o.optJSONArray("members").objects().map(::member); val pairs = o.optJSONArray("pairs").objects()
        val tracks = o.optJSONArray("tracks").objects().mapNotNull { t ->
            t.optJSONObject("song")?.let(Song::fromSnapshot)?.let { BlendTrack(it, t.optJSONArray("for").strings(), t.optString("kind") == "discovery") }
        }
        val change = o.optJSONObject("change")?.let { Change(it.optString("kind") == "up", it.optInt("points"), it.optString("artist")) }
        return BlendDetail(
            Blend(o.optString("id"), o.optString("name"), members.size, members, o.text("builtFor")),
            // A group's match is the average of its pairs.
            if (members.size < 2 || pairs.isEmpty()) null else Math.round(pairs.sumOf { it.optInt("match") }.toDouble() / pairs.size).toInt(),
            members.size == 2 && pairs.firstOrNull()?.optString("confidence") == "low", change, tracks, o.optBoolean("stale"), o.optString("state") == "ready",
        )
    }

    private fun member(o: JSONObject) = Member(o.optString("userId"), o.optString("displayName"), o.optString("initials"), o.optBoolean("isYou"), o.optBoolean("learning", true))
    private fun blend(o: JSONObject): Blend {
        val members = o.optJSONArray("members").objects().map(::member)
        return Blend(o.optString("id"), o.optString("name"), o.optInt("memberCount", members.size), members, o.text("builtFor"))
    }
}
