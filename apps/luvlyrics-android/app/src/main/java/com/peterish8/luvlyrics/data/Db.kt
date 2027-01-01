package com.peterish8.luvlyrics.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import com.peterish8.luvlyrics.core.Song
import kotlinx.coroutines.flow.Flow

/*
 * The phone's own library. "owner" is the account a row belongs to, or "" for a guest: nothing personal is ever read
 * without it, so one person's likes, playlists, searches and plays never show for another.
 * Songs themselves are shared facts and have no owner.
 *
 * A failed upgrade must never empty this file. There is no destructive fallback here, and there must not be one.
 */

/** [saved] puts a song in the Library. [file] is where its sound is on this phone, once downloaded or found. */
@Entity(tableName = "songs", indices = [Index("saved"), Index("artist")])
data class SongRow(
    @PrimaryKey val ref: String, val title: String, val artist: String, val album: String?, val albumId: String?, val artwork: String,
    val stream: String, val duration: Int, val language: String?,
    @ColumnInfo(defaultValue = "0") val saved: Boolean = false, @ColumnInfo(defaultValue = "0") val hidden: Boolean = false,
    val file: String? = null, val cover: String? = null, @ColumnInfo(defaultValue = "0") val bytes: Long = 0,
    @ColumnInfo(defaultValue = "0") val addedAt: Long = 0, @ColumnInfo(defaultValue = "0") val playlistOnly: Boolean = false,
) {
    fun song() = Song(ref, title, artist, album, albumId, cover ?: artwork, file ?: stream, duration, language, artwork)
    companion object {
        fun of(s: Song, saved: Boolean = false, file: String? = null, at: Long = 0) =
            SongRow(s.ref, s.title, s.artist, s.album, s.albumId, s.web.ifEmpty { s.artwork }, s.stream, s.duration, s.language, saved, file = file, addedAt = at)
    }
}

@Entity(tableName = "likes", primaryKeys = ["owner", "ref"]) data class LikeRow(val owner: String, val ref: String, val at: Long)

@Entity(tableName = "playlists", indices = [Index("owner")])
data class PlaylistRow(@PrimaryKey val id: String, val owner: String, val name: String, val description: String? = null, val cover: String? = null,
    val createdAt: Long = 0, val updatedAt: Long = 0, val position: Int = 0, @ColumnInfo(defaultValue = "0") val offline: Boolean = false)

@Entity(tableName = "playlist_songs", primaryKeys = ["playlistId", "ref"], indices = [Index("ref")])
data class PlaylistSongRow(val playlistId: String, val ref: String, val position: Int, val addedAt: Long)

/** One listen. [exit] is ended, skipped, switched, paused or lost (a failure, which says nothing about taste). */
@Entity(tableName = "plays", indices = [Index("owner", "startedAt"), Index(value = ["owner", "ref", "startedAt"], unique = true)])
data class PlayRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val owner: String, val ref: String, val startedAt: Long, val heardSec: Double,
    val positionSec: Double, val durationSec: Int, val exit: String, @ColumnInfo(defaultValue = "''") val from: String = "", @ColumnInfo(defaultValue = "''") val origin: String = "phone")

@Entity(tableName = "searches", primaryKeys = ["owner", "key"]) data class SearchRow(val owner: String, val key: String, val text: String, val at: Long, val count: Int)
@Entity(tableName = "follows", primaryKeys = ["owner", "name"]) data class FollowRow(val owner: String, val name: String, val image: String?, val at: Long)

/** state: queued, running, paused, failed or done. */
@Entity(tableName = "downloads")
data class DownloadRow(@PrimaryKey val ref: String, val state: String, val done: Long = 0, val total: Long = 0, val error: String? = null, val queuedAt: Long, val playlistOnly: Boolean = false)

/** Lyrics kept on the phone. [body] is the /api/lyrics shape. [picked] marks a choice the listener made, which nothing replaces. */
@Entity(tableName = "lyrics")
data class LyricsRow(@PrimaryKey val ref: String, val body: String, val picked: Boolean = false, val shiftMs: Int = 0, val align: String? = null, val at: Long = 0)

/** Changes the account has not confirmed yet, oldest first. [opId] makes a repeat harmless. */
@Entity(tableName = "outbox", indices = [Index("owner"), Index(value = ["opId"], unique = true)])
data class OutboxRow(@PrimaryKey(autoGenerate = true) val id: Long = 0, val opId: String, val owner: String, val kind: String, val body: String, val at: Long, val tries: Int = 0)

