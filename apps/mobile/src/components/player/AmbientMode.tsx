/**
 * Ambient mode: Now Playing steps back to a calm, mostly black screen, like an
 * always-on display that still plays music. A small record turns in the middle
 * with the cover as its label, the clock sits on top, and the song's name, the
 * scrubber and previous / play / next / repeat sit below. No lyrics.
 *
 * It opens from the player menu, or by itself after Now Playing is left alone
 * while a song plays (Settings → Playback → Ambient mode when idle). A tap on
 * the black asks whether to head back; the small back button (or Back) leaves
 * at once. The screen stays awake.
 *
 * Light on old phones: the record is one cached layer turned by a transform on
 * the UI thread (no shader, no video, no blur), it rests when the song pauses
 * or the app is in the background, and Reduce motion keeps it still. The
 * content drifts a few points each minute so no pixel stays lit for long.
 */
import { Ionicons } from '@expo/vector-icons';
import { activateKeepAwakeAsync, deactivateKeepAwake } from 'expo-keep-awake';
import { LinearGradient } from 'expo-linear-gradient';
import React, { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { StatusBar, StyleSheet, Text, useWindowDimensions, View } from 'react-native';
import Animated, {
  cancelAnimation,
  Easing,
  FadeIn,
  FadeInDown,
  FadeOut,
  useAnimatedStyle,
  useDerivedValue,
  useReducedMotion,
  useSharedValue,
  withRepeat,
  withSequence,
  withTiming,
} from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Control, Glass, Motion, OnMedia, PlayerType, Signal, StatsTheme, Surface, TypeScale } from '../../constants/allegraTheme';
import { useAppActive } from '../../hooks/useAppActive';
import { durationSV, isSeeking, positionSV } from '../../playback/positionBus';
import { usePlaybackModesStore } from '../../store/playbackModesStore';
import { Song } from '../../types/song';
import {
  ambientClock,
  ambientRepeatLabel,
  ambientShift,
  LEAVE_PROMPT_MS,
  msToNextMinute,
  nextAmbientRepeat,
} from '../../utils/ambientIdle';
import Artwork from '../allegra/Artwork';
import { Tactile } from '../allegra/motion';
import AppleSlider from './AppleSlider';
import NativeScrubber, { nativeScrubberAvailable } from './NativeScrubber';
import { shouldUseNativeScrubber } from './nativeScrubberProps';

interface AmbientModeProps {
  song: Song;
  playing: boolean;
  onExit: () => void;
  onTogglePlay: () => void | Promise<void>;
  onNext: () => void | Promise<void>;
  onPrevious: () => void | Promise<void>;
  /** Seek to seconds; resumes if it was playing (the player's own scrub flow). */
  onSeek: (seconds: number) => void | Promise<void>;
}

/** One turn of the record. Slow on purpose: calm, not a DJ deck. */
const TURN_MS = Motion.duration.drift;
const DEG_PER_MS = 360 / TURN_MS;
/** Spin-up and slow-down cover a few degrees and meet the turning speed, so there is no jolt. */
const SPIN_UP_DEG = 30;
const SPIN_UP_MS = (2 * SPIN_UP_DEG) / DEG_PER_MS; // an ease-in quad ends at 2·distance/time
const SLOW_DEG = 24;
const SLOW_MS = (3 * SLOW_DEG) / DEG_PER_MS; // an ease-out cubic starts at 3·distance/time
const DRIFT_MS = Motion.duration.drift / 4;

/** A transport tap: the player reports its own errors, so a failed skip only has to not crash. */
const press = (action: () => void | Promise<void>) => () => {
  Promise.resolve()
    .then(action)
    .catch(() => {});
};

const INK = OnMedia.secondary;
const INK_SOFT = OnMedia.muted;
const INK_FAINT = Signal.inkMuted;
/** The record's fixed light: a soft glint top left, clear across the middle, a faint rim bottom right. */
const SHEEN = [Glass.highlight, Glass.sheen[2], Glass.sheen[2], Glass.fillLight] as const;

