package com.peterish8.luvlyrics.data

import com.peterish8.luvlyrics.core.Song
import com.peterish8.luvlyrics.core.json
import com.peterish8.luvlyrics.core.objects
import com.peterish8.luvlyrics.core.text
import org.json.JSONArray
import org.json.JSONObject

/**
 * A library packed to travel: into a backup, or out of the old LuvLyrics. [Library.bring] adds one to what is already here and
 * never takes anything away, so the same crate can come in twice without harm.
 */
class Crate(
    val songs: List<SongRow> = emptyList(), val likes: List<Pair<String, Long>> = emptyList(), val lists: List<Listed> = emptyList(), val plays: List<PlayRow> = emptyList(),
    val searches: List<SearchRow> = emptyList(), val follows: List<FollowRow> = emptyList(), val lyrics: List<LyricsRow> = emptyList(),
) {
    class Listed(val id: String, val name: String, val description: String?, val cover: String?, val createdAt: Long, val offline: Boolean, val refs: List<String>)

    fun json(): JSONObject = JSONObject()
        // A file's place means nothing on another phone, so only what a song is goes in.
        .put("songs", JSONArray().also { a -> songs.forEach { s -> a.put(Song(s.ref, s.title, s.artist, s.album, s.albumId, s.artwork, s.stream, s.duration, s.language).json().put("saved", s.saved).put("hidden", s.hidden).put("addedAt", s.addedAt)) } })
        .put("likes", JSONArray().also { a -> likes.forEach { a.put(JSONObject().put("ref", it.first).put("at", it.second)) } })
        .put("playlists", JSONArray().also { a -> lists.forEach { p -> a.put(JSONObject().put("id", p.id).put("name", p.name).putOpt("description", p.description).putOpt("cover", p.cover?.takeIf { it.startsWith("https://") }).put("createdAt", p.createdAt).put("offline", p.offline).put("songs", JSONArray(p.refs))) } })
        .put("plays", JSONArray().also { a -> plays.forEach { a.put(JSONObject().put("ref", it.ref).put("at", it.startedAt).put("heard", it.heardSec).put("position", it.positionSec).put("duration", it.durationSec).put("exit", it.exit)) } })
        .put("searches", JSONArray().also { a -> searches.forEach { a.put(JSONObject().put("key", it.key).put("text", it.text).put("at", it.at).put("count", it.count)) } })
        .put("follows", JSONArray().also { a -> follows.forEach { a.put(JSONObject().put("name", it.name).putOpt("image", it.image).put("at", it.at)) } })
        .put("lyrics", JSONArray().also { a -> lyrics.forEach { a.put(JSONObject().put("ref", it.ref).put("body", it.body).put("shiftMs", it.shiftMs).put("at", it.at)) } })

    companion object {
        /** A file may be anybody's work: what it points at is the catalog, the web or the phone's own music, never a file inside this app. */
        private fun outside(url: String) = url.startsWith("https://") || url.startsWith("/api/") || url.startsWith("js:") || url.startsWith("yt:") || url.startsWith("content://media/")
        fun of(o: JSONObject): Crate {
            fun rows(k: String) = o.optJSONArray(k).objects()
            return Crate(rows("songs").mapNotNull { x -> Song.restore(x)?.let { s -> s.copy(stream = s.stream.takeIf(::outside).orEmpty(), artwork = s.artwork.takeIf(::outside).orEmpty()) }?.let { SongRow.of(it, x.optBoolean("saved"), at = x.optLong("addedAt")).copy(hidden = x.optBoolean("hidden")) } },
                rows("likes").map { it.optString("ref") to it.optLong("at") }.filter { it.first.isNotEmpty() },
                rows("playlists").map { p -> Listed(p.optString("id"), p.optString("name"), p.text("description"), p.text("cover")?.takeIf(::outside), p.optLong("createdAt"), p.optBoolean("offline"), p.optJSONArray("songs").let { a -> if (a == null) emptyList() else (0 until a.length()).map(a::optString) }) }.filter { it.id.isNotEmpty() },
                rows("plays").map { PlayRow(owner = "", ref = it.optString("ref"), startedAt = it.optLong("at"), heardSec = it.optDouble("heard", 0.0), positionSec = it.optDouble("position", 0.0), durationSec = it.optInt("duration"), exit = it.optString("exit", "ended"), origin = "backup") }.filter { it.ref.isNotEmpty() && it.startedAt > 0 },
                rows("searches").map { SearchRow("", it.optString("key"), it.optString("text"), it.optLong("at"), it.optInt("count", 1)) }.filter { it.key.isNotEmpty() },
                rows("follows").map { FollowRow("", it.optString("name"), it.text("image")?.takeIf(::outside), it.optLong("at")) }.filter { it.name.isNotEmpty() },
                rows("lyrics").map { LyricsRow(it.optString("ref"), it.optString("body"), true, it.optInt("shiftMs"), at = it.optLong("at")) }.filter { it.ref.isNotEmpty() && it.body.isNotEmpty() })
        }
    }
}
