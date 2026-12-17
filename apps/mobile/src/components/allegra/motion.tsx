/**
 * Allegra's spatial grammar for React Native.
 *
 *   Things that arrive RISE OUT of the light (riseIn: opacity 0 → 1,
 *   y 18 → 0, scale 0.97 → 1, 400ms decelerate), staggered 40ms apart.
 *   Every tappable thing answers the finger with a tactile spring.
 *
 * Transform and opacity only. Reduce Motion collapses to a plain fade.
 */
import { Ionicons } from '@expo/vector-icons';
import React, { useEffect, useRef } from 'react';
import { Pressable, PressableProps, StyleProp, StyleSheet, TextProps, TextStyle, View, ViewStyle } from 'react-native';
import Animated, {
  cancelAnimation,
  EntryAnimationsValues,
  ExitAnimationsValues,
  useAnimatedStyle,
  useReducedMotion,
  useSharedValue,
  withDelay,
  withSequence,
  withSpring,
  withTiming,
} from 'react-native-reanimated';
import { Motion, Surface } from '../../constants/allegraTheme';
import * as Haptics from '../../utils/haptics';
import { useLowEndDevice } from '../../utils/performanceTier';

const STAGGER_MS = 40;

const riseIn = (delay: number) => (_values: EntryAnimationsValues) => {
  'worklet';
  const timing = { duration: Motion.duration.slow, easing: Motion.ease.decelerate };
  return {
    initialValues: { opacity: 0, transform: [{ translateY: 18 }, { scale: 0.97 }] },
    animations: {
      opacity: withDelay(delay, withTiming(1, timing)),
      transform: [{ translateY: withDelay(delay, withTiming(0, timing)) }, { scale: withDelay(delay, withTiming(1, timing)) }],
    },
  };
};

const fadeIn = (delay: number) => (_values: EntryAnimationsValues) => {
  'worklet';
  return {
    initialValues: { opacity: 0 },
    animations: { opacity: withDelay(delay, withTiming(1, { duration: Motion.duration.fast })) },
  };
};

/** Wrap a section so it rises out of the light when it first appears. */
export const RiseIn: React.FC<{ index?: number; style?: StyleProp<ViewStyle>; children: React.ReactNode }> = ({ index = 0, style, children }) => {
  const reduce = useReducedMotion();
  const lowEnd = useLowEndDevice();
  // Low-end phones fade, with a shorter cascade: one cheap animation per item.
  const delay = Math.min(index, lowEnd ? 4 : 10) * STAGGER_MS;
  return (
    <Animated.View entering={reduce || lowEnd ? fadeIn(delay) : riseIn(delay)} style={style}>
      {children}
    </Animated.View>
  );
};

interface TactileProps extends Omit<PressableProps, 'style'> {
  style?: StyleProp<ViewStyle>;
  /** Layout for the touch target itself (e.g. flex: 1 so a row fills its line). */
  wrapperStyle?: StyleProp<ViewStyle>;
  /** How far the control sinks under the finger. Big surfaces (rows, cards) want a gentle 0.98. */
  pressScale?: number;
  /** A tick under the finger when the tap lands: 'select' for a light tick, 'light' for a small knock. */
  haptic?: 'select' | 'light';
  children: React.ReactNode;
}

/** A tap shorter than this still shows its press: gone sooner, it reads as nothing having happened. */
const MIN_PRESS_MS = 70;
/** How much a pressed control dims, on top of sinking. */
const PRESS_DIM = 0.14;

/**
 * Pressable with Allegra's tactile spring (stiffness 700, damping 40): it sinks and dims under the
 * finger, one shared value driving both, and comes back as fast. A very quick tap is held down for
 * MIN_PRESS_MS so the press is always seen. With Reduce Motion it dims only, never moves.
 */
export const Tactile: React.FC<TactileProps> = ({ style, wrapperStyle, pressScale = Motion.pressScale, haptic, children, onPress, onPressIn, onPressOut, ...rest }) => {
  const reduce = useReducedMotion();
  const pressed = useSharedValue(0);
  const downAt = useRef(0);
  // A caller's own opacity (a disabled button's dimming) is the starting point, not something to override.
  const flatOpacity = StyleSheet.flatten(style)?.opacity;
  const baseOpacity = typeof flatOpacity === 'number' ? flatOpacity : 1;
  const animated = useAnimatedStyle(() => ({
    opacity: baseOpacity * (1 - PRESS_DIM * pressed.value),
    transform: reduce ? [] : [{ scale: 1 + (pressScale - 1) * pressed.value }],
  }));
  return (
    <Pressable
      {...rest}
      style={wrapperStyle}
      onPress={e => {
        if (haptic === 'light') Haptics.toggle();
        else if (haptic === 'select') Haptics.tap();
        onPress?.(e);
      }}
      onPressIn={e => {
        downAt.current = Date.now();
        pressed.value = withSpring(1, Motion.spring.tactile);
        onPressIn?.(e);
      }}
      onPressOut={e => {
        const held = Date.now() - downAt.current;
        pressed.value = withDelay(Math.max(0, MIN_PRESS_MS - held), withSpring(0, Motion.spring.tactile));
        onPressOut?.(e);
      }}
    >
      <Animated.View style={[style, animated]}>{children}</Animated.View>
    </Pressable>
  );
};