const usesTwelveHourClock = (): boolean => {
  try {
    return new Intl.DateTimeFormat(undefined, { hour: 'numeric' }).resolvedOptions().hour12 ?? true;
  } catch {
    return true;
  }
};

interface VinylProps {
  song: Song;
  size: number;
  spinning: boolean;
}

/** The record: a dark disc with faint grooves, the cover as its label, turning while the song plays. */
const Vinyl: React.FC<VinylProps> = React.memo(({ song, size, spinning }) => {
  // Reduce motion: the record stays still.
  const reduceMotion = useReducedMotion();
  const angle = useSharedValue(0);
  const wasSpinning = useRef(false);

  useEffect(() => {
    if (reduceMotion) {
      cancelAnimation(angle);
      wasSpinning.current = false;
      return undefined;
    }
    const from = angle.value % 360;
    if (spinning) {
      angle.value = from;
      angle.value = withSequence(
        withTiming(from + SPIN_UP_DEG, { duration: SPIN_UP_MS, easing: Easing.in(Easing.quad) }),
        withRepeat(withTiming(from + SPIN_UP_DEG + 360, { duration: TURN_MS, easing: Easing.linear }), -1, false),
      );
    } else {
      cancelAnimation(angle);
      // Coast to a stop like a real turntable, only if it was turning.
      if (wasSpinning.current) angle.value = withTiming(from + SLOW_DEG, { duration: SLOW_MS, easing: Easing.out(Easing.cubic) });
    }
    wasSpinning.current = spinning;
    return undefined;
  }, [spinning, reduceMotion, angle]);
  useEffect(() => () => cancelAnimation(angle), [angle]);

  const turnStyle = useAnimatedStyle(() => ({ transform: [{ rotate: `${angle.value}deg` }] }));
  const label = Math.round(size * 0.58);
  const hole = Math.max(8, Math.round(size * 0.05));

  return (
    <View style={{ width: size, height: size }}>
      {/* Cached as one texture, so each frame is only the turn. */}
      <Animated.View
        renderToHardwareTextureAndroid
        shouldRasterizeIOS
        style={[styles.disc, { width: size, height: size, borderRadius: size / 2 }, turnStyle]}
      >
        {[0.94, 0.84, 0.74, 0.66].map(f => (
          <View key={f} style={[styles.groove, { width: size * f, height: size * f, borderRadius: (size * f) / 2 }]} />
        ))}
        <Artwork
          uri={song.coverImageUri}
          title={song.title}
          artist={song.artist}
          size={label}
          priority="high"
          continuous
          style={[styles.label, { width: label, height: label, borderRadius: label / 2 }]}
        />
        <View style={[styles.hole, { width: hole, height: hole, borderRadius: hole / 2 }]} />
      </Animated.View>
      {/* The light stays still while the record turns under it. */}
      <LinearGradient
        pointerEvents="none"
        colors={SHEEN}
        locations={[0, 0.38, 0.62, 1]}
        start={{ x: 0, y: 0 }}
        end={{ x: 1, y: 1 }}
        style={[StyleSheet.absoluteFill, { borderRadius: size / 2 }]}
      />
    </View>
  );
});

const RepeatButton: React.FC = () => {
  const mode = usePlaybackModesStore(s => s.repeatMode);
  const setRepeatMode = usePlaybackModesStore(s => s.setRepeatMode);
  const on = mode !== 'off';
  return (
    <Tactile
      onPress={() => setRepeatMode(nextAmbientRepeat(mode))}
      haptic="select"
      hitSlop={12}
      pressScale={0.86}
      accessibilityRole="button"
      accessibilityLabel={`Repeat. ${ambientRepeatLabel(mode)}`}
      style={styles.sideBtn}
    >
      <Ionicons name="repeat" size={24} color={on ? INK : INK_FAINT} />
      {mode === 'one' ? <Text style={styles.repeatOne}>1</Text> : null}
      {on ? <View style={styles.repeatDot} /> : null}
    </Tactile>
  );
};

