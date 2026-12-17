// The DB layer is stubbed only so this module graph loads under testEnvironment:
// 'node' — none of the behaviour under test reads or writes SQLite.
jest.mock('../database/queries', () => ({
  getSongById: jest.fn().mockResolvedValue(null),
}));
jest.mock('./songsStore', () => ({
  useSongsStore: { getState: () => ({ songs: [], setCurrentSong: jest.fn() }) },
}));
jest.mock('./settingsStore', () => ({
  useSettingsStore: { getState: () => ({ updatePlaylistHistory: jest.fn() }) },
}));
jest.mock('../services/NativeAudioPlayer', () => ({
  NativeAudioPlayer: {
    isAvailable: () => false,
    hasQueue: () => false,
  },
}));

import {
  usePlayerStore,
  playerControls,
  beginAudioLoad,
  endAudioLoad,
  setNativeOwnsPlaybackState,
  setOwnedRoomRouter,
  withoutOwnedRoomRouting,
  setPlaylistSelectionRouter,
  liveMiniPlayerHides,
} from './playerStore';
import { isStalePlayingEcho, clearPlaybackIntent } from '../playback/playbackIntent';
import type { Song } from '../types/song';

describe('requestPlayback', () => {
  let calls: string[];
  let originalPlay: typeof playerControls.play;
  let originalPause: typeof playerControls.pause;

  beforeEach(() => {
    calls = [];
    // playerControls is a mutable module ref that PlayerContext writes at mount,
    // so a test can stand in for the native player without a mocking framework.
    originalPlay = playerControls.play;
    originalPause = playerControls.pause;
    playerControls.play = () => calls.push('play');
    playerControls.pause = () => calls.push('pause');
    usePlayerStore.setState({ isPlaying: false });
    clearPlaybackIntent();
  });

  afterEach(() => {
    playerControls.play = originalPlay;
    playerControls.pause = originalPause;
    clearPlaybackIntent();
    setNativeOwnsPlaybackState(false);
  });

  it('updates the store and issues the matching command', () => {
    usePlayerStore.getState().requestPlayback(true);
    expect(usePlayerStore.getState().isPlaying).toBe(true);
    expect(calls).toEqual(['play']);

    usePlayerStore.getState().requestPlayback(false);
    expect(usePlayerStore.getState().isPlaying).toBe(false);
    expect(calls).toEqual(['play', 'pause']);
  });

  // This is what stops the flicker: the intent must be armed by the same call that
  // flips the store, so a status echo arriving in between is recognised as stale.
  it('arms the echo guard so a contradicting status is rejected', () => {
    usePlayerStore.getState().requestPlayback(false);
    expect(isStalePlayingEcho(true)).toBe(true);
  });

  // On Android, Media3 echoes playWhenReady back immediately. Setting isPlaying
  // here too would recreate the very race the echo guard exists to paper over.
  describe('when the native player owns playback state', () => {
    beforeEach(() => setNativeOwnsPlaybackState(true));

    it('issues the command without touching the store', () => {
      usePlayerStore.getState().requestPlayback(true);
      expect(calls).toEqual(['play']);
      expect(usePlayerStore.getState().isPlaying).toBe(false); // awaits native echo
    });

    it('does not arm the echo guard', () => {
      usePlayerStore.getState().requestPlayback(false);
      // Nothing optimistic was set, so a contradicting status is not "stale" —
      // it is simply the truth, and must be adopted.
      expect(isStalePlayingEcho(true)).toBe(false);
    });
  });

  it('still issues the command when the store is already in the target state', () => {
    usePlayerStore.setState({ isPlaying: true });
    usePlayerStore.getState().requestPlayback(true);
    // A no-op in the store must not become a no-op at the player — the player may
    // genuinely be paused while the store thinks otherwise.
    expect(calls).toEqual(['play']);
  });
});

describe('audio load ownership', () => {
  afterEach(() => {
    endAudioLoad('song-a');
    endAudioLoad('song-b');
  });

  // MiniPlayer and NowPlayingScreen both watch loadedAudioId; without this claim
  // they both call player.replace() for the same track.
  it('grants the claim once and refuses a concurrent claim for the same track', () => {
    expect(beginAudioLoad('song-a')).toBe(true);
    expect(beginAudioLoad('song-a')).toBe(false);
  });

  it('releases the claim so the same track can be reloaded later', () => {
    expect(beginAudioLoad('song-a')).toBe(true);
    endAudioLoad('song-a');
    expect(beginAudioLoad('song-a')).toBe(true);
  });

  it('lets a newer track take over from an in-flight load', () => {
    expect(beginAudioLoad('song-a')).toBe(true);
    // user skips before song-a finishes loading
    expect(beginAudioLoad('song-b')).toBe(true);
    // a late release from the abandoned load must not free the new claim
    endAudioLoad('song-a');
    expect(beginAudioLoad('song-b')).toBe(false);
  });
});

