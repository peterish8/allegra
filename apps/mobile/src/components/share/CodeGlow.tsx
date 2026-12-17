/**
 * The light around a share code (owner, 2026-12-17: "the code background should have a proper animated glow"): a soft
 * pool of the code's own colour breathes behind it, and a thin band of light crosses the code now and then, like a
 * card catching the light. Drawn once and only moved (opacity and transform on the UI thread), so it costs next to
 * nothing on an old phone. Reduced motion and Battery Saver keep the glow still; a low-end phone skips the crossing.
 * Only the sheet shows this: the picture that is shared is the plain code.
 */
import React, { useEffect } from 'react';
import { StyleSheet, View } from 'react-native';
import Animated, { cancelAnimation, useAnimatedStyle, useReducedMotion, useSharedValue, withRepeat, withSequence, withTiming } from 'react-native-reanimated';
import Svg, { Defs, Ellipse, RadialGradient, Stop } from 'react-native-svg';
import { LinearGradient } from 'expo-linear-gradient';
import { CODE_HEIGHT, CODE_WIDTH } from '@shared/luvCode';
import { Glass, Motion } from '../../constants/allegraTheme';
import { usePerformanceTier } from '../../utils/performanceTier';
import { useBatterySaver } from '../../utils/batterySaver';

/** How far the glow reaches past the code, as a share of the code's height. */
const REACH = 0.55;
/** The crossing band's width, as a share of the code's width. */
const BAND = 0.3;

interface Props {
  width: number;
  /** The glow's colour: the code's own tint, lifted (any CSS colour). */
  color: string;
  children: React.ReactNode;
}

export const CodeGlow: React.FC<Props> = ({ width, color, children }) => {
  const reduce = useReducedMotion();
  const saver = useBatterySaver();
  const low = usePerformanceTier() === 'low';
  const still = reduce || saver;
  const height = (width * CODE_HEIGHT) / CODE_WIDTH;
  const reach = height * REACH;
  const radius = (14 * width) / CODE_WIDTH;

  const breath = useSharedValue(0);
  const sweep = useSharedValue(0);
  useEffect(() => {
    if (reduce) { breath.value = 0.5; sweep.value = 0; return undefined; }
    if (saver) { breath.value = 0.5; sweep.value = 0; return undefined; }
    breath.value = withRepeat(withTiming(1, { duration: Motion.duration.codeBreath, easing: Motion.ease.standard }), -1, true);
    if (!low) {
      sweep.value = withRepeat(withSequence(
        withTiming(1, { duration: Motion.duration.codeSweep, easing: Motion.ease.standard }),
        withTiming(1, { duration: Motion.duration.codeRest }),
      ), -1, false);
    }
    return () => { cancelAnimation(breath); cancelAnimation(sweep); };
  }, [reduce, saver, low, breath, sweep]);

  const glow = useAnimatedStyle(() => ({
    opacity: 0.55 + 0.45 * breath.value,
    transform: [{ scaleX: 0.97 + 0.06 * breath.value }, { scaleY: 0.9 + 0.2 * breath.value }] as const,
  }));
  const band = useAnimatedStyle(() => ({
    opacity: sweep.value > 0 && sweep.value < 1 ? 1 : 0,
    transform: [{ translateX: -width * BAND + sweep.value * width * (1 + BAND) }, { skewX: '-18deg' }] as const,
  }));

  return (
    <View style={{ width, height, marginVertical: reach / 2 }}>
      <Animated.View pointerEvents="none" style={[{ position: 'absolute', left: -reach, top: -reach, width: width + reach * 2, height: height + reach * 2 }, glow]}>
        <Svg width="100%" height="100%">
          <Defs>
            <RadialGradient id="codeGlow" cx="50%" cy="50%" rx="50%" ry="50%">
              <Stop offset="0.35" stopColor={color} stopOpacity={0.85} />
              <Stop offset="0.7" stopColor={color} stopOpacity={0.3} />
              <Stop offset="1" stopColor={color} stopOpacity={0} />
            </RadialGradient>
          </Defs>
          <Ellipse cx="50%" cy="50%" rx="50%" ry="50%" fill="url(#codeGlow)" />
        </Svg>
      </Animated.View>
      {children}
      {still || low ? null : (
        <View pointerEvents="none" style={[StyleSheet.absoluteFill, { borderRadius: radius, overflow: 'hidden' }]}>
          <Animated.View style={[styles.band, { width: width * BAND }, band]}>
            <LinearGradient start={{ x: 0, y: 0.5 }} end={{ x: 1, y: 0.5 }} style={StyleSheet.absoluteFill}
              colors={Glass.codeSweep} />
          </Animated.View>
        </View>
      )}
    </View>
  );
};

const styles = StyleSheet.create({
  band: { position: 'absolute', top: 0, bottom: 0, left: 0 },
});