const AmbientMode: React.FC<AmbientModeProps> = ({ song, playing, onExit, onTogglePlay, onNext, onPrevious, onSeek }) => {
  const { width, height } = useWindowDimensions();
  const reduceMotion = useReducedMotion();
  const appActive = useAppActive();
  const insets = useSafeAreaInsets();
  const disc = Math.round(Math.min(width * 0.52, height * 0.3, 240));

  useEffect(() => {
    activateKeepAwakeAsync('ambient').catch(() => {});
    return () => { deactivateKeepAwake('ambient').catch(() => {}); };
  }, []);

  // The clock and the burn-in drift share one tick on each new minute, paused in the background.
  const [twelveHour] = useState(usesTwelveHourClock);
  const [clock, setClock] = useState(() => ambientClock(new Date(), twelveHour));
  const driftX = useSharedValue(0);
  const driftY = useSharedValue(0);
  useEffect(() => {
    if (!appActive) return undefined;
    const tick = () => {
      const now = new Date();
      setClock(ambientClock(now, twelveHour));
      const { x, y } = ambientShift(now.getTime() / 60000);
      if (reduceMotion) {
        driftX.value = x;
        driftY.value = y;
        return;
      }
      driftX.value = withTiming(x, { duration: DRIFT_MS });
      driftY.value = withTiming(y, { duration: DRIFT_MS });
    };
    let id: ReturnType<typeof setTimeout>;
    const schedule = () => {
      id = setTimeout(() => {
        tick();
        schedule();
      }, msToNextMinute(new Date()));
    };
    tick();
    schedule();
    return () => clearTimeout(id);
  }, [appActive, twelveHour, reduceMotion, driftX, driftY]);
  const driftStyle = useAnimatedStyle(() => ({ transform: [{ translateX: driftX.value }, { translateY: driftY.value }] as const }));

  // A tap on the black asks first; the prompt tucks itself away if left alone.
  const [asking, setAsking] = useState(false);
  const askTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const clearAsk = useCallback(() => {
    if (askTimer.current) clearTimeout(askTimer.current);
    askTimer.current = null;
  }, []);
  const ask = useCallback(() => {
    clearAsk();
    setAsking(true);
    askTimer.current = setTimeout(() => setAsking(false), LEAVE_PROMPT_MS);
  }, [clearAsk]);
  const stay = useCallback(() => { clearAsk(); setAsking(false); }, [clearAsk]);
  const leave = useCallback(() => { clearAsk(); onExit(); }, [clearAsk, onExit]);
  useEffect(() => clearAsk, [clearAsk]);

  const onPreviousPress = useMemo(() => press(onPrevious), [onPrevious]);
  const onTogglePress = useMemo(() => press(onTogglePlay), [onTogglePlay]);
  const onNextPress = useMemo(() => press(onNext), [onNext]);

  // The scrubber: the native one on Android follows the player's own clock; elsewhere the shared slider.
  const nativeScrubber = shouldUseNativeScrubber(nativeScrubberAvailable(), song.id);
  const seekSeconds = useCallback(async (seconds: number) => {
    isSeeking.value = true;
    positionSV.value = seconds;
    try {
      await onSeek(seconds);
    } catch {
      // The player shows its own error line; the scrubber only has to let go.
    } finally {
      setTimeout(() => { isSeeking.value = false; }, 280);
    }
  }, [onSeek]);
  const seekFraction = useCallback((fraction: number) => seekSeconds(fraction * durationSV.value), [seekSeconds]);
  const progress = useDerivedValue(() => (durationSV.value > 0 ? positionSV.value / durationSV.value : 0));

  return (
    <Animated.View
      entering={reduceMotion ? undefined : FadeIn.duration(Motion.duration.morph)}
      exiting={reduceMotion ? undefined : FadeOut.duration(Motion.duration.base)}
      style={[StyleSheet.absoluteFill, styles.room]}
    >
      <StatusBar hidden animated />
      {/* The black itself: a tap here asks whether to head back. */}
      <Tactile style={StyleSheet.absoluteFill} wrapperStyle={StyleSheet.absoluteFill} pressScale={1} onPress={ask} accessibilityRole="button" accessibilityLabel="Ask to leave ambient mode">
        <View />
      </Tactile>

      <Animated.View
        style={[styles.content, { paddingTop: insets.top + 18, paddingBottom: insets.bottom + 22 }, driftStyle]}
        pointerEvents="box-none"
      >
        <Text style={styles.clock}>{clock}</Text>

        <View style={styles.middle} pointerEvents="none">
          <Vinyl song={song} size={disc} spinning={playing && appActive} />
          <View style={styles.meta}>
            <View style={styles.stateRow}>
              <View style={[styles.stateDot, !playing && styles.stateDotPaused]} />
              <Text style={styles.state}>{playing ? 'Now playing' : 'Paused'}</Text>
            </View>
            <Text style={styles.title} numberOfLines={1}>{song.title}</Text>
            {song.artist ? <Text style={styles.artist} numberOfLines={1}>{song.artist}</Text> : null}
          </View>
        </View>

        <View style={styles.controls} pointerEvents="box-none">
          <View style={styles.scrubber}>
            {nativeScrubber ? (
              <NativeScrubber
                songId={song.id}
                positionSV={positionSV}
                durationSV={durationSV}
                onSeekSeconds={seekSeconds}
                live={appActive}
                trackHeight={6}
                accessibilityLabel="Song position"
              />
            ) : (
              <AppleSlider progress={progress} onCommit={seekFraction} height={6} accessibilityLabel="Song position" />
            )}
          </View>
          <View style={styles.transport}>
            <View style={styles.sideBtn} />
            <Tactile onPress={onPreviousPress} haptic="light" hitSlop={12} pressScale={0.84} accessibilityRole="button" accessibilityLabel="Previous" style={styles.skipBtn}>
              <Ionicons name="play-back" size={30} color={INK} />
            </Tactile>
            <Tactile onPress={onTogglePress} haptic="light" pressScale={0.9} accessibilityRole="button" accessibilityLabel={playing ? 'Pause' : 'Play'} style={styles.playBtn}>
              <Ionicons name={playing ? 'pause' : 'play'} size={30} color={INK} style={playing ? undefined : styles.playNudge} />
            </Tactile>
            <Tactile onPress={onNextPress} haptic="light" hitSlop={12} pressScale={0.84} accessibilityRole="button" accessibilityLabel="Next" style={styles.skipBtn}>
              <Ionicons name="play-forward" size={30} color={INK} />
            </Tactile>
            <RepeatButton />
          </View>
        </View>
      </Animated.View>

      {/* Small and quiet, but always there: leaves at once. */}
      <Tactile
        onPress={leave}
        hitSlop={14}
        pressScale={0.86}
        accessibilityRole="button"
        accessibilityLabel="Leave ambient mode"
        wrapperStyle={[styles.back, { top: insets.top + 10 }]}
        style={styles.backBtn}
      >
        <Ionicons name="chevron-back" size={22} color={INK_SOFT} />
      </Tactile>

      {asking ? (
        <Animated.View
          entering={reduceMotion ? undefined : FadeIn.duration(Motion.duration.fast)}
          exiting={reduceMotion ? undefined : FadeOut.duration(Motion.duration.fast)}
          style={[StyleSheet.absoluteFill, styles.askShade]}
        >
          <Tactile style={StyleSheet.absoluteFill} wrapperStyle={StyleSheet.absoluteFill} pressScale={1} onPress={stay} accessibilityRole="button" accessibilityLabel="Stay in ambient mode">
            <View />
          </Tactile>
          <Animated.View entering={reduceMotion ? undefined : FadeInDown.duration(Motion.duration.base)} style={styles.askCard}>
            <Ionicons name="moon" size={26} color={INK} />
            <Text style={styles.askTitle}>Heading back?</Text>
            <Text style={styles.askBody}>The music keeps playing either way.</Text>
            <Tactile
              onPress={leave}
              haptic="select"
              pressScale={0.95}
              accessibilityRole="button"
              accessibilityLabel="Leave ambient mode"
              wrapperStyle={styles.askBtnWrap}
              style={styles.askPrimary}
            >
              <Text style={styles.askPrimaryText}>Take me back</Text>
            </Tactile>
            <Tactile
              onPress={stay}
              pressScale={0.95}
              accessibilityRole="button"
              accessibilityLabel="Stay in ambient mode"
              wrapperStyle={styles.askBtnWrap}
              style={styles.askSecondary}
            >
              <Text style={styles.askSecondaryText}>Stay here</Text>
            </Tactile>
          </Animated.View>
        </Animated.View>
      ) : null}
    </Animated.View>
  );
};

