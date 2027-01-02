package com.peterish8.luvlyrics.booth

import com.peterish8.luvlyrics.App
import com.peterish8.luvlyrics.core.Exit
import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.data.http
import com.peterish8.luvlyrics.echo.EchoUser
import com.peterish8.luvlyrics.echo.JoinRequest
import com.peterish8.luvlyrics.echo.EchoTrack
import com.peterish8.luvlyrics.echo.Link
import com.peterish8.luvlyrics.echo.Role
import com.peterish8.luvlyrics.echo.RoomState
import com.peterish8.luvlyrics.echo.Suggestion
import com.peterish8.luvlyrics.live.Anchor
import com.peterish8.luvlyrics.live.Device
import com.peterish8.luvlyrics.live.Entry
import com.peterish8.luvlyrics.live.Gathering
import com.peterish8.luvlyrics.live.Now
import com.peterish8.luvlyrics.live.Person
import com.peterish8.luvlyrics.live.RoomPick
import com.peterish8.luvlyrics.live.View
import com.peterish8.luvlyrics.play.Listen
import com.peterish8.luvlyrics.social.Bracket
import com.peterish8.luvlyrics.social.Cup
import com.peterish8.luvlyrics.social.Entrant
import com.peterish8.luvlyrics.social.Kept
import com.peterish8.luvlyrics.ui.Kind
import com.peterish8.luvlyrics.ui.Place
import kotlinx.coroutines.launch
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/**
 * Pages that need an account or other people, shown with invented ones: "app:in" signs an invented listener in and answers their
 * account's questions here, on this computer. No request leaves it, and nothing of this is in the app.
 */
object People {
    private var songs: List<Song> = emptyList()
    private val now get() = System.currentTimeMillis()

    /** True when [k] is one of these. */
    fun run(app: App, k: String, v: String, all: List<Song>): Boolean { songs = all
        when (k) {
            "in" -> { answer(app); put(app.account, "name", "Maya"); set(app.account, "opened", true); set(app.account, "jwt", pass()); set(app.account, "refresh", "r"); put(app.account, "owner", "maya") }
            // A cup on this phone, after so many picks. The first of each pair wins, then the second.
            "cup" -> { val n = v.substringBefore(',').toInt(); val size = v.substringAfter(',', "8").toInt(); var c = Kept("home:booth$n-$size", "What I played", (0..3).flatMap { t -> Bracket.fit(all).map { s -> if (t == 0) s else s.copy(ref = "${s.ref}x$t") } }.take(size)); repeat(n) { i -> c.cup().current?.let { b -> c = c.copy(picks = c.picks + (b.id to b.sides[i % 2].id)) } }
                val was = app.cups; app.scope.launch { was.open(); val put = was.javaClass.getDeclaredMethod("put", Kept::class.java); put.isAccessible = true; put.invoke(was, c); app.nav.push(Place(Kind.WorldCup, c.id, c.name)) } }
            "match" -> match = v.toInt()
            "link" -> link(app, v)
            "friends" -> friends(app, v)
            "echo" -> echo(app, v)
            "offline" -> put(app, "online", v != "1")
            // Nothing answers any more, and six songs are on the phone.
            "dark" -> { answer(app); dark = v == "1"; put(app, "online", !dark); app.scope.launch { app.db.songs().learn(all.take(6)); all.take(6).forEach { app.db.songs().file(it.ref, "/nowhere/${it.ref.hashCode()}.m4a", 1, null, now) } } }
            // Luvs with only so many songs left, and nothing more to come.
            "short" -> { val l = app.luvs.lane!!; put(l, "loading", true); put(l, "songs", l.songs.take(v.toInt())) }
            "settle" -> put(app.luvs.lane!!, "loading", false)
            "vault" -> all.take(v.toInt()).forEach(app.luvs.vault::add)
            "devices" -> devices(app, v)
            // A week with one song every evening.
            "week" -> { val s = all[4]; val day = java.util.Calendar.getInstance().apply { set(java.util.Calendar.HOUR_OF_DAY, 20); set(java.util.Calendar.MINUTE, 5); set(java.util.Calendar.SECOND, 0) }.timeInMillis; for (d in 1..6) for (t in 0..1) app.library.heard(Listen(s, day - d * 86_400_000L + t * 300_000L, s.duration.toDouble(), s.duration.toDouble(), Exit.Ended, "Liked songs")) }
            "card" -> java.io.File(app.cacheDir, "share/listening.png").copyTo(java.io.File(System.getenv("BOOTH_OUT"), "card.png"), true)
            "years" -> for (i in 0 until 900) { val s = all[(i * i + i * 3) % minOf(all.size, 40)]; app.library.heard(Listen(s, now - i * 9 * 3_600_000L, 7_200.0 * 3, 7_200.0 * 3, Exit.Ended, "Made for you")) }
            else -> return false
        }
        return true
    }