@Entity(tableName = "meta") data class MetaRow(@PrimaryKey val key: String, val value: String)

data class PlaylistCount(@Embedded val row: PlaylistRow, val songs: Int, val seconds: Int)
data class RefCount(val ref: String, val n: Int, val latest: Long)

@Dao interface SongDao {
    @Query("SELECT * FROM songs WHERE saved = 1 AND hidden = 0 AND playlistOnly = 0 ORDER BY addedAt DESC") fun library(): Flow<List<SongRow>>
    @Query("SELECT * FROM songs WHERE hidden = 1") fun hidden(): Flow<List<SongRow>>
    @Query("SELECT * FROM songs WHERE file IS NOT NULL AND ref NOT LIKE 'local:%' ORDER BY addedAt DESC") fun downloaded(): Flow<List<SongRow>>
    @Query("SELECT * FROM songs WHERE ref = :ref") suspend fun one(ref: String): SongRow?
    @Query("SELECT * FROM songs WHERE ref IN (:refs)") suspend fun some(refs: List<String>): List<SongRow>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun add(rows: List<SongRow>): List<Long>
    @Upsert suspend fun put(rows: List<SongRow>)
    /** Fills in what a song says about itself without touching what this phone knows (file, saved, hidden) or the names the listener gave it. */
    @Query("UPDATE songs SET title = CASE WHEN EXISTS (SELECT 1 FROM meta WHERE `key` = 'named:' || :ref) THEN title ELSE :title END, artist = CASE WHEN EXISTS (SELECT 1 FROM meta WHERE `key` = 'named:' || :ref) THEN artist ELSE :artist END, album = CASE WHEN EXISTS (SELECT 1 FROM meta WHERE `key` = 'named:' || :ref) THEN album ELSE :album END, albumId = COALESCE(:albumId, albumId), artwork = CASE WHEN :artwork LIKE 'file:%' OR :artwork = '' THEN artwork ELSE :artwork END, stream = :stream, duration = :duration, language = COALESCE(:language, language) WHERE ref = :ref")
    suspend fun describe(ref: String, title: String, artist: String, album: String?, albumId: String?, artwork: String, stream: String, duration: Int, language: String?)
    @Query("UPDATE songs SET title = :title, artist = :artist, album = :album WHERE ref = :ref") suspend fun rename(ref: String, title: String, artist: String, album: String?)
    @Query("UPDATE songs SET saved = :saved, addedAt = CASE WHEN :saved THEN :at ELSE addedAt END, playlistOnly = CASE WHEN :saved THEN 0 ELSE playlistOnly END WHERE ref = :ref") suspend fun save(ref: String, saved: Boolean, at: Long)
    /** As [save], with the day it had before. */
    @Query("UPDATE songs SET saved = :saved, addedAt = :at WHERE ref = :ref") suspend fun saved(ref: String, saved: Boolean, at: Long)
    @Query("UPDATE songs SET hidden = :hidden WHERE ref = :ref") suspend fun hide(ref: String, hidden: Boolean)
    @Query("UPDATE songs SET file = :file, bytes = :bytes, cover = COALESCE(:cover, cover), addedAt = CASE WHEN addedAt = 0 AND :file IS NOT NULL THEN :at ELSE addedAt END WHERE ref = :ref") suspend fun file(ref: String, file: String?, bytes: Long, cover: String?, at: Long = System.currentTimeMillis())
    /** Songs without a picture, and downloads whose picture is still only on the internet. */
    @Query("SELECT * FROM songs WHERE cover IS NULL AND hidden = 0 AND ref NOT LIKE 'local:%' AND (artwork = '' OR file IS NOT NULL) ORDER BY addedAt DESC LIMIT :limit") suspend fun bare(limit: Int): List<SongRow>
    @Query("UPDATE songs SET artwork = :artwork WHERE ref = :ref") suspend fun artwork(ref: String, artwork: String)
    @Query("UPDATE songs SET cover = :cover WHERE ref = :ref") suspend fun cover(ref: String, cover: String?)
    @Query("DELETE FROM songs WHERE ref = :ref") suspend fun delete(ref: String)

    @Query("SELECT ref FROM likes WHERE owner = :owner") fun liked(owner: String): Flow<List<String>>
    @Query("SELECT s.* FROM likes l JOIN songs s ON s.ref = l.ref WHERE l.owner = :owner ORDER BY l.at DESC") fun likedSongs(owner: String): Flow<List<SongRow>>
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun like(row: LikeRow)
    @Query("DELETE FROM likes WHERE owner = :owner AND ref = :ref") suspend fun unlike(owner: String, ref: String)
    @Query("SELECT at FROM likes WHERE owner = :owner AND ref = :ref") suspend fun likedAt(owner: String, ref: String): Long?

