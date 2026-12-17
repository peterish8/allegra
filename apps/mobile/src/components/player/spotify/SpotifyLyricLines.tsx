/**
 * The stacked layout's lyric lines, on the lyrics colour: lines already sung in white, the one being sung in
 * full white, the ones still to come in dark ink. The sung line is worked out on the UI thread from the shared
 * position, so the list re-renders once per line, not on every position report.
 *
 * `card` is the small window under the controls: it follows the song and takes no touches (a tap on the card
 * opens the full lyrics). `full` is the full lyrics: it scrolls, a tap on a line plays from there, and after a
 * touch it stops following the song for a few seconds.
 */
import React, { useCallback, useEffect, useMemo, useRef } from 'react';
import { LayoutChangeEvent, NativeScrollEvent, NativeSyntheticEvent, ScrollView, StyleSheet, Text, View } from 'react-native';
import { useReducedMotion } from 'react-native-reanimated';
import { SpotifyInk, SpotifyMetrics, SpotifyMotion, SpotifyType } from '../../../constants/spotifyPlayerTheme';
import { Tactile } from '../../allegra/motion';
import { isPlainLyrics, lineStart, lineState, type LineState, type TimedLine } from './lyricLines';
import { useSungLine } from './useSungLine';

/** A lyric line as the player has it: its start (seconds), its words and any word times. */
export type ShownLine = TimedLine;

interface Props {
  lines: readonly ShownLine[];
  variant: 'card' | 'full';
  /** Whether anyone can see the lines; hidden lines stop following the song. */
  live: boolean;
  onLineTap?: (timestamp: number) => void;
  /** Extra space under the last line (the full lyrics' footer sits over the list). */
  bottomInset?: number;
  topInset?: number;
}

const INK: Record<LineState, string> = {
  sung: SpotifyInk.sung,
  singing: SpotifyInk.bright,
  upcoming: SpotifyInk.upcoming,
};

const SpotifyLyricLines: React.FC<Props> = ({ lines, variant, live, onLineTap, bottomInset = 0, topInset = 0 }) => {
  const reduceMotion = useReducedMotion();
  // Blank spacer lines (an intro before the first words) have nothing to show.
  const shown = useMemo(() => lines.filter(line => line.text.trim().length > 0), [lines]);
  const timestamps = useMemo(() => shown.map(lineStart), [shown]);
  const plain = isPlainLyrics(timestamps);

  const active = useSungLine(timestamps, live && !plain);

  // Following the song: the sung line rests a little way down the window.
  const scroll = useRef<ScrollView>(null);
  const tops = useRef<number[]>([]);
  const viewport = useRef(0);
  const touchedAt = useRef(0);
  const anchor = variant === 'card' ? SpotifyMetrics.cardAnchor : SpotifyMetrics.fullAnchor;
  const follow = useCallback((index: number, animated: boolean) => {
    if (index < 0 || Date.now() - touchedAt.current < SpotifyMotion.followPauseMs) return;
    const top = tops.current[index];
    if (top === undefined) return;
    scroll.current?.scrollTo({ y: Math.max(0, top - viewport.current * anchor), animated: animated && !reduceMotion });
  }, [anchor, reduceMotion]);
  useEffect(() => { if (live) follow(active, true); }, [active, live, follow]);
  // A new song starts from the top. The same song's lyrics arriving again (a refresh, a lyrics update) keep their
  // place: lines whose size didn't change never report their layout again, so their tops have to stay.
  const songKey = useMemo(() => shown.map(line => line.text).join('\n'), [shown]);
  useEffect(() => {
    tops.current = [];
    scroll.current?.scrollTo({ y: 0, animated: false });
  }, [songKey]);

  const onLineLayout = (index: number) => (e: LayoutChangeEvent) => {
    tops.current[index] = e.nativeEvent.layout.y;
    if (index === active) follow(index, false);
  };
  const onTouch = useCallback(() => { touchedAt.current = Date.now(); }, []);
  const onScrollEnd = useCallback((_e: NativeSyntheticEvent<NativeScrollEvent>) => { touchedAt.current = Date.now(); }, []);

  const lineStyle = variant === 'card' ? styles.cardLine : styles.fullLine;
  return (
    <ScrollView
      ref={scroll}
      scrollEnabled={variant === 'full'}
      showsVerticalScrollIndicator={false}
      onLayout={e => { viewport.current = e.nativeEvent.layout.height; }}
      onScrollBeginDrag={onTouch}
      onMomentumScrollEnd={onScrollEnd}
      contentContainerStyle={{ paddingTop: topInset, paddingBottom: bottomInset }}
      pointerEvents={variant === 'card' ? 'none' : 'auto'}
    >
      {shown.map((line, index) => {
        const color = plain ? SpotifyInk.bright : INK[lineState(index, active, plain)];
        const text = <Text style={[lineStyle, { color }]}>{line.text}</Text>;
        return (
          <View key={`${index}:${line.timestamp}`} onLayout={onLineLayout(index)} style={styles.line}>
            {variant === 'full' && onLineTap && !plain ? (
              <Tactile onPress={() => onLineTap(timestamps[index])} accessibilityRole="button" accessibilityLabel={line.text} accessibilityHint="Plays from this line">
                {text}
              </Tactile>
            ) : text}
          </View>
        );
      })}
    </ScrollView>
  );
};

const styles = StyleSheet.create({
  line: { paddingBottom: SpotifyMetrics.lineGap },
  cardLine: { ...SpotifyType.cardLine },
  fullLine: { ...SpotifyType.fullLine },
});

export default SpotifyLyricLines;
