/**
 * Echo Music's "Glow animated" background, ported line for line from
 * Player.kt / MiniPlayer.kt (PlayerBackgroundStyle.GLOW_ANIMATED):
 *
 *   - near-black base (#050505)
 *   - radial glows (six on the player, four on the mini player since 1.76.0) whose colours
 *     walk through the cover's palette — rotatedColorAt(i) lerps between
 *     neighbouring palette entries as `progress` runs 0→1 over 20s, linear
 *   - each glow's centre and radius drift on a sine: oscillate(min, max, phase)
 *   - a new song's palette cross-fades in over 1200ms (Echo's AnimatedContent)
 *
 * Drawn with Skia; only the gradient uniforms change per frame. The frame cap,
 * canvas density and rest rule come from the visual budget (device tier,
 * Battery Saver, playback), and it stops when `active` is false.
 */
import React, { useCallback, useEffect, useMemo, useState } from 'react';
import { LayoutChangeEvent, StyleSheet, View } from 'react-native';
import { Canvas, Fill, RadialGradient, Rect, vec } from '@shopify/react-native-skia';
import { Easing, useDerivedValue, useFrameCallback, useReducedMotion, useSharedValue, withTiming } from 'react-native-reanimated';
import type { FrameInfo } from 'react-native-reanimated';
import { useVisualBudget } from '../../hooks/useVisualBudget';

import { Blob, BASE, CYCLE_S, FADE_MS, liftColor, MINI_BLOBS, MINI_CYCLE_S, oscillate, PLAYER_BLOBS, rgba, rotatedColorAt, shouldAdvanceGlow, toRgb } from './glowMath';

const styles = StyleSheet.create({
  clip: { overflow: 'hidden' },
});

const GlowBlob: React.FC<{
  blob: Blob;
  index: number;
  width: number;
  height: number;
  progress: { value: number };
  from: { value: number[][] };
  to: { value: number[][] };
  mix: { value: number };
}> = ({ blob, index, width, height, progress, from, to, mix }) => {
  const center = useDerivedValue(() => vec(width * oscillate(blob.ox, progress.value), height * oscillate(blob.oy, progress.value)));
  const radius = useDerivedValue(() => Math.max(1, width * (typeof blob.r === 'number' ? blob.r : oscillate(blob.r, progress.value))));
  const colors = useDerivedValue(() => {
    const p = progress.value;
    const next = rotatedColorAt(to.value, index, p);
    const prev = from.value.length > 0 ? rotatedColorAt(from.value, index, p) : next;
    const m = mix.value;
    const c = liftColor([prev[0] + (next[0] - prev[0]) * m, prev[1] + (next[1] - prev[1]) * m, prev[2] + (next[2] - prev[2]) * m], blob.lift ?? 0);
    return [...blob.alphas.map(a => rgba(c, a)), rgba(c, 0)];
  });
  return (
    <Rect x={0} y={0} width={width} height={height}>
      <RadialGradient c={center} r={radius} colors={colors} />
    </Rect>
  );
};

interface GlowBackgroundProps {
  /** The cover's glow palette (extractGlowColors). Empty = base only. */
  colors: string[];
  variant?: 'player' | 'mini';
  /** Stops the loop when hidden. */
  active?: boolean;
}

const GlowBackground: React.FC<GlowBackgroundProps> = ({ colors, variant = 'player', active = true }) => {
  const [size, setSize] = useState({ width: 0, height: 0 });
  const onLayout = (e: LayoutChangeEvent) => {
    const { width, height } = e.nativeEvent.layout;
    if (Math.round(width) !== Math.round(size.width) || Math.round(height) !== Math.round(size.height)) setSize({ width, height });
  };

  const palette = useMemo(() => colors.map(toRgb), [colors]);
  const reduceMotion = useReducedMotion();
  const from = useSharedValue<number[][]>([]);
  const to = useSharedValue<number[][]>(palette);
  const mix = useSharedValue(1);
  useEffect(() => {
    if (palette.length === 0) return;
    from.value = to.value;
    to.value = palette;
    mix.value = reduceMotion ? 1 : 0;
    if (!reduceMotion) mix.value = withTiming(1, { duration: FADE_MS, easing: Easing.linear });
  }, [palette, reduceMotion, from, to, mix]);

  // progress: 0→1 every 20s (9s on the mini player), linear, restarting (Echo's infiniteRepeatable tween).
  const cycle = variant === 'mini' ? MINI_CYCLE_S : CYCLE_S;
  const budget = useVisualBudget();
  const minStep = useSharedValue(budget.minStepSeconds);
  useEffect(() => {
    minStep.value = budget.minStepSeconds;
  }, [budget.minStepSeconds, minStep]);
  const progress = useSharedValue(0);
  const pending = useSharedValue(0);
  const tick = useCallback((info: FrameInfo) => {
    'worklet';
    pending.value += Math.min(info.timeSincePreviousFrame ?? 16, 66) / 1000;
    if (pending.value < minStep.value) return;
    progress.value = (progress.value + pending.value / cycle) % 1;
    pending.value = 0;
  }, [cycle, minStep, pending, progress]);
  const frame = useFrameCallback(tick, false);
  const running = shouldAdvanceGlow(active, budget.running, reduceMotion);
  useEffect(() => {
    frame.setActive(running);
  }, [running, frame]);

  const blobs = variant === 'mini' ? MINI_BLOBS : PLAYER_BLOBS;
  const { width, height } = size;
  // The glows are soft gradients, so every surface is drawn tiny and scaled up
  // (GLOW_PIXELS_PER_POINT): six full-screen radial gradients redrawn every
  // frame under the lyrics were the heaviest thing on the GPU there, and the
  // mini player's glow redrew ~160k pixels a frame on every tab.
  const scale = budget.glowScale;
  const cw = Math.max(1, Math.round(width * scale));
  const ch = Math.max(1, Math.round(height * scale));
  return (
    <View style={[StyleSheet.absoluteFill, styles.clip]} pointerEvents="none" onLayout={onLayout}>
      {width > 0 && height > 0 ? (
        // The transform lives on a wrapper: Skia's Canvas doesn't forward it on every platform.
        <View style={{ width: cw, height: ch, transform: [{ translateX: (width - cw) / 2 }, { translateY: (height - ch) / 2 }, { scale: 1 / scale }] }}>
          <Canvas style={{ width: cw, height: ch }}>
            <Fill color={BASE} />
            {blobs.map((blob, i) => (
              <GlowBlob key={i} blob={blob} index={i} width={cw} height={ch} progress={progress} from={from} to={to} mix={mix} />
            ))}
          </Canvas>
        </View>
      ) : null}
    </View>
  );
};

export default React.memo(GlowBackground);
