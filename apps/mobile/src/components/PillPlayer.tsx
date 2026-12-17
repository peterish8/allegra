import { seekTargetForGesture } from '../playback/seekTarget';
import { NativePlaybackControl as PlaybackButton } from './NativePlaybackControl';
/**
 * V6 mini player. 1.74.0 (owner's Spotify reference): a floating card in from both edges, resting a small gap above
 * the navigation, with the cover, the title over the artist, the saved mark and play, and a thin seek line along its
 * bottom edge that can be tapped or dragged (MiniScrubber). Its background is the mini-player appearance setting
 * (MiniPlayerBackground: the existing animated glow, or one solid cover colour).
 * Sideways on the cover and title skips (left: next, right: previous) through the owner's onNext/onPrevious, so
 * local playback, Connect and LuvLink keep deciding what a skip means. Up opens the player; a tap opens it too.
 */
import React, { useEffect, useRef, useState } from 'react';
import { AccessibilityInfo, Dimensions, I18nManager, StyleSheet, View, useWindowDimensions } from 'react-native';
import { Gesture, GestureDetector } from 'react-native-gesture-handler';
import Animated, { runOnJS, useAnimatedReaction, useAnimatedStyle, useReducedMotion, useSharedValue, withTiming } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { useKeyboardVisible } from '../hooks/useKeyboardVisible';
import { usePlaybackStatus } from '../hooks/usePlaybackStatus';
import { playerDrag, playerSheetProgress, createSheetProgress } from '../navigation/sheetProgress';
import { miniContentOpacity, miniRideY } from '../navigation/playerTransition';
import { MINI_COVER_SIZE, MINI_NAV_GAP, SEEK_BAND_HEIGHT, miniCardHeight, miniRowHeight, miniSheetRestY, shellNavHeight } from '../navigation/v6Shell';
import { MINI_CONTENT_PADDING, MINI_SHELL_SIDE_INSET, miniShellOutline } from '../navigation/miniShell';
import { miniPlayerLabel } from '../playback/miniPlayerLabel';
import { miniSwipe, swipeFollow } from '../playback/miniSwipe';
import { durationSV, positionSV } from '../playback/positionBus';
import { usePlayerStore } from '../store/playerStore';
import { usePositionStore } from '../store/positionStore';
import { Control, Motion, Radius, Signal, Space, Surface, MorphIcon, centredGlyph, Tactile, Text, Typography } from '../ui';
import Marquee from './allegra/Marquee';
import Artwork from './allegra/Artwork';
import { MiniPlayerBackground } from './MiniPlayerBackground';
import { MiniScrubBand, MiniScrubLine, useMiniScrub } from './MiniScrubber';
import { useShellMenuStore } from '../store/shellMenuStore';
import { canScrub, scrubSeconds, spokenPosition } from '../playback/miniScrub';

interface Props {
  title: string; artist?: string; coverImageUri?: string; playing: boolean; bottom: number; sheetUp?: boolean;
  onOpen: (velocity?: number) => void;
  /** Open the sheet under a finger that is still dragging (the sheet follows it both ways). */
  onOpenTracking?: () => void;
  onTogglePlay: () => void; onNext: () => void; onPrevious: () => void;
  onSeek?: (time: number) => Promise<void>;
  onRetry?: () => void;
  remote?: boolean;
  /** Song actions, saved mark, then play. Each shows only when its owner passes it. */
  onMore?: () => void;
  /** In Liked songs or any playlist: the mark shows a tick. */
  saved?: boolean;
  /** The saved mark's tap: opens "Saved in" (and saves to Liked songs first when nothing holds the song). */
  onSave?: () => void;
}

/** A skip that never lands (the queue's last song, a rejected remote command) gives the content back after this. */
const SKIP_SETTLE_MS = 1200;
/** The skip slide (1.76.0): out this far over a fast beat, then in from this far on the other side over a base beat. */
const SKIP_OUT_MS = Motion.duration.fast;
const SKIP_OUT_TO = 40;
const SKIP_IN_FROM = 24;
/** How faint the outgoing song gets: never fully gone, so a restart of the same song (no swap) is never blank. */
const SKIP_OUT_FADE = 0.2;