    @Query("SELECT * FROM follows WHERE owner = :owner ORDER BY at DESC") fun follows(owner: String): Flow<List<FollowRow>>
    @Upsert suspend fun follow(row: FollowRow)
    @Query("DELETE FROM follows WHERE owner = :owner AND name = :name") suspend fun unfollow(owner: String, name: String)

    @Query("SELECT * FROM lyrics WHERE ref = :ref") suspend fun lyrics(ref: String): LyricsRow?
    @Upsert suspend fun putLyrics(row: LyricsRow)
    @Query("DELETE FROM lyrics WHERE ref = :ref") suspend fun dropLyrics(ref: String)

    /** Adds songs nobody has seen, and refreshes what the catalog says about the rest. */
    @Transaction suspend fun learn(songs: List<Song>) {
        val fresh = add(songs.map { SongRow.of(it) })
        songs.forEachIndexed { i, s -> if (fresh[i] == -1L && !s.onPhone && (s.stream.startsWith("/api/") || s.stream.startsWith("js:") || s.stream.startsWith("yt:"))) describe(s.ref, s.title, s.artist, s.album, s.albumId, s.artwork, s.stream, s.duration, s.language) }
    }
}

@Dao interface PlaylistDao {
    @Query("SELECT p.*, COUNT(s.ref) AS songs, COALESCE(SUM(s.duration), 0) AS seconds FROM playlists p LEFT JOIN playlist_songs x ON x.playlistId = p.id LEFT JOIN songs s ON s.ref = x.ref WHERE p.owner = :owner GROUP BY p.id ORDER BY p.position, p.createdAt DESC")
    fun all(owner: String): Flow<List<PlaylistCount>>
    @Query("SELECT * FROM playlists WHERE id = :id") fun one(id: String): Flow<PlaylistRow?>
    @Query("SELECT s.* FROM playlist_songs x JOIN songs s ON s.ref = x.ref WHERE x.playlistId = :id ORDER BY x.position, x.addedAt") fun songs(id: String): Flow<List<SongRow>>
    @Query("SELECT playlistId FROM playlist_songs x JOIN playlists p ON p.id = x.playlistId WHERE x.ref = :ref AND p.owner = :owner") fun holding(owner: String, ref: String): Flow<List<String>>
    @Query("SELECT * FROM playlist_songs WHERE playlistId = :id ORDER BY position, addedAt") suspend fun rows(id: String): List<PlaylistSongRow>
    @Query("SELECT * FROM playlist_songs WHERE playlistId = :id") fun watchRows(id: String): Flow<List<PlaylistSongRow>>
    @Query("SELECT x.playlistId FROM playlist_songs x JOIN playlists p ON p.id = x.playlistId WHERE x.ref = :ref AND p.owner = :owner") suspend fun holds(owner: String, ref: String): List<String>
    /** Every place in a playlist that is kept offline, as "playlist ref". */
    @Query("SELECT x.playlistId || ' ' || x.ref FROM playlist_songs x JOIN playlists p ON p.id = x.playlistId WHERE p.offline = 1") fun offline(): Flow<List<String>>
    @Upsert suspend fun put(row: PlaylistRow)
    @Query("UPDATE playlists SET updatedAt = :at WHERE id = :id") suspend fun touch(id: String, at: Long)
    @Query("DELETE FROM playlists WHERE id = :id") suspend fun drop(id: String)
    @Query("DELETE FROM playlist_songs WHERE playlistId = :id") suspend fun empty(id: String)
    @Upsert suspend fun putSongs(rows: List<PlaylistSongRow>)
    @Query("DELETE FROM playlist_songs WHERE playlistId = :id AND ref = :ref") suspend fun take(id: String, ref: String)
    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_songs WHERE playlistId = :id") suspend fun end(id: String): Int
    @Query("SELECT COUNT(*) FROM playlist_songs WHERE ref = :ref") suspend fun uses(ref: String): Int
    @Transaction suspend fun remove(id: String) { empty(id); drop(id) }
    /** Writes the order exactly as given. */
    @Transaction suspend fun order(id: String, refs: List<String>) {
        val was = rows(id).associateBy { it.ref }
        putSongs(refs.mapIndexedNotNull { i, ref -> was[ref]?.copy(position = i) })
    }
    @Transaction suspend fun append(id: String, refs: List<String>, at: Long) {
        val have = rows(id).mapTo(HashSet()) { it.ref }; var next = end(id)
        putSongs(refs.distinct().filter { it !in have }.map { PlaylistSongRow(id, it, next++, at) })
    }
}

