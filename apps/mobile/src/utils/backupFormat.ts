/**
 * The LuvLyrics backup: what Settings → Export library writes and what both the file import and the
 * transfer code read back.
 *
 * A backup can come from anywhere (a file someone sent, a hand-edited JSON), so nothing in it is
 * trusted. `parseBackup` rebuilds every song, playlist and like from the fields it knows, with
 * types, lengths and counts checked; unknown fields are dropped, a broken item is skipped rather
 * than failing the whole backup, and only `file:`, `content:` and `https:` addresses survive. The
 * result is plain data for the parameterised writes in database/backupQueries.ts.
 *
 * Version 1 (`"version": "1.0"`) held songs only; version 2 adds playlists and online likes and is
 * marked `"app": "luvlyrics"`. A list longer than its limit is refused, never quietly cut short.
 * Pure: no React Native imports, so it is unit-tested directly.
 */
import { parseSongRef } from '@shared/songRef';

import type { LyricLine, LyricWord, Song } from '../types/song';

export const BACKUP_FORMAT = 2;
export const BACKUP_APP = 'luvlyrics';

/** Limits on one backup. Far above a real library; they stop a crafted file from exhausting the phone. */
export const BACKUP_LIMITS = {
  /** Largest backup file read from disk or received by transfer code, in bytes. */
  maxBytes: 48 * 1024 * 1024,
  songs: 20_000,
  linesPerSong: 4_000,
  wordsPerLine: 400,
  playlists: 2_000,
  itemsPerPlaylist: 10_000,
  onlineLikes: 20_000,
} as const;

/** A song that is only online (liked or in a playlist, not downloaded). Duration in seconds; `at` in ms. */
export interface BackupOnlineSong {
  readonly ref: string;
  readonly title: string;
  readonly artist?: string;
  readonly album?: string;
  readonly artwork?: string;
  readonly duration: number;
  readonly at: number;
}

export interface BackupPlaylist {
  readonly id: string;
  readonly name: string;
  readonly description?: string;
  /** The Liked songs playlist: imported into this phone's own one, never created again. */
  readonly isDefault: boolean;
  readonly dateCreated: string;
  readonly dateModified: string;
  /** Songs in the backup's `songs`, in playlist order. */
  readonly songIds: readonly string[];
  readonly onlineSongs: readonly BackupOnlineSong[];
  /** The order the listener dragged the rows into (song ids and online refs), empty when never reordered. */
  readonly itemOrder: readonly string[];
}

export interface Backup {
  readonly app: typeof BACKUP_APP;
  readonly version: typeof BACKUP_FORMAT;
  readonly exportDate: string;
  readonly songs: readonly Song[];
  readonly playlists: readonly BackupPlaylist[];
  readonly likedOnline: readonly BackupOnlineSong[];
}

export type BackupProblem = 'not-json' | 'not-backup' | 'too-large' | 'newer-version';

export type ParsedBackup =
  | { readonly ok: true; readonly backup: Backup; readonly skipped: number }
  | { readonly ok: false; readonly problem: BackupProblem };

/** What the listener reads when a backup cannot be used. */
export const backupProblemCopy = (problem: BackupProblem): string => {
  switch (problem) {
    case 'too-large': return 'That backup is too big to open on this phone.';
    case 'newer-version': return 'That backup came from a newer LuvLyrics. Update the app on this phone and try again.';
    case 'not-json':
    case 'not-backup':
    default: return 'That file is not a LuvLyrics backup. Pick the file you exported from LuvLyrics.';
  }
};

// ── Field checks ────────────────────────────────────────────────────────────

type Obj = Record<string, unknown>;

const isObj = (value: unknown): value is Obj =>
  typeof value === 'object' && value !== null && !Array.isArray(value);

// eslint-disable-next-line no-control-regex
const CONTROL = /[\u0000-\u0008\u000b\u000c\u000e-\u001f\u007f]/g;

/** A string with control characters removed (newlines and tabs kept), cut to `max`. Undefined when empty or not a string. */
export const cleanText = (value: unknown, max: number): string | undefined => {
  if (typeof value !== 'string') return undefined;
  const text = value.replace(CONTROL, '').trim();
  if (!text) return undefined;
  return text.length > max ? text.slice(0, max) : text;
};

/** An identifier: printable, no whitespace, at most 256 characters. Longer or odd ids are refused, not cut, so two never collide. */
const cleanId = (value: unknown): string | undefined => {
  if (typeof value !== 'string') return undefined;
  if (value.length === 0 || value.length > 256) return undefined;
  // eslint-disable-next-line no-control-regex
  if (/[\s\u0000-\u001f\u007f]/.test(value)) return undefined;
  return value;
};

