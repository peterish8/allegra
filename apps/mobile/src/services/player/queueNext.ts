/** Local insertion for both downloads and streams, after Connect routing. */
import { prepareNextInQueue, usePlayerStore, usesNativeQueue } from '../../store/playerStore';
import { fire, nativeQueue } from '../../playback/nativeQueue';
import type { Song } from '../../types/song';

/** Whether this phone has a queue a song can join right after the playing one. */
export const canQueueNext = (song: Song): boolean => {
  const { currentSong, currentSongId } = usePlayerStore.getState();
  return Boolean(currentSong && currentSongId && currentSongId !== song.id);
};

/** The queue with `song` moved (or added) right after `currentId`. Pure, for the JavaScript-owned queue. */
export const withSongNext = (queue: readonly Song[], currentId: string, song: Song): Song[] => {
  const rest = queue.filter(s => s.id !== song.id);
  const at = rest.findIndex(s => s.id === currentId) + 1;
  return [...rest.slice(0, at), song, ...rest.slice(at)];
};

export const queueNext = (song: Song): boolean => {
  const state = usePlayerStore.getState();
  const current = state.currentSong;
  if (!current || !canQueueNext(song)) return false;
  if (usesNativeQueue()) {
    // The engine puts it right after the playing song (shuffle-aware); the screen follows its report.
    fire(nativeQueue.insert([song], 'next').then(() => state.reconcileNativeQueue()));
    return true;
  }
  state.updateQueue(withSongNext(state.playlistQueue?.length ? state.playlistQueue : [current], current.id, song));
  prepareNextInQueue();
  return true;
};
