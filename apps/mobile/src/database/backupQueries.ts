/**
 * Reads the library into a backup and writes a checked backup back (utils/backupFormat.ts).
 *
 * Every write is a parameterised statement: no value from a backup is ever put into SQL text.
 * Importing only adds. A song, playlist or like that is already on this phone is left as it is,
 * so a backup can never overwrite or delete anything here.
 */
import type { SQLiteDatabase as Db } from 'expo-sqlite';

import type { Song } from '../types/song';
import type { Backup, BackupOnlineSong, BackupPlaylist } from '../utils/backupFormat';
import { BACKUP_APP, BACKUP_FORMAT } from '../utils/backupFormat';
import { withDbRead, withDbWrite } from './db';
import { normalizeLyrics } from '../utils/timestampParser';
import { getAllSongsWithLyrics, wordsColumn } from './queries';

interface PlaylistRow {
  id: string;
  name: string;
  description: string | null;
  is_default: number;
  date_created: string;
  date_modified: string;
}

interface OnlineRow {
  ref: string;
  title: string;
  artist: string | null;
  album: string | null;
  artwork: string | null;
  duration: number | null;
  at: number;
}

const online = (row: OnlineRow): BackupOnlineSong => ({
  ref: row.ref,
  title: row.title,
  ...(row.artist ? { artist: row.artist } : {}),
  ...(row.album ? { album: row.album } : {}),
  ...(row.artwork ? { artwork: row.artwork } : {}),
  duration: row.duration ?? 0,
  at: row.at,
});

/** The whole library on this phone as one backup. */
export const readBackup = async (now: Date = new Date()): Promise<Backup> => {
  const songs = await getAllSongsWithLyrics();
  const { playlists, likedOnline } = await withDbRead(async db => {
    const rows = await db.getAllAsync<PlaylistRow>(
      'SELECT id, name, description, is_default, date_created, date_modified FROM playlists ORDER BY is_default DESC, sort_order ASC, date_created DESC',
    );
    const out: BackupPlaylist[] = [];
    for (const row of rows) {
      const members = await db.getAllAsync<{ song_id: string }>(
        'SELECT song_id FROM playlist_songs WHERE playlist_id = ? ORDER BY sort_order ASC, added_at ASC',
        [row.id],
      );
      const onlineRows = row.is_default === 1 ? [] : await db.getAllAsync<OnlineRow>(
        'SELECT ref, title, artist, album, artwork, duration, added_at AS at FROM playlist_online_songs WHERE playlist_id = ? ORDER BY added_at ASC',
        [row.id],
      );
      const order = await db.getAllAsync<{ song_id: string }>(
        'SELECT song_id FROM playlist_item_order WHERE playlist_id = ? ORDER BY position ASC',
        [row.id],
      );
      out.push({
        id: row.id,
        name: row.name,
        ...(row.description ? { description: row.description } : {}),
        isDefault: row.is_default === 1,
        dateCreated: row.date_created,
        dateModified: row.date_modified,
        songIds: members.map(m => m.song_id),
        onlineSongs: onlineRows.map(online),
        itemOrder: order.map(o => o.song_id),
      });
    }
    const likes = await db.getAllAsync<OnlineRow>(
      'SELECT ref, title, artist, album, artwork, duration, liked_at AS at FROM liked_online_songs ORDER BY liked_at DESC',
    );
    return { playlists: out, likedOnline: likes.map(online) };
  });
  return { app: BACKUP_APP, version: BACKUP_FORMAT, exportDate: now.toISOString(), songs, playlists, likedOnline };
};

/** Ids from `wanted` that are rows in `table`, read in chunks under SQLite's variable limit. */
const existing = async (db: Db, table: 'songs' | 'playlists', wanted: readonly string[]): Promise<Set<string>> => {
  const found = new Set<string>();
  for (let i = 0; i < wanted.length; i += 400) {
    const chunk = wanted.slice(i, i + 400);
    const marks = chunk.map(() => '?').join(', ');
    const rows = await db.getAllAsync<{ id: string }>(`SELECT id FROM ${table} WHERE id IN (${marks})`, chunk);
    for (const row of rows) found.add(row.id);
  }
  return found;
};

