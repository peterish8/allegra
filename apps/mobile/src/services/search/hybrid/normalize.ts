/**
 * One shape for every search answer, whichever provider gave it, and the rules for when two listings are one
 * song. YouTube Music items carry its identity (title, artists, art) and, once matched, the catalog row that
 * plays; JioSaavn items are catalog rows already.
 */
import type { UnifiedSong } from '../../../types/song';
import type { YTSong } from '../../ytmusic/parsers';
import type { YTPageItem } from '../../ytmusic/browse';
import { foldText } from './searchText';

export type SearchKind = 'song' | 'artist' | 'album' | 'playlist';
export type SearchProvider = 'ytmusic' | 'saavn';

export interface SearchItem {
  /** Stable across answers: provider, kind and the provider's id. */
  key: string;
  kind: SearchKind;
  provider: SearchProvider;
  title: string;
  artists: string[];
  album?: string;
  durationS?: number;
  thumbnail?: string;
  subtitle?: string;
  /** Only when a provider gives one; the strongest sign that two listings are one recording. */
  isrc?: string;
  language?: string;
  /** Plays or listens the provider reports, when it does. */
  popularity?: number;
  /** YouTube Music's video type: ATV is the audio track, OMV a music video, UGC an upload. */
  videoType?: string;
  /** Position in its provider's own answer: that provider's own ranking. */
  rank: number;
  /** The catalog row that plays this song. */
  song?: UnifiedSong;
  /** The YouTube Music song behind a song item. */
  yt?: YTSong;
  /** For artists, albums and playlists. */
  browseId?: string;
  /** Other providers that listed the same song. */
  alsoOn?: SearchProvider[];
}

/** JioSaavn separates artists with commas; "&" is kept, since it is often part of a name (Simon & Garfunkel). */
const splitArtists = (line: string): string[] => line.split(/\s*,\s*/).map(a => a.trim()).filter(Boolean);

export function fromYTSong(song: YTSong, rank: number, playable?: UnifiedSong): SearchItem {
  return {
    key: `ytmusic:song:${song.videoId}`,
    kind: 'song',
    provider: 'ytmusic',
    title: song.title,
    artists: song.artists,
    album: song.album,
    durationS: song.duration,
    thumbnail: song.thumbnail,
    videoType: song.musicVideoType,
    rank,
    yt: song,
    song: playable,
  };
}

export function fromCatalogSong(song: UnifiedSong, rank: number): SearchItem {
  return {
    key: `saavn:song:${song.id}`,
    kind: 'song',
    provider: 'saavn',
    title: song.title,
    artists: splitArtists(song.artist),
    album: song.album,
    durationS: song.duration,
    thumbnail: song.highResArt || song.thumbnail,
    language: song.language,
    popularity: song.playCount,
    rank,
    song,
  };
}

export function fromYTPageItem(item: YTPageItem, rank: number): SearchItem {
  return {
    key: `ytmusic:${item.kind}:${item.browseId}`,
    kind: item.kind,
    provider: 'ytmusic',
    title: item.title,
    artists: [],
    subtitle: item.subtitle,
    thumbnail: item.thumbnail,
    browseId: item.browseId,
    rank,
  };
}

/** Two durations further apart than this are different versions (live, extended, edit). */
const DURATION_SLACK_S = 4;

const lead = (item: SearchItem): string => foldText(item.artists[0] ?? '');
/** Each credited name, and the names inside a pair like "A & B", so either way of listing a duo matches. */
const artistSet = (item: SearchItem): Set<string> => {
  const names = new Set<string>();
  for (const artist of item.artists) {
    names.add(foldText(artist));
    for (const part of artist.split(/\s+&\s+/)) names.add(foldText(part));
  }
  names.delete('');
  return names;
};

/** Whether two listings are the same recording. */
export function sameRecording(a: SearchItem, b: SearchItem): boolean {
  if (a.kind !== b.kind) return false;
  if (a.key === b.key) return true;
  if (a.kind !== 'song') return a.browseId !== undefined && a.browseId === b.browseId;
  if (a.isrc && b.isrc) return a.isrc.toUpperCase() === b.isrc.toUpperCase();
  if (foldText(a.title) !== foldText(b.title)) return false;
  // Artist lines differ in who else they credit; the lead artist of one must appear in the other.
  const aSet = artistSet(a);
  const bSet = artistSet(b);
  if (!(aSet.has(lead(b)) || bSet.has(lead(a)))) return false;
  if (a.durationS !== undefined && b.durationS !== undefined && Math.abs(a.durationS - b.durationS) > DURATION_SLACK_S) return false;
  if (a.album && b.album) {
    const aAlbum = foldText(a.album);
    const bAlbum = foldText(b.album);
    if (aAlbum && bAlbum && aAlbum !== bAlbum) return false;
  }
  return true;
}

const bucketOf = (item: SearchItem): string =>
  item.kind === 'song' ? `song|${foldText(item.title)}` : `${item.kind}|${item.browseId ?? item.key}`;

/**
 * Keeps the first listing of each recording, in order. Later listings of it fill gaps in the first (art, album,
 * play count, ISRC) and are noted in `alsoOn`. Items are bucketed by folded title first, so this stays close to
 * linear for a page of results.
 */
export function dedupe(items: readonly SearchItem[]): SearchItem[] {
  const kept: SearchItem[] = [];
  const keys = new Set<string>();
  const buckets = new Map<string, SearchItem[]>();
  const isrcs = new Map<string, SearchItem>();
  for (const item of items) {
    if (keys.has(item.key)) continue;
    const bucket = bucketOf(item);
    const candidates = buckets.get(bucket) ?? [];
    const twin = (item.isrc ? isrcs.get(item.isrc.toUpperCase()) : undefined) ?? candidates.find(c => sameRecording(c, item));
    if (twin) {
      const index = kept.indexOf(twin);
      const merged: SearchItem = {
        ...twin,
        thumbnail: twin.thumbnail ?? item.thumbnail,
        album: twin.album ?? item.album,
        durationS: twin.durationS ?? item.durationS,
        isrc: twin.isrc ?? item.isrc,
        language: twin.language ?? item.language,
        popularity: twin.popularity ?? item.popularity,
        song: twin.song ?? item.song,
        alsoOn: item.provider === twin.provider || twin.alsoOn?.includes(item.provider)
          ? twin.alsoOn
          : [...(twin.alsoOn ?? []), item.provider],
      };
      kept[index] = merged;
      buckets.set(bucket, candidates.map(c => (c === twin ? merged : c)));
      if (merged.isrc) isrcs.set(merged.isrc.toUpperCase(), merged);
      keys.add(item.key);
      continue;
    }
    kept.push(item);
    keys.add(item.key);
    buckets.set(bucket, [...candidates, item]);
    if (item.isrc) isrcs.set(item.isrc.toUpperCase(), item);
  }
  return kept;
}