/** How far a full-width row sinks: a button's 0.94 would make a row lurch. */
const ROW_PRESS_SCALE = 0.985;

interface TactileRowProps extends Omit<PressableProps, 'style'> {
  style?: StyleProp<ViewStyle>;
  wrapperStyle?: StyleProp<ViewStyle>;
  /** The pressed surface's colour; the glass step by default. */
  pressedColor?: string;
  haptic?: 'select' | 'light';
  /**
   * 1.76.0 (owner): false for song rows. A tap plays the song with no sink and no lit surface, and a row the finger
   * lands on as a scroll starts does not flash or bounce either.
   */
  feedback?: boolean;
  children: React.ReactNode;
}

/**
 * Tactile for rows and cards: the same spring and 70ms hold, but the press lights a surface step behind the
 * content (following the row's own radius) and sinks only 1.5%. A long press ticks before its handler runs.
 * Reduce Motion keeps the light and drops the sink.
 */
export const TactileRow: React.FC<TactileRowProps> = ({ style, wrapperStyle, pressedColor = Surface.control, haptic, feedback = true, children, onPress, onPressIn, onPressOut, onLongPress, ...rest }) => {
  const reduce = useReducedMotion();
  const pressed = useSharedValue(0);
  const downAt = useRef(0);
  const flat = StyleSheet.flatten(style);
  const radius = typeof flat?.borderRadius === 'number' ? flat.borderRadius : 0;
  const lift = useAnimatedStyle(() => ({ transform: reduce ? [] : [{ scale: 1 + (ROW_PRESS_SCALE - 1) * pressed.value }] }));
  const light = useAnimatedStyle(() => ({ opacity: pressed.value }));
  return (
    <Pressable
      {...rest}
      style={wrapperStyle}
      onPress={e => {
        if (haptic === 'light') Haptics.toggle();
        else if (haptic === 'select') Haptics.tap();
        onPress?.(e);
      }}
      onLongPress={onLongPress ? e => { Haptics.toggle(); onLongPress(e); } : undefined}
      onPressIn={e => {
        downAt.current = Date.now();
        if (feedback) pressed.value = withSpring(1, Motion.spring.tactile);
        onPressIn?.(e);
      }}
      onPressOut={e => {
        const held = Date.now() - downAt.current;
        if (feedback) pressed.value = withDelay(Math.max(0, MIN_PRESS_MS - held), withSpring(0, Motion.spring.tactile));
        onPressOut?.(e);
      }}
    >
      <Animated.View style={[style, lift]}>
        {feedback ? <Animated.View pointerEvents="none" style={[StyleSheet.absoluteFill, { backgroundColor: pressedColor, borderRadius: radius }, light]} /> : null}
        {children}
      </Animated.View>
    </Pressable>
  );
};

// ─── Swaps and morphs ──────────────────────────────────────────────────────

const swapEnter = (_v: EntryAnimationsValues) => {
  'worklet';
  const t = { duration: Motion.duration.base, easing: Motion.ease.decelerate };
  return {
    initialValues: { opacity: 0, transform: [{ translateY: 10 }] },
    animations: { opacity: withTiming(1, t), transform: [{ translateY: withTiming(0, t) }] },
  };
};

const swapExit = (_v: ExitAnimationsValues) => {
  'worklet';
  const t = { duration: Motion.duration.fast, easing: Motion.ease.accelerate };
  return {
    initialValues: { opacity: 1, transform: [{ translateY: 0 }] },
    animations: { opacity: withTiming(0, t), transform: [{ translateY: withTiming(-8, t) }] },
  };
};

// Song changes move sideways with the skip: next comes in from the right and
// the old line leaves to the left, previous the other way — the same
// direction the finger (or the button) went, so the change reads as travel.
const sideEnter = (direction: number) => (_v: EntryAnimationsValues) => {
  'worklet';
  const t = { duration: Motion.duration.slow, easing: Motion.ease.decelerate };
  return {
    initialValues: { opacity: 0, transform: [{ translateX: 28 * direction }] },
    animations: { opacity: withTiming(1, t), transform: [{ translateX: withTiming(0, t) }] },
  };
};

const sideExit = (direction: number) => (_v: ExitAnimationsValues) => {
  'worklet';
  const t = { duration: Motion.duration.base, easing: Motion.ease.accelerate };
  return {
    initialValues: { opacity: 1, transform: [{ translateX: 0 }] },
    animations: { opacity: withTiming(0, t), transform: [{ translateX: withTiming(-22 * direction, t) }] },
  };
};