@Dao interface HistoryDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun played(row: PlayRow): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun playedAll(rows: List<PlayRow>)
    @Query("SELECT * FROM plays WHERE owner = :owner AND startedAt >= :since ORDER BY startedAt DESC LIMIT :limit") suspend fun plays(owner: String, since: Long, limit: Int = 5000): List<PlayRow>
    @Query("SELECT s.* FROM songs s JOIN (SELECT ref, MAX(startedAt) AS latest FROM plays WHERE owner = :owner AND heardSec >= 5 GROUP BY ref) p ON p.ref = s.ref ORDER BY p.latest DESC LIMIT :limit") fun recent(owner: String, limit: Int): Flow<List<SongRow>>
    @Query("SELECT ref, COUNT(*) AS n, MAX(startedAt) AS latest FROM plays WHERE owner = :owner AND heardSec >= 30 GROUP BY ref ORDER BY n DESC LIMIT :limit") suspend fun most(owner: String, limit: Int): List<RefCount>
    @Query("SELECT COUNT(*) FROM plays WHERE owner = :owner AND ref = :ref AND heardSec >= 30") suspend fun times(owner: String, ref: String): Int
    @Query("DELETE FROM plays WHERE owner = :owner") suspend fun forgetPlays(owner: String)
    @Query("SELECT * FROM plays WHERE owner = :owner AND ref = :ref") suspend fun playsOf(owner: String, ref: String): List<PlayRow>
    @Query("DELETE FROM plays WHERE owner = :owner AND ref = :ref") suspend fun forgetPlaysOf(owner: String, ref: String)

    @Query("SELECT * FROM searches WHERE owner = :owner ORDER BY at DESC LIMIT :limit") fun searches(owner: String, limit: Int = 30): Flow<List<SearchRow>>
    @Query("SELECT * FROM searches WHERE owner = :owner AND `key` = :key") suspend fun search(owner: String, key: String): SearchRow?
    @Upsert suspend fun putSearch(row: SearchRow)
    @Query("DELETE FROM searches WHERE owner = :owner AND `key` = :key") suspend fun forgetSearch(owner: String, key: String)
    @Query("DELETE FROM searches WHERE owner = :owner") suspend fun forgetSearches(owner: String)
}