describe('Connect song selection routing', () => {
  afterEach(() => setPlaylistSelectionRouter(null));

  it('routes a user song pick before the local player starts', () => {
    const selected = { id: 'remote-song', title: 'Remote', artist: 'Artist', audioUri: 'https://example.test/song' } as Song;
    const route = jest.fn(() => true);
    const stop = setPlaylistSelectionRouter(route);

    usePlayerStore.getState().setPlaylistQueue('search', [selected], 0, true);

    expect(route).toHaveBeenCalledWith({ playlistId: 'search', songs: [selected], startIndex: 0 });
    expect(usePlayerStore.getState().currentSongId).not.toBe('remote-song');
    stop();
  });

  it('plays here without asking when the listener chose this phone', () => {
    const selected = { id: 'chosen-song', title: 'Chosen', artist: 'Artist', audioUri: 'file:///chosen' } as Song;
    const route = jest.fn(() => true);
    setPlaylistSelectionRouter(route);

    usePlayerStore.getState().setPlaylistQueue('library', [selected], 0, true, { here: true });

    expect(route).not.toHaveBeenCalled();
    expect(usePlayerStore.getState().currentSongId).toBe('chosen-song');
  });

  it('keeps Connect-owned loads and paused restores out of the router', () => {
    const selected = { id: 'local-song', title: 'Local', artist: 'Artist', audioUri: 'file:///song' } as Song;
    const route = jest.fn(() => true);
    setPlaylistSelectionRouter(route);

    usePlayerStore.getState().setPlaylistQueue('connect', [selected], 0, false);
    usePlayerStore.getState().setPlaylistQueue('search', [selected], 0, false);
    expect(route).not.toHaveBeenCalled();
  });
});

describe('owned room control routing', () => {
  afterEach(() => setOwnedRoomRouter(null));

  it('claims player, queue and track commands before any solo action', async () => {
    const song = { id: 'local-song', title: 'Local', artist: 'Artist', audioUri: 'file:///song' } as Song;
    const route = {
      select: jest.fn(() => true),
      playback: jest.fn(() => true),
      next: jest.fn(() => true),
      previous: jest.fn(() => true),
    };
    const stop = setOwnedRoomRouter(route);
    usePlayerStore.setState({ currentSong: song, currentSongId: song.id, playlistQueue: [song, { ...song, id: 'second' }], currentQueueIndex: 0, currentPlaylistId: 'library', isPlaying: false });

    usePlayerStore.getState().requestPlayback(true);
    await usePlayerStore.getState().nextInPlaylist();
    usePlayerStore.getState().previousInPlaylist();
    usePlayerStore.getState().setPlaylistQueue('search', [song], 0, true);
    usePlayerStore.getState().skipToQueueIndex(1);

    expect(route.playback).toHaveBeenCalledWith(true);
    expect(route.next).toHaveBeenCalledWith(false);
    expect(route.previous).toHaveBeenCalledTimes(1);
    expect(route.select).toHaveBeenCalledTimes(2);
    expect(usePlayerStore.getState().currentSongId).toBe(song.id);
    expect(usePlayerStore.getState().isPlaying).toBe(false);
    stop();
  });

  it('lets authoritative remote corrections bypass the user-command router', () => {
    const route = { select: jest.fn(() => true), playback: jest.fn(() => true), next: jest.fn(() => true), previous: jest.fn(() => true) };
    setOwnedRoomRouter(route);
    playerControls.play = jest.fn();

    withoutOwnedRoomRouting(() => usePlayerStore.getState().requestPlayback(true));

    expect(route.playback).not.toHaveBeenCalled();
    expect(usePlayerStore.getState().isPlaying).toBe(true);
    expect(playerControls.play).toHaveBeenCalledTimes(1);
  });
});

describe('adoptPreparedTrack', () => {
  const song = (id: string): Song =>
    ({ id, title: id, artist: 'a', audioUri: `file:///${id}.mp3` }) as Song;

  it('moves the queue cursor without clearing loadedAudioId', () => {
    const a = song('a');
    const b = song('b');
    usePlayerStore.setState({
      playlistQueue: [a, b],
      currentQueueIndex: 0,
      currentSong: a,
      currentSongId: 'a',
      loadedAudioId: 'a',
      currentPlaylistId: 'library',
    });

    usePlayerStore.getState().adoptPreparedTrack('b');

    const s = usePlayerStore.getState();
    expect(s.currentSongId).toBe('b');
    expect(s.currentQueueIndex).toBe(1);
    expect(s.loadedAudioId).toBe('b');
  });
});