    private var match = 82; private var dark = false

    /* ---------- state that only the server can set ---------- */

    private fun field(o: Any, name: String): java.lang.reflect.Field { var c: Class<*>? = o.javaClass; while (c != null) { runCatching { return c!!.getDeclaredField(name).apply { isAccessible = true } }; c = c.superclass }; error("no $name") }
    private fun set(o: Any, name: String, v: Any?) = field(o, name).set(o, v)
    @Suppress("UNCHECKED_CAST") private fun put(o: Any, name: String, v: Any?) { (field(o, "$name\$delegate").get(o) as androidx.compose.runtime.MutableState<Any?>).value = v }

    private fun pass(): String { val b = { s: String -> android.util.Base64.encodeToString(s.toByteArray(), android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING) }; return "${b("{}")}.${b("{\"sub\":\"maya|1\",\"exp\":${now / 1000 + 86_400}}")}.x" }

    /** Answers the account's routes here and lets nothing but the test server through. */
    private fun answer(app: App) { val own = Interceptor { chain -> val r = chain.request(); val path = r.url.encodedPath; if (dark) throw IOException("no network")
        val said = runCatching { reply(r.method, path, r.body?.let { val b = okio.Buffer(); it.writeTo(b); b.readUtf8() }.orEmpty()) }.getOrElse { it.printStackTrace(); null }
        if (said == null) { if (r.url.host != "127.0.0.1") throw IOException("the booth stays on this computer"); chain.proceed(r) }
        else Response.Builder().request(r).protocol(Protocol.HTTP_1_1).code(said.first).message("ok").body((if (said.first == 200) JSONObject().put("success", true).put("data", said.second) else JSONObject().put("success", false).put("error", said.second)).toString().toResponseBody("application/json".toMediaType())).build() }
        val with = http.newBuilder().addInterceptor(own).build(); val holder = Class.forName("com.peterish8.luvlyrics.data.ApiKt").getDeclaredField("http\$delegate").apply { isAccessible = true }.get(null)
        holder.javaClass.getDeclaredField("_value").apply { isAccessible = true }.set(holder, with) }

    private fun member(id: String, name: String, you: Boolean = false, learning: Boolean = true) = JSONObject().put("userId", id).put("displayName", name).put("initials", name.split(' ').joinToString("") { it.take(1) }).put("isYou", you).put("learning", learning)
    private val maya = member("maya", "Maya", true); private val dev = member("dev", "Dev Patel"); private val lin = member("lin", "Lin")
    private val today: String get() = java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString()
    private fun line(id: String, name: String, vararg who: JSONObject) = JSONObject().put("id", id).put("name", name).put("memberCount", who.size).put("members", JSONArray(who.toList())).put("builtFor", today)
    private var cup = Kept("cup1", "Rainy nights", emptyList())
    private fun cupJson(c: Cup, k: Kept) = JSONObject().put("id", c.id).put("name", c.name).put("description", "").put("mode", "quick").put("status", c.state).put("revision", c.revision).put("songs", songs(c.entrants)).put("votes", JSONArray(k.picks.map { it.first })).put("totalBattles", c.total).put("rounds", c.rounds).put("participantCount", c.entrants.size)
        .putOpt("current", c.current?.let(::battle)).put("battles", JSONArray(c.battles.map(::battle))).put("podium", songs(c.podium))
    private fun battle(b: com.peterish8.luvlyrics.social.Battle) = JSONObject().put("id", b.id).put("roundName", b.round).put("number", b.number).put("count", b.count).put("songs", songs(b.sides)).putOpt("winnerId", b.winner?.removePrefix("saavn:"))
    private fun songs(all: List<Entrant>) = JSONArray(all.map { e -> JSONObject().put("id", e.song.ref.substringAfter(':')).put("source", "Saavn").put("title", e.song.title).put("artist", e.song.artist).put("artwork", e.song.artwork).put("duration", e.song.duration) })

