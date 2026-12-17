import { usePositionStore } from './positionStore';
import { create } from 'zustand';
import { prefetchCover } from '../components/player/coverImages';
import * as queries from '../database/queries';
import {
  currentQueueTag,
  fire,
  forgetEngineQueue,
  isRunningLow,
  knownSong,
  mirrorOf,
  nativeQueue,
  noteEngineQueue,
  notifyQueueLow,
  playlistIdOf,
  previousWillRestart,
  rememberSongs,
  sameIds,
  songFromNative,
} from '../playback/nativeQueue';
import { setPlaybackIntent } from '../playback/playbackIntent';
import { NativeAudioPlayer, isQueueBusy, queueCommandsIssued, whenQueueIdle, type NativeQueueState } from '../services/NativeAudioPlayer';
import { Song } from '../types/song';
import { usePlaybackModesStore } from './playbackModesStore';
import { useSettingsStore } from './settingsStore';
import { useSongsStore } from './songsStore';

let pausedLoadSongId: string | null = null;

type PlaylistSelectionRouter = (input: { readonly playlistId: string; readonly songs: readonly Song[]; readonly startIndex: number }) => boolean;
let playlistSelectionVersion = 0;
export const getPlaylistSelectionVersion = (): number => playlistSelectionVersion;

let playlistSelectionRouter: PlaylistSelectionRouter | null = null;
type OwnedRoomRouter = {
  select: PlaylistSelectionRouter;
  playback: (playing: boolean) => boolean;
  next: (automatic: boolean) => boolean;
  previous: () => boolean;
};
let ownedRoomRouter: OwnedRoomRouter | null = null;
let ownedRoomRoutingDisabled = 0;

export function setOwnedRoomRouter(router: OwnedRoomRouter | null): () => void {
  ownedRoomRouter = router;
  return () => { if (ownedRoomRouter === router) ownedRoomRouter = null; };
}

export function withoutOwnedRoomRouting<T>(action: () => T): T {
  ownedRoomRoutingDisabled += 1;
  try { return action(); }
  finally { ownedRoomRoutingDisabled -= 1; }
}

/**
 * Lets Connect take a song the listener picks before this phone plays it. The router answers true
 * when the music is on another device: it sends the pick there (looking the song up first when
 * the phone cannot name it yet), or asks before playback moves here. False: play it here.
 */
export function setPlaylistSelectionRouter(router: PlaylistSelectionRouter | null): () => void {
  playlistSelectionRouter = router;
  return () => { if (playlistSelectionRouter === router) playlistSelectionRouter = null; };
}

/**
 * Which "hide the mini player" flags each screen may hold while it is the one in front. A flag still held
 * once another screen is in front has leaked (a screen that hid the pill and was left without clearing it:
 * tabs stay mounted, so a mount effect never runs its cleanup), and the pill would stay gone.
 */
const MINI_PLAYER_HIDES_ON: Readonly<Record<string, readonly string[]>> = {
  NowPlaying: ['NowPlaying'],
  EditLyrics: ['Editor'],
  // The Add songs / Add to playlist sheet: the pill was drawn over its Add button and last row.
  AddToPlaylist: ['AddToPlaylist'],
  // The scanner (1.76.0, owner): the pill sat over the camera and the scanned song's reveal.
  ScanCode: ['ScanCode'],
};

/** The flags that are still earned with `routeName` in front. Unknown (`undefined`) leaves them alone. */
export function liveMiniPlayerHides(sources: ReadonlySet<string>, routeName: string | undefined): Set<string> {
  if (!routeName) return new Set(sources);
  const allowed = MINI_PLAYER_HIDES_ON[routeName] ?? [];
  return new Set([...sources].filter(source => allowed.includes(source)));
}

/** A remote handoff may restore a track paused; both audio-load owners read this intent. */
export function shouldAutoPlayLoadedSong(songId: string): boolean {
  return pausedLoadSongId !== songId;
}

/**
 * Keep the nearby queue covers downloaded and decoded before a skip. The player can then draw the incoming
 * artwork under a cover swipe instead of waiting for Media3 to report the new current item.
 * (It used to stage the next song in Media3 too. On Android the Kotlin queue engine holds the whole queue now,
 * so there is nothing to stage; callers still call this after they change the queue.)
 */
export function prepareNextInQueue(): void {
  const { playlistQueue, currentQueueIndex, currentSongId } = usePlayerStore.getState();
  if (!playlistQueue || playlistQueue.length < 2) return;
  const warmed = new Set<string>();
  for (const offset of [-2, -1, 1, 2]) {
    const index = (currentQueueIndex + offset + playlistQueue.length) % playlistQueue.length;
    const song = playlistQueue[index];
    if (!song || song.id === currentSongId || warmed.has(song.id)) continue;
    warmed.add(song.id);
    prefetchCover(song.coverImageUri);
  }
}

