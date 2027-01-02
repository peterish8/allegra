package com.peterish8.luvlyrics.social

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.text
import com.peterish8.luvlyrics.live.Refused
import org.json.JSONArray
import org.json.JSONObject

/** The part of the live line Friends uses (live/Live.kt). */
interface Wire {
    fun watch(path: String, args: JSONObject, got: (Any?) -> Unit): () -> Unit
    suspend fun ask(path: String, args: JSONObject): Any?
    suspend fun timed(path: String, args: JSONObject, timing: (Long, Long) -> Unit): Any? = ask(path, args)
}

/** [picture] is where their profile picture is and [flow] the colours they chose (a Tide's name), for friends and oneself only. */
data class Pal(val name: String, val displayName: String, val picture: String? = null, val flow: String? = null)
/** [pictures]: this server can keep one. */
data class Me(val name: String?, val displayName: String, val showListening: Boolean, val picture: String? = null, val pictures: Boolean = false, val flow: String? = null)

/** What to do about the listener's colours when this phone and the account differ. */
enum class Colours { Same, Send, Take }
/** [ours] are this phone's, [theirs] the account's, and [told] what the two last agreed on. Whichever moved since then is the newer choice, so two devices never undo each other. */
fun colours(ours: String, theirs: String?, told: String?) = when { ours == theirs -> Colours.Same; theirs == null || theirs == told -> Colours.Send; else -> Colours.Take }
data class Circle(val friends: List<Pal> = emptyList(), val asks: List<Pal> = emptyList(), val sent: List<Pal> = emptyList(), val blocked: List<Pal> = emptyList())
data class Mom(val id: String, val song: Song, val startSec: Double, val line: String?, val words: String?, val endsAt: Long, val createdAt: Long)
data class Reply(val from: Pal, val emoji: String?, val song: Song?)
data class Left(val moment: Mom, val replies: List<Reply>)
/** A friend's moment, and [mine]: the sticker sent to it, "song", or nothing yet. */
data class Theirs(val from: Pal, val moment: Mom, val mine: String?)
data class Hearing(val from: Pal, val song: Song, val until: Long)
/** A knock: [who] is the other person. [code] is the room to join, once they let us in. */
data class Knock(val id: String, val who: Pal, val endsAt: Long, val code: String? = null)
/** The knock this phone has out. [over] once nobody answered in time. */
data class Knocking(val to: Pal, val id: String, val endsAt: Long, val over: Boolean = false)

/** The same six as the server's (convex/schema.ts), each with its name for TalkBack. */
val STICKERS = listOf("❤️" to "Love", "🔥" to "Fire", "🥹" to "Touched", "😂" to "Funny", "✨" to "Sparkle", "🎧" to "Listening")

/** A handle as the server keeps it, out of what was typed. */
fun cleanName(typed: String) = typed.trim().lowercase().removePrefix("@")
private val HANDLE = Regex("[a-z0-9._]{3,20}")
/** Why [typed] cannot be a name, or null. Kept-back and taken names are the server's to say. */
fun nameProblem(typed: String): String? = cleanName(typed).let { if (HANDLE.matches(it)) null else "Use 3 to 20 letters, numbers, dots or underscores." }

/** What a waiting knock has come to: null to keep waiting, the room's code, or "" for no answer. */
fun answered(k: Knocking, sent: List<Knock>, now: Long): String? = sent.firstOrNull { it.id == k.id }?.code ?: if (now >= k.endsAt) "" else null

/** Reads what convex/friends.ts, moments.ts and knocks.ts send. */
object Read {
    fun pal(o: JSONObject?) = o?.text("name")?.let { Pal(it, o.text("displayName") ?: it, o.text("picture"), o.text("flow")) }
    private fun pals(a: JSONArray?) = a.objects().mapNotNull(::pal)
    fun me(o: JSONObject) = Me(o.text("name"), o.optString("displayName"), o.optBoolean("showListening"), o.text("picture"), o.optBoolean("pictures"), o.text("flow"))
    fun circle(o: JSONObject) = Circle(pals(o.optJSONArray("friends")), pals(o.optJSONArray("asks")), pals(o.optJSONArray("sent")), pals(o.optJSONArray("blocked")))
    private fun song(o: JSONObject?) = o?.let(Song::fromSnapshot)
    fun moment(o: JSONObject?): Mom? { val s = song(o?.optJSONObject("song")) ?: return null; return Mom(o!!.optString("id"), s, o.optDouble("startSec", 0.0), o.text("line"), o.text("words"), o.optLong("endsAt"), o.optLong("createdAt")) }
    fun left(o: JSONObject?): Left? = moment(o?.optJSONObject("moment"))?.let { m -> Left(m, o!!.optJSONArray("reactions").objects().mapNotNull { r -> pal(r)?.let { Reply(it, r.text("emoji"), song(r.optJSONObject("song"))) } }) }
    fun theirs(a: JSONArray?) = a.objects().mapNotNull { o -> val from = pal(o.optJSONObject("from")); val m = moment(o.optJSONObject("moment")); if (from == null || m == null) null else Theirs(from, m, o.text("mine")) }
    fun hearing(a: JSONArray?) = a.objects().mapNotNull { o -> val from = pal(o.optJSONObject("from")); val s = song(o.optJSONObject("song")); if (from == null || s == null) null else Hearing(from, s, o.optLong("until")) }
    fun knocks(a: JSONArray?, who: String) = a.objects().mapNotNull { o -> pal(o.optJSONObject(who))?.let { Knock(o.optString("id"), it, o.optLong("endsAt"), o.text("code")) } }
}

