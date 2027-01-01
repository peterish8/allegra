package com.peterish8.luvlyrics.social

import com.peterish8.luvlyrics.BuildConfig
import com.peterish8.luvlyrics.account.Account
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.strings
import com.peterish8.luvlyrics.core.text
import com.peterish8.luvlyrics.data.Api
import com.peterish8.luvlyrics.data.ApiProblem
import com.peterish8.luvlyrics.restore.SafeFiles
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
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

/**
 * What each Blend was when it was last seen, on this phone and for this listener only. The server may have to build a day's Blend
 * before it answers, which takes seconds; the page opens with this at once and the new one takes its place.
 */
class BlendShelf(private val files: SafeFiles, private val scope: CoroutineScope, private val disk: CoroutineDispatcher, private val owner: () -> String) {
    private var who: String? = null; private var list: JSONArray? = null; private val of = LinkedHashMap<String, JSONObject>()
    /** Read once, off the main thread. Later calls return at once. */
    suspend fun open() { val me = owner(); if (who == me) return
        val o = withContext(disk) { files.read(FILE)?.takeIf { it.optString("owner") == me } }; if (owner() != me || who == me) return
        who = me; list = o?.optJSONArray("list"); of.clear(); o?.optJSONObject("of")?.let { a -> for (k in a.keys()) a.optJSONObject(k)?.let { of[k] = it } } }
    fun all(): JSONArray? = list.takeIf { who == owner() }
    fun one(id: String): JSONObject? = of[id].takeIf { who == owner() }
    fun keep(l: JSONArray) { if (who != owner()) return; list = l; val ids = l.objects().map { it.optString("id") }.toSet(); of.keys.retainAll(ids); save() }
    fun keep(id: String, o: JSONObject) { if (who != owner()) return; of.remove(id); of[id] = o; while (of.size > 6) of.remove(of.keys.first()); save() }
    fun drop(id: String) { of.remove(id); list?.let { l -> list = JSONArray().also { a -> l.objects().filter { it.optString("id") != id }.forEach(a::put) } }; if (who == owner()) save() }
    /** Signed out: nothing of it stays. */
    fun forget() { who = null; list = null; of.clear(); scope.launch(disk) { files.drop(FILE) } }
    private fun save() { val me = who; val l = list; val all = of.toMap(); scope.launch(disk) { if (who == me) runCatching { files.write(FILE, JSONObject().put("owner", me).putOpt("list", l).put("of", JSONObject().also { o -> all.forEach { (k, v) -> o.put(k, v) } }).toString()) } } }
    private companion object { const val FILE = "blends.json" }
}

/** Blend over Allegra's API (docs/api-contract.md, "Blend"). Every call throws [ApiProblem] with words to show. */
class Blends(private val api: Api, private val shelf: BlendShelf? = null) {
    /** The lists and Blends as they were last seen, without asking anyone. */
    fun lastList(): List<Blend>? = shelf?.all()?.objects()?.map(::blend)
    fun last(id: String): BlendDetail? = shelf?.one(id)?.let(::detail)
    suspend fun open() { shelf?.open() }
    fun forget() { shelf?.forget() }
    /** Asks for the Blends that are not from today yet while the listener still looks at their list, so the one they tap is there. */
    suspend fun ahead(l: List<Blend>) { for (b in l.filter { it.count >= 2 }.take(3)) if (last(b.id)?.summary?.today != true) try { get(b.id) } catch (_: ApiProblem) { return } }
    private suspend fun obj(path: String, body: JSONObject? = null, own: Boolean = true) =
        api.ask(path, body = body, own = own) as? JSONObject ?: throw ApiProblem(500, "That didn’t load. Try again.")
    private fun consent() = JSONObject().put("consent", JSONObject().put("policyVersion", Account.POLICY))
    private fun at(id: String) = "/api/blends/${api.seg(id)}"

    suspend fun list(): List<Blend> { open(); return (api.ask("/api/blends", own = true) as? JSONArray).also { if (it != null) shelf?.keep(it) }.objects().map(::blend) }
    suspend fun create(): Blend = blend(obj("/api/blends", consent()))
    suspend fun leave(id: String) { api.ask("${at(id)}/leave", body = JSONObject(), own = true); shelf?.drop(id) }
    /** The live join link. */
    suspend fun invite(id: String): String {
        val o = obj("${at(id)}/invite", JSONObject().put("regenerate", false)); val url = o.optString("url")
        return if (url.startsWith("http")) url else "${BuildConfig.API_URL}/blend/join/${o.optString("code")}"
    }
    /** Anyone with the link may read this, signed in or not. */
    suspend fun preview(code: String): Invite = obj("/api/blend-invites/${api.seg(code)}", own = false).let { Invite(it.optString("inviterName"), it.optBoolean("full")) }
    suspend fun accept(code: String): Blend = blend(obj("/api/blend-invites/${api.seg(code)}/accept", consent()))

    suspend fun get(id: String): BlendDetail { open(); val o = try { obj(at(id)) } catch (e: ApiProblem) { if (e.code == 404) shelf?.drop(id); throw e }; shelf?.keep(id, o); return detail(o) }
    private fun detail(o: JSONObject): BlendDetail {
        val members = o.optJSONArray("members").objects().map(::member); val pairs = o.optJSONArray("pairs").objects()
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