// The JavaScript-owned queue (iPhone, and anywhere the Kotlin engine is missing). On Android the engine owns the
// queue: see playerStore.native.test.ts.
describe('skipping to the next song (JavaScript-owned queue)', () => {
  const song = (id: string): Song =>
    ({ id, title: id, artist: 'a', audioUri: `file:///${id}.mp3` }) as Song;
  const queue = ['a', 'b', 'c', 'd'].map(song);

  beforeEach(() => {
    usePlayerStore.setState({
      playlistQueue: queue,
      currentQueueIndex: 0,
      currentSong: queue[0],
      currentSongId: 'a',
      loadedAudioId: 'a',
      currentPlaylistId: 'library',
      isPlaying: true,
    });
  });

  it('changes the song on screen in the same tick', () => {
    usePlayerStore.getState().nextInPlaylist().catch(() => undefined);
    const s = usePlayerStore.getState();
    expect(s.currentSongId).toBe('b');
    expect(s.currentQueueIndex).toBe(1);
  });

  it('moves two songs on for two quick taps, not the same one twice', async () => {
    await Promise.all([usePlayerStore.getState().nextInPlaylist(), usePlayerStore.getState().nextInPlaylist()]);
    expect(usePlayerStore.getState().currentSongId).toBe('c');
  });

  it('hands the load to the mini player', async () => {
    await usePlayerStore.getState().nextInPlaylist();
    const s = usePlayerStore.getState();
    expect(s.currentSongId).toBe('b');
    expect(s.loadedAudioId).toBeNull();
  });

  describe('the playhead', () => {
    let original: typeof playerControls.resetPlayhead;
    const reset = jest.fn();
    beforeEach(() => {
      original = playerControls.resetPlayhead;
      playerControls.resetPlayhead = reset;
      reset.mockClear();
    });
    afterEach(() => { playerControls.resetPlayhead = original; });

    it('goes back to 0 with the new song\'s length as soon as next is tapped', () => {
      const timed = queue.map((s, i) => ({ ...s, duration: 180 + i }));
      usePlayerStore.setState({ playlistQueue: timed, currentSong: timed[0] });
      usePlayerStore.getState().nextInPlaylist().catch(() => undefined);
      expect(reset).toHaveBeenCalledWith(181);
    });

    it('goes back to 0 for previous too', () => {
      const timed = queue.map((s, i) => ({ ...s, duration: 180 + i }));
      usePlayerStore.setState({ playlistQueue: timed, currentQueueIndex: 2, currentSong: timed[2], currentSongId: 'c' });
      usePlayerStore.getState().previousInPlaylist();
      expect(reset).toHaveBeenCalledWith(181);
    });
  });
});

describe('stale mini player hides', () => {
  const sources = (...names: string[]) => new Set(names);

  it('keeps the flag the screen in front is entitled to', () => {
    expect([...liveMiniPlayerHides(sources('NowPlaying'), 'NowPlaying')]).toEqual(['NowPlaying']);
    expect([...liveMiniPlayerHides(sources('Editor'), 'EditLyrics')]).toEqual(['Editor']);
    expect([...liveMiniPlayerHides(sources('AddToPlaylist'), 'AddToPlaylist')]).toEqual(['AddToPlaylist']);
    expect([...liveMiniPlayerHides(sources('AddToPlaylist'), 'Stream')]).toEqual([]);
    expect([...liveMiniPlayerHides(sources('ScanCode'), 'ScanCode')]).toEqual(['ScanCode']);
  });

  // The Downloader is a tab and tabs stay mounted: it once hid the pill for good after the first visit.
  it('drops a flag left behind by a screen that is no longer in front', () => {
    expect(liveMiniPlayerHides(sources('Downloader'), 'LibraryHome').size).toBe(0);
    expect(liveMiniPlayerHides(sources('manual', 'Downloader', 'NowPlaying'), 'Stream').size).toBe(0);
    expect([...liveMiniPlayerHides(sources('NowPlaying', 'Downloader'), 'NowPlaying')]).toEqual(['NowPlaying']);
  });

  it('leaves everything alone while the route is not known yet', () => {
    expect(liveMiniPlayerHides(sources('NowPlaying', 'manual'), undefined).size).toBe(2);
  });

  it('brings the pill back through the store when the leak is found', () => {
    usePlayerStore.setState({ miniPlayerHiddenSources: new Set(['Downloader']), hideMiniPlayer: true });
    usePlayerStore.getState().reconcileMiniPlayerHides('Library');
    expect(usePlayerStore.getState().hideMiniPlayer).toBe(false);
    expect(usePlayerStore.getState().miniPlayerHiddenSources.size).toBe(0);
  });
});

describe('mini player visibility', () => {
  beforeEach(() => usePlayerStore.setState({ miniPlayerHiddenSources: new Set(), hideMiniPlayer: false }));

  it('comes back when the player that hid it closes', () => {
    const s = usePlayerStore.getState();
    s.setMiniPlayerHiddenSource('NowPlaying', true);
    expect(usePlayerStore.getState().hideMiniPlayer).toBe(true);
    s.setMiniPlayerHiddenSource('NowPlaying', false);
    expect(usePlayerStore.getState().hideMiniPlayer).toBe(false);
  });

  it('stays hidden while another screen still hides it', () => {
    const s = usePlayerStore.getState();
    s.setMiniPlayerHiddenSource('NowPlaying', true);
    s.setMiniPlayerHidden(true); // e.g. the YouTube browser
    s.setMiniPlayerHiddenSource('NowPlaying', false);
    expect(usePlayerStore.getState().hideMiniPlayer).toBe(true);
    s.setMiniPlayerHidden(false);
    expect(usePlayerStore.getState().hideMiniPlayer).toBe(false);
  });
});
