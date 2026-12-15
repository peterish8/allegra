import type { Song } from '../types/song';
import { getOnlinePlaylistIdsForRef } from '../database/syncQueries';
import { applySavedIn, isInAnyPlaylist, loadSavedIn } from './savedIn';

const mockLibraryIds = new Set<string>();
const mockOnlineIds = new Set<string>();
const mockLikedIds = new Set<string>();
const mockLikedRefs = new Set<string>();
const mockSnapshot = { ref: 'saavn:abc' as const, title: 'Song', artist: 'Artist', artwork: '', duration: 30 };
const mockCopy = { id: 'local', title: 'Song', artist: 'Artist', audioUri: 'file://song' };
const mockAdd = jest.fn(async (id: string) => { mockLibraryIds.add(id); });
const mockRemove = jest.fn(async (id: string) => { mockLibraryIds.delete(id); });
const mockRemoveOnline = jest.fn(async (...args: unknown[]) => { mockOnlineIds.delete(String(args[0])); });
const mockToggle = jest.fn(async () => {
  if (mockLikedIds.delete('local')) return 'unliked';
  mockLikedIds.add('local');
  return 'liked';
});
const mockToggleOnline = jest.fn(async (..._args: unknown[]) => {
  if (mockLikedRefs.delete(mockSnapshot.ref)) return 'unliked';
  mockLikedRefs.add(mockSnapshot.ref);
  return 'liked';
});
const mockAddOnline = jest.fn(async (..._args: unknown[]) => 'added');
const mockFetch = jest.fn(async () => undefined);
let mockHasCopy = true;

jest.mock('../database/playlistQueries', () => ({
  getPlaylistIdsForSong: jest.fn(async () => [...mockLibraryIds]),
}));
jest.mock('../database/syncQueries', () => ({
  getOnlinePlaylistIdsForRef: jest.fn(async () => [...mockOnlineIds]),
}));
jest.mock('../store/playlistStore', () => ({
  usePlaylistStore: { getState: () => ({
    defaultPlaylistId: 'liked', playlists: [{ id: 'liked' }], likedSongIds: mockLikedIds,
    addSongToPlaylist: mockAdd, removeSongFromPlaylist: mockRemove, fetchPlaylists: mockFetch,
  }) },
}));
jest.mock('../store/onlineLibraryStore', () => ({
  useOnlineLibraryStore: { getState: () => ({ likedRefs: mockLikedRefs }) },
}));
jest.mock('../store/songsStore', () => ({
  useSongsStore: { getState: () => ({ songs: mockHasCopy ? [mockCopy] : [], toggleLike: mockToggle }) },
}));
jest.mock('./connect/mobilePlayerPort', () => ({ snapshotOfSong: () => mockSnapshot }));
jest.mock('./sync/onlineLike', () => ({ toggleOnlineLike: (...args: unknown[]) => mockToggleOnline(...args) }));
jest.mock('./sync/onlinePlaylist', () => ({ addOnlineSongToPlaylist: (...args: unknown[]) => mockAddOnline(...args) }));
jest.mock('./sync/onlineSongs', () => ({ removeOnlineFromPlaylist: (...args: unknown[]) => mockRemoveOnline(...args) }));

const song: Song = {
  id: 'stream:saavn:abc', title: 'Song', artist: 'Artist', gradientId: 'dynamic',
  duration: 30, dateCreated: '', dateModified: '', playCount: 0, lyrics: [],
};

beforeEach(() => {
  for (const set of [mockLibraryIds, mockOnlineIds, mockLikedIds, mockLikedRefs]) set.clear();
  jest.clearAllMocks();
  mockHasCopy = true;
});

it('shows the union of downloaded and online memberships and likes', async () => {
  mockLibraryIds.add('local-list');
  mockOnlineIds.add('online-list');
  mockOnlineIds.add('local-list');
  mockLikedRefs.add(mockSnapshot.ref);
  expect(await loadSavedIn(song)).toEqual(new Set(['local-list', 'online-list', 'liked']));
  expect(await isInAnyPlaylist(song)).toBe(true);
});

it('removes both copies of an explicitly unticked playlist and like', async () => {
  mockLibraryIds.add('both');
  mockOnlineIds.add('both');
  mockLikedIds.add('local');
  mockLikedRefs.add(mockSnapshot.ref);
  expect(await applySavedIn(song, new Set(['both', 'liked']), new Set())).toBe(true);
  expect(mockRemove).toHaveBeenCalledWith('both', 'local');
  expect(mockRemoveOnline).toHaveBeenCalledWith('both', song.id);
  expect(mockToggle).toHaveBeenCalledTimes(1);
  expect(mockToggleOnline).toHaveBeenCalledTimes(1);
  expect(await loadSavedIn(song)).toEqual(new Set());
});

it('adds to the phone copy without changing an unrelated online like', async () => {
  mockLikedRefs.add(mockSnapshot.ref);
  expect(await applySavedIn(song, new Set(['liked']), new Set(['liked', 'new']))).toBe(true);
  expect(mockAdd).toHaveBeenCalledWith('new', 'local');
  expect(mockToggle).not.toHaveBeenCalled();
  expect(mockToggleOnline).not.toHaveBeenCalled();
});

it('does not toggle a like again after a partial save succeeded', async () => {
  mockLikedIds.add('local');
  expect(await applySavedIn(song, new Set(), new Set(['liked']))).toBe(true);
  expect(mockToggle).not.toHaveBeenCalled();
  expect(mockToggleOnline).not.toHaveBeenCalled();
});

it('uses online saves when there is no phone copy', async () => {
  mockHasCopy = false;
  expect(await applySavedIn(song, new Set(), new Set(['liked', 'new']))).toBe(true);
  expect(mockToggleOnline).toHaveBeenCalledWith(mockSnapshot);
  expect(mockAddOnline).toHaveBeenCalledWith('new', mockSnapshot);
  expect(mockAdd).not.toHaveBeenCalled();
});

it('keeps all edits pending when the membership read fails', async () => {
  jest.mocked(getOnlinePlaylistIdsForRef).mockRejectedValueOnce(new Error('read failed'));
  expect(await applySavedIn(song, new Set(['old', 'liked']), new Set(['new']))).toBe(false);
  expect(mockRemove).not.toHaveBeenCalled();
  expect(mockRemoveOnline).not.toHaveBeenCalled();
  expect(mockToggle).not.toHaveBeenCalled();
  expect(mockToggleOnline).not.toHaveBeenCalled();
  expect(mockAdd).not.toHaveBeenCalled();
});