const time = (value: number) => `${Math.floor(value / 60)}:${String(Math.floor(value % 60)).padStart(2, '0')}`;
export default function PillPlayer({ title, artist, coverImageUri, playing, remote, sheetUp, onOpen, onOpenTracking, onTogglePlay, onNext, onPrevious, onSeek, onRetry, onMore, saved, onSave }: Props) {
  const { height, fontScale } = useWindowDimensions();
  const insets = useSafeAreaInsets();
  const reduceMotion = useReducedMotion();
  const bottom = shellNavHeight(height, insets.bottom, fontScale);
  const localStatus = usePlaybackStatus();
  const status = remote ? (playing ? 'playing' : 'paused') : localStatus;
  const songId = usePlayerStore(s => s.currentSongId);
  const localDuration = usePositionStore(s => s.duration);
  const duration = remote ? 0 : localDuration;
  // Read only by the seek band's TalkBack value. The store ticks once a second, and each tick re-rendered the whole
  // pill (cover, marquee, glow, buttons) for a number nobody sees; five-second steps keep the spoken value close.
  const position = usePositionStore(s => spokenPosition(s.position));
  const loading = status === 'loading';
  /** 0..1 while the line is being scrubbed (1.41.0: on the UI thread, no React render per frame). */
  const scrubbing = useSharedValue(0);
  const [infoWidth, setInfoWidth] = useState(1);
  const keyboard = useKeyboardVisible();
  const seekGeneration = useRef(0);
  const track = useRef(songId); track.current = songId;
  const gestureSong = useRef(songId);
  // A drag up from here opens the sheet at once and the sheet follows the finger both ways (owner, 1.69.0: always,
  // not behind a setting). Only an owner with no tracking open falls back to opening on release.
  const tracksFinger = !!onOpenTracking;
  const restY = miniSheetRestY(Math.max(height, Dimensions.get('screen').height), height, insets.bottom, fontScale);
  // The pill stays drawn while the finger is down, even once the sheet is up: its drag is what moves the sheet.
  const [fingerDown, setFingerDown] = useState(false);
  useAnimatedReaction(() => playerDrag.tracking.value, (now, before) => { if (now !== before) runOnJS(setFingerDown)(now); });
  const beginTracking = () => { onOpenTracking?.(); };
  const openPlayer = () => onOpen();
  const enabled = canScrub(duration, loading, !!onSeek);
  useEffect(() => { seekGeneration.current++; gestureSong.current = songId; }, [songId, loading]);
  /** Seeks the song; false when nothing was sent (another song, loading, no length) or the player refused. */
  const commit = async (seconds: number, startedOn = track.current): Promise<boolean> => {
    if (!enabled || !track.current || !onSeek) return false;
    const target = seekTargetForGesture(startedOn, track.current, seconds, duration, loading);
    if (target === null) return false;
    ++seekGeneration.current;
    try { await onSeek(target); return true; }
    catch { AccessibilityInfo.announceForAccessibility('Could not seek. Position restored.'); return false; }
  };
  // The scrub started on this song; a skip mid-drag must not seek the next one (seekTargetForGesture refuses it, and
  // the line's own song generation stops it before that).
  const commitFraction = async (fraction: number): Promise<boolean> => {
    const seconds = scrubSeconds(fraction, duration);
    return seconds === null ? false : commit(seconds, gestureSong.current);
  };
  const scrub = useMiniScrub({ positionSV, durationSV, enabled, onCommit: commitFraction, songKey: `${songId ?? ''}|${title}`, active: scrubbing });
  const rowDim = useAnimatedStyle(() => ({ opacity: 1 - (1 - Control.disabledOpacity) * scrubbing.value }));

  // ── Sideways skip on the cover and title ───────────────────────────────
  const shift = useSharedValue(0);
  const fade = useSharedValue(1);
  const skipInFlight = useSharedValue(false);
  const [displayed, setDisplayed] = useState(() => ({ songId, title, artist, coverImageUri }));
  /** The song a committed swipe is waiting to leave; null when no skip is in flight. */
  const skipping = useRef<{ from: string; dir: -1 | 1; at: number; timer: ReturnType<typeof setTimeout>; swapTimer?: ReturnType<typeof setTimeout> } | null>(null);
  const settle = (ms: number = Motion.duration.fast) => {
    skipInFlight.value = false;
    shift.value = withTiming(0, { duration: ms, easing: Motion.ease.decelerate });
    fade.value = withTiming(1, { duration: ms });
  };
  const cancelSkip = () => {
    if (skipping.current) {
      clearTimeout(skipping.current.timer);
      if (skipping.current.swapTimer) clearTimeout(skipping.current.swapTimer);
    }
    skipping.current = null;
  };
  // What is showing: a remote (Connect) song changes its title, not the local song id.
  const showing = `${songId ?? ''}|${title}`;
  const shownRef = useRef(showing); shownRef.current = showing;
  // 1.76.0 (owner: "smooth and simple and neat"): one slide out, one slide in. The outgoing song finishes sliding away
  // and fading, the next one is swapped in while nothing shows, then it slides in from the other side and fades up.
  // A restart leaves `showing` unchanged and uses the fallback.
  useEffect(() => {
    const pending = skipping.current;
    const next = { songId, title, artist, coverImageUri };
    if (pending && pending.from === showing) {
      setDisplayed(next);
      return;
    }
    if (pending && pending.from !== showing && !reduceMotion) {
      clearTimeout(pending.timer);
      if (pending.swapTimer) clearTimeout(pending.swapTimer);
      const left = Math.max(0, SKIP_OUT_MS - (Date.now() - pending.at));
      pending.swapTimer = setTimeout(() => {
        setDisplayed(next);
        skipping.current = null;
        shift.value = -pending.dir * SKIP_IN_FROM;
        fade.value = 0;
        settle(Motion.duration.base);
      }, left);
      skipping.current = pending;
      return;
    }
    cancelSkip();
    setDisplayed(next);
    settle();
    // Only the song identity drives this; shared values are stable.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [showing, songId, title, artist, coverImageUri]);
  useEffect(() => () => cancelSkip(), []);
  const skip = (which: 'next' | 'previous', dx: number) => {
    cancelSkip();
    const dir: -1 | 1 = dx < 0 ? -1 : 1;
    skipInFlight.value = true;
    if (!reduceMotion) shift.value = withTiming(dir * SKIP_OUT_TO, { duration: SKIP_OUT_MS, easing: Motion.ease.accelerate });
    fade.value = withTiming(SKIP_OUT_FADE, { duration: SKIP_OUT_MS });
    skipping.current = { from: shownRef.current, dir, at: Date.now(), timer: setTimeout(() => { skipping.current = null; settle(); }, SKIP_SETTLE_MS) };
    (which === 'next' ? onNext : onPrevious)();
  };
  const resetGesture = () => {
    'worklet';
    skipInFlight.value = false;
    shift.value = withTiming(0, { duration: Motion.duration.fast, easing: Motion.ease.decelerate });
    fade.value = withTiming(1, { duration: Motion.duration.fast });
  };
  const rtl = I18nManager.isRTL;
  const swipe = Gesture.Pan().activeOffsetX([-16, 16]).failOffsetY([-14, 14])
    .onUpdate(e => {
      'worklet';
      if (skipInFlight.value) return;
      if (!reduceMotion) shift.value = swipeFollow(e.translationX);
      fade.value = 1 - Math.min(0.5, Math.abs(e.translationX) / 240);
    })
    .onEnd(e => {
      'worklet';
      const which = miniSwipe(e.translationX, e.translationY, e.velocityX, infoWidth, rtl);
      if (which) {
        skipInFlight.value = true;
        runOnJS(skip)(which, e.translationX);
      } else resetGesture();
    })
    .onFinalize((_e, success) => { 'worklet'; if (!success && !skipInFlight.value) resetGesture(); });
  const classicOpen = Gesture.Pan().activeOffsetY(-20).failOffsetX([-20, 20]).runOnJS(true).onEnd(e => { if (e.translationY < -24) onOpen(Math.max(0, -e.velocityY)); });
  const fluidOpen = Gesture.Pan().activeOffsetY(-10).failOffsetX([-20, 20])
    .onStart(() => {
      'worklet';
      playerDrag.y.value = restY;
      playerDrag.tracking.value = true;
      runOnJS(beginTracking)();
    })
    .onUpdate(e => {
      'worklet';
      playerDrag.y.value = restY + e.translationY;
    })
    .onEnd(e => {
      'worklet';
      playerDrag.velocity.value = e.velocityY;
      playerDrag.tracking.value = false;
      playerDrag.ended.value += 1;
    })
    .onFinalize((_e, success) => {
      'worklet';
      // Cancelled by the system (a call, another gesture): let the sheet settle from where it is.
      if (!success && playerDrag.tracking.value) {
        playerDrag.velocity.value = 0;
        playerDrag.tracking.value = false;
        playerDrag.ended.value += 1;
      }
    });
  const open = tracksFinger ? fluidOpen : classicOpen;
  const infoGesture = Gesture.Race(open, swipe);
  const following = useAnimatedStyle(() => ({ opacity: fade.value, transform: [{ translateX: shift.value }] }));
  const createOpen = useShellMenuStore(s => s.createOpen);
  // The pill rides the sheet's top edge (navigation/playerTransition miniRideY) and fades off it over the first 18%,
  // so opening and closing show one surface: it lands on the sheet's resting stub with it, never over a sheet still
  // sliding above it. Pan translation comes from the raw pointer, so moving the pill under a dragging finger is safe.
  const createDim = useAnimatedStyle(() => ({
    opacity: miniContentOpacity(playerSheetProgress.value) * (1 - Math.min(1, createSheetProgress.value * 2)),
    transform: [{ translateY: miniRideY(playerSheetProgress.value, restY, reduceMotion) }],
  }));

  if (keyboard) return null;
  const rowHeight = miniRowHeight(fontScale);
  const cardHeight = miniCardHeight(fontScale);
  // The Create sheet is up: the pill is part of the dimmed page under it, and a tap on it reaches the page's scrim
  // (which closes the sheet) instead of opening the player.
  return <Animated.View accessibilityElementsHidden={createOpen || sheetUp} importantForAccessibility={createOpen || sheetUp ? 'no-hide-descendants' : 'auto'} pointerEvents={createOpen || (sheetUp && !fingerDown) ? 'none' : 'box-none'} style={[styles.shell, { bottom, height: cardHeight + MINI_NAV_GAP }, createDim]}>
    {/* Back to front: the card and its background (glow or solid), the row, the seek line on the card's bottom edge;
        then the seek band, which reaches below the card into the gap above the navigation. */}
    <View style={[styles.card, { height: cardHeight }]}>
    <MiniPlayerBackground uri={coverImageUri} active={!sheetUp && !createOpen} />
    <Animated.View style={[styles.row, { height: rowHeight }, rowDim]}>
      <GestureDetector gesture={infoGesture}><View style={styles.main} onLayout={e => setInfoWidth(e.nativeEvent.layout.width)}>
        {/* Owner, 2026-11-13: no ••• on the mini player; a long press opens the song's actions instead. */}
        <Tactile onPress={openPlayer} onLongPress={onMore} delayLongPress={350} pressScale={0.985} accessibilityRole="button" accessibilityLabel={miniPlayerLabel(displayed.title)} accessibilityHint={displayed.artist ? `By ${displayed.artist}` : undefined}
          accessibilityActions={[{ name: 'activate' }, { name: 'next', label: 'Next song' }, { name: 'previous', label: 'Previous song' }, ...(onMore ? [{ name: 'longpress', label: 'Song options' }] : [])]}
          onAccessibilityAction={e => { const a = e.nativeEvent.actionName; if (a === 'next') onNext(); else if (a === 'previous') onPrevious(); else if (a === 'longpress') onMore?.(); else openPlayer(); }}
          style={[styles.info, { height: rowHeight }]}>
          <Animated.View style={[styles.follow, following]}>
            <View style={styles.cover}><Artwork uri={displayed.coverImageUri} title={displayed.title} artist={displayed.artist} size={MINI_COVER_SIZE} style={StyleSheet.absoluteFill} /></View>
            {/* 1.43.0 (owner's Spotify screenshot): the title in bold, scrolling slowly when it doesn't fit, with the
                artist on its own line under it. */}
            <View style={styles.copy}>
              <Marquee text={displayed.title} style={styles.title} active={!sheetUp} />
              <Text variant="secondary" tone="secondary" numberOfLines={1}>
                {status === 'error' ? 'Couldn’t play' : displayed.artist || ' '}
              </Text>
            </View>
          </Animated.View>
        </Tactile>
      </View></GestureDetector>
      {/* The saved mark, then play, centred on the cover. Next is the sideways swipe (and TalkBack's
          "Next song" action above). Each slot is 48 wide and answers a 48dp touch. */}
      <View style={[styles.actions, { height: rowHeight }]}>
        {/* Spotify's saved mark: a filled tick in a circle once saved, an outlined plus before. */}
        {onSave ? (
          <Tactile onPress={onSave} haptic="select" pressScale={0.9} hitSlop={ACTION_SLOP} accessibilityRole="button"
            accessibilityLabel={saved ? 'Saved. Change where it is saved' : 'Save to Liked songs and choose playlists'} accessibilityState={{ selected: !!saved }} style={styles.action}>
            <MorphIcon on={!!saved} onIcon="checkmark-circle" offIcon="add-circle-outline" size={ACTION_GLYPH} color={Signal.ink} iconStyle={centredGlyph(ACTION_GLYPH)} />
          </Tactile>
        ) : null}
        <PlaybackButton size={48} plain remote={remote} status={status} onPress={() => { if (!remote && status === 'error') (onRetry ?? onTogglePlay)(); else onTogglePlay(); }} />
      </View>
    </Animated.View>
    <MiniScrubLine scrub={scrub} style={styles.seekLine} />
    </View>
    <MiniScrubBand scrub={scrub} style={[styles.band, { height: SEEK_BAND_HEIGHT + MINI_NAV_GAP }]}
      accessibility={{
        accessible: true, accessibilityRole: 'adjustable', accessibilityLabel: 'Song position',
        accessibilityState: { disabled: !enabled },
        accessibilityValue: { min: 0, max: duration || 1, now: position, text: `${time(position)} of ${time(duration)}` },
        accessibilityActions: [{ name: 'increment', label: 'Forward ten seconds' }, { name: 'decrement', label: 'Back ten seconds' }],
        onAccessibilityAction: e => { if (enabled) commit(usePositionStore.getState().position + (e.nativeEvent.actionName === 'increment' ? 10 : -10)); },
      }} />
  </Animated.View>;
}
/** The right-hand controls: one glyph size, 48-wide slots, each answering a 48dp touch. */
const ACTION_GLYPH = 26;
const ACTION_SLOT = 48;
const ACTION_SLOP = { left: 0, right: 0, top: 0, bottom: 0 } as const;
const styles = StyleSheet.create({
  // The shell spans the width and holds the card and the gap under it; only the card and the band take touches.
  shell: { position: 'absolute', left: 0, right: 0, zIndex: 15 },
  // The floating card (navigation/miniShell): in from both edges, all corners rounded, clipping its background and the
  // seek line. No border: the background is the surface.
  card: { position: 'absolute', top: 0, ...miniShellOutline, overflow: 'hidden' },
  // The row is the card above the seek band; its top padding mirrors the band, so the cover is centred in the card.
  row: { flexDirection: 'row', alignItems: 'stretch', paddingLeft: MINI_CONTENT_PADDING, paddingRight: Space.xxs },
  actions: { flexDirection: 'row', alignItems: 'center', paddingTop: SEEK_BAND_HEIGHT },
  action: { width: ACTION_SLOT, height: Control.target, alignItems: 'center', justifyContent: 'center' },
  main: { flex: 1, minWidth: 0 }, info: { justifyContent: 'center', paddingTop: SEEK_BAND_HEIGHT },
  follow: { flexDirection: 'row', alignItems: 'center', gap: Space.sm },
  cover: { width: MINI_COVER_SIZE, height: MINI_COVER_SIZE, borderRadius: Radius.cover, overflow: 'hidden', backgroundColor: Surface.control },
  copy: { flex: 1, minWidth: 0 },
  title: { ...Typography.row, color: Signal.ink, fontWeight: '600' },
  // The seek line runs along the card's bottom edge, inset by the card's padding so the corners never cut it.
  seekLine: { left: MINI_CONTENT_PADDING, right: MINI_CONTENT_PADDING },
  // The touch band lines up with the line, from the strip under the cover down into the gap above the tabs.
  band: { position: 'absolute', bottom: 0, left: MINI_SHELL_SIDE_INSET + MINI_CONTENT_PADDING, right: MINI_SHELL_SIDE_INSET + MINI_CONTENT_PADDING },
});
