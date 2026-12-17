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
import { getAllSongsWithLyrics, insertSong } from './queries';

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

/**
 * Adds a checked backup to this phone. `keepUri` decides whether a song's local file address
 * (another phone's file) is kept: it is only worth keeping when the file is on this phone too.
 */
export const applyBackup = async (
  backup: Backup,
  keepUri: (uri: string) => Promise<boolean>,
): Promise<AppliedBackup> => {
  const already = await withDbRead(db => existing(db, 'songs', backup.songs.map(s => s.id)));

  let songs = 0;
  for (const song of backup.songs) {
    if (already.has(song.id)) continue;
    const local: Song = { ...song };
    if (local.audioUri && !local.audioUri.startsWith('https:') && !(await keepUri(local.audioUri))) delete local.audioUri;
    if (local.coverImageUri && !local.coverImageUri.startsWith('https:') && !(await keepUri(local.coverImageUri))) delete local.coverImageUri;
    await insertSong(local);
    songs++;
  }

  const { playlists, likes } = await withDbWrite(async db => {
    await db.execAsync('BEGIN IMMEDIATE');
    try {
      const result = await applyPlaylistsIn(db, backup);
      await db.execAsync('COMMIT');
      return result;
    } catch (error) {
      await db.execAsync('ROLLBACK').catch(() => undefined);
      throw error;
    }
  });

  return { songs, playlists, likes, alreadyHere: already.size };
};

const applyPlaylistsIn = async (db: Db, backup: Backup): Promise<{ playlists: number; likes: number }> => {
  const defaultRow = await db.getFirstAsync<{ id: string }>('SELECT id FROM playlists WHERE is_default = 1 LIMIT 1');
  const presentPlaylists = await existing(db, 'playlists', backup.playlists.map(p => p.id));
  const allSongIds = [...new Set(backup.playlists.flatMap(p => p.songIds))];
  const presentSongs = await existing(db, 'songs', allSongIds);
  const now = new Date().toISOString();

  let playlists = 0;
  let likes = 0;
  for (const playlist of backup.playlists) {
    let targetId: string;
    let created = false;
    if (playlist.isDefault) {
      if (!defaultRow) continue;
      targetId = defaultRow.id;
    } else {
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
    for (let i = 0; i < members.length; i++) {
      const result = await db.runAsync(
        'INSERT OR IGNORE INTO playlist_songs (playlist_id, song_id, added_at, sort_order) VALUES (?, ?, ?, ?)',
        [targetId, members[i], now, i],
      );
      if (playlist.isDefault && (result.changes ?? 0) > 0) {
        likes++;
        await db.runAsync('UPDATE songs SET is_liked = 1 WHERE id = ?', [members[i]]);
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
