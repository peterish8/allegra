jest.mock('../../playback/positionBus', () => ({ positionSV: { value: 0 } }));
jest.mock('react-native', () => ({ Share: { share: jest.fn(async () => ({})) } }));
jest.mock('../../database/queries', () => ({ getSongById: jest.fn().mockResolvedValue(null) }));
const mockLibrary: { songs: unknown[] } = { songs: [] };
const mockStreamed: { plays: unknown[] } = { plays: [] };
jest.mock('../../store/songsStore', () => ({ useSongsStore: { getState: () => ({ songs: mockLibrary.songs, setCurrentSong: jest.fn() }) } }));
jest.mock('../../store/streamHistoryStore', () => ({ useStreamHistoryStore: { getState: () => ({ plays: mockStreamed.plays }) } }));
jest.mock('../../store/settingsStore', () => ({ useSettingsStore: { getState: () => ({ updatePlaylistHistory: jest.fn() }) } }));
jest.mock('../NativeAudioPlayer', () => ({
  NativeAudioPlayer: {
    isAvailable: () => true,
    hasQueue: () => false,
    setRingtone: jest.fn(async () => 'permission'),
  },
}));
const mockRegister = jest.fn();
jest.mock('../stream/StreamService', () => ({ StreamService: { catalogFor: () => undefined, register: (songs: unknown[]) => mockRegister(songs) } }));
jest.mock('../stream/recommend', () => ({ defaultDeps: {}, findSeedVideoId: jest.fn(async () => 'yt123') }));

import { Share } from 'react-native';
import { usePlayerStore } from '../../store/playerStore';
import { Song } from '../../types/song';
import { canSetRingtone, mixUpcoming, setAsRingtone, shareSong, shuffleUpcoming } from './playerMenuActions';

const song = (id: string, extra: Partial<Song> = {}): Song =>
  ({ id, title: `Song ${id}`, artist: 'Artist', audioUri: `file:///${id}.mp3`, lyrics: [], duration: 200, ...extra }) as Song;