const cleanNumber = (value: unknown, min: number, max: number): number | undefined =>
  typeof value === 'number' && Number.isFinite(value) && value >= min && value <= max ? value : undefined;

const cleanInt = (value: unknown, min: number, max: number): number | undefined => {
  const n = cleanNumber(value, min, max);
  return n === undefined ? undefined : Math.round(n);
};

const cleanBool = (value: unknown): boolean | undefined => (typeof value === 'boolean' ? value : undefined);

/** An ISO date, or `fallback` when the value is not a date. */
const cleanDate = (value: unknown, fallback: string): string => {
  const text = cleanText(value, 40);
  if (!text) return fallback;
  const time = Date.parse(text);
  return Number.isFinite(time) ? new Date(time).toISOString() : fallback;
};

const oneOf = <T extends string>(value: unknown, allowed: readonly T[]): T | undefined =>
  typeof value === 'string' && (allowed as readonly string[]).includes(value) ? (value as T) : undefined;

/** An address the app may open: https anywhere, and this phone's own files. Everything else (javascript:, http:, intent:) is dropped. */
export const cleanUri = (value: unknown, schemes: readonly ('https:' | 'file:' | 'content:')[]): string | undefined => {
  const text = cleanText(value, 2048);
  if (!text || /\s/.test(text)) return undefined;
  const colon = text.indexOf(':');
  if (colon < 1) return undefined;
  const scheme = `${text.slice(0, colon).toLowerCase()}:`;
  if (!(schemes as readonly string[]).includes(scheme)) return undefined;
  if (scheme === 'https:' && !/^https:\/\/[^/\s?#@]+(?:[/?#]|$)/i.test(text)) return undefined;
  return text;
};

/** The array, or undefined when it is not one. `'over'` when it is longer than `max`, so nothing is cut off without a sign. */
const list = (value: unknown, max: number): unknown[] | 'over' | undefined => {
  if (!Array.isArray(value)) return undefined;
  return value.length > max ? 'over' : value;
};

// ── Items ───────────────────────────────────────────────────────────────────

const parseWord = (value: unknown): LyricWord | undefined => {
  if (!isObj(value)) return undefined;
  if (typeof value.text !== 'string' || value.text.length > 200) return undefined;
  const start = cleanNumber(value.start, 0, 86_400);
  const end = cleanNumber(value.end, 0, 86_400);
  if (start === undefined || end === undefined || end < start) return undefined;
  return { text: value.text.replace(CONTROL, ''), start, end };
};

const parseLine = (value: unknown, index: number): LyricLine | undefined => {
  if (!isObj(value)) return undefined;
  const text = typeof value.text === 'string' ? value.text.replace(CONTROL, '').slice(0, 2_000) : undefined;
  const timestamp = cleanNumber(value.timestamp, 0, 86_400);
  if (text === undefined || timestamp === undefined) return undefined;
  const line: { -readonly [K in keyof LyricLine]: LyricLine[K] } = {
    timestamp,
    text,
    lineOrder: cleanInt(value.lineOrder, 0, 1_000_000) ?? index,
  };
  const align = oneOf(value.align, ['left', 'center', 'right'] as const);
  if (align) line.align = align;
  const rawWords = list(value.words, BACKUP_LIMITS.wordsPerLine);
  if (Array.isArray(rawWords)) {
    const words = rawWords.map(parseWord);
    // All or nothing: a line whose word timings are partly broken is shown without them.
    if (words.length > 0 && words.every((w): w is LyricWord => w !== undefined)) line.words = words;
  }
  return line;
};

/** Undefined when there are more lines than one song may have. */
const parseLines = (value: unknown): LyricLine[] | undefined => {
  const raw = list(value, BACKUP_LIMITS.linesPerSong);
  if (raw === 'over') return undefined;
  return (raw ?? [])
    .map((line, i) => parseLine(line, i))
    .filter((line): line is LyricLine => line !== undefined);
};

export const parseSong = (value: unknown, now: string): Song | undefined => {
  if (!isObj(value)) return undefined;
  const id = cleanId(value.id);
  const title = cleanText(value.title, 500);
  const lyrics = parseLines(value.lyrics);
  if (!id || !title || !lyrics) return undefined;
  const song: { -readonly [K in keyof Song]: Song[K] } = {
    id,
    title,
    gradientId: cleanText(value.gradientId, 64) ?? 'dynamic',
    duration: cleanNumber(value.duration, 0, 86_400) ?? 0,
    dateCreated: cleanDate(value.dateCreated, now),
    dateModified: cleanDate(value.dateModified, now),
    playCount: cleanInt(value.playCount, 0, 10_000_000) ?? 0,
    lyrics,
  };
  const artist = cleanText(value.artist, 500);
  if (artist) song.artist = artist;
  const album = cleanText(value.album, 500);
  if (album) song.album = album;
  const lastPlayed = value.lastPlayed === undefined ? undefined : cleanDate(value.lastPlayed, '');
  if (lastPlayed) song.lastPlayed = lastPlayed;
  const scrollSpeed = cleanNumber(value.scrollSpeed, 1, 1_000);
  if (scrollSpeed !== undefined) song.scrollSpeed = scrollSpeed;
  const cover = cleanUri(value.coverImageUri, ['https:', 'file:', 'content:']);
  if (cover) song.coverImageUri = cover;
  const lyricsAlign = oneOf(value.lyricsAlign, ['left', 'center', 'right'] as const);
  if (lyricsAlign) song.lyricsAlign = lyricsAlign;
  const textCase = oneOf(value.textCase, ['normal', 'uppercase', 'titlecase', 'sentencecase'] as const);
  if (textCase) song.textCase = textCase;
  const lyricSource = cleanText(value.lyricSource, 64);
  if (lyricSource) song.lyricSource = lyricSource;
  const audioUri = cleanUri(value.audioUri, ['https:', 'file:', 'content:']);
  if (audioUri) song.audioUri = audioUri;
  const isLiked = cleanBool(value.isLiked);
  if (isLiked !== undefined) song.isLiked = isLiked;
  const isHidden = cleanBool(value.isHidden);
  if (isHidden !== undefined) song.isHidden = isHidden;
  const playlistOnly = cleanBool(value.playlistOnly);
  if (playlistOnly !== undefined) song.playlistOnly = playlistOnly;
  if (typeof value.youtubeVideoId === 'string' && /^[\w-]{11}$/.test(value.youtubeVideoId)) song.youtubeVideoId = value.youtubeVideoId;
  const originId = cleanId(value.originId);
  if (originId) song.originId = originId;
  const coverRemote = cleanUri(value.coverRemoteUri, ['https:']);
  if (coverRemote) song.coverRemoteUri = coverRemote;
  return song;
};

export const parseOnlineSong = (value: unknown, nowMs: number): BackupOnlineSong | undefined => {
  if (!isObj(value)) return undefined;
  const ref = cleanId(value.ref);
  const title = cleanText(value.title, 500);
  // Only refs this app can play (saavn:<id>, gaana:<id>); anything else would sit in the list doing nothing.
  if (!ref || !title || !parseSongRef(ref)) return undefined;
  const artist = cleanText(value.artist, 500);
  const album = cleanText(value.album, 500);
  const artwork = cleanUri(value.artwork, ['https:']);
  return {
    ref,
    title,
    ...(artist ? { artist } : {}),
    ...(album ? { album } : {}),
    ...(artwork ? { artwork } : {}),
    duration: cleanNumber(value.duration, 0, 86_400) ?? 0,
    at: cleanInt(value.at, 0, 8_640_000_000_000) ?? nowMs,
  };
};

const ids = (value: unknown, max: number): string[] | undefined => {
  const raw = list(value, max);
  if (raw === 'over') return undefined;
  const seen = new Set<string>();
  for (const item of raw ?? []) {
    const id = cleanId(item);
    if (id) seen.add(id);
  }
  return [...seen];
};

const parsePlaylist = (value: unknown, now: string, nowMs: number): BackupPlaylist | undefined => {
  if (!isObj(value)) return undefined;
  const id = cleanId(value.id);
  const name = cleanText(value.name, 200);
  if (!id || !name) return undefined;
  const description = cleanText(value.description, 1_000);
  const rawOnline = list(value.onlineSongs, BACKUP_LIMITS.itemsPerPlaylist);
  const songIds = ids(value.songIds, BACKUP_LIMITS.itemsPerPlaylist);
  const itemOrder = ids(value.itemOrder, BACKUP_LIMITS.itemsPerPlaylist * 2);
  if (rawOnline === 'over' || !songIds || !itemOrder) return undefined;
  const onlineSongs = (rawOnline ?? [])
    .map(row => parseOnlineSong(row, nowMs))
    .filter((row): row is BackupOnlineSong => row !== undefined);
  return {
    id,
    name,
    ...(description ? { description } : {}),
    isDefault: value.isDefault === true,
    dateCreated: cleanDate(value.dateCreated, now),
    dateModified: cleanDate(value.dateModified, now),
    songIds,
    onlineSongs,
    itemOrder,
  };
};

// ── The whole backup ────────────────────────────────────────────────────────

/** Reads a backup from its JSON text. Never throws. */
export const parseBackupText = (text: string, now: Date = new Date()): ParsedBackup => {
  if (text.length > BACKUP_LIMITS.maxBytes) return { ok: false, problem: 'too-large' };
  let raw: unknown;
  try {
    raw = JSON.parse(text);
  } catch {
    return { ok: false, problem: 'not-json' };
  }
  return parseBackup(raw, now);
};

/** Checks and rebuilds a backup that has already been parsed from JSON. Never throws. */
export const parseBackup = (raw: unknown, now: Date = new Date()): ParsedBackup => {
  if (!isObj(raw) || !Array.isArray(raw.songs)) return { ok: false, problem: 'not-backup' };
  // Version 1 wrote the string "1.0"; version 2 and later write a number.
  const version = raw.version === '1.0' ? 1 : typeof raw.version === 'number' && Number.isInteger(raw.version) ? raw.version : undefined;
  if (version === undefined || version < 1) return { ok: false, problem: 'not-backup' };
  // Version 1 files carried no app name; from version 2 on, another app's JSON is not ours.
  if (version >= 2 && raw.app !== BACKUP_APP) return { ok: false, problem: 'not-backup' };
  if (version > BACKUP_FORMAT) return { ok: false, problem: 'newer-version' };
  if (raw.songs.length > BACKUP_LIMITS.songs) return { ok: false, problem: 'too-large' };
  const rawPlaylists = version >= 2 ? list(raw.playlists, BACKUP_LIMITS.playlists) ?? [] : [];
  const rawLikes = version >= 2 ? list(raw.likedOnline, BACKUP_LIMITS.onlineLikes) ?? [] : [];
  if (rawPlaylists === 'over' || rawLikes === 'over') return { ok: false, problem: 'too-large' };

  const nowIso = now.toISOString();
  const nowMs = now.getTime();
  let skipped = 0;

  const songs: Song[] = [];
  const songIds = new Set<string>();
  for (const item of raw.songs) {
    const song = parseSong(item, nowIso);
    if (!song || songIds.has(song.id)) { skipped++; continue; }
    songIds.add(song.id);
    songs.push(song);
  }

  const playlists: BackupPlaylist[] = [];
  const playlistIds = new Set<string>();
  for (const item of rawPlaylists) {
    const playlist = parsePlaylist(item, nowIso, nowMs);
    if (!playlist || playlistIds.has(playlist.id)) { skipped++; continue; }
    playlistIds.add(playlist.id);
    playlists.push(playlist);
  }

  const likedOnline: BackupOnlineSong[] = [];
  const likedRefs = new Set<string>();
  for (const item of rawLikes) {
    const row = parseOnlineSong(item, nowMs);
    if (!row || likedRefs.has(row.ref)) { skipped++; continue; }
    likedRefs.add(row.ref);
    likedOnline.push(row);
  }

  return {
    ok: true,
    skipped,
    backup: {
      app: BACKUP_APP,
      version: BACKUP_FORMAT,
      exportDate: cleanDate(raw.exportDate, nowIso),
      songs,
      playlists,
      likedOnline,
    },
  };
};

/** What an import brought in, for the line Settings shows afterwards. */
export interface ImportSummary {
  readonly songs: number;
  readonly playlists: number;
  readonly likes: number;
  /** Songs already on this phone, left as they were. */
  readonly alreadyHere: number;
  /** Items the backup held that could not be read. */
  readonly skipped: number;
}

const count = (n: number, one: string, many: string): string => `${n} ${n === 1 ? one : many}`;

export const importSummaryCopy = (s: ImportSummary): string => {
  const parts: string[] = [];
  if (s.songs > 0) parts.push(count(s.songs, 'song', 'songs'));
  if (s.playlists > 0) parts.push(count(s.playlists, 'playlist', 'playlists'));
  if (s.likes > 0) parts.push(count(s.likes, 'like', 'likes'));
  const added = parts.length === 0
    ? 'Nothing new to add'
    : `Added ${parts.length === 1 ? parts[0] : `${parts.slice(0, -1).join(', ')} and ${parts[parts.length - 1]}`}`;
  const kept = s.alreadyHere > 0 ? `. ${count(s.alreadyHere, 'song was', 'songs were')} already here` : '';
  const unread = s.skipped > 0 ? `. ${count(s.skipped, 'item', 'items')} in the backup could not be read` : '';
  return `${added}${kept}${unread}.`;
};