const styles = StyleSheet.create({
  room: { backgroundColor: Surface.scrim, zIndex: 40 },
  back: { position: 'absolute', left: 14 },
  backBtn: { width: 38, height: 38, borderRadius: 19, alignItems: 'center', justifyContent: 'center', backgroundColor: Surface.divider },
  content: { flex: 1, alignItems: 'center', justifyContent: 'space-between', paddingHorizontal: 28 },
  clock: { color: INK_SOFT, fontSize: TypeScale.body, fontWeight: '400', fontVariant: ['tabular-nums'] },
  middle: { alignItems: 'center' },
  disc: { backgroundColor: Surface.deep, alignItems: 'center', justifyContent: 'center', overflow: 'hidden' },
  groove: { position: 'absolute', borderWidth: StyleSheet.hairlineWidth, borderColor: Surface.divider },
  label: { overflow: 'hidden', opacity: 0.92 },
  hole: { position: 'absolute', backgroundColor: Surface.scrim, borderWidth: 1, borderColor: Glass.hairlineStrong },
  meta: { marginTop: 26, alignItems: 'center', maxWidth: 320 },
  stateRow: { flexDirection: 'row', alignItems: 'center', marginBottom: 8 },
  stateDot: { width: 6, height: 6, borderRadius: 3, backgroundColor: StatsTheme.up, marginRight: 7 },
  stateDotPaused: { backgroundColor: INK_FAINT },
  state: { ...PlayerType.meta, color: INK_FAINT },
  title: { color: INK, fontSize: TypeScale.lead, fontWeight: '700', textAlign: 'center' },
  artist: { color: INK_SOFT, fontSize: TypeScale.secondary, marginTop: 4, textAlign: 'center' },
  controls: { alignSelf: 'stretch' },
  scrubber: { marginBottom: 10 },
  transport: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between' },
  sideBtn: { width: Control.button, height: Control.button, alignItems: 'center', justifyContent: 'center' },
  skipBtn: { width: 52, height: 52, alignItems: 'center', justifyContent: 'center' },
  playBtn: { width: 66, height: 66, borderRadius: 33, alignItems: 'center', justifyContent: 'center', borderWidth: 1.5, borderColor: Glass.selectedRim },
  playNudge: { marginLeft: 3 },
  repeatOne: { position: 'absolute', top: 6, right: 6, color: INK, fontSize: TypeScale.caption, fontWeight: '700' },
  repeatDot: { position: 'absolute', bottom: 4, width: 4, height: 4, borderRadius: 2, backgroundColor: INK },
  askShade: { backgroundColor: Glass.scrimHeavy, alignItems: 'center', justifyContent: 'center' },
  askCard: { width: 272, borderRadius: 26, paddingVertical: 24, paddingHorizontal: 22, alignItems: 'center', backgroundColor: Surface.raised, borderWidth: StyleSheet.hairlineWidth, borderColor: Glass.selected },
  askTitle: { color: INK, fontSize: TypeScale.lead, fontWeight: '700', marginTop: 10 },
  askBody: { color: INK_SOFT, fontSize: TypeScale.secondary, marginTop: 6, textAlign: 'center' },
  askBtnWrap: { alignSelf: 'stretch' },
  askPrimary: { marginTop: 20, height: Control.button, borderRadius: Control.button / 2, backgroundColor: OnMedia.primary, alignItems: 'center', justifyContent: 'center' },
  askPrimaryText: { color: Signal.waveInk, fontSize: TypeScale.body, fontWeight: '700' },
  askSecondary: { marginTop: 6, height: Control.button, alignItems: 'center', justifyContent: 'center' },
  askSecondaryText: { color: INK_SOFT, fontSize: TypeScale.secondary, fontWeight: '600' },
});

export default React.memo(AmbientMode);
