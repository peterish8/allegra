/**
 * The stacked layout's progress line: thin, white fill, a small white dot at the playhead, times under it.
 * The dragging, tapping and "hold the finger's value until the seek lands" all come from AppleSlider, the same
 * slider the regular player uses; this only draws it thinner and adds the dot and the times.
 */
import React, { useCallback, useEffect, useRef, useState } from 'react';
import { LayoutChangeEvent, StyleSheet, Text, View } from 'react-native';
import Animated, { DerivedValue, runOnJS, useAnimatedReaction, useAnimatedStyle, useDerivedValue, useSharedValue } from 'react-native-reanimated';
import { SpotifyInk, SpotifyMetrics, SpotifyMotion, SpotifyType } from '../../../constants/spotifyPlayerTheme';
import { durationSV, formatTimeSV, isSeeking, positionSV } from '../../../playback/positionBus';
import AppleSlider from '../AppleSlider';

interface Props {
  onSeek: (seconds: number) => unknown;
}

/** The slider's touch band is 28 tall with the line in its middle; the dot sits on that line. */
const BAND = 28;

const Times: React.FC<{ display: DerivedValue<number> }> = ({ display }) => {
  const [times, setTimes] = useState(['0:00', '0:00']);
  useAnimatedReaction(
    () => {
      const d = durationSV.value;
      return `${formatTimeSV(display.value * d)}|${formatTimeSV(d)}`;
    },
    (next, prev) => {
      if (next !== prev) runOnJS(setTimes)(next.split('|'));
    },
  );
  return (
    <View style={styles.times}>
      <Text style={styles.time}>{times[0]}</Text>
      <Text style={styles.time}>{times[1]}</Text>
    </View>
  );
};

const Thumb: React.FC<{ display: DerivedValue<number>; width: DerivedValue<number> }> = ({ display, width }) => {
  const style = useAnimatedStyle(() => ({
    opacity: width.value > 0 ? 1 : 0,
    transform: [{ translateX: display.value * width.value - SpotifyMetrics.thumb / 2 }],
  }));
  return <Animated.View pointerEvents="none" style={[styles.thumb, style]} />;
};

const SpotifyScrubber: React.FC<Props> = ({ onSeek }) => {
  const widthSV = useSharedValue(0);
  const width = useDerivedValue(() => widthSV.value);
  const progress = useDerivedValue(() => (durationSV.value > 0 ? positionSV.value / durationSV.value : 0));
  // One release timer at a time: an earlier seek's timer must not let go while a later seek is still landing.
  const release = useRef<ReturnType<typeof setTimeout> | null>(null);
  useEffect(() => () => { if (release.current) clearTimeout(release.current); }, []);
  const seek = useCallback(async (fraction: number) => {
    const seconds = fraction * durationSV.value;
    if (release.current) clearTimeout(release.current);
    release.current = null;
    isSeeking.value = true;
    positionSV.value = seconds;
    try {
      await onSeek(seconds);
    } catch {
      // The player shows its own error line; the slider only has to let go.
    } finally {
      if (release.current) clearTimeout(release.current);
      release.current = setTimeout(() => { release.current = null; isSeeking.value = false; }, SpotifyMotion.seekSettleMs);
    }
  }, [onSeek]);
  const onLayout = useCallback((e: LayoutChangeEvent) => { widthSV.value = e.nativeEvent.layout.width; }, [widthSV]);

  return (
    <View onLayout={onLayout}>
      <AppleSlider
        progress={progress}
        onCommit={seek}
        height={SpotifyMetrics.track}
        accessibilityLabel="Song position"
        renderBelow={display => (
          <>
            <Thumb display={display} width={width} />
            <Times display={display} />
          </>
        )}
      />
    </View>
  );
};

const styles = StyleSheet.create({
  thumb: {
    position: 'absolute',
    left: 0,
    top: (BAND - SpotifyMetrics.thumb) / 2,
    width: SpotifyMetrics.thumb,
    height: SpotifyMetrics.thumb,
    borderRadius: SpotifyMetrics.thumb / 2,
    backgroundColor: SpotifyInk.bright,
  },
  times: { flexDirection: 'row', justifyContent: 'space-between' },
  time: { ...SpotifyType.time, color: SpotifyInk.soft },
});

export default SpotifyScrubber;
