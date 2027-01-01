package com.peterish8.luvlyrics.canvas

import org.json.JSONObject
import java.net.URLEncoder
import java.util.Base64

/** What a moving cover is looked up by. */
data class Wanted(val title: String, val artist: String, val album: String? = null, val seconds: Int = 0)

/** Whether a moving cover somebody else named belongs to this song. The same rules as the first LuvLyrics, so a remix never lends its video to the studio release. */
object CanvasMatch {
    const val ENOUGH = 12
    private val split = Regex("""\s*,\s*|\s*&\s*|\s+×\s+|\s+x\s+|\bfeat\.?\b|\bft\.?\b|\bfeaturing\b|\bwith\b""", RegexOption.IGNORE_CASE)
    private val spaces = Regex("\\s+")
    private val collections = listOf("playlist", "set list", "essentials", "dj mix", "mixed", "apple music", "today's hits", "session")
    private val editions = listOf("deluxe", "expanded", "remastered", "remix", "version", "edit", "mix", "bonus")
    private val asides = Regex("""[(\[][^)\]]*(official|lyric|video|audio|visuali[sz]er|feat\.?|ft\.?|from\s|full song|4k|hd)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)

    private fun norm(s: String) = s.replace(spaces, " ").trim().lowercase()
    fun artists(s: String) = s.split(split).map(::norm).filter { it.isNotEmpty() }
    fun sameArtist(a: String, b: String): Boolean { val theirs = artists(b); return artists(a).any { x -> theirs.any { x in it || it in x } } }
    fun near(a: String, b: String): Boolean { val x = norm(a); val y = norm(b); return x.isNotEmpty() && y.isNotEmpty() && (x in y || y in x) }
    /** Playlists and compilations carry a video of their own, never the song's. */
    fun isCollection(vararg names: String?) = names.any { n -> n != null && collections.any { it in n.lowercase() } }

    /** Null when the artist is somebody else, otherwise how sure this is the song. [ENOUGH] is sure enough to show. */
    fun score(w: Wanted, name: String, artist: String, collection: String?): Int? {
        if (!sameArtist(w.artist, artist) && !near(w.artist, artist)) return null
        var n = if (norm(artist) == norm(w.artist)) 10 else 5
        n += if (norm(name) == norm(w.title)) 15 else if (near(name, w.title)) 7 else -10
        for (e in editions) { val mine = e in w.title.lowercase(); val theirs = e in name.lowercase(); if (mine && theirs) n += 5 else if (theirs) n -= 3 }
        if (!w.album.isNullOrBlank() && collection != null) { if (norm(w.album) == norm(collection)) n += 20 else if (near(w.album, collection)) n += 10 }
        return n
    }

    /** "Song (Official Video)" is looked up as "Song". */
    fun plain(title: String) = title.replace(asides, "").replace(spaces, " ").trim().ifEmpty { title }

    /** The best video a catalog entry offers: square first, since the player shows it where the cover is. */
    fun video(o: JSONObject?): String? = o?.let { v -> listOf("motionDetailSquare", "motionSquareVideo1x1", "motionDetailRaw", "motionDetailTall", "motionDetailStatic").firstNotNullOfOrNull { k ->
        v.optJSONObject(k)?.let { a -> listOf("video", "videoUrl", "hlsUrl", "url").firstNotNullOfOrNull { a.optString(it).ifEmpty { null } } } } }
    private val album = Regex("""/album/[^/]+/(\d+)""")
    fun albumId(url: String) = album.find(url)?.groupValues?.get(1)

    private val bundle = Regex("""src="(/assets/index[~.-][^"]+\.js)"""")
    private val pass = Regex("""eyJ[A-Za-z0-9\-_=]+\.[A-Za-z0-9\-_=]+\.[A-Za-z0-9\-_=]+""")
    fun bundlePath(html: String) = bundle.find(html)?.groupValues?.get(1)
    fun pass(js: String) = pass.find(js)?.value
    /** When a pass runs out, in milliseconds. */
    fun ends(pass: String): Long? = runCatching { JSONObject(String(Base64.getUrlDecoder().decode(pass.split('.')[1].trimEnd('=')))).optLong("exp").takeIf { it > 0 }?.times(1000) }.getOrNull()
    fun query(base: String, vararg q: Pair<String, Any?>) = base + "?" + q.filter { it.second != null }.joinToString("&") { (k, v) -> "$k=${URLEncoder.encode("$v", "UTF-8")}" }
}

/** When a loaded video may take the cover's place, so the cover never fades into black or into a stall. Times in milliseconds. */
object CanvasReveal {
    const val PLAYED = 250L; const val WAIT = 1500L; const val DARK_WAIT = 2500L
    private const val LUMA = 28; private const val SHARE = 8
    /** An eighth of the picture has light in it. */
    fun lit(px: IntArray): Boolean { if (px.isEmpty()) return false; val need = (px.size + SHARE - 1) / SHARE; return px.count { c -> ((c shr 16 and 255) * 299 + (c shr 8 and 255) * 587 + (c and 255) * 114) / 1000 >= LUMA } >= need }
    /** [since] counts from the first picture. A clip that is dark by design still gets its turn. */
    fun ready(played: Long, sized: Boolean, lit: Boolean, since: Long): Boolean = played >= PLAYED && ((sized && lit) || (sized && since >= DARK_WAIT) || (lit && since >= WAIT))
}