// Module-level controls ref — written by PlayerContext at mount, read everywhere else.
// Keeps imperative player commands out of Zustand state so they don't trigger re-renders.
export const playerControls = {
  play: () => { if (__DEV__) console.warn('[playerControls] Player not initialized'); },
  pause: () => { if (__DEV__) console.warn('[playerControls] Player not initialized'); },
  seekTo: async (_pos: number) => { if (__DEV__) console.warn('[playerControls] Player not initialized'); },
  setVolume: (_volume: number) => { if (__DEV__) console.warn('[playerControls] Player not initialized'); },
  getVolume: () => 1,
  /** Seconds into the playing song (written by PlayerContext; the store does not import the UI position bus). */
  getPosition: () => 0,
  /**
   * A skip moved to another song (or "previous" started this one over): the playhead goes back to 0 and the length
   * becomes the new song's at once, instead of showing the old song's until the next position report. Written by
   * PlayerContext. Only for explicit skips — never for a restored queue or a recovery load, which resume mid-song.
   * `durationSec` is the song now playing (0 when its length is not known yet).
   */
  resetPlayhead: (_durationSec: number) => {},
};

/** The playhead after a skip to `song`: 0, and the song's own length when it is known. */
function resetPlayheadFor(song: Song | null | undefined): void {
  playerControls.resetPlayhead(song?.duration ?? 0);
}

// When the native player owns playback state (Android, via Media3), it echoes
// playWhenReady back the instant a command lands, so JS must NOT optimistically
// set isPlaying — there would be nothing for a status tick to contradict, and no
// need for the echo guard. iOS still drives expo-audio from JS and keeps both.
// PlayerContext sets this at mount.
let nativeOwnsPlaybackState = false;
export function setNativeOwnsPlaybackState(owns: boolean): void {
  nativeOwnsPlaybackState = owns;
}
export function isNativeOwningPlaybackState(): boolean {
  return nativeOwnsPlaybackState;
}

/**
 * Android with the Kotlin queue engine: the engine decides what plays next and `playlistQueue` is only its
 * mirror. Everywhere else (iPhone, tests) the queue is JavaScript's and the code below the native branches runs.
 */
export function usesNativeQueue(): boolean {
  return nativeOwnsPlaybackState && NativeAudioPlayer.hasQueue();
}

// Single owner for replace() calls. MiniPlayer and NowPlayingScreen both watch
// loadedAudioId and would otherwise both load the same track at once.
let audioLoadInFlight: { songId: string; paused: boolean } | null = null;
// A later transport command supersedes an outstanding link refresh, even on the same song.
let transportVersion = 0;
export const getTransportVersion = (): number => transportVersion;
export function beginAudioLoad(songId: string): boolean {
  if (audioLoadInFlight?.songId === songId) return false;
  audioLoadInFlight = { songId, paused: false };
  return true;
}
export function endAudioLoad(songId: string): void {
  if (audioLoadInFlight?.songId === songId) audioLoadInFlight = null;
}
export function isAudioLoadInFlight(songId: string): boolean {
  return audioLoadInFlight?.songId === songId;
}

// The song restored at launch (last played) loads paused; every other load
// plays. Keyed to that song, so a fresh install's first tap still plays.
let restoredSongId: string | null = null;
/**
 * True once, for the load of the song restored at launch. Any load ends the rule: when another song loaded
 * first (a pick before the restore finished), a later tap on the restored song must play it, not load it paused.
 */
export function takeRestoredLoad(songId: string): boolean {
  const restored = restoredSongId === songId;
  restoredSongId = null;
  return restored;
}

/**
 * Whether the load of `songId` that just finished starts it. The song restored at launch and a song handed over
 * paused wait for a tap; any other load plays. Asked once per load by the screen that held the load guard
 * (MiniPlayer or Now Playing), so both follow the same rule. Opening a screen on a song that is already loaded is
 * not a load and never asks: it must not change play or pause.
 */
export function shouldPlayAfterLoad(songId: string): boolean {
  const restored = takeRestoredLoad(songId);
  return !restored && !audioLoadInFlight?.paused && shouldAutoPlayLoadedSong(songId);
}

// Which way the last song change went, so titles and covers can move with it:
// 1 = forward (next, auto-advance), -1 = back (previous), 0 = a song picked.
let songDirection: -1 | 0 | 1 = 0;
export function lastSongDirection(): -1 | 0 | 1 {
  return songDirection;
}

// A reload that should carry on from where the song stopped (recovery after
// the player gave up, the menu's Refetch) rather than start from zero. The
// loader seeks before it plays, so there is no blip from the top.
let pendingResume: { songId: string; at: number } | null = null;
export function resumeNextLoadAt(songId: string, at: number): void {
  pendingResume = at > 0 ? { songId, at } : null;
}
/** Where the load of `songId` that just finished should start, once. */
export function takeResumePosition(songId: string): number | null {
  if (!pendingResume || pendingResume.songId !== songId) return null;
  const { at } = pendingResume;
  pendingResume = null;
  return at;
}

interface PlayerState {
  playbackSongId: string | null;
  audible: boolean;
  buffering: boolean;
  playbackError: string | null;
  reportPlayback: (audible: boolean, buffering: boolean) => void;
  reportPlaybackError: (reason: string | null) => void;
  currentSongId: string | null;
  currentSong: Song | null;
  loadedAudioId: string | null; // Tracks what is actually loaded in the player
  showTransliteration: boolean;
  hideMiniPlayer: boolean;
  miniPlayerHiddenSources: Set<string>;

  // Playlist queue management
  playlistQueue: Song[] | null;
  currentPlaylistId: string | null;
  currentQueueIndex: number;