    private fun reply(method: String, path: String, body: String): Pair<Int, Any>? = when {
        path == "/api/blends" -> 200 to if (method == "POST") line("b0", "Our Blend", maya) else JSONArray().put(line("b1", "Maya and Dev", maya, dev)).put(line("b3", "Three of us", maya, dev, lin)).put(line("b0", "Our Blend", maya)).put(line("bx", "An old one", maya, dev).put("builtFor", "2026-01-01"))
        path == "/api/blends/bx" -> 404 to "We couldn’t find that Blend. The link may be wrong or the Blend may have ended."
        path.endsWith("/invite") -> 200 to JSONObject().put("url", "https://example.org/blend/join/abc")
        path.startsWith("/api/blend-invites/") -> 200 to if (path.endsWith("/accept")) line("b1", "Maya and Dev", maya, dev) else JSONObject().put("inviterName", "Dev Patel").put("full", path.contains("full"))
        path.startsWith("/api/blends/") -> { val id = path.substringAfterLast('/'); val who = when (id) { "b0" -> listOf(maya); "b3" -> listOf(maya, dev, lin); else -> listOf(maya, dev) }; val ids = who.map { it.getString("userId") }
            200 to line(id, when (id) { "b0" -> "Our Blend"; "b3" -> "Three of us"; else -> "Maya and Dev" }, *who.toTypedArray()).put("pairs", if (who.size < 2) JSONArray() else JSONArray().put(JSONObject().put("match", match).put("confidence", if (id == "b1") "high" else "low"))).put("state", if (who.size < 2) "waiting" else "ready").put("stale", false)
                .put("change", JSONObject().put("kind", "up").put("points", 6).put("artist", songs[3].leadArtist)).put("tracks", if (who.size < 2) JSONArray() else JSONArray(songs.drop(2).take(24).mapIndexed { i, s -> JSONObject().put("song", s.snapshot().put("artwork", s.artwork)).put("for", JSONArray(if (i % 4 == 0) ids else listOf(ids[i % ids.size]))).put("kind", if (i % 7 == 6) "discovery" else if (i % 4 == 0) "shared" else "pick") })) }
        path == "/api/world-cup" -> { if (cup.songs.isEmpty()) cup = cup.copy(songs = songs.drop(5).take(16)); 200 to JSONArray().put(JSONObject().put("id", "cup1").put("name", "Rainy nights").put("mode", "quick").put("status", cup.cup().state).put("participantCount", 16).put("rounds", 4).put("votes", cup.picks.size).put("totalBattles", 16).put("currentRound", cup.cup().current?.round).put("updatedAt", now)) }
        path == "/api/world-cup/quick" -> { val o = JSONObject(body); cup = Kept("cup1", "Surprise Cup", songs.take(o.getInt("size")), started = false); 200 to cupJson(cup.cup(), cup) }
        path == "/api/world-cup/cup1" -> { if (cup.songs.isEmpty()) cup = cup.copy(songs = songs.drop(5).take(16)); 200 to cupJson(cup.cup(), cup) }
        path == "/api/world-cup/cup1/action" -> { val o = JSONObject(body); cup = when (o.getString("action")) { "start" -> cup.copy(started = true); "undo" -> cup.copy(picks = cup.picks.dropLast(1)); "restart" -> cup.copy(picks = emptyList(), started = false); "vote" -> cup.copy(picks = cup.picks + (o.getString("battleId") to "saavn:" + o.getString("winnerId").removePrefix("saavn:"))); else -> cup.copy(songs = cup.songs.shuffled()) }.copy(revision = cup.revision + 1); 200 to cupJson(cup.cup(), cup) }
        path.startsWith("/api/world-cup") -> 404 to "Not here"
        path.startsWith("/api/me") || path.startsWith("/api/library") -> 503 to "The booth has no library in the account"
        else -> null
    }

