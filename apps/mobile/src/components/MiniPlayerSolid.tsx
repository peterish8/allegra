/**
 * The Solid mini player (1.74.0, Settings → Player → Mini-player appearance): one opaque colour taken from the cover,
 * deep enough for white text (miniSolidColor), with no glow, glass or texture. A new song's colour fades in over
 * Motion.duration.tint on the UI thread. Read once per cover and cached, so playback ticks never re-read it; with no
 * cover, or while the colour is unknown, it is the theme's plain player surface.
 */
import React, { useEffect, useState } from 'react';
import { StyleSheet } from 'react-native';
import Animated, { interpolateColor, useAnimatedStyle, useReducedMotion, useSharedValue, withTiming } from 'react-native-reanimated';
import { Motion, ShellFrost } from '../constants/allegraTheme';
import { extractAlbumColors } from '../services/NativePalette';
import { LruMap } from '../utils/lruMap';
import { pickSolidSource, solidMiniColor } from './miniSolidColor';

/** Derived surface colours by cover. A cover with no usable colour stores null (the theme surface). */
const cache = new LruMap<string, string | null>(150);
const RETRY_MS = 1500;

/** The Solid surface colour for a cover: null for no cover or none read yet. Keeps the last colour while reading. */
export const useMiniSolidColor = (uri: string | null | undefined): string | null => {
  const [colour, setColour] = useState<string | null>(() => (uri ? cache.get(uri) ?? null : null));
  useEffect(() => {
    if (!uri) {
      setColour(null);
      return;
    }
    if (cache.has(uri)) {
      setColour(cache.get(uri) ?? null);
      return;
    }
    let cancelled = false;
    let timer: ReturnType<typeof setTimeout> | null = null;
    const attempt = (left: number) => extractAlbumColors(uri).then(palette => {
      if (cancelled) return;
      if (!palette && left > 0) {
        timer = setTimeout(() => attempt(left - 1), RETRY_MS);
        return;
      }
      const next = solidMiniColor(pickSolidSource(palette));
      // Only a palette that was read is remembered; a read that failed every try is asked again on the next mount.
      if (palette) cache.set(uri, next);
      setColour(next);
    });
    attempt(2);
    return () => {
      cancelled = true;
      if (timer) clearTimeout(timer);
    };
  }, [uri]);
  return colour;
};

export const MiniPlayerSolid: React.FC<{ uri?: string }> = ({ uri }) => {
  const target = useMiniSolidColor(uri) ?? ShellFrost.solid;
  const reduceMotion = useReducedMotion();
  const from = useSharedValue(target);
  const to = useSharedValue(target);
  const mix = useSharedValue(1);
  useEffect(() => {
    if (to.value === target) return;
    // Start from the colour on screen, so a song changed mid-fade does not snap back to the last target first.
    from.value = interpolateColor(mix.value, [0, 1], [from.value, to.value]) as string;
    to.value = target;
    if (reduceMotion) {
      mix.value = 1;
      return;
    }
    mix.value = 0;
    mix.value = withTiming(1, { duration: Motion.duration.tint, easing: Motion.ease.standard });
  }, [target, reduceMotion, from, to, mix]);
  const fill = useAnimatedStyle(() => ({ backgroundColor: interpolateColor(mix.value, [0, 1], [from.value, to.value]) }));
  return <Animated.View pointerEvents="none" style={[StyleSheet.absoluteFill, fill]} />;
};