  // Playback State (for UI updates)
  isPlaying: boolean;
  setIsPlaying: (playing: boolean) => void;
  requestPlayback: (playing: boolean) => void;


  loadSong: (songId: string) => Promise<void>;
  setInitialSong: (song: Song) => void;
  setLoadedAudioId: (songId: string | null) => void;
  updateCurrentSong: (updates: Partial<Song>) => void;
  toggleShowTransliteration: () => void;
  setMiniPlayerHidden: (hidden: boolean) => void;
  setMiniPlayerHiddenSource: (source: string, hidden: boolean) => void;
  /** Drops hide flags the screen now in front does not own (see `liveMiniPlayerHides`). */
  reconcileMiniPlayerHides: (routeName: string | undefined) => void;
  // Playlist queue actions
  /**
   * `here`: the listener chose this phone ("Play on this phone"), so Connect is not asked where it
   * plays.
   */
  setPlaylistQueue: (playlistId: string, songs: Song[], startIndex: number, autoplay?: boolean, options?: { readonly here?: boolean }) => void;
  updateQueue: (songs: Song[]) => void;
  removeFromQueue: (songId: string) => void;
  nextInPlaylist: (automatic?: boolean) => Promise<void>;
  /** A tap on a row of Up next: `index` counts in the queue as shown (play order). */
  skipToQueueIndex: (index: number) => void;
  previousInPlaylist: () => void;
  /**
   * A native skip button already skipped in the engine (components/NativeSkip): the screen reads where the engine is
   * (it never steps from its own mirror; the engine's own track report may already have moved it). `moved` is false
   * when back past 3 s started the song over instead; both are read from the engine, so neither is needed here.
   */
  adoptNativeSkip: (direction?: 1 | -1, moved?: boolean) => void;
  /** The playing song changed under us (the engine advanced): update the queue cursor without reloading audio. */
  adoptPreparedTrack: (mediaId: string, index?: number) => void;
  /** The Kotlin engine reported its queue (Android): the screen's mirror follows it. */
  adoptNativeQueue: (state: NativeQueueState) => void;
  /** Read the engine's queue now and adopt it (back in the foreground, after a burst of commands). */
  reconcileNativeQueue: () => Promise<void>;
  /** Put the saved queue back at launch, paused where it was. False when there was none. */
  restoreNativeQueue: () => Promise<boolean>;
  clearPlaylistQueue: () => void;

  reset: () => void;
}

/**
 * What changes with the song on screen: the playlist's history, the library's "last played", and the full song
 * (lyrics) from the database. It never touches `loadedAudioId` — `loadSong` does, and a load replaces the
 * engine's queue.
 */
function noteTrackChange(song: Song): void {
  const playlistId = usePlayerStore.getState().currentPlaylistId;
  if (playlistId) useSettingsStore.getState().updatePlaylistHistory(playlistId, song.id);
  useSongsStore.getState().setCurrentSong(song);
  queries.getSongById(song.id).then(full => {
    if (full && usePlayerStore.getState().currentSongId === song.id) usePlayerStore.setState({ currentSong: full });
  }).catch(() => {});
}

/**
 * Android: moves the screen one song along the queue the engine is skipping through (its mirror is the engine's
 * queue in play order), so a skip shows at once; the settled state is read afterwards.
 */
function showSkip(direction: 1 | -1): void {
  const state = usePlayerStore.getState();
  const queue = state.playlistQueue;
  if (!queue || queue.length === 0) return;
  songDirection = direction;
  const index = (state.currentQueueIndex + direction + queue.length) % queue.length;
  const song = queue[index];
  pausedLoadSongId = null;
  resetPlayheadFor(song);
  usePlayerStore.setState({ currentQueueIndex: index, currentSong: song, currentSongId: song.id, loadedAudioId: song.id });
  if (song.id !== state.currentSongId) noteTrackChange(song);
}

/** Which way a change of place in the queue went (wrapping at the ends counts as forward / back). */
function directionOf(from: number, to: number, length: number): -1 | 0 | 1 {
  if (from < 0 || length < 2) return 0;
  const d = to - from;
  if (d === 1 || d === -(length - 1)) return 1;
  if (d === -1 || d === length - 1) return -1;
  return 0;
}

/**
 * The songs on screen for the ids the engine reports. A song already on screen keeps its full object (lyrics),
 * then what was handed to the engine, then the library, then what the engine itself knows (a restored queue).
 * Null when some id has no source: the details have to be asked for.
 */
function resolveMirror(state: NativeQueueState): Song[] | null {
  const shown = new Map<string, Song>();
  for (const song of usePlayerStore.getState().playlistQueue ?? []) shown.set(song.id, song);
  const items = state.items ? new Map(state.items.map(item => [item.id, item])) : null;
  let library: Map<string, Song> | null = null;
  return mirrorOf(state.ids, id => {
    const have = shown.get(id) ?? knownSong(id);
    if (have) return have;
    if (!library) library = new Map(useSongsStore.getState().songs.map(song => [song.id, song]));
    const fromLibrary = library.get(id);
    if (fromLibrary) return fromLibrary;
    const item = items?.get(id);
    return item ? songFromNative(item) : undefined;
  });
}