describe('player menu actions', () => {
  it('shuffles only what plays next and restages the next song', () => {
    const queue = ['a', 'b', 'c', 'd', 'e', 'f', 'g', 'h'].map(id => song(id));
    usePlayerStore.setState({ playlistQueue: queue, currentQueueIndex: 2, currentSong: queue[2], currentSongId: 'c' });

    expect(shuffleUpcoming()).toBe(5);
    const after = usePlayerStore.getState().playlistQueue!.map(s => s.id);
    expect(after.slice(0, 3)).toEqual(['a', 'b', 'c']);
    expect([...after.slice(3)].sort()).toEqual(['d', 'e', 'f', 'g', 'h']);
    expect(usePlayerStore.getState().currentQueueIndex).toBe(2);
  });

  // 1.74.0: Up next's Familiar / Discover menu.
  it('Familiar keeps only heard songs after the playing one and refills from the most played', () => {
    const queue = [song('a', { playCount: 1 }), song('b'), song('c', { playCount: 0 }), song('d', { playCount: 0 }), song('e')];
    mockLibrary.songs = [
      song('a', { playCount: 1 }), song('c', { playCount: 0 }), song('d', { playCount: 0 }),
      song('x', { playCount: 2, dateCreated: '2026-01-01' }), song('y', { playCount: 9, dateCreated: '2026-01-02' }),
    ];
    mockStreamed.plays = [{ song: { id: 'e', title: 'Song e', artist: 'Artist', source: 'Saavn' }, plays: 1, playedAt: 1 }];
    usePlayerStore.setState({ playlistQueue: queue, currentQueueIndex: 1, currentSong: queue[1], currentSongId: 'b' });

    const out = mixUpcoming('familiar');
    expect(out?.removed).toBe(2);
    const after = usePlayerStore.getState().playlistQueue!.map(s => s.id);
    expect(after).toEqual(['a', 'b', 'e', 'y', 'x']);
    expect(usePlayerStore.getState().currentQueueIndex).toBe(1);
  });

  it('Familiar queues a streamed song through the stream route and registers it first, so Save and Like find it', () => {
    const queue = [song('a', { playCount: 3 }), song('b')];
    mockLibrary.songs = [song('a', { playCount: 3 })];
    mockStreamed.plays = [{
      song: { id: 'h1', title: 'Heard online', artist: 'Singer', source: 'Saavn', downloadUrl: 'https://cdn/old.mp4', streamUrl: 'https://cdn/old-signed.mp4', highResArt: '' },
      plays: 4,
      playedAt: 1,
    }];
    mockRegister.mockClear();
    usePlayerStore.setState({ playlistQueue: queue, currentQueueIndex: 0, currentSong: queue[0], currentSongId: 'a' });

    mixUpcoming('familiar');
    const after = usePlayerStore.getState().playlistQueue!;
    expect(after.map(s => s.id)).toEqual(['a', 'stream:saavn:h1']);
    // Not the saved CDN link, which is signed and runs out.
    expect(after[1].audioUri).toBe('https://allegramusic.vercel.app/api/stream/h1');
    expect(mockRegister).toHaveBeenCalledTimes(1);
    expect(mockRegister.mock.calls[0][0]).toEqual([expect.objectContaining({ id: 'h1', source: 'Saavn', streamUrl: 'https://allegramusic.vercel.app/api/stream/h1' })]);
  });

  it('Discover registers nothing from the stream history', () => {
    const queue = [song('a'), song('b', { playCount: 4 })];
    mockLibrary.songs = [song('b', { playCount: 4 }), song('n1', { playCount: 0 })];
    mockStreamed.plays = [{ song: { id: 'h1', title: 'Heard online', artist: 'Singer', source: 'Saavn', downloadUrl: 'https://cdn/x.mp4', highResArt: '' }, plays: 1, playedAt: 1 }];
    mockRegister.mockClear();
    usePlayerStore.setState({ playlistQueue: queue, currentQueueIndex: 0, currentSong: queue[0], currentSongId: 'a' });

    mixUpcoming('discover');
    expect(mockRegister).not.toHaveBeenCalled();
  });

  it('Discover keeps only songs never heard and refills from unplayed songs on the phone', () => {
    const queue = [song('a'), song('b', { playCount: 4 }), song('n1', { playCount: 0 })];
    mockLibrary.songs = [song('b', { playCount: 4 }), song('n1', { playCount: 0 }), song('n2', { playCount: 0, dateCreated: '2026-02-01' })];
    mockStreamed.plays = [];
    usePlayerStore.setState({ playlistQueue: queue, currentQueueIndex: 0, currentSong: queue[0], currentSongId: 'a' });

    mixUpcoming('discover');
    expect(usePlayerStore.getState().playlistQueue!.map(s => s.id)).toEqual(['a', 'n1', 'n2']);
  });

  it('does nothing without at least two songs to reorder', () => {
    usePlayerStore.setState({ playlistQueue: [song('a'), song('b')], currentQueueIndex: 0, currentSongId: 'a' });
    expect(shuffleUpcoming()).toBe(0);
  });

  // 1.44.0: our own link, which opens LuvLyrics where it is installed and the website elsewhere.
  it('shares the song’s LuvLyrics link: its catalog id when it has one, else its name', async () => {
    await shareSong(song('stream:saavn:B4-hLCKJ', { title: 'cardigan', artist: 'Taylor Swift' }));
    expect(Share.share).toHaveBeenLastCalledWith({ message: 'cardigan — Taylor Swift\nhttps://allegramusic.vercel.app/song/saavn/B4-hLCKJ?t=cardigan&a=Taylor%20Swift' });
    await shareSong(song('x', { title: 'cardigan', artist: 'Taylor Swift', originId: 'saavn:abc' }));
    expect(Share.share).toHaveBeenLastCalledWith({ message: 'cardigan — Taylor Swift\nhttps://allegramusic.vercel.app/song/saavn/abc?t=cardigan&a=Taylor%20Swift' });
    await shareSong(song('x', { title: 'cardigan', artist: 'Taylor Swift' }));
    expect(Share.share).toHaveBeenLastCalledWith({ message: 'cardigan — Taylor Swift\nhttps://allegramusic.vercel.app/song/find?t=cardigan&a=Taylor%20Swift' });
  });

  it('offers ringtones only for songs saved on the phone', async () => {
    expect(canSetRingtone(song('local'))).toBe(true);
    expect(canSetRingtone(song('stream:Saavn:1', { audioUri: 'https://cdn/x.mp4' }))).toBe(false);
    expect(await setAsRingtone(song('local'))).toMatch(/modify system settings/);
  });
});
