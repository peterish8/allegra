import { useAudioPlayer, useAudioPlayerStatus } from 'expo-audio';
import React, { createContext, useContext, useEffect, useRef } from 'react';
import { AppState, Platform } from 'react-native';
import { useShallow } from 'zustand/react/shallow';
import { publishLockScreenMetadata } from '../playback/lockScreenMetadata';
import { forgetEngineQueue, nativeQueue, notifyQueueLow } from '../playback/nativeQueue';
import { isStalePlayingEcho } from '../playback/playbackIntent';
import { acceptPositionReport } from '../playback/playheadReset';
import { playheadIsMoving } from '../playback/playbackStatus';
import { extrapolatePosition } from '../playback/positionPrediction';
import { durationSV, isSeeking, positionSV } from '../playback/positionBus';
import { PlaybackLoss, recoverPlayback } from '../playback/recovery';
import { playUnloadedSong } from '../playback/nowPlayingLoad';
import { NativeAudioPlayer } from '../services/NativeAudioPlayer';
import { androidPerformance } from '../services/performanceTrace';
import { usePlaybackModesStore } from '../store/playbackModesStore';
import { playerControls, setNativeOwnsPlaybackState, usePlayerStore } from '../store/playerStore';
import { usePositionStore } from '../store/positionStore';
import type { Song } from '../types/song';
import { shouldAdoptNativePlayingState, shouldPreservePlayingStateDuringSeek } from './playerStatusGuard';

const PlayerContext = createContext<any>(null);

// When a skip last put the playhead back to 0 (see playerControls.resetPlayhead). A report from the old song that
// lands just after is dropped (acceptPositionReport), so the scrubber and lyrics never jump back to it.
let playheadResetAt: number | null = null;
let lastPositionReportAt: number | null = null;

function resetPlayhead(durationSec: number): void {
  if (!isSeeking.value) positionSV.value = 0;
  durationSV.value = durationSec > 0 ? durationSec : 0;
  playheadResetAt = Date.now();
  lastPositionReportAt = playheadResetAt;
}

/** Whether a position report from the player may be written to the playhead now. */
function takesPositionReport(position: number): boolean {
  return acceptPositionReport(position, playheadResetAt, Date.now());
}

// Shared by both providers: reset the "already advanced past the end" latch
// whenever the active track changes.
function useEndOfTrackLatch() {
  const endHandledForSongIdRef = useRef<string | null>(null);
  const currentSongId = usePlayerStore(state => state.currentSongId);

  useEffect(() => {
    if (currentSongId && endHandledForSongIdRef.current !== currentSongId) {
      endHandledForSongIdRef.current = null;
    }
  }, [currentSongId]);

  return endHandledForSongIdRef;
}

// ─── Android ──────────────────────────────────────────────────────────────────
// Media3 owns playback. Nothing here touches expo-audio, so its native module
// is never constructed on Android — no second audio stack, no competing
// MediaSessionService, no wasted init at startup.

const AndroidPlayerProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const lastZustandUpdateRef = useRef(0);
  // Only what the notification shows: a new song object with the same title and cover (the lyrics landing, a like)
  // used to rewrite the playing item's metadata in the engine each time.
  const lockScreenSong = usePlayerStore(useShallow(state => state.currentSong
    ? { title: state.currentSong.title, artist: state.currentSong.artist, album: state.currentSong.album, coverImageUri: state.currentSong.coverImageUri }
    : null));

  const player = useRef({
    // No player means the playback service was torn down: reload the song
    // where it stopped instead of doing nothing.
    play: () => {
      // A song on screen that the player never loaded (its load failed) is loaded, not started over old audio.
      if (playUnloadedSong(player)) return;
      if (!NativeAudioPlayer.play()) recoverPlayback('tapped').catch(() => {});
    },
    pause: () => NativeAudioPlayer.pause(),
    seekTo: (time: number) => NativeAudioPlayer.seekTo(time),
    // Makes `song` (the one the caller is loading; the store's current song if none is given) the playing item at
    // `source`. The queue it sits in is kept: a load never replaces the engine's playlist with one song.
    replace: (source: any, song?: Song) => {
      const uri = typeof source === 'string' ? source : source?.uri;
      if (!uri) return;
      const store = usePlayerStore.getState();

      const target = song ?? store.currentSong;
      if (!target) return;
      return nativeQueue.load(target, uri, store.playlistQueue, store.currentPlaylistId);
    },
  }).current;

  useEffect(() => {
    // Straight to the native player: a timer hop waited for the next frame callback, and stalled with the app in the
    // background.
    playerControls.play = () => player.play();
    playerControls.pause = () => player.pause();
    playerControls.seekTo = pos => {
      player.seekTo(pos);
      return Promise.resolve();
    };
    playerControls.setVolume = volume => NativeAudioPlayer.setVolume(volume);
    playerControls.getVolume = () => NativeAudioPlayer.getVolume() ?? 1;
    // Counts on from the last report only while audio is coming out. isPlaying (playWhenReady) is already true while
    // the next song loads, and counting through a 4 s buffer made "previous" think it was past 3 s: the screen stayed
    // on the song while the engine, at 0:00, went back one.
    playerControls.getPosition = () => extrapolatePosition(
      positionSV.value,
      lastPositionReportAt ?? Date.now(),
      Date.now(),
      playheadIsMoving(usePlayerStore.getState()),
      durationSV.value,
    );
    playerControls.resetPlayhead = resetPlayhead;
  }, [player]);

  // Media3 is the source of truth here — see requestPlayback.
  useEffect(() => {
    setNativeOwnsPlaybackState(true);
    return () => setNativeOwnsPlaybackState(false);
  }, []);

  useEffect(() => {
    if (lockScreenSong) return publishLockScreenMetadata(lockScreenSong);
    const pending = setTimeout(() => {
      if (!usePlayerStore.getState().currentSongId) player.pause();
    }, 0);
    return () => clearTimeout(pending);
  }, [lockScreenSong, player]);

  useEffect(() => {
    // A paused restore can finish before React subscribes. Seed the first frame and
    // Previous from the saved cursor, then ask Media3 for its authoritative status.
    const saved = usePositionStore.getState();
    positionSV.value = saved.position;
    durationSV.value = saved.duration;
    const statusSub = NativeAudioPlayer.addListener('onPlaybackStatus', (event: any) => {
      const { position, duration, isPlaying, playWhenReady, suppressed } = event;
      const store = usePlayerStore.getState();
      store.reportPlayback(isPlaying === true, event.isBuffering === true);

      if (androidPerformance.trace.enabled) {
        androidPerformance.observeNativePlayback(
          { position, isPlaying, playWhenReady, isBuffering: event.isBuffering, suppressed },
          store.currentSongId,
        );
      }

      // A report from the song before a skip is dropped whole (its length is the old song's too).
      if (takesPositionReport(position)) {
        lastPositionReportAt = Date.now();
        if (!isSeeking.value) {
          positionSV.value = position;
        }
        // A last report from a player that is already gone (the service released) carries no length: keep the
        // song's, so the scrubber holds its place instead of collapsing to 0:00.
        if (duration > 0) durationSV.value = duration;
      }

      // Scrubber/lyrics read positionSV. Zustand only needs ~1 Hz for modals / bridge.
      const now = Date.now();
      if (now - lastZustandUpdateRef.current >= 1000) {
        lastZustandUpdateRef.current = now;
        const posStore = usePositionStore.getState();
        const knownDuration = duration > 0 ? duration : posStore.duration;
        if (posStore.position !== position || posStore.duration !== knownDuration) {
          posStore.updateProgress(position, knownDuration);
        }
      }

      // The end of a song is the engine's: it advances (or starts the queue over, or rests) by itself, so
      // nothing here decides what plays next.

      // Adopted verbatim — no guard. playWhenReady is the user-facing transport
      // state (flips the instant a command lands); isPlaying stays false while
      // buffering. The fallback keeps this working against an older native build.
      // Suppressed = another app holds audio focus: nothing is coming out, so
      // show play, and a tap re-requests focus (MainPlayer.play).
      const transportPlaying = (typeof playWhenReady === 'boolean' ? playWhenReady : isPlaying) && suppressed !== true;
      if (store.isPlaying !== transportPlaying) {
        store.setIsPlaying(transportPlaying);
      }
    });

    // Media3 auto-advanced into a prepared next item — sync the store without re-load.
    const advancedSub = NativeAudioPlayer.addListener('onTrackAdvanced', (event: { mediaId?: string; index?: number }) => {
      const mediaId = event?.mediaId;
      if (!mediaId) return;
      usePlayerStore.getState().adoptPreparedTrack(mediaId, event.index);
    });

    // The engine owns the queue: the screen's copy follows what it reports, and tops the radio up on request.
    const queueSub = NativeAudioPlayer.addListener('onQueueChanged', (event: any) => {
      if (event && Array.isArray(event.ids)) usePlayerStore.getState().adoptNativeQueue(event);
    });
    const lowSub = NativeAudioPlayer.addListener('onQueueLow', (event: { size?: number; mediaId?: string; tag?: string | null }) => {
      notifyQueueLow({ size: event?.size ?? 0, mediaId: event?.mediaId ?? '', tag: event?.tag ?? null });
    });

    // Media3 stopped for good (link refused, stream stalled, service gone).
    // The status already says paused; pick the song up where it stopped.
    const errorSub = NativeAudioPlayer.addListener('onPlaybackError', (event: { reason?: PlaybackLoss; position?: number; mediaId?: string }) => {
      if (!event?.reason || (event.mediaId && event.mediaId !== usePlayerStore.getState().currentSongId)) return;
      // `released` is Android closing an idle service after the app left the screen, not a failure: the song and its
      // place are kept, the button stays Play, and a tap reloads it there (`recoverPlayback('tapped')`). Reporting it
      // as an error turned Play into the retry icon on every return to the app.
      if (event.reason !== 'released') usePlayerStore.getState().reportPlaybackError(event.reason);
      if (androidPerformance.trace.enabled) {
        androidPerformance.playbackFailed(usePlayerStore.getState().currentSongId);
      }
      // The service is gone and its queue with it: the next load hands the engine the screen's queue again.
      if (event.reason === 'released') forgetEngineQueue();
      recoverPlayback(event.reason, event.position).catch(() => {});
    });

    const remoteSub = NativeAudioPlayer.addListener('onRemoteCommand', ({ command }: { command: string }) => {
      const store = usePlayerStore.getState();
      if (command === 'next') void store.nextInPlaylist();
      if (command === 'previous') store.previousInPlaylist();
    });
    NativeAudioPlayer.refreshStatus();

    // Back from another app: get the real state at once instead of trusting
    // whatever the UI last showed.
    const appStateSub = AppState.addEventListener('change', state => {
      if (state === 'active') {
        NativeAudioPlayer.refreshStatus();
        // Songs may have changed while the screen was off (the engine plays on by itself): read where it is.
        usePlayerStore.getState().reconcileNativeQueue().catch(() => {});
      }
    });

    return () => {
      statusSub.remove();
      advancedSub.remove();
      queueSub.remove();
      lowSub.remove();
      errorSub.remove();
      remoteSub.remove();
      appStateSub.remove();
    };
  }, []);

  return <PlayerContext.Provider value={player}>{children}</PlayerContext.Provider>;
};