let hydrating: Promise<void> | null = null;
let hydrateAgain: { withItems: boolean } | null = null;
/**
 * Reads the engine's queue and adopts it. Without `withItems` it is only the ids and the cursor. A request made
 * while a read is in flight is not dropped: that read may have started before the change that prompted it, so
 * one more follows it, and the caller's promise settles after that one.
 *
 * A read that overlapped one of our own commands is not adopted: it may describe the queue from before the command,
 * and adopting it would put the screen back on the song it just left (two quick skips showed the first song again
 * before the second). The read that follows the command's end settles it.
 */
function hydrateFromEngine(withItems: boolean): Promise<void> {
  if (hydrating) {
    hydrateAgain = { withItems: withItems || (hydrateAgain?.withItems ?? false) };
    return hydrating;
  }
  const run = (async () => {
    try {
      const issued = queueCommandsIssued();
      const state = await NativeAudioPlayer.getQueueState(withItems);
      if (queueCommandsIssued() !== issued || isQueueBusy()) {
        // Once idle (now, if the command already ended) this asks again; while one is in flight it waits.
        scheduleReconcile(withItems);
      } else if (state) {
        applyNativeQueue(state);
      }
    } finally {
      hydrating = null;
      const again = hydrateAgain;
      hydrateAgain = null;
      if (again) await hydrateFromEngine(again.withItems);
    }
  })();
  hydrating = run;
  return run;
}

/** Reads the engine's queue once no command is in flight, in case an event was set aside meanwhile. */
function scheduleReconcile(withItems = false): void {
  whenQueueIdle(() => { fire(hydrateFromEngine(withItems)); });
}

/**
 * Settles a skip the screen already showed. When the engine could not apply it (Android reclaimed the service and
 * nothing saved could be restored), the song on screen is loaded with the screen's queue instead of being left
 * under a title with no audio. A newer pick owns its own load.
 */
function settleNativeSkip(skip: Promise<boolean>): void {
  const selection = playlistSelectionVersion;
  const shown = usePlayerStore.getState().currentSongId;
  fire(skip.then(applied => {
    const state = usePlayerStore.getState();
    if (applied || !shown || state.currentSongId !== shown || selection !== playlistSelectionVersion) {
      scheduleReconcile();
      return;
    }
    if (state.loadedAudioId === shown) usePlayerStore.setState({ loadedAudioId: null });
  }));
}

/** Makes the screen's mirror match the engine. Does nothing when it already does (so it can never feed back). */
function applyNativeQueue(state: NativeQueueState): void {
  noteEngineQueue(state);
  // Shuffle and repeat can change from outside (Android Auto, a headset): the toggles follow.
  const modes = usePlaybackModesStore.getState();
  if (modes.shuffle !== state.shuffle || modes.repeatMode !== state.repeat) {
    usePlaybackModesStore.setState({ shuffle: state.shuffle, repeatMode: state.repeat, repeatOne: state.repeat === 'one' });
  }
  if (state.ids.length === 0) {
    if (usePlayerStore.getState().playlistQueue) usePlayerStore.setState({ playlistQueue: null, currentQueueIndex: -1 });
    return;
  }
  const songs = resolveMirror(state);
  if (!songs) {
    // Ids with no song behind them (a queue restored by the service): ask once for the details.
    if (!state.items) fire(hydrateFromEngine(true));
    return;
  }
  const prev = usePlayerStore.getState();
  const current = songs[state.index];
  const sameQueue = !!prev.playlistQueue && sameIds(prev.playlistQueue.map(song => song.id), state.ids);
  const songChanged = !!current && prev.currentSongId !== current.id;
  if (sameQueue && prev.currentQueueIndex === state.index && !songChanged) return;
  const patch: Partial<PlayerState> = { currentQueueIndex: state.index };
  if (!sameQueue) patch.playlistQueue = songs;
  const playlistId = playlistIdOf(state.tag);
  if (playlistId) patch.currentPlaylistId = playlistId;
  if (current && songChanged) {
    songDirection = directionOf(prev.currentQueueIndex, state.index, songs.length);
    patch.currentSong = current;
    patch.currentSongId = current.id;
    // The engine is already playing it: nothing may load it again (a load replaces the queue).
    patch.loadedAudioId = current.id;
  }
  usePlayerStore.setState(patch);
  if (current && songChanged) noteTrackChange(current);
}

/**
 * Hands a new queue to the engine. The shared load guard is held meanwhile: neither the mini player nor Now
 * Playing may load this song by itself (a load replaces the queue with one song). `loadedAudioId` only becomes
 * the song once the engine has really applied the queue.
 */
async function pushQueue(playlistId: string, songs: Song[], startIndex: number, autoplay: boolean): Promise<void> {
  const start = songs[startIndex];
  const claimed = beginAudioLoad(start.id);
  const selection = playlistSelectionVersion;
  const stillSelected = () => selection === playlistSelectionVersion && usePlayerStore.getState().currentSongId === start.id;
  // A pending "start here" (resumeNextLoadAt) for this song: the engine loads the queue itself, so the mini
  // player's load, which applies it everywhere else, never runs for a new queue.
  const resumeAt = takeResumePosition(start.id) ?? 0;
  let applied = false;
  try {
    applied = await nativeQueue.setQueue(songs, startIndex, playlistId, autoplay, resumeAt);
    if (!applied && stillSelected()) {
      // Retry the selected song with the same position and play intent in one native command.
      applied = await nativeQueue.setQueue([start], 0, playlistId, autoplay, resumeAt);
    }
  } finally {
    if (claimed) endAudioLoad(start.id);
  }
  if (!stillSelected()) return;
  if (applied) {
    usePlayerStore.setState({ loadedAudioId: start.id });
  } else {
    NativeAudioPlayer.pause();
    usePlayerStore.getState().reportPlaybackError('error');
  }
}

