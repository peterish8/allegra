package com.peterish8.luvlyrics.share

import com.peterish8.luvlyrics.core.Song
import java.net.URLDecoder
import java.net.URLEncoder

/** What a link or a scanned code stands for. */
sealed interface Target {
    /** [ref] is null when the song can only be found by its name. */
    data class OneSong(val ref: String?, val title: String, val artist: String) : Target
    data class List(val code: String) : Target
    data class Blend(val code: String) : Target
    data class Room(val code: String) : Target
    data class Echo(val code: String) : Target
    /** Somebody's friend name. */
    data class Friend(val name: String) : Target
    /** Finds one song by its name and plays it, with its words in view when [words]. */
    data class Play(val query: String, val words: Boolean = false) : Target
    /** The player as it stands, on its [side]: "", "lyrics", "queue", "menu", "timer", "devices" or "together". */
    data class Player(val side: String = "") : Target
    data class Open(val place: String) : Target
}

/** The website's links, which open here when LuvLyrics is installed. The same rules as packages/shared/shareLinks.ts. */
object Links {
    const val ORIGIN = "https://allegravibe.vercel.app"
    private val HOSTS = setOf("allegravibe.vercel.app", "allegra.music")
    private val CODE = Regex("[abcdefghjkmnpqrstuvwxyz23456789]{6,12}")
    private val SIDES = setOf("menu", "together", "queue", "timer", "devices")
    private val INVITE = Regex("[A-Za-z0-9_-]{4,64}")

    fun song(s: Song): String = "$ORIGIN/song/" + (if (s.onPhone) "find" else "${s.ref.substringBefore(':')}/${enc(s.ref.substringAfter(':'))}") +
        listOfNotNull(s.name.trim().ifEmpty { null }?.let { "t=${enc(it)}" }, s.artist.trim().ifEmpty { null }?.let { "a=${enc(it)}" }).joinToString("&").let { if (it.isEmpty()) "" else "?$it" }
    fun playlist(code: String) = "$ORIGIN/shared/${enc(code.lowercase())}"
    fun friend(name: String) = "$ORIGIN/friend/${enc(name)}"

    /** Null for anything that is not one of ours, whatever it claims. */
    fun parse(url: String): Target? {
        val clean = url.trim().substringBefore('#'); val query = params(clean.substringAfter('?', "")); val head = clean.substringBefore('?')
        val own = Regex("^(?:lyricflow|luvnext)://(.*)$", RegexOption.IGNORE_CASE).find(head)?.groupValues?.get(1)?.trimEnd('/')?.lowercase()
        if (own != null) return when {
            own == "blend/join" -> query["code"]?.takeIf(INVITE::matches)?.let(Target::Blend); own == "luvlink/join" -> query["code"]?.takeIf(INVITE::matches)?.let(Target::Room)
            own == "together" -> query["code"]?.takeIf(INVITE::matches)?.let(Target::Echo); own == "play" -> query["q"]?.trim()?.take(200)?.ifEmpty { null }?.let { Target.Play(it, query["lyrics"] == "1") }; own == "player" -> Target.Player(query["sheet"]?.lowercase()?.takeIf(SIDES::contains) ?: if (query["lyrics"] == "1") "lyrics" else ""); own.startsWith("open/") -> Target.Open(own.removePrefix("open/")); else -> null
        }
        val m = Regex("^https?://([^/]+)(/.*)?$", RegexOption.IGNORE_CASE).find(head) ?: return null
        if (m.groupValues[1].lowercase().removePrefix("www.") !in HOSTS) return null
        val path = m.groupValues[2].split('/').filter { it.isNotEmpty() }.map { dec(it) ?: return null }; val title = query["t"].orEmpty().trim().take(200); val artist = query["a"].orEmpty().trim().take(200)
        return when {
            path.size == 2 && path[0] == "song" && path[1] == "find" -> if (title.isEmpty()) null else Target.OneSong(null, title, artist)
            path.size == 3 && path[0] == "song" && path[1] in setOf("saavn", "gaana", "yt") && Regex("[A-Za-z0-9_-]{1,64}").matches(path[2]) -> Target.OneSong("${path[1]}:${path[2]}", title, artist)
            path.size == 2 && path[0] == "friend" -> path[1].lowercase().takeIf(Regex("[a-z0-9._]{3,20}")::matches)?.let(Target::Friend)
            path.size == 2 && path[0] == "shared" -> path[1].lowercase().takeIf(CODE::matches)?.let(Target::List)
            path.size == 3 && path[0] == "blend" && path[1] == "join" -> path[2].takeIf(INVITE::matches)?.let(Target::Blend)
            path.size == 3 && path[0] == "luvlink" && path[1] == "join" -> path[2].takeIf(INVITE::matches)?.let(Target::Room)
            else -> null
        }
    }
    private fun params(q: String) = q.split('&').filter { it.isNotEmpty() }.mapNotNull { p -> val k = dec(p.substringBefore('=')); val v = dec(p.substringAfter('=', "")); if (k == null || v == null) null else k to v }.toMap()
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8").replace("+", "%20")
    private fun dec(s: String) = runCatching { URLDecoder.decode(s, "UTF-8") }.getOrNull()
}