/** The enter and exit a changing line uses; `direction` is a song change (1 forward, -1 back, 0 in place). */
export const useSwapAnimations = (direction = 0) => {
  const reduce = useReducedMotion();
  const sideways = direction === 1 || direction === -1;
  return {
    entering: reduce ? undefined : sideways ? sideEnter(direction) : swapEnter,
    exiting: reduce ? undefined : sideways ? sideExit(direction) : swapExit,
  };
};

/**
 * Text that changes in place (song title, artist): the old line lifts away,
 * the new one rises in — Allegra's swapVariants. Keyed by the text itself.
 */
export const SwapText: React.FC<TextProps & {
  children: string;
  /** A song change: 1 = forward, -1 = back (moves sideways), 0 or unset = rises in place. */
  direction?: number;
}> = ({ children, direction = 0, ...rest }) => {
  const { entering, exiting } = useSwapAnimations(direction);
  return (
    <Animated.Text key={children} entering={entering} exiting={exiting} {...rest}>
      {children}
    </Animated.Text>
  );
};

type IconName = React.ComponentProps<typeof Ionicons>['name'];

/**
 * An icon-font glyph centred exactly on its box. Android lays a Text line out with font padding above and below the
 * glyph, so an Ionicon sits a little off a glyph drawn on a canvas (the native play button). No padding and a line as
 * tall as the glyph puts both on the same centre.
 */
export const centredGlyph = (size: number): TextStyle => ({ lineHeight: size, includeFontPadding: false, textAlignVertical: 'center' });

/**
 * Two-state glyph (play ↔ pause, heart ↔ heart-outline) that morphs instead of
 * snapping: the outgoing glyph shrinks and turns away as the incoming one
 * springs up. One shared value, so rapid toggles retarget mid-flight.
 */
export const MorphIcon: React.FC<{
  on: boolean;
  onIcon: IconName;
  offIcon: IconName;
  size: number;
  color: string;
  offStyle?: StyleProp<TextStyle>;
  /** Applied to both glyphs (e.g. `centredGlyph(size)` to sit level with a canvas-drawn glyph beside it). */
  iconStyle?: StyleProp<TextStyle>;
}> = ({ on, onIcon, offIcon, size, color, offStyle, iconStyle }) => {
  const reduce = useReducedMotion();
  const progress = useSharedValue(on ? 1 : 0);
  useEffect(() => {
    progress.value = reduce ? withTiming(on ? 1 : 0, { duration: Motion.duration.instant }) : withSpring(on ? 1 : 0, Motion.spring.tactile);
  }, [on, reduce, progress]);
  const onStyle = useAnimatedStyle((): ViewStyle => ({
    opacity: progress.value,
    transform: [{ rotate: `${(1 - progress.value) * -45}deg` }, { scale: 0.6 + 0.4 * progress.value }],
  }));
  const offAnimated = useAnimatedStyle((): ViewStyle => ({
    opacity: 1 - progress.value,
    transform: [{ rotate: `${progress.value * 45}deg` }, { scale: 1 - 0.4 * progress.value }],
  }));
  return (
    <View style={{ width: size, height: size }}>
      <Animated.View style={[StyleSheet.absoluteFill, styles.center, offAnimated]}>
        <Ionicons name={offIcon} size={size} color={color} style={[iconStyle, offStyle]} />
      </Animated.View>
      <Animated.View style={[StyleSheet.absoluteFill, styles.center, onStyle]}>
        <Ionicons name={onIcon} size={size} color={color} style={iconStyle} />
      </Animated.View>
    </View>
  );
};

/** A glyph that leans in its direction of travel when tapped (skip ◀ ▶). */
const NUDGE_FADE = 0.55;

export const NudgeIcon: React.FC<{ name: IconName; size: number; color: string; direction: 1 | -1; trigger: number }> = ({ name, size, color, direction, trigger }) => {
  const reduceMotion = useReducedMotion();
  const x = useSharedValue(0);
  const fade = useSharedValue(1);
  useEffect(() => {
    if (trigger === 0) return;
    // Reduced motion collapses the nudge to a brief fade: the tap is still acknowledged, nothing moves.
    if (reduceMotion) {
      x.value = 0;
      fade.value = withSequence(
        withTiming(NUDGE_FADE, { duration: Motion.duration.instant }),
        withTiming(1, { duration: Motion.duration.fast }),
      );
    } else {
      fade.value = 1;
      x.value = withSequence(
        withTiming(direction * 9, { duration: Motion.duration.instant, easing: Motion.ease.decelerate }),
        withSpring(0, Motion.spring.tactile),
      );
    }
    return () => {
      // A nudge cut short (unmount, a new song) settles at rest instead of freezing off-centre.
      cancelAnimation(x);
      cancelAnimation(fade);
      x.value = 0;
      fade.value = 1;
    };
  }, [trigger, direction, x, fade, reduceMotion]);
  const style = useAnimatedStyle(() => ({ opacity: fade.value, transform: [{ translateX: x.value }] }));
  return (
    <Animated.View style={style}>
      <Ionicons name={name} size={size} color={color} />
    </Animated.View>
  );
};

const styles = StyleSheet.create({
  center: { alignItems: 'center', justifyContent: 'center' },
});