    /* ---------- rooms and devices ---------- */

    /** "app:friends=page" opens the page, "=dev" or "=lin" that friend's card. Dev listens and left a note, Lin left one that is answered, Noor has nothing new. */
    private fun friends(app: App, v: String) {
        // Drop subscriptions opened before the fixture replaced the account wire.
        app.friends.forget()
        fun who(n: String, s: String, flow: String?) = JSONObject().put("name", n).put("displayName", s).putOpt("flow", flow)
        val dev = who("dev", "Dev Patel", "Emerald"); val lin = who("lin", "Lin", "Dusk"); val noor = who("noor", "Noor", null)
        fun note(id: String, s: Song, words: String?, line: String?) = JSONObject().put("id", id).put("song", s.snapshot().put("artwork", s.artwork)).put("startSec", 42).putOpt("words", words).putOpt("line", line).put("endsAt", now + 9_000_000).put("createdAt", now)
        app.wire = object : com.peterish8.luvlyrics.social.Wire {
            override fun watch(path: String, args: JSONObject, got: (Any?) -> Unit): () -> Unit { got(when (path) { "savedRooms:savedRooms" -> JSONArray()
                .put(JSONObject().put("id", "evening").put("title", "After hours").put("owned", true).put("icon", 1).put("colour", 2).put("friends", JSONArray(listOf("Dev", "Lin"))).put("here", JSONArray(listOf("Dev", "Lin"))))
                .put(JSONObject().put("id", "quiet").put("title", "Morning walk").put("owned", true).put("icon", 3).put("colour", 1).put("friends", JSONArray(listOf("Lin"))))
                .put(JSONObject().put("id", "drive").put("title", "Long drives").put("icon", 4).put("colour", 0).put("friends", JSONArray(listOf("Noor"))))
                .put(JSONObject().put("id", "tea").put("title", "Tea break").put("icon", 0).put("colour", 4).put("friends", JSONArray(listOf("Dev"))))
                "luvLink:getRoom" -> JSONObject().put("roomId", args.optString("roomId")).put("hostUserId", "maya").put("leaderUserId", "maya").put("leaderEpoch", 1).put("memberCount", 1).put("privateRoom", true)
                "luvLink:getMembers" -> JSONArray().put(JSONObject().put("userId", "maya").put("displayName", "Maya").put("role", "host").put("mode", "listen").put("canControl", true))
                "luvLink:getPresence" -> JSONArray().put("maya")
                "friends:me" -> who("maya", "Maya", "Ocean").put("showListening", true).put("pictures", false); "friends:list" -> JSONObject().put("friends", JSONArray(listOf(noor, lin, dev)))
                "moments:friends" -> JSONArray().put(JSONObject().put("from", dev).put("moment", note("m1", songs[5], "this part, every time", "a line to keep"))).put(JSONObject().put("from", lin).put("mine", "🔥").put("moment", note("m2", songs[7], null, "another line")))
                "knocks:listening" -> JSONArray().put(JSONObject().put("from", dev).put("song", songs[3].snapshot().put("artwork", songs[3].artwork)).put("until", now + 9_000_000)); "knocks:incoming", "knocks:sent" -> JSONArray(); else -> null }); return {} }
            override suspend fun ask(path: String, args: JSONObject): Any? = when (path) {
                "knocks:knock" -> JSONObject().put("id", "k1").put("endsAt", now + 60_000)
                "savedRooms:saveRoom" -> "saved-fixture"
                "luvLink:openSaved" -> "private-fixture"
                "luvLink:heartbeat" -> JSONObject().put("sessionToken", "fixture")
                else -> null
            }
        }
        app.scope.launch {
            app.friends.need(com.peterish8.luvlyrics.social.Friends.ME, com.peterish8.luvlyrics.social.Friends.LIST)
            when (v) {
                "page" -> app.nav.push(Place(Kind.Friends))
                "rooms" -> app.nav.push(Place(Kind.LuvLink))
                "preview" -> app.nav.push(Place(Kind.LuvLink, "#evening"))
                "make" -> app.nav.push(Place(Kind.LuvLink, "@dev"))
                else -> app.nav.show(com.peterish8.luvlyrics.ui.Sheet.Pal(v))
            }
        }
    }