/** Counts for the summary line. `alreadyHere` songs were on the phone and left untouched. */
export interface AppliedBackup {
  readonly songs: number;
  readonly playlists: number;
  readonly likes: number;
  readonly alreadyHere: number;
}

const isHttps = (uri: string): boolean => /^https:/i.test(uri);

/** A song row exactly as given, or nothing when the id is already taken. Never replaces a row. */
const addSongIn = async (db: Db, song: Song): Promise<boolean> => {
  const result = await db.runAsync(
    `INSERT OR IGNORE INTO songs
       (id, title, artist, album, gradient_id, duration, date_created, date_modified,
        play_count, scroll_speed, lyrics_align, text_case, audio_uri, is_liked, cover_image_uri, youtube_video_id, origin_id,
        cover_remote_uri, playlist_only, is_hidden)
     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
    [
      song.id, song.title, song.artist ?? null, song.album ?? null, song.gradientId, song.duration,
      song.dateCreated, song.dateModified, song.playCount, song.scrollSpeed ?? 50, song.lyricsAlign ?? 'left',
      song.textCase ?? 'titlecase', song.audioUri ?? null, song.isLiked ? 1 : 0, song.coverImageUri ?? null,
      song.youtubeVideoId ?? null, song.originId ?? null, song.coverRemoteUri ?? null, song.playlistOnly ? 1 : 0,
      song.isHidden ? 1 : 0,
    ],
  );
  if ((result.changes ?? 0) === 0) return false;
  for (const line of normalizeLyrics([...song.lyrics])) {
    await db.runAsync(
      'INSERT INTO lyrics (song_id, timestamp, text, line_order, words) VALUES (?, ?, ?, ?, ?)',
      [song.id, line.timestamp, line.text, line.lineOrder, wordsColumn(line)],
    );
  }
  return true;
};

/**
 * Adds a checked backup to this phone, all in one transaction: a failure part way leaves the
 * phone exactly as it was. `keepUri` decides whether a song's local file address (another
 * phone's file) is kept; it is checked before the transaction because it touches the disk.
 */
export const applyBackup = async (
  backup: Backup,
  keepUri: (uri: string) => Promise<boolean>,
): Promise<AppliedBackup> => {
  const already = await withDbRead(db => existing(db, 'songs', backup.songs.map(s => s.id)));

  const fresh: Song[] = [];
  for (const song of backup.songs) {
    if (already.has(song.id)) continue;
    const local: { -readonly [K in keyof Song]: Song[K] } = { ...song };
    if (local.audioUri && !isHttps(local.audioUri) && !(await keepUri(local.audioUri))) delete local.audioUri;
    if (local.coverImageUri && !isHttps(local.coverImageUri) && !(await keepUri(local.coverImageUri))) delete local.coverImageUri;
    fresh.push(local);
  }

  return withDbWrite(async db => {
    await db.execAsync('BEGIN IMMEDIATE');
    try {
      const added: string[] = [];
      for (const song of fresh) {
        if (await addSongIn(db, song)) added.push(song.id);
      }
      // Version 1 backups marked likes on the song itself; those songs join this phone's Liked songs.
      const likedIds = new Set(added.filter(id => fresh.find(s => s.id === id)?.isLiked));
      const result = await applyPlaylistsIn(db, backup, likedIds);
      await db.execAsync('COMMIT');
      return { songs: added.length, playlists: result.playlists, likes: result.likes, alreadyHere: backup.songs.length - fresh.length };
    } catch (error) {
      await db.execAsync('ROLLBACK').catch(() => undefined);
      throw error;
    }
  });
};

/** The next free sort_order in a playlist, so added songs go after the ones already there. */
const nextSortOrder = async (db: Db, playlistId: string): Promise<number> => {
  const row = await db.getFirstAsync<{ next: number | null }>(
    'SELECT MAX(sort_order) + 1 AS next FROM playlist_songs WHERE playlist_id = ?',
    [playlistId],
  );
  return row?.next ?? 0;
};

const applyPlaylistsIn = async (db: Db, backup: Backup, likedSongIds: ReadonlySet<string>): Promise<{ playlists: number; likes: number }> => {
  const defaultRow = await db.getFirstAsync<{ id: string }>('SELECT id FROM playlists WHERE is_default = 1 LIMIT 1');
  const presentPlaylists = await existing(db, 'playlists', backup.playlists.map(p => p.id));
  const allSongIds = [...new Set([...backup.playlists.flatMap(p => p.songIds), ...likedSongIds])];
  const presentSongs = await existing(db, 'songs', allSongIds);
  const now = new Date().toISOString();

  // Legacy liked songs ride along as part of the Liked songs playlist.
  const lists: BackupPlaylist[] = [...backup.playlists];
  if (likedSongIds.size > 0) {
    const index = lists.findIndex(p => p.isDefault);
    const base = index >= 0 ? lists[index] : undefined;
    const merged: BackupPlaylist = {
      id: base?.id ?? 'liked',
      name: base?.name ?? 'Liked songs',
      isDefault: true,
      dateCreated: base?.dateCreated ?? now,
      dateModified: base?.dateModified ?? now,
      songIds: [...new Set([...(base?.songIds ?? []), ...likedSongIds])],
      onlineSongs: [],
      itemOrder: [],
    };
    if (index >= 0) lists[index] = merged;
    else lists.push(merged);
  }

  let playlists = 0;
  let likes = 0;
  for (const playlist of lists) {
    let targetId: string;
    let created = false;
    if (playlist.isDefault) {
      if (!defaultRow) continue;
      targetId = defaultRow.id;
    } else {
      // An ordinary playlist can never write into Liked songs by borrowing its id.
      if (defaultRow && playlist.id === defaultRow.id) continue;
      targetId = playlist.id;
      if (!presentPlaylists.has(playlist.id)) {
        await db.runAsync(
          `INSERT INTO playlists (id, name, description, cover_image_uri, is_default, sort_order, date_created, date_modified)
           VALUES (?, ?, ?, NULL, 0, ?, ?, ?)`,
          [playlist.id, playlist.name, playlist.description ?? null, playlists, playlist.dateCreated, playlist.dateModified],
        );
        created = true;
        playlists++;
      }
    }

    const members = playlist.songIds.filter(id => presentSongs.has(id));
    // A playlist made now keeps the backup's order; songs added to one already here go after its own.
    let order = created ? 0 : await nextSortOrder(db, targetId);
    for (const songId of members) {
      const result = await db.runAsync(
        'INSERT OR IGNORE INTO playlist_songs (playlist_id, song_id, added_at, sort_order) VALUES (?, ?, ?, ?)',
        [targetId, songId, now, order],
      );
      if ((result.changes ?? 0) === 0) continue;
      order++;
      if (playlist.isDefault) {
        likes++;
        await db.runAsync('UPDATE songs SET is_liked = 1 WHERE id = ?', [songId]);
      }
    }
    if (!playlist.isDefault) {
      for (const row of playlist.onlineSongs) {
        await db.runAsync(
          `INSERT OR IGNORE INTO playlist_online_songs (playlist_id, ref, title, artist, album, artwork, duration, added_at)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?)`,
          [targetId, row.ref, row.title, row.artist ?? null, row.album ?? null, row.artwork ?? null, row.duration, row.at],
        );
      }
    }
    // The dragged order only for a playlist made here now: an existing playlist keeps its own order.
    if (created) {
      for (let i = 0; i < playlist.itemOrder.length; i++) {
        await db.runAsync(
          'INSERT OR IGNORE INTO playlist_item_order (playlist_id, song_id, position) VALUES (?, ?, ?)',
          [targetId, playlist.itemOrder[i], i],
        );
      }
    }
  }

  for (const row of backup.likedOnline) {
    const result = await db.runAsync(
      `INSERT OR IGNORE INTO liked_online_songs (ref, title, artist, album, artwork, duration, liked_at)
       VALUES (?, ?, ?, ?, ?, ?, ?)`,
      [row.ref, row.title, row.artist ?? null, row.album ?? null, row.artwork ?? null, row.duration, row.at],
    );
    if ((result.changes ?? 0) > 0) likes++;
  }
  return { playlists, likes };
};
