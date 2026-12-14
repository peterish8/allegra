/**
 * Up next's Familiar and Discover (1.74.0, owner): rebuild what plays next from songs already heard, or only from
 * songs not heard yet. What already played and the playing song are never touched. Pure, so it is tested without
 * the player.
 *
 * "Heard" reuses the play history the app already keeps: a library song with a play count, or a song in the stream
 * history (useStreamHistoryStore). Songs are matched by title and artist as well as by id, because the same song can
 * sit in the queue as a download and as a stream.
 */
import { matchKey } from '../../utils/downloadState';

export type QueueMix = 'familiar' | 'discover';

/** How many songs a rebuilt Up next holds when its tail was empty. */
export const MIX_FILL = 20;
/** The most songs a rebuild adds. */
const MIX_MAX = 50;

interface Named { id?: string; title: string; artist?: string }

export const songKey = (song: Pick<Named, 'title' | 'artist'>): string => matchKey(song.title, song.artist);

/** Every song the listener has heard, by title and artist. */
export const heardKeys = (
  library: readonly { title: string; artist?: string; playCount?: number; lastPlayed?: string }[],
  streamed: readonly { title: string; artist?: string }[],
): Set<string> => {
  const keys = new Set<string>();
  for (const song of library) if ((song.playCount ?? 0) > 0 || song.lastPlayed) keys.add(songKey(song));
  for (const song of streamed) keys.add(songKey(song));
  return keys;
};

export interface MixResult<T> {
  queue: T[];
  /** Upcoming songs taken out. */
  removed: number;
  /** Songs added from the pool. */
  added: number;
  changed: boolean;
}

export function rebuildUpcoming<T extends { id: string; title: string; artist?: string }>(
  queue: readonly T[],
  currentIndex: number,
  mode: QueueMix,
  heard: (song: T) => boolean,
  pool: readonly T[],
): MixResult<T> {
  if (currentIndex < 0 || currentIndex >= queue.length) return { queue: queue as T[], removed: 0, added: 0, changed: false };
  const wanted = (song: T) => heard(song) === (mode === 'familiar');
  const head = queue.slice(0, currentIndex + 1);
  const tail = queue.slice(currentIndex + 1);
  const kept = tail.filter(wanted);
  // Back to the length it had, so the queue does not shrink; an empty tail gets MIX_FILL. A rebuild adds at most MIX_MAX.
  const target = tail.length || MIX_FILL;
  const ids = new Set<string>();
  const keys = new Set<string>();
  const note = (song: T) => { ids.add(song.id); keys.add(songKey(song)); };
  head.forEach(note);
  kept.forEach(note);
  const fill: T[] = [];
  for (const song of pool) {
    if (kept.length + fill.length >= target || fill.length >= MIX_MAX) break;
    if (ids.has(song.id) || keys.has(songKey(song)) || !wanted(song)) continue;
    note(song);
    fill.push(song);
  }
  const removed = tail.length - kept.length;
  return { queue: [...head, ...kept, ...fill], removed, added: fill.length, changed: removed > 0 || fill.length > 0 };
}