export const usePlayerStore = create<PlayerState>((set, get) => ({
  playbackSongId: null,
  audible: false,
  buffering: false,
  playbackError: null,
  reportPlayback: (audible, buffering) => {
    const state = get();
    const playbackError = audible || state.playbackSongId !== state.currentSongId ? null : state.playbackError;
    if (state.audible !== audible || state.buffering !== buffering || state.playbackSongId !== state.currentSongId || state.playbackError !== playbackError)
      set({ audible, buffering, playbackSongId: state.currentSongId, playbackError });
  },
  reportPlaybackError: reason => set({ playbackError: reason, playbackSongId: get().currentSongId }),
  currentSongId: null,
  currentSong: null,
  loadedAudioId: null,
  showTransliteration: false,
  hideMiniPlayer: false,
  miniPlayerHiddenSources: new Set(),

  // Playlist queue state
  playlistQueue: null,
  currentPlaylistId: null,
  currentQueueIndex: -1,

  isPlaying: false,

  // setIsPlaying is the raw setter — reserved for PlayerContext syncing native
  // status. UI buttons must use requestPlayback so the intent guard is armed.
  setIsPlaying: (playing: boolean) => set({ isPlaying: playing }),

  requestPlayback: (playing: boolean) => {
    if (ownedRoomRoutingDisabled === 0 && ownedRoomRouter?.playback(playing)) return;
    if (playing && get().playbackError) set({ playbackError: null, buffering: true });
    transportVersion++;
    if (playing) pausedLoadSongId = null;
    if (audioLoadInFlight && audioLoadInFlight.songId === get().currentSongId) audioLoadInFlight.paused = !playing;
    if (nativeOwnsPlaybackState) {
      // Fire and let the player report back. playWhenReady flips synchronously
      // inside ExoPlayer, so the round trip is a couple of frames.
      if (playing) playerControls.play(); else playerControls.pause();
      return;
    }
    setPlaybackIntent(playing);
    if (get().isPlaying !== playing) set({ isPlaying: playing });
    if (playing) playerControls.play(); else playerControls.pause();
  },

  loadSong: async (songId: string) => {
    // 1. Optimistic Update: Get metadata + audioUri from Memory (Instant)
    // Save history if in a playlist
    const state = get();
    if (state.currentPlaylistId && songId) {
        useSettingsStore.getState().updatePlaylistHistory(state.currentPlaylistId, songId);
    }

    const cachedSong = useSongsStore.getState().songs.find(s => s.id === songId);

    if (cachedSong) {
        // Update UI & Audio immediately with cached data
        // Reset loadedAudioId to null to force MiniPlayer to sync new audio
        set({ currentSongId: songId, currentSong: cachedSong, loadedAudioId: null });

        // Update history in songsStore (triggers lastPlayed update)
        useSongsStore.getState().setCurrentSong(cachedSong);
    }

    // 2. Background Fetch: Get full lyrics from DB
    // This can take time, but UI/Audio are already running!
    try {
      const fullSong = await queries.getSongById(songId);
      if (fullSong && get().currentSongId === songId) {
        set({ currentSong: fullSong });
      }
    } catch (err) {
      if (__DEV__) console.warn('[playerStore] getSongById failed:', err);
    }
  },

  adoptPreparedTrack: (mediaId: string, index?: number) => {
    const state = get();
    if (usesNativeQueue()) {
      // A command of ours is still being applied: the engine's events describe a moving target, so the screen
      // waits and reads the settled queue instead.
      if (isQueueBusy()) { scheduleReconcile(); return; }
      const queue = state.playlistQueue;
      if (state.currentSongId === mediaId && (index === undefined || state.currentQueueIndex === index)) return;
      const at = queue && index !== undefined && queue[index]?.id === mediaId ? index : (queue?.findIndex(s => s.id === mediaId) ?? -1);
      if (!queue || at < 0) { scheduleReconcile(); return; }
      const song = queue[at];
      songDirection = directionOf(state.currentQueueIndex, at, queue.length);
      pausedLoadSongId = null;
      set({ currentQueueIndex: at, currentSong: song, currentSongId: song.id, loadedAudioId: song.id });
      noteTrackChange(song);
      return;
    }
    if (state.currentSongId === mediaId) {
      // nextInPlaylist already synced via seekToNextIfReady — still stage the one after.
      prepareNextInQueue();
      return;
    }
    pausedLoadSongId = null;
    const queue = state.playlistQueue;
    if (!queue) return;
    const idx = queue.findIndex(s => s.id === mediaId);
    if (idx < 0) return;
    const song = queue[idx];
    songDirection = 1;
    set({
      currentQueueIndex: idx,
      currentSong: song,
      currentSongId: song.id,
      loadedAudioId: song.id,
      isPlaying: true,
    });
    if (state.currentPlaylistId) {
      useSettingsStore.getState().updatePlaylistHistory(state.currentPlaylistId, song.id);
    }
    useSongsStore.getState().setCurrentSong(song);
    queries.getSongById(song.id).then(full => {
      if (full && get().currentSongId === song.id) set({ currentSong: full });
    }).catch(() => {});
    prepareNextInQueue();
  },

  setInitialSong: (song: Song) => {
      restoredSongId = song.id;
      set({ currentSongId: song.id, currentSong: song });
  },

  setLoadedAudioId: (id) => set({ loadedAudioId: id }),

  // ✅ Allow updating the current song (e.g. lyrics changed) without reloading audio
  updateCurrentSong: (updates: Partial<Song>) => set((state) => ({
    currentSong: state.currentSong ? { ...state.currentSong, ...updates } : null
  })),

  toggleShowTransliteration: () => set((state) => ({ showTransliteration: !state.showTransliteration })),

  setMiniPlayerHidden: (hidden: boolean) => {
      // Legacy support: treats as 'global' or 'manual' override
      get().setMiniPlayerHiddenSource('manual', hidden);
  },

  setMiniPlayerHiddenSource: (source: string, hidden: boolean) => set((state) => {
      const newSources = new Set(state.miniPlayerHiddenSources);
      if (hidden) {
          newSources.add(source);
      } else {
          newSources.delete(source);
      }
      return {
          miniPlayerHiddenSources: newSources,
          hideMiniPlayer: newSources.size > 0
      };
  }),

  reconcileMiniPlayerHides: (routeName) => set((state) => {
      const live = liveMiniPlayerHides(state.miniPlayerHiddenSources, routeName);
      if (live.size === state.miniPlayerHiddenSources.size) return state;
      return { miniPlayerHiddenSources: live, hideMiniPlayer: live.size > 0 };
  }),

  adoptNativeQueue: (state: NativeQueueState) => {
    // Set aside while our own command is being applied; the settled queue is read when the last one is done.
    if (isQueueBusy()) { scheduleReconcile(); return; }
    applyNativeQueue(state);
  },

  reconcileNativeQueue: async () => {
    if (!usesNativeQueue()) return;
    await hydrateFromEngine(false);
    // The engine's "running low" is sent once per queue size, and JavaScript may have been asleep for it:
    // back in the foreground, ask again from what the queue is now.
    const { playlistQueue, currentQueueIndex, currentSongId } = get();
    if (playlistQueue && isRunningLow(playlistQueue.length, currentQueueIndex)) {
      notifyQueueLow({ size: playlistQueue.length, mediaId: currentSongId ?? '', tag: currentQueueTag() });
    }
  },

  restoreNativeQueue: async () => {
    if (!NativeAudioPlayer.hasQueue() || !NativeAudioPlayer.hasSavedQueue()) return false;
    const selection = playlistSelectionVersion;
    const issued = queueCommandsIssued();
    const state = await NativeAudioPlayer.restoreQueue();
    // A user pick during startup wins. Suppress the last-played fallback as well.
    if (selection !== playlistSelectionVersion || issued !== queueCommandsIssued()) return true;
    if (!state || state.ids.length === 0) return false;
    // Adopted before any screen can ask for a load: the engine already holds the song, paused where it was.
    applyNativeQueue(state);
    const current = get().currentSong;
    if (current && current.id === state.ids[state.index]) {
      usePositionStore.getState().updateProgress(state.positionSec, current.duration ?? 0);
    }
    return true;
  },

  // Silent Queue Update (for sorting/reordering)
  updateQueue: (newQueue: Song[]) => {
    set((state) => {
      const currentId = state.currentSongId;
      const newIndex = currentId ? newQueue.findIndex(s => s.id === currentId) : -1;

      return {
          playlistQueue: newQueue,
          currentQueueIndex: newIndex
      };
    });
    // The engine reorders around the playing song without interrupting it.
    if (usesNativeQueue()) {
      rememberSongs(newQueue);
      fire(nativeQueue.replace(newQueue).then(() => scheduleReconcile()));
    }
  },

  // Playlist queue management
  setPlaylistQueue: (playlistId: string, songs: Song[], startIndex: number, autoplay = true, options) => {
    playlistSelectionVersion += 1;
    if (autoplay && !options?.here && playlistId !== 'connect' && playlistId !== 'listen-together') {
      try {
        if (ownedRoomRouter?.select({ playlistId, songs, startIndex })) return;
      } catch { return; }
      try {
        if (playlistSelectionRouter?.({ playlistId, songs, startIndex })) return;
      } catch { /* Keep local playback available if Connect routing cannot build a command. */ }
    }
    songDirection = 0;
    const startSongId = songs[startIndex]?.id;
    pausedLoadSongId = startSongId && !autoplay ? startSongId : null;

    // Android: the engine takes the whole queue and starts the song. (`loadSong` is not used here: it clears
    // `loadedAudioId`, and a load of one song would replace the queue the engine is being given.) It hears about
    // the queue before `set` below: that re-renders every screen watching the player, and the tap's audio should not
    // wait behind it.
    const startSong = songs[startIndex];
    const native = !!startSong?.audioUri && usesNativeQueue();
    if (native) {
      // The engine starts the new queue itself (`setQueue(…, play)`). A play sent first would resume the old song
      // for the moment before the new queue lands (heard as a blip of the last song after a pause); a pause still
      // goes first, so nothing plays on while a paused queue is put in.
      if (!autoplay) get().requestPlayback(false);
      fire(pushQueue(playlistId, songs, startIndex, autoplay));
    }

    set({
      playlistQueue: songs,
      currentPlaylistId: playlistId,
      currentQueueIndex: startIndex,
      currentSong: songs[startIndex],
      currentSongId: startSongId || null,
    });
    prepareNextInQueue();
    if (__DEV__) {
      console.log(`[PLAYER] Set playlist queue: ${playlistId}, ${songs.length} songs, starting at ${startIndex}`);
    }

    if (native) {
      noteTrackChange(startSong);
      return;
    }

    // Fetch full song details (lyrics) for the starting song
    if (startSongId) {
        get().loadSong(startSongId);
        get().requestPlayback(autoplay);
    }
  },



  removeFromQueue: (songId: string) => {
    // ... existing implementation ...
    const state = get();
    if (!state.playlistQueue) return;

    if (usesNativeQueue()) {
      // The engine takes every copy out; if it was the playing song the engine moves on and says so. The
      // screen drops the others at once.
      if (state.currentSongId !== songId) {
        const kept = state.playlistQueue.filter(s => s.id !== songId);
        const at = state.currentSongId ? kept.findIndex(s => s.id === state.currentSongId) : -1;
        set({ playlistQueue: kept.length > 0 ? kept : null, currentQueueIndex: at >= 0 ? at : state.currentQueueIndex });
      }
      fire(nativeQueue.remove(songId).then(() => scheduleReconcile()));
      return;
    }

    const newQueue = state.playlistQueue.filter(s => s.id !== songId);
    const currentIndex = state.currentQueueIndex;

    // Removing the current item advances to the following row (or the last remaining row) like Media3.
    if (state.currentSong?.id === songId) {
      const removedIndex = state.playlistQueue.findIndex(s => s.id === songId);
      const nextIndex = newQueue.length > 0 ? Math.min(removedIndex, newQueue.length - 1) : -1;
      const nextSong = nextIndex >= 0 ? newQueue[nextIndex] : null;
      pausedLoadSongId = null;
      resetPlayheadFor(nextSong);
      set({
        playlistQueue: newQueue.length > 0 ? newQueue : null,
        currentSong: nextSong,
        currentSongId: nextSong?.id ?? null,
        currentQueueIndex: nextIndex,
        loadedAudioId: null,
        isPlaying: !!nextSong,
      });
      if (nextSong) {
        void get().loadSong(nextSong.id);
        setPlaybackIntent(true);
      } else {
        get().requestPlayback(false);
      }
      return;
    }

    // Adjust index if song before current was removed
    const removedIndex = state.playlistQueue.findIndex(s => s.id === songId);
    const newIndex = removedIndex < currentIndex ? currentIndex - 1 : currentIndex;

    set({
      playlistQueue: newQueue.length > 0 ? newQueue : null,
      currentQueueIndex: newIndex,
      currentPlaylistId: newQueue.length > 0 ? state.currentPlaylistId : null
    });

    if (__DEV__) {
      console.log(`[PLAYER] Removed ${songId} from queue, ${newQueue.length} songs remaining`);
    }
  },

  skipToQueueIndex: (index: number) => {
    const state = get();
    const queue = state.playlistQueue;
    if (!queue || index < 0 || index >= queue.length || index === state.currentQueueIndex) return;
    if (ownedRoomRoutingDisabled === 0 && ownedRoomRouter?.select({ playlistId: state.currentPlaylistId ?? 'queue', songs: queue, startIndex: index })) return;
    if (!usesNativeQueue()) {
      state.setPlaylistQueue(state.currentPlaylistId ?? 'queue', queue, index);
      return;
    }
    // The engine moves to that place in its queue first; the screen moves at once after.
    const skip = nativeQueue.skipTo(index);
    const song = queue[index];
    songDirection = directionOf(state.currentQueueIndex, index, queue.length);
    pausedLoadSongId = null;
    resetPlayheadFor(song);
    set({ currentQueueIndex: index, currentSong: song, currentSongId: song.id, loadedAudioId: song.id });
    noteTrackChange(song);
    settleNativeSkip(skip);
  },

  nextInPlaylist: async (automatic = false) => {
    if (ownedRoomRoutingDisabled === 0 && ownedRoomRouter?.next(automatic)) return;
    const state = get();

    // Android: the engine owns what plays next. The engine is told first, then the screen moves (it knows the
    // order: its mirror is the engine's queue in play order), and the settled state is read afterwards.
    if (usesNativeQueue()) {
      const skip = nativeQueue.next();
      showSkip(1);
      settleNativeSkip(skip);
      return;
    }

    // Safety net: queue was never set (e.g. song launched via fallback path or Recently Played)
    // Rebuild from memory so auto-next still works. Read at call time: songsStore
    // must not import this module back at init (see songsStore.ts).
    if (!state.playlistQueue || state.playlistQueue.length === 0) {
      if (state.currentPlaylistId === 'library' && state.currentSongId) {
        const allSongs: Song[] = useSongsStore.getState().songs;
        if (allSongs.length > 0) {
          const idx = allSongs.findIndex((s: Song) => s.id === state.currentSongId);
          set({ playlistQueue: allSongs, currentQueueIndex: idx !== -1 ? idx : 0 });
        } else {
          return;
        }
      } else {
        return;
      }
    }

    const freshState = get();
    if (!freshState.playlistQueue) return;
    if (automatic && usePlaybackModesStore.getState().repeatMode === 'off' && freshState.currentQueueIndex >= freshState.playlistQueue.length - 1) {
      const firstSong = freshState.playlistQueue[0];
      if (firstSong) {
        pausedLoadSongId = firstSong.id;
        resetPlayheadFor(firstSong);
        set({ currentQueueIndex: 0, currentSong: firstSong, currentSongId: firstSong.id, loadedAudioId: null, isPlaying: false });
      }
      freshState.requestPlayback(false);
      return;
    }
    songDirection = 1;
    const nextIndex = (freshState.currentQueueIndex + 1) % freshState.playlistQueue.length;
    const nextSong = freshState.playlistQueue[nextIndex];
    pausedLoadSongId = null;
    resetPlayheadFor(nextSong);

    // The screen answers first, in this same tick, so a skip shows at once and two quick taps do not both
    // read the same index. (JavaScript-owned queue: iPhone and tests. On Android the engine owns it, above.)
    set({
      currentQueueIndex: nextIndex,
      currentSong: nextSong,
      currentSongId: nextSong.id,
      loadedAudioId: null,
      isPlaying: true,
    });

    await get().loadSong(nextSong.id);
    if (get().currentSongId !== nextSong.id) return;
    setPlaybackIntent(true);
    if (__DEV__) {
      console.log(`[PLAYER] Next in playlist: ${nextSong.title}`);
    }
  },

  previousInPlaylist: () => {
    if (ownedRoomRoutingDisabled === 0 && ownedRoomRouter?.previous()) return;
    const state = get();

    // Android: Echo's rule, applied by the engine - past 3 s (or with nothing before it) the song starts over,
    // otherwise it goes back one. The screen predicts the same rule so it only moves when the song does.
    if (usesNativeQueue()) {
      const queue = state.playlistQueue;
      const repeat = usePlaybackModesStore.getState().repeatMode;
      const restart = !queue || queue.length === 0 || previousWillRestart(playerControls.getPosition(), state.currentQueueIndex, repeat);
      const skip = nativeQueue.previous();
      if (!restart) showSkip(-1);
      // The engine restarted this song: keep its length, put the playhead back to 0.
      else playerControls.resetPlayhead(state.currentSong?.duration ?? 0);
      settleNativeSkip(skip);
      return;
    }


    if (!state.playlistQueue || state.playlistQueue.length === 0) return;

    const repeat = usePlaybackModesStore.getState().repeatMode;
    if (previousWillRestart(playerControls.getPosition(), state.currentQueueIndex, repeat)) {
      resetPlayheadFor(state.currentSong);
      // Seek pauses (expo-audio): play only once the seek has landed, or the restart finishes paused with the
      // button saying playing (playback invariant 3).
      const resume = () => get().requestPlayback(true);
      playerControls.seekTo(0).then(resume, resume);
      return;
    }

    songDirection = -1;
    const prevIndex = state.currentQueueIndex > 0 ? state.currentQueueIndex - 1 : state.playlistQueue.length - 1;
    const prevSong = state.playlistQueue[prevIndex];
    pausedLoadSongId = null;
    resetPlayheadFor(prevSong);

    set({
      currentQueueIndex: prevIndex,
      currentSong: prevSong,
      currentSongId: prevSong.id,
      loadedAudioId: null,
      isPlaying: true // FORCE PLAY
    });

    // Trigger audio load
    get().loadSong(prevSong.id);
    setPlaybackIntent(true);
    if (__DEV__) {
      console.log(`[PLAYER] Previous in playlist: ${prevSong.title}`);
    }
  },

  adoptNativeSkip: () => {
    if (!usesNativeQueue()) return;
    // The engine has already skipped. It reports the new song itself (`onTrackAdvanced`), and that report normally
    // reaches us before this event, so the screen is already there: stepping once more from the mirror here moved it
    // a second song on (wrong title, cover and "last played" until the settled read put it back). Read where the
    // engine is instead; that is the same answer whichever of the two arrived first. The playhead goes back to 0
    // for the song now shown (also when back started the same song over).
    whenQueueIdle(() => {
      fire(hydrateFromEngine(false).then(() => resetPlayheadFor(get().currentSong)));
    });
  },

  clearPlaylistQueue: () => {
    // The engine keeps the song that is playing and drops the rest.
    if (usesNativeQueue()) fire(nativeQueue.replace([]).then(() => scheduleReconcile()));
    set({
      playlistQueue: null,
      currentPlaylistId: null,
      currentQueueIndex: -1
    });
    if (__DEV__) {
      console.log('[PLAYER] Cleared playlist queue');
    }
  },

  reset: () => {
    transportVersion++;
    pendingResume = null;
    restoredSongId = null;
    pausedLoadSongId = null;
    // The song is gone (deleted, signed out): nothing may be left queued in the engine either.
    if (usesNativeQueue()) {
      fire(nativeQueue.clear());
      forgetEngineQueue();
    }
    set({
      currentSongId: null,
      currentSong: null,
      loadedAudioId: null,
      playlistQueue: null,
      currentPlaylistId: null,
      currentQueueIndex: -1,
    });
  },
}));