@Dao interface JobDao {
    @Query("SELECT * FROM downloads ORDER BY queuedAt") fun downloads(): Flow<List<DownloadRow>>
    @Query("SELECT * FROM downloads WHERE ref = :ref") suspend fun download(ref: String): DownloadRow?
    @Query("SELECT * FROM downloads WHERE state = 'queued' ORDER BY queuedAt LIMIT 1") suspend fun next(): DownloadRow?
    @Upsert suspend fun put(row: DownloadRow)
    @Query("UPDATE downloads SET state = :state, error = :error WHERE ref = :ref") suspend fun state(ref: String, state: String, error: String? = null)
    /** From one of these states only: a song that has just finished or failed is left alone. */
    @Query("UPDATE downloads SET state = :to, error = NULL WHERE state IN (:from)") suspend fun all(from: List<String>, to: String)
    @Query("UPDATE downloads SET done = :done, total = :total WHERE ref = :ref") suspend fun progress(ref: String, done: Long, total: Long)
    /** Nothing is running when the app has just started: whatever says so was cut off. */
    @Query("UPDATE downloads SET state = 'queued' WHERE state = 'running'") suspend fun requeueCutOff()
    @Query("DELETE FROM downloads WHERE ref = :ref") suspend fun drop(ref: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun queue(row: OutboxRow): Long
    @Query("SELECT * FROM outbox WHERE owner = :owner ORDER BY id LIMIT :limit") suspend fun waiting(owner: String, limit: Int = 100): List<OutboxRow>
    @Query("DELETE FROM outbox WHERE opId IN (:ids)") suspend fun sent(ids: List<String>)
    @Query("UPDATE outbox SET tries = tries + 1 WHERE opId IN (:ids)") suspend fun tried(ids: List<String>)
    @Query("DELETE FROM outbox WHERE owner = :owner") suspend fun dropOutbox(owner: String)

    @Query("SELECT value FROM meta WHERE `key` = :key") suspend fun meta(key: String): String?
    @Upsert suspend fun setMeta(row: MetaRow)
    @Query("DELETE FROM meta WHERE `key` = :key") suspend fun dropMeta(key: String)
    @Query("DELETE FROM meta WHERE `key` LIKE :like") suspend fun dropNotes(like: String)
}


/** Rows that change hands: a guest who signs in keeps what they made, and signing out leaves nothing of the account behind. */
@Dao interface OwnerDao {
    @Query("SELECT s.* FROM likes l JOIN songs s ON s.ref = l.ref WHERE l.owner = :owner ORDER BY l.at") suspend fun likes(owner: String): List<SongRow>
    @Query("SELECT ref FROM likes WHERE owner = :owner") suspend fun likedRefs(owner: String): List<String>
    @Query("SELECT * FROM playlists WHERE owner = :owner ORDER BY position") suspend fun playlists(owner: String): List<PlaylistRow>
    @Query("SELECT s.* FROM playlist_songs x JOIN songs s ON s.ref = x.ref WHERE x.playlistId = :id ORDER BY x.position, x.addedAt") suspend fun songs(id: String): List<SongRow>
    @Query("SELECT * FROM likes WHERE owner = :owner ORDER BY at") suspend fun likeRows(owner: String): List<LikeRow>
    @Query("SELECT * FROM playlists WHERE id = :id") suspend fun anyPlaylist(id: String): PlaylistRow?
    @Query("SELECT * FROM songs WHERE saved = 1") suspend fun savedSongs(): List<SongRow>
    @Query("SELECT * FROM searches WHERE owner = :owner") suspend fun searches(owner: String): List<SearchRow>
    @Query("SELECT * FROM follows WHERE owner = :owner") suspend fun follows(owner: String): List<FollowRow>
    @Query("SELECT * FROM lyrics WHERE picked = 1") suspend fun picked(): List<LyricsRow>
    @Query("UPDATE OR IGNORE likes SET owner = :to WHERE owner = :from") suspend fun moveLikes(from: String, to: String)
    @Query("UPDATE playlists SET owner = :to WHERE owner = :from") suspend fun movePlaylists(from: String, to: String)
    @Query("UPDATE OR IGNORE plays SET owner = :to WHERE owner = :from") suspend fun movePlays(from: String, to: String)
    @Query("UPDATE OR IGNORE searches SET owner = :to WHERE owner = :from") suspend fun moveSearches(from: String, to: String)
    @Query("UPDATE OR IGNORE follows SET owner = :to WHERE owner = :from") suspend fun moveFollows(from: String, to: String)
    @Query("DELETE FROM likes WHERE owner = :owner") suspend fun dropLikes(owner: String)
    @Query("DELETE FROM playlist_songs WHERE playlistId IN (SELECT id FROM playlists WHERE owner = :owner)") suspend fun dropPlaylistSongs(owner: String)
    @Query("DELETE FROM playlists WHERE owner = :owner") suspend fun dropPlaylists(owner: String)
    @Query("DELETE FROM plays WHERE owner = :owner") suspend fun dropPlays(owner: String)
    @Query("DELETE FROM searches WHERE owner = :owner") suspend fun dropSearches(owner: String)
    @Query("DELETE FROM follows WHERE owner = :owner") suspend fun dropFollows(owner: String)
    @Query("DELETE FROM outbox WHERE owner = :owner") suspend fun dropOutbox(owner: String)
    @Transaction suspend fun move(from: String, to: String) { moveLikes(from, to); dropLikes(from); movePlaylists(from, to); movePlays(from, to); dropPlays(from); moveSearches(from, to); dropSearches(from); moveFollows(from, to); dropFollows(from) }
    @Transaction suspend fun drop(owner: String) { dropLikes(owner); dropPlaylistSongs(owner); dropPlaylists(owner); dropPlays(owner); dropSearches(owner); dropFollows(owner); dropOutbox(owner) }
}

@Database(version = 1, exportSchema = true, entities = [SongRow::class, LikeRow::class, PlaylistRow::class, PlaylistSongRow::class, PlayRow::class, SearchRow::class,
    FollowRow::class, DownloadRow::class, LyricsRow::class, OutboxRow::class, MetaRow::class])
abstract class Db : RoomDatabase() {
    abstract fun songs(): SongDao
    abstract fun playlists(): PlaylistDao
    abstract fun history(): HistoryDao
    abstract fun jobs(): JobDao
    abstract fun owners(): OwnerDao
    companion object { fun open(context: Context): Db = Room.databaseBuilder(context, Db::class.java, "luvlyrics.db").build() }
}
