package com.peterish8.luvlyrics.data

import com.peterish8.luvlyrics.core.Song
import org.json.JSONObject

/**
 * The decisions of library sync as plain functions (tested in SyncPlanTest). The rules follow
 * docs/api-contract.md "Library sync" and Allegra's packages/shared/library.ts. Network and database I/O live in
 * [LibrarySync] and [Library].
 */
object SyncPlan {
    const val BATCH = 100

    /** The item an operation is about. A deleted playlist is named apart from its songs. */
    fun targetOf(op: JSONObject): String = when (op.optString("op")) {
        "like", "unlike" -> "like:" + op.optString("ref")
        "playlist_upsert" -> "playlist:" + op.optString("playlistId")
        "playlist_delete" -> "list:" + op.optString("playlistId")
        "playlist_add", "playlist_remove" -> "item:" + op.optString("playlistId") + ":" + op.optString("ref")
        else -> ""
    }

    /** Items an unsent local edit names. A pulled row for one of them must not overwrite the edit. */
    fun pendingTargets(ops: List<JSONObject>): Set<String> = ops.map(::targetOf).filter { it.isNotEmpty() }.toSet()

    fun isTombstone(change: JSONObject): Boolean = if (change.optString("kind") == "like") !change.optBoolean("liked") else change.optBoolean("deleted")

    /** True when an unsent local edit covers this pulled row, so the row is skipped (the edit wins). */
    fun blockedByPending(change: JSONObject, pending: Set<String>): Boolean = when (change.optString("kind")) {
        "like" -> "like:" + change.optString("ref") in pending
        "playlist" -> change.optString("playlistId").let { "playlist:$it" in pending || "list:$it" in pending }
        "playlist_item" -> change.optString("playlistId").let { "item:$it:${change.optString("ref")}" in pending || "list:$it" in pending }
        else -> false
    }

    enum class Push { Sent, Retry, Drop }

    /** 4xx other than 401, 404, 408 and 429 means the content itself is refused for good. Everything else is tried again later. */
    fun pushVerdict(code: Int): Push = when (code) {
        in 200..299 -> Push.Sent
        401, 404, 408, 429 -> Push.Retry
        in 400..499 -> Push.Drop
        else -> Push.Retry
    }

    /** Wait before the next try after [attempt] failures in a row (0 based): 2s, 8s, 30s, 2min, then 5min. */
    fun backoffMs(attempt: Int): Long = when (attempt) { 0 -> 2_000L; 1 -> 8_000L; 2 -> 30_000L; 3 -> 120_000L; else -> 300_000L }

    fun likeOp(ref: String, song: JSONObject?, at: Long): JSONObject = JSONObject().put("op", "like").put("ref", ref).putOpt("song", song).put("at", at)
    fun unlikeOp(ref: String, at: Long): JSONObject = JSONObject().put("op", "unlike").put("ref", ref).put("at", at)
    /** [withDescription] false leaves the server's description alone (a rename); true sets it, null clears it. */
    fun playlistOp(id: String, name: String?, description: String?, at: Long, withDescription: Boolean = true): JSONObject =
        JSONObject().put("op", "playlist_upsert").put("playlistId", id).putOpt("name", name).apply { if (withDescription) put("description", description ?: JSONObject.NULL) }.put("at", at)
    fun playlistDeleteOp(id: String, at: Long): JSONObject = JSONObject().put("op", "playlist_delete").put("playlistId", id).put("at", at)
    fun addOp(id: String, ref: String, song: JSONObject?, at: Long): JSONObject = JSONObject().put("op", "playlist_add").put("playlistId", id).put("ref", ref).putOpt("song", song).put("at", at)
    fun removeOp(id: String, ref: String, at: Long): JSONObject = JSONObject().put("op", "playlist_remove").put("playlistId", id).put("ref", ref).put("at", at)

    /**
     * What a phone sends when it joins an account for the first time: every syncable like and playlist, as operations.
     * Nothing is removed. `likes` are (ref, snapshot); `lists` are (id, name, description, items as (ref, snapshot)).
     */
    fun mergeOps(likes: List<Pair<String, JSONObject>>, lists: List<MergeList>, at: Long): List<JSONObject> {
        var tick = at
        val ops = ArrayList<JSONObject>()
        for ((ref, song) in likes) ops += likeOp(ref, song, tick++)
        for (list in lists) {
            ops += playlistOp(list.id, list.name, list.description, tick++)
            for ((ref, song) in list.items) ops += addOp(list.id, ref, song, tick++)
        }
        return ops
    }

    /** What takes out of the account everything the phone does not have: the "keep this phone's" answer. Sent after [mergeOps]. */
    fun removeOps(likes: Collection<String>, lists: Collection<String>, keepLikes: Set<String>, keepLists: Set<String>, at: Long): List<JSONObject> {
        var tick = at
        return likes.filter { it !in keepLikes }.map { unlikeOp(it, tick++) } + lists.filter { it !in keepLists }.map { playlistDeleteOp(it, tick++) }
    }

    data class MergeList(val id: String, val name: String, val description: String?, val items: List<Pair<String, JSONObject>>)

    /* ---------- pulled rows: order, paging, songs the rows do not carry ---------- */

    const val UNAVAILABLE = "Unavailable song"
    private fun kindRank(row: JSONObject) = when (row.optString("kind")) { "like" -> 0; "playlist" -> 1; else -> 2 }

    /**
     * Rows in the order they must apply: likes, then playlists, then playlist songs, each playlist's songs by when they
     * were added. This keeps a playlist's songs in the account's own order, as the website shows them.
     */
    fun order(rows: List<JSONObject>): List<JSONObject> = rows.sortedWith(compareBy<JSONObject>({ kindRank(it) }, { it.optLong("addedAt") }, { it.optLong("rev") }))

    /** Refs of live rows that name a song without describing it: they need one catalog lookup each. */
    fun missingRefs(rows: List<JSONObject>): List<String> = rows
        .filter { !isTombstone(it) && it.optJSONObject("song") == null && it.optString("kind") != "playlist" }
        .map { it.optString("ref") }.filter { it.isNotEmpty() }.distinct()

    /**
     * The stand-in for a song the catalog does not have. It is shown and counted in its playlist, never played.
     * Its title says it is unavailable, which is how [isPlaceholder] knows it.
     */
    fun placeholder(ref: String): Song =
        Song(ref, UNAVAILABLE, "", stream = "/api/stream/$ref")

    fun isPlaceholder(s: Song) = s.title == UNAVAILABLE && s.artist.isEmpty()

    /**
     * Follows the feed's pages until none is left. Returns every row and the last revision, or null when the feed
     * never ends (more than [limit] pages, or a page that does not move the revision on).
     */
    inline fun drain(first: LibraryPage, limit: Int, next: (Long) -> LibraryPage): Pair<List<JSONObject>, Long>? {
        val rows = first.changes.toMutableList(); var rev = first.rev; var more = first.more; var pages = 1
        while (more) {
            if (pages >= limit) return null
            val page = next(rev)
            if (page.more && page.rev <= rev) return null
            rows += page.changes; rev = page.rev; more = page.more; pages++
        }
        return rows to rev
    }
}