    private fun link(app: App, v: String) { val r = app.room; val host = v != "guest"
        if (v == "left") { put(r, "left", "old"); return }; if (v == "wait") { put(r, "id", "room"); return }
        put(r, "id", "room"); put(r, "code", if (host) "KITE42" else null); put(r, "room", Gathering("room", if (host) app.account.owner else "dev", if (v == "speaker") "dev" else app.account.owner, 1, v == "speaker", 3, null))
        put(r, "people", if (v == "alone") listOf(Person(app.account.owner, "Maya", true, true, true, false)) else listOf(Person(app.account.owner, "Maya", host, true, host, true), Person("dev", "Dev Patel", !host, true, true, true), Person("lin", "Lin", false, false, false, false))); put(r, "present", setOf(app.account.owner, "dev"))
        if (v != "alone") put(r, "entries", songs.drop(6).take(3).mapIndexed { i, s -> Entry("e$i", s, if (i == 1) "Lin" else "Dev Patel") }); if (v != "alone") put(r, "anchor", Anchor(app.account.owner, 1, 1, 1, null, 1, false, songs[2], 40.0, true, now.toDouble(), 1.0))
        if (v == "problem") put(r, "problem", "Couldn’t load ${songs[2].name} yet. This phone will try again.")
        put(r, "picks", if (v == "alone") null else songs.drop(12).take(2).mapIndexed { i, s -> RoomPick(s, i == 0, i == 1) }) }

    private fun echo(app: App, v: String) { val e = app.echo; val me = "u1"; val host = v != "guest"
        when (v) { "asked" -> { put(e, "asked", "KITE42"); return }; "opening" -> { put(e, "opening", true); return }; "error" -> { put(e, "link", Link.Error); return }; "name" -> { put(e, "name", "Maya"); return } }
        put(e, "userId", me); put(e, "role", if (host) Role.Host else Role.Guest); put(e, "link", if (v == "lost") Link.Reconnecting else Link.Connected)
        val t = songs[2]; put(e, "room", RoomState("KITE42", if (host) me else "u2", listOf(EchoUser(me, "Maya", host), EchoUser("u2", "Dev", !host), EchoUser("u3", "Lin").copy(connected = false)), EchoTrack("x", t.name, t.artist, t.album, 200_000, null), true, 40_000, now, 1f, false))
        put(e, "buffering", if (v == "loading") setOf("u2") else emptySet<String>()); if (v == "asks") { put(e, "requests", listOf(JoinRequest("u4", "Noor"))); val s = songs[7]; put(e, "suggestions", listOf(Suggestion("s1", "Dev", EchoTrack("y", s.name, s.artist, s.album, 200_000, null)))) } }

    private fun devices(app: App, v: String) { val me = "android-booth"; app.getSharedPreferences("connect", 0).edit().putString("id:${app.account.owner}", me).apply(); val mine = Device(me, "Maya’s phone", "android", true, true, 2); val mac = Device("mac", "Chrome on Mac", "web", true, v != "lost", 2); val old = Device("tab", "Old tablet", "android", true, false, 2)
        val s = songs[3]; put(app.connect, "view", when (v) { "wait" -> View(); "none" -> View(ready = true, devices = listOf(mine)); "here" -> View(ready = true, devices = listOf(mine, mac, old), active = mine, activeId = me, here = true, online = true, now = Now(s, emptyList(), true, 30.0)); else -> View(ready = true, devices = listOf(mine, mac, old), active = mac, activeId = "mac", online = v != "lost", now = Now(s, songs.drop(8).take(4), true, 30.0, .6)) })
        app.nav.show(com.peterish8.luvlyrics.ui.Sheet.Devices) }
}