/**
 * Friends, moments and knocks as this phone knows them. Nothing is watched until something on screen needs it, and until the
 * server has answered `friends:me` once, [there] is false and the app shows no sign that any of this exists.
 */
class Friends(private val wire: Wire, /** Sends a picture to the address it was given. */ private val put: suspend (String, ByteArray) -> Boolean = { _, _ -> false }, /** Who the listener is to their friends, each time the server says so. */ private val named: (Pal?) -> Unit = {}) {
    var there by mutableStateOf(false); private set
    var me by mutableStateOf<Me?>(null); private set
    var circle by mutableStateOf(Circle()); private set
    /** The server has said who the friends are, so an empty list means there are none. */
    var listed by mutableStateOf(false); private set
    var mine by mutableStateOf<Left?>(null); private set
    var moments by mutableStateOf<List<Theirs>>(emptyList()); private set
    var hearing by mutableStateOf<List<Hearing>>(emptyList()); private set
    var incoming by mutableStateOf<List<Knock>>(emptyList()); private set
    var sent by mutableStateOf<List<Knock>>(emptyList()); private set
    var knocking by mutableStateOf<Knocking?>(null)
    /** The friend's moment that is being listened to, so it can be answered. */
    var opened by mutableStateOf<Theirs?>(null)

    private class Open(var count: Int = 0, var stop: () -> Unit = {})
    private val open = HashMap<String, Open>()

    /** Keeps [paths] answered until the returned function is called. */
    fun need(vararg paths: String): () -> Unit {
        val held = paths.map { p -> p to open.getOrPut(p) { Open().also { it.stop = wire.watch(p, JSONObject()) { v -> got(p, v) } } }.also { it.count++ } }
        var done = false
        return { if (!done) { done = true; for ((p, o) in held) if (--o.count == 0 && open[p] === o) { open.remove(p); o.stop() } } }
    }

    private fun got(path: String, v: Any?) {
        val o = v as? JSONObject; val a = v as? JSONArray
        when (path) {
            ME -> { there = true; me = o?.let(Read::me); me?.let { m -> named(m.name?.let { Pal(it, m.displayName, m.picture) }) } }
            LIST -> { circle = o?.let(Read::circle) ?: Circle(); listed = true }
            MINE -> mine = Read.left(o)
            THEIRS -> moments = Read.theirs(a)
            HEARING -> hearing = Read.hearing(a)
            INCOMING -> incoming = Read.knocks(a, "from")
            SENT -> sent = Read.knocks(a, "to")
        }
    }

    /** Signed out: nothing of the account stays here. */
    fun forget() {
        open.values.toList().also { open.clear() }.forEach { it.stop() }
        me = null; circle = Circle(); listed = false; mine = null; moments = emptyList(); hearing = emptyList(); incoming = emptyList(); sent = emptyList(); knocking = null; opened = null; named(null)
    }

    /** One change. Throws [com.peterish8.luvlyrics.live.Refused] with the server's own words. */
    suspend fun tell(path: String, vararg args: Pair<String, Any?>): Any? = wire.ask(path, JSONObject().also { o -> for ((k, v) in args) if (v != null) o.put(k, v) })

    /** Puts up a profile picture. Nobody sees it before the server knows it has arrived. */
    suspend fun picture(jpeg: ByteArray) { val o = tell("faces:begin") as? JSONObject ?: throw Refused(null, "No answer")
        if (!put(o.optString("url"), jpeg)) throw Refused(null, "The picture didn’t arrive"); tell("faces:finish", "face" to o.optString("face")) }

    suspend fun find(prefix: String): List<Pal> = (tell("friends:search", "prefix" to cleanName(prefix)) as? JSONArray).objects().mapNotNull(Read::pal)

    /** A song only this phone has is told as nothing playing. */
    suspend fun playing(song: Song?, second: Float) { val s = song?.takeIf { !it.onPhone }; wire.ask("knocks:playing", JSONObject().put("song", s?.snapshot() ?: JSONObject.NULL).put("positionSec", second.toDouble())) }

    suspend fun leave(song: Song, second: Float, line: String?, words: String) { tell("moments:leave", "song" to song.snapshot(), "startSec" to second.toDouble(), "line" to line?.take(140)?.replace('\n', ' '), "words" to words.trim().ifEmpty { null }) }

    suspend fun knock(to: Pal, token: String? = null) {
        if (knocking?.let { !it.over && it.to.name != to.name } == true) return
        val o = tell("knocks:knock", "name" to to.name, "token" to token) as? JSONObject ?: return
        knocking = Knocking(to, o.optString("id"), o.optLong("endsAt"))
    }

    /** One page of the diary, kept up to date until the returned function is called. */
    fun diary(before: Long?, got: (List<Left>, Boolean) -> Unit): () -> Unit = wire.watch("moments:diary", JSONObject().also { if (before != null) it.put("before", before) }) { v ->
        (v as? JSONObject)?.let { o -> got(o.optJSONArray("items").objects().mapNotNull(Read::left), o.optBoolean("more")) }
    }

    companion object {
        const val ME = "friends:me"; const val LIST = "friends:list"; const val MINE = "moments:mine"; const val THEIRS = "moments:friends"
        const val HEARING = "knocks:listening"; const val INCOMING = "knocks:incoming"; const val SENT = "knocks:sent"
    }
}