// ─── iOS ──────────────────────────────────────────────────────────────────────
// Still JS-driven via expo-audio, so it keeps the optimistic update in
// requestPlayback plus both status guards.

const IosPlayerProvider: React.FC<{ children: React.ReactNode }> = ({ children }) => {
  const lastSeekAtRef = useRef(0);
  const lastZustandUpdateRef = useRef(0);
  const endHandledForSongIdRef = useEndOfTrackLatch();
  const currentSong = usePlayerStore(state => state.currentSong);

  const player = useAudioPlayer();
  const status = useAudioPlayerStatus(player);

  // Player menu → Repeat. Android loops natively (Media3); here expo-audio does.
  const repeatOne = usePlaybackModesStore(s => s.repeatOne);
  useEffect(() => {
    if (player) player.loop = repeatOne;
  }, [player, repeatOne]);

  useEffect(() => {
    if (!player) return;
    playerControls.play = () => setTimeout(() => player.play(), 0);
    playerControls.pause = () => setTimeout(() => player.pause(), 0);
    playerControls.seekTo = pos => new Promise((resolve, reject) => {
      lastSeekAtRef.current = Date.now();
      setTimeout(() => { Promise.resolve(player.seekTo(pos)).then(resolve, reject); }, 0);
    });
    playerControls.setVolume = volume => { player.volume = Math.max(0, Math.min(1, volume)); };
    playerControls.getVolume = () => player.volume;
    playerControls.getPosition = () => positionSV.value;
    playerControls.resetPlayhead = resetPlayhead;
  }, [player]);

  useEffect(() => {
    if (!player) return;
    if (currentSong) {
      player.setActiveForLockScreen(
        true,
        {
          title: currentSong.title,
          artist: currentSong.artist || 'Unknown Artist',
          artworkUrl: currentSong.coverImageUri,
          albumTitle: currentSong.album || '',
        },
        { showSeekBackward: true, showSeekForward: true }
      );
    } else {
      setTimeout(() => player.pause(), 0);
    }
  }, [player, currentSong]);

  useEffect(() => {
    if (!player) return;
    const subscription = (player as any).addListener('remoteCommand', (event: { command: string }) => {
      if (__DEV__) console.log('[PlayerContext] Remote command received:', event.command);
      const store = usePlayerStore.getState();
      if (event.command === 'next') {
        store.nextInPlaylist().catch(() => {});
      } else if (event.command === 'previous') {
        store.previousInPlaylist();
      }
    });
    return () => subscription.remove();
  }, [player]);

  useEffect(() => {
    if (!status) return;

    const { currentTime, duration, playing, playbackState, isBuffering, isLoaded, didJustFinish } = status;
    const store = usePlayerStore.getState();
    store.reportPlayback(playing, isBuffering || !isLoaded);

    // The status of the song before a skip (expo-audio has not replaced it yet) is dropped whole: its position
    // and its length. The rest of the tick still runs, so a late `didJustFinish` is not lost.
    if (takesPositionReport(currentTime)) {
      if (!isSeeking.value) {
        positionSV.value = currentTime;
      }
      durationSV.value = duration;

      const now = Date.now();
      if (now - lastZustandUpdateRef.current >= 1000) {
        lastZustandUpdateRef.current = now;
        const posStore = usePositionStore.getState();
        if (posStore.position !== currentTime || posStore.duration !== duration) {
          posStore.updateProgress(currentTime, duration);
        }
      }
    }

    const justSought = Date.now() - lastSeekAtRef.current < 1500;
    const activeSongId = store.currentSongId;
    const isNearEndFallback =
      !didJustFinish &&
      store.isPlaying &&
      isLoaded &&
      !isBuffering &&
      !playing &&
      durationSV.value > 0 &&
      positionSV.value >= Math.max(0, durationSV.value - 0.35);
    const shouldAdvance =
      !usePlaybackModesStore.getState().repeatOne &&
      !justSought &&
      (didJustFinish || isNearEndFallback) &&
      !!activeSongId &&
      endHandledForSongIdRef.current !== activeSongId;

    if (shouldAdvance) {
      endHandledForSongIdRef.current = activeSongId;
      if (store.currentPlaylistId !== 'luv-link') store.setIsPlaying(true);
      store.nextInPlaylist(true).catch(() => {});
      return;
    }

    if (
      shouldAdoptNativePlayingState({
        storePlaying: store.isPlaying,
        nativePlaying: playing,
        preserveDuringSeek: shouldPreservePlayingStateDuringSeek({
          playing,
          playbackState,
          isBuffering,
          isLoaded,
        }),
        isStaleEcho: isStalePlayingEcho(playing),
      })
    ) {
      store.setIsPlaying(playing);
    }
  }, [status, endHandledForSongIdRef]);

  return <PlayerContext.Provider value={player}>{children}</PlayerContext.Provider>;
};

// Chosen at module scope: the unused provider is never rendered, so its hooks —
// and the native modules behind them — are never touched on the other platform.
export const PlayerProvider: React.FC<{ children: React.ReactNode }> =
  Platform.OS === 'android' ? AndroidPlayerProvider : IosPlayerProvider;

export const usePlayer = () => useContext(PlayerContext);
