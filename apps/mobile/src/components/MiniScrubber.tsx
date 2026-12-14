/**
 * The mini player's seek line (1.74.0, owner's Spotify reference, with real seeking): a thin line along the floating
 * card's bottom edge, inset by the card's padding so it stays inside the rounded corners. It thickens under the finger
 * and follows it on the UI thread with no React render per frame; a tap jumps, a drag seeks once, on release.
 *
 * Two pieces share one state (`useMiniScrub`): the line, drawn inside the card, and the touch band, which covers the
 * strip under the cover and reaches down into the gap above the navigation, so it is easy to grab without covering
 * the cover, the title, the buttons or the tabs.
 *
 * The native player stays the source of truth. While the finger is down the line shows the finger; after a release it
 * holds the target until the player reports a position near it (or SEEK_SETTLE_MAX_MS passes), so a position event
 * sent before the seek landed cannot pull the line back. A skip bumps the song generation: a drag begun on one song
 * never seeks the next.
 *
 * Transform and opacity only: the line thickens by scaleY, and the fill is a full-width bar slid in by translateX inside
 * the clipped track, so its corners never squash.
 */
import React, { useEffect, useMemo, useRef } from 'react';
import { StyleSheet, View, type StyleProp, type ViewStyle } from 'react-native';
import { Gesture, GestureDetector } from 'react-native-gesture-handler';
import Animated, {
  runOnJS, useAnimatedReaction, useAnimatedStyle, useReducedMotion, useSharedValue, withSpring, type SharedValue,
} from 'react-native-reanimated';
import { Glass, Motion, Radius, Signal } from '../constants/allegraTheme';
import {
  SCRUB_LINE, SCRUB_REST_SCALE, SEEK_SETTLE_MAX_MS, gestureOwnsSong, scrubFraction, seekConfirmed, seekTokens, shownFraction,
} from '../playback/miniScrub';
import { isSeeking } from '../playback/positionBus';
import * as Haptics from '../utils/haptics';

export { SCRUB_LINE };

export interface MiniScrubState {
  /** The line's measured width; the band has the same width and left edge. */
  width: SharedValue<number>;
  /** The finger's place along the line, -1 when nothing holds it. */
  held: SharedValue<number>;
  /** A released seek target waiting for the player to catch up, -1 when none. */
  pending: SharedValue<number>;
  /** 0 → 1 over SEEK_SETTLE_MAX_MS after a release; at 1 the line trusts the player again. */
  pendingAge: SharedValue<number>;
  /** Bumped on every song change. */
  generation: SharedValue<number>;
  /** The generation a drag began in. */
  startGeneration: SharedValue<number>;
  /** 0..1 while scrubbing, for the line's thickness and the row's dim. */
  active: SharedValue<number>;
}

export interface MiniScrubOptions {
  positionSV: SharedValue<number>;
  durationSV: SharedValue<number>;
  enabled: boolean;
  /** Seeks to a fraction of the song. Resolves false when no seek was made (wrong song, loading, no length). */
  onCommit: (fraction: number) => Promise<boolean>;
  /** The song showing; a change cancels any drag and any held target. */
  songKey: string;
  active: SharedValue<number>;
}

