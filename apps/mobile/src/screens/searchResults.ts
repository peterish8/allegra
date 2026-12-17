/**
 * What Search shows, as pure rules (tested in searchResults.test.ts).
 *
 * The hybrid search can list one recording twice: YouTube Music's audio track and its music video can each match a
 * different catalog row ("Kesariya" and "Kesariya (From "Brahmastra")"), and a catalog row can come back under two
 * ids. Search shows each recording once, and an online song already on this phone only once, under the phone.
 */
import type { UnifiedSong } from '../types/song';
import { foldText } from '../services/search/hybrid/searchText';
import { streamIdFor } from '../services/stream/streamSong';

interface Listing { title: string; artist?: string }

/** Each credited name, folded: "A, B & C" gives a, b, c and "b & c", so either way of listing a duo matches. */
const artistsOf = (artist: string | undefined): Set<string> => {
  const names = new Set<string>();
  for (const name of (artist ?? '').split(/\s*,\s*/)) {
    names.add(foldText(name));
    for (const part of name.split(/\s+&\s+/)) names.add(foldText(part));
  }
  names.delete('');
  return names;
};
const leadOf = (artist: string | undefined): string => foldText((artist ?? '').split(/\s*,\s*/)[0] ?? '');

/** Same folded title, and the lead artist of one is credited on the other. */
export const sameSong = (a: Listing, b: Listing): boolean => {
  if (foldText(a.title) !== foldText(b.title)) return false;
  const aLead = leadOf(a.artist);
  const bLead = leadOf(b.artist);
  if (!aLead || !bLead) return aLead === bLead;
  return artistsOf(a.artist).has(bLead) || artistsOf(b.artist).has(aLead);
};

/** Keeps the first listing of each recording, in order, skipping any that `exclude` already holds. */
export function uniqueSongs<T extends UnifiedSong>(songs: readonly T[], exclude: readonly Listing[] = []): T[] {
  const ids = new Set<string>();
  const byTitle = new Map<string, Listing[]>();
  const remember = (song: Listing) => {
    const key = foldText(song.title);
    byTitle.set(key, [...(byTitle.get(key) ?? []), song]);
  };
  exclude.forEach(remember);
  const kept: T[] = [];
  for (const song of songs) {
    const id = streamIdFor(song);
    if (ids.has(id)) continue;
    if ((byTitle.get(foldText(song.title)) ?? []).some(other => sameSong(other, song))) continue;
    ids.add(id);
    remember(song);
    kept.push(song);
  }
  return kept;
}

/** Each item once, by its id. */
export function uniqueBy<T>(items: readonly T[], key: (item: T) => string): T[] {
  const seen = new Set<string>();
  return items.filter(item => !seen.has(key(item)) && !!seen.add(key(item)));
}

export type ResultsState = 'idle' | 'hint' | 'loading' | 'results' | 'empty' | 'failed';

export interface ResultsInput {
  /** Anything to show: phone songs, online songs, artists, albums or playlists. */
  shown: number;
  /** Something is still on its way (online songs, artists or albums). */
  pending: boolean;
  /** The online song search failed. */
  failed: boolean;
  /** The query is long enough to search online. */
  online: boolean;
  /** The field holds a query. */
  query: boolean;
}

/**
 * One state for the whole results area, so there is never more than one loading indicator or message.
 * First match wins: no query, anything shown, still loading, too short to search online, failed, empty.
 */
export const resultsState = ({ shown, pending, failed, online, query }: ResultsInput): ResultsState => {
  if (!query) return 'idle';
  if (shown > 0) return 'results';
  if (pending) return 'loading';
  if (!online) return 'hint';
  if (failed) return 'failed';
  return 'empty';
};
