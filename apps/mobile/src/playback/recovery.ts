/**
 * Getting a song going again after the native player gave up on it.
 *
 * Media3 reports why it stopped (`MainPlayer.onPlaybackError`), and `play()`
 * returns false when there is no player at all (the playback service was torn
 * down). Either way the transport already shows "paused" — this picks the song
 * back up where it stopped instead of making the listener skip away and back
 * (which also started it from zero):
 *
 *   expired   the CDN refused the link. Streamed links are signed and expire,
 *             so a stream song gets a fresh link first, then resumes.
 *   stall /   bytes stopped coming, or network retries ran out. One automatic
 *   network   retry with a fresh link (streams) — then it waits for a tap.
 *   error     a decoder or unknown failure: no automatic retry.
 *   released  the service is gone: nothing to resume until the listener taps
 *             play, which reloads the song at the same spot.
 */
import { getPlaylistSelectionVersion, getTransportVersion, usePlayerStore } from '../store/playerStore';
import { usePlaybackModesStore } from '../store/playbackModesStore';
import { loadForNowPlaying } from './nowPlayingLoad';
import { nativeQueue } from './nativeQueue';
import { positionSV } from './positionBus';
import { Song, UnifiedSong } from '../types/song';
import { isStreamSongId, parseStreamId, streamUrlOf } from '../services/stream/streamSong';

export type PlaybackLoss = 'expired' | 'network' | 'stall' | 'error' | 'released' | 'tapped';

export interface RecoveryPlan {
  /** Fetch a new link for a streamed song before reloading. */
  refreshLink: boolean;
  /** Reload and keep playing now, without waiting for a tap. */
  resume: boolean;
}

/** Automatic resumes allowed per song inside `AUTO_WINDOW_MS`, so a dead song can't loop. */
export const MAX_AUTO_RESUMES = 2;
export const AUTO_WINDOW_MS = 60_000;

/**
 * What to do about a loss. `tapped` is the listener pressing play on a player
 * that no longer exists. `autoResumesLeft` counts down per song.
 */
export const planRecovery = (reason: PlaybackLoss, isStream: boolean, autoResumesLeft: number): RecoveryPlan => {
  switch (reason) {
    case 'tapped':
      return { refreshLink: false, resume: true };
    case 'expired':
    case 'stall':
    case 'network':
      return { refreshLink: isStream, resume: autoResumesLeft > 0 };
    case 'error':
    case 'released':
    default:
      return { refreshLink: false, resume: false };
  }
};

const norm = (s: string | undefined) => (s ?? '').trim().toLowerCase().replace(/\s+/g, ' ');

/**
 * The same song in fresh search results: exact provider id first, then the
 * same title by the same lead artist. Null when nothing is clearly the same song.
 */
export const pickSameSong = (song: Pick<Song, 'id' | 'title' | 'artist'>, results: UnifiedSong[]): UnifiedSong | null => {
  const parsed = parseStreamId(song.id);
  if (parsed) {
    const exact = results.find(r => r.id === parsed.providerId && r.source.toLowerCase() === parsed.source && streamUrlOf(r));
    if (exact) return exact;
  }
  const title = norm(song.title);
  const lead = norm((song.artist ?? '').split(/,|&/)[0]);
  if (!lead || !title) return null;
  return results.find(r => streamUrlOf(r) && norm(r.title) === title && norm(r.artist?.split(/,|&/)[0]) === lead) ?? null;
};

const freshLink = async (song: Song): Promise<string> => {
  const { searchMusic } = await import('../services/MultiSourceSearchService');
  const results = await searchMusic([song.title, song.artist].filter(Boolean).join(' ')).catch(() => []);
  const match = pickSameSong(song, results);
  return match ? streamUrlOf(match) : '';
};

// Only the current attempt owns the right to replace audio. A slow lookup for A cannot block B.
let active: { songId: string; selection: number; transport: number } | null = null;
const autoResumes = new Map<string, number[]>();

const autoResumesLeft = (songId: string, now: number): number => {
  for (const [id, times] of autoResumes) {
    if (!times.length || now - times[times.length - 1] >= AUTO_WINDOW_MS) autoResumes.delete(id);
  }
  const recent = (autoResumes.get(songId) ?? []).filter(t => now - t < AUTO_WINDOW_MS);
  autoResumes.set(songId, recent);
  return MAX_AUTO_RESUMES - recent.length;
};

/** Use the same guarded, seek-before-play load as the two screens, even while both are asleep. */
export const recoverPlayback = async (reason: PlaybackLoss, position?: number): Promise<boolean> => {
  const song = usePlayerStore.getState().currentSong;
  if (!song || reason === 'released' || reason === 'error') {
    active = null;
    return false;
  }
  const selection = getPlaylistSelectionVersion();
  const transport = getTransportVersion();
  if (active?.songId === song.id && active.selection === selection && active.transport === transport) return false;
  const now = Date.now();
  const plan = planRecovery(reason, isStreamSongId(song.id), autoResumesLeft(song.id, now));
  if (!plan.resume) return false;
  if (reason !== 'tapped') autoResumes.get(song.id)?.push(now);

  const attempt = { songId: song.id, selection, transport };
  active = attempt;
  const at = Math.max(0, position ?? positionSV.value);
  try {
    const uri = plan.refreshLink ? await freshLink(song) : '';
    const state = usePlayerStore.getState();
    if (active !== attempt || state.currentSong?.id !== song.id || selection !== getPlaylistSelectionVersion()
      || transport !== getTransportVersion() || state.audible) return false;
    const current = uri ? { ...state.currentSong, audioUri: uri } : state.currentSong;
    if (!current.audioUri) return false;
    const result = await loadForNowPlaying({
      songId: song.id, currentSong: current, loadedAudioId: null, resumeAt: at,
      player: { replace: source => nativeQueue.load(current, source, state.playlistQueue, state.currentPlaylistId) },
      fetchSong: async () => null,
    });
    if (result.kind !== 'ready' || active !== attempt || usePlayerStore.getState().currentSongId !== song.id) return false;
    if (uri) usePlayerStore.setState(latest => ({
      currentSong: latest.currentSong ? { ...latest.currentSong, audioUri: uri } : null,
      playlistQueue: latest.playlistQueue?.map(item => item.id === song.id ? { ...item, audioUri: uri } : item) ?? null,
    }));
    // A recreated player starts with default modes.
    if (reason === 'tapped') {
      const modes = usePlaybackModesStore.getState();
      if (modes.repeatMode !== 'all') modes.setRepeatMode(modes.repeatMode);
      if (modes.shuffle) modes.setShuffle(true);
      if (modes.tempo !== 1 || modes.pitch !== 1) modes.setTempoPitch(modes.tempo, modes.pitch);
    }
    return true;
  } finally {
    if (active === attempt) active = null;
  }
};

/** Test hook. */
export const __resetRecovery = (): void => {
  active = null;
  autoResumes.clear();
};
