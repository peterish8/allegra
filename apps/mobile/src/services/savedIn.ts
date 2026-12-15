/**
 * "Saved in" lists the playlists that hold a song and applies the listener's edits on Done.
 * A stream can exist both as a phone download and as an online playlist item or like.
 * Read both stores for a stream, and use the phone copy for new saves when available.
 */
import { toMobileId, type SongSnapshot } from '@shared/songRef';

import { getPlaylistIdsForSong } from '../database/playlistQueries';
import { getOnlinePlaylistIdsForRef } from '../database/syncQueries';
import { useOnlineLibraryStore } from '../store/onlineLibraryStore';
import { usePlaylistStore } from '../store/playlistStore';
import { useSongsStore } from '../store/songsStore';
import type { Song } from '../types/song';
import { libraryLookup, matchKey } from '../utils/downloadState';
import { snapshotOfSong } from './connect/mobilePlayerPort';
import { membershipChanges } from './savedInChanges';
import { addOnlineSongToPlaylist } from './sync/onlinePlaylist';
import { toggleOnlineLike } from './sync/onlineLike';
import { removeOnlineFromPlaylist } from './sync/onlineSongs';

interface Target {
  libraryId: string | null;
  snapshot: SongSnapshot | null;
}

function targetOf(song: Song): Target | null {
  if (!song.id.startsWith('stream:')) return { libraryId: song.id, snapshot: null };
  const copy = libraryLookup(useSongsStore.getState().songs).get(matchKey(song.title, song.artist));
  const snapshot = snapshotOfSong(song) ?? null;
  return copy || snapshot ? { libraryId: copy?.id ?? null, snapshot } : null;
}

/** Whether "Saved in" can save this song at all (a stream needs a catalog ref). */
export const canSaveIn = (song: Song): boolean => targetOf(song) !== null;

function likedNow(target: Target): boolean {
  return (target.libraryId !== null && usePlaylistStore.getState().likedSongIds.has(target.libraryId))
    || (target.snapshot !== null && useOnlineLibraryStore.getState().likedRefs.has(target.snapshot.ref));
}

async function playlistIdsFor(target: Target): Promise<{ library: string[]; online: string[] }> {
  const [library, online] = await Promise.all([
    target.libraryId ? getPlaylistIdsForSong(target.libraryId) : Promise.resolve([]),
    target.snapshot ? getOnlinePlaylistIdsForRef(target.snapshot.ref) : Promise.resolve([]),
  ]);
  const liked = usePlaylistStore.getState().defaultPlaylistId;
  return { library: library.filter(id => id !== liked), online: online.filter(id => id !== liked) };
}

/** The ids of the playlists (Liked songs included, by its id) that hold the song now. */
export async function loadSavedIn(song: Song): Promise<Set<string>> {
  const store = usePlaylistStore.getState();
  if (store.playlists.length === 0 || !store.defaultPlaylistId) await store.fetchPlaylists();
  const target = targetOf(song);
  if (!target) return new Set();
  const { library, online } = await playlistIdsFor(target);
  const held = new Set([...library, ...online]);
  const liked = usePlaylistStore.getState().defaultPlaylistId;
  if (liked && likedNow(target)) held.add(liked);
  return held;
}

/** Whether any playlist other than Liked songs holds the song. */
export async function isInAnyPlaylist(song: Song): Promise<boolean> {
  const target = targetOf(song);
  if (!target) return false;
  const { library, online } = await playlistIdsFor(target);
  return library.length + online.length > 0;
}

/** Apply explicit edits. A failed save can be retried after the caller reloads membership. */
export async function applySavedIn(song: Song, before: ReadonlySet<string>, after: ReadonlySet<string>): Promise<boolean> {
  const target = targetOf(song);
  if (!target) return false;
  const { add, remove } = membershipChanges(before, after);
  const liked = usePlaylistStore.getState().defaultPlaylistId;
  const removed = remove.filter(id => id !== liked);
  // A failed membership read must leave the edit available for retry.
  const held = removed.length ? await playlistIdsFor(target).catch(() => null) : { library: [], online: [] };
  if (!held) return false;
  let ok = true;

  if (liked && (add.includes(liked) || remove.includes(liked)) && likedNow(target) !== after.has(liked)) {
    if (after.has(liked)) {
      const result = target.libraryId
        ? await useSongsStore.getState().toggleLike(target.libraryId)
        : target.snapshot ? await toggleOnlineLike(target.snapshot) : 'error';
      ok = result !== 'error';
    } else {
      if (target.libraryId && usePlaylistStore.getState().likedSongIds.has(target.libraryId)) {
        ok = (await useSongsStore.getState().toggleLike(target.libraryId)) !== 'error';
      }
      if (target.snapshot && useOnlineLibraryStore.getState().likedRefs.has(target.snapshot.ref)) {
        ok = (await toggleOnlineLike(target.snapshot)) !== 'error' && ok;
      }
    }
  }

  const store = usePlaylistStore.getState();
  // Only remove rows that actually exist, including both copies when a playlist holds both.
  const results = await Promise.all([
    ...add.filter(id => id !== liked).map(async id => {
      if (target.libraryId) return store.addSongToPlaylist(id, target.libraryId).then(() => true, () => false);
      return target.snapshot ? (await addOnlineSongToPlaylist(id, target.snapshot)) !== 'error' : false;
    }),
    ...removed.filter(id => held.library.includes(id)).map(id =>
      store.removeSongFromPlaylist(id, target.libraryId!).then(() => true, () => false)),
    ...removed.filter(id => held.online.includes(id)).map(id =>
      removeOnlineFromPlaylist(id, toMobileId(target.snapshot!.ref)).then(() => true, () => false)),
  ]);
  if (removed.some(id => held.online.includes(id))) await usePlaylistStore.getState().fetchPlaylists().catch(() => undefined);
  return ok && results.every(Boolean);
}