export const useMiniScrub = ({ positionSV, durationSV, enabled, onCommit, songKey, active }: MiniScrubOptions) => {
  const reduce = useReducedMotion();
  const width = useSharedValue(1);
  const held = useSharedValue(-1);
  const pending = useSharedValue(-1);
  const pendingAge = useSharedValue(1);
  const generation = useSharedValue(0);
  const tapGeneration = useSharedValue(0);
  const startGeneration = useSharedValue(0);
  const settleTimer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const seeks = useMemo(seekTokens, []);
  useEffect(() => () => { if (settleTimer.current) clearTimeout(settleTimer.current); }, []);

  // A new song: anything the finger or a seek was holding belongs to the old one.
  useEffect(() => {
    generation.value += 1;
    held.value = -1;
    pending.value = -1;
  }, [songKey, generation, held, pending]);

  // Let go of a held target once the player has caught up, or after the wait runs out.
  useAnimatedReaction(
    () => pending.value >= 0 && (pendingAge.value >= 1 || seekConfirmed(pending.value, positionSV.value, durationSV.value, isSeeking.value)),
    done => { if (done) pending.value = -1; },
  );

  const finish = async (fraction: number, startedIn: number) => {
    if (!gestureOwnsSong(startedIn, generation.value)) {
      held.value = -1;
      return;
    }
    const seek = seeks.begin();
    pending.value = fraction;
    // A plain timer, not an animation: it only bounds how long a target is held.
    pendingAge.value = 0;
    if (settleTimer.current) clearTimeout(settleTimer.current);
    settleTimer.current = setTimeout(() => { pendingAge.value = 1; }, SEEK_SETTLE_MAX_MS);
    held.value = -1;
    const seeked = await onCommit(fraction).catch(() => false);
    // Only this seek's own target: a newer seek may have set its own while this one was refused.
    if (!seeked && seeks.owns(seek)) pending.value = -1;
  };
  const tick = () => Haptics.tap();

  const pan = Gesture.Pan().enabled(enabled).activeOffsetX([-3, 3]).failOffsetY([-24, 24])
    .onBegin(e => {
      startGeneration.value = generation.value;
      held.value = scrubFraction(e.x, width.value);
      if (reduce) active.value = 1;
      else active.value = withSpring(1, Motion.spring.tactile);
    })
    .onStart(() => { runOnJS(tick)(); })
    .onUpdate(e => { if (gestureOwnsSong(startGeneration.value, generation.value)) held.value = scrubFraction(e.x, width.value); })
    .onEnd(e => { runOnJS(finish)(scrubFraction(e.x, width.value), startGeneration.value); })
    .onFinalize((_e, success) => {
      if (reduce) active.value = 0;
      else active.value = withSpring(0, Motion.spring.tactile);
      if (!success) held.value = -1;
    });
  const tap = Gesture.Tap().enabled(enabled).maxDuration(250)
    // Like the drag: a tap belongs to the song it began on, so a skip mid-tap never seeks the next song.
    .onBegin(() => { tapGeneration.value = generation.value; })
    .onEnd((e, success) => {
      if (!success) return;
      const fraction = scrubFraction(e.x, width.value);
      held.value = fraction;
      runOnJS(finish)(fraction, tapGeneration.value);
    });

  const state: MiniScrubState = { width, held, pending, pendingAge, generation, startGeneration, active };
  return { state, gesture: Gesture.Exclusive(pan, tap), positionSV, durationSV };
};

/** The visible line, inside the card along its bottom edge. */
export const MiniScrubLine: React.FC<{ scrub: ReturnType<typeof useMiniScrub>; style: StyleProp<ViewStyle> }> = ({ scrub, style }) => {
  const { state, positionSV, durationSV } = scrub;
  const { width, held, pending, pendingAge, active } = state;
  const line = useAnimatedStyle(() => ({
    transform: [{ scaleY: SCRUB_REST_SCALE + (1 - SCRUB_REST_SCALE) * active.value }],
  }));
  const fill = useAnimatedStyle(() => {
    const f = shownFraction(held.value, pending.value, positionSV.value, durationSV.value, pendingAge.value >= 1);
    return { transform: [{ translateX: (f - 1) * width.value }] };
  });
  const brighten = useAnimatedStyle(() => ({ opacity: 0.85 + 0.15 * active.value }));
  return (
    <Animated.View pointerEvents="none" style={[styles.track, style, line]} onLayout={e => { width.value = Math.max(1, e.nativeEvent.layout.width); }}>
      <Animated.View style={[styles.fill, fill, brighten]} />
    </Animated.View>
  );
};

/** The touch band: tap or drag sideways to seek. Carries the seek's TalkBack role, value and actions. */
export const MiniScrubBand: React.FC<{ scrub: ReturnType<typeof useMiniScrub>; style: StyleProp<ViewStyle>; accessibility: React.ComponentProps<typeof View> }> = ({ scrub, style, accessibility }) => (
  <GestureDetector gesture={scrub.gesture}>
    <View style={style} {...accessibility} />
  </GestureDetector>
);

const styles = StyleSheet.create({
  // A faint white for the unplayed part over either background; it thickens upward from the card's bottom edge.
  track: { position: 'absolute', bottom: 0, height: SCRUB_LINE, overflow: 'hidden', borderRadius: Radius.pill, backgroundColor: Glass.selected, transformOrigin: 'bottom' },
  fill: { ...StyleSheet.absoluteFillObject, borderRadius: Radius.pill, backgroundColor: Signal.wave },
});
