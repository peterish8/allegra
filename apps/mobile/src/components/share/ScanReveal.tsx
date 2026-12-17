/**
 * A scanned code becoming the song (owner, 2026-12-17: "the code is becoming as the song", then "could we play
 * this", and a tap plays it). The moment a code reads, a copy of it lies exactly over the camera's frame; the camera
 * dims, the bars fold one by one into the logo, and the logo waits there with a slow beat while LuvLyrics looks the
 * code up. When the answer lands the logo opens into the cover, which travels up to the middle of the screen, and the
 * name and the question arrive under it: Play (or Open for a playlist), Save, and Scan another.
 *
 * One box carries the logo and then the cover, so nothing jumps: it only moves and scales (transform and opacity on the
 * UI thread, every time from the Motion tokens). No blur, no shader: cheap on an old phone. With Reduce Motion the
 * code fades, and the cover and words fade in where they rest.
 */
import React, { useEffect, useRef } from 'react';
import { StyleSheet, useWindowDimensions, View } from 'react-native';
import Animated, {
  cancelAnimation, interpolate, useAnimatedStyle, useReducedMotion, useSharedValue, withDelay, withRepeat,
  withSequence, withTiming, type SharedValue,
} from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import Svg, { Path } from 'react-native-svg';
import { CODE_WIDTH, encodeLuvCode, LUV_LOGO_PATH, luvCodeLayout, type LuvCodePayload } from '@shared/luvCode';
import Artwork from '../allegra/Artwork';
import { Motion, Radius, Signal, Surface } from '../../constants/allegraTheme';
import { resultCover, resultSubtitle, resultTitle, type ScanResult } from '../../services/share/scanResolve';
import { Button, Control, GUTTER, Space, Text, TextButton } from '../../ui';

export type SaveState = 'idle' | 'saving' | 'saved' | 'signed-out' | 'failed';

/** Where the camera's frame sits on the screen. */
export interface FrameRect { x: number; y: number; width: number; height: number }

interface Props {
  payload: LuvCodePayload;
  frame: FrameRect;
  /** Null while the lookup runs. */
  result: ScanResult | null;
  save: SaveState;
  onSave: () => void;
  onOpen: () => void;
  onAgain: () => void;
}

/** The box around the logo in code units (luvCodeLayout's mark: radius 31 around 52, 50). */
const MARK = { x: 21, y: 19, size: 62 };
const BAR_COUNT = 25;
/** The whole fold: every bar's own fold, staggered right to left. */
const FOLD_MS = Motion.duration.revealBars + Motion.duration.revealStagger * (BAR_COUNT - 1);
/** How dark the camera gets behind the reveal. */
const SCRIM = 0.92;

/** Height the bottom dock takes: a note line, Play, Save, Scan another and their gaps. */
const DOCK_H = 20 + Control.target * 3 + Space.sm * 3 + Space.lg;
/** Height of the title (two lines), artist and the question under the cover. */
const WORDS_H = 140;
const MIN_COVER = 96;

const saveLabel = (state: SaveState): string => {
  if (state === 'saved') return 'Saved';
  if (state === 'saving') return 'Saving…';
  return 'Save';
};

const saveNote = (state: SaveState): string | null =>
  state === 'signed-out' ? 'Sign in (profile menu, Settings) to save playlists to your library.'
    : state === 'failed' ? 'Could not save it. Try again in a moment.' : null;

/** One bar folding into the logo: it shrinks to a dot and fades, the bars nearest the logo last. */
const FoldBar: React.FC<{ index: number; x: number; y: number; width: number; height: number; fold: SharedValue<number>; reduce: boolean }> = ({ index, x, y, width, height, fold, reduce }) => {
  // fold runs 0..1 over FOLD_MS; this bar's own window starts later the nearer it is to the logo.
  const start = (Motion.duration.revealStagger * (BAR_COUNT - 1 - index)) / FOLD_MS;
  const span = Motion.duration.revealBars / FOLD_MS;
  const style = useAnimatedStyle(() => {
    const t = Math.min(1, Math.max(0, (fold.value - start) / span));
    return {
      opacity: 1 - t,
      transform: reduce ? [] : [{ translateX: -t * width * 2 }, { scaleY: 1 - t * (1 - width / height) }] as const,
    };
  });
  return <Animated.View style={[{ position: 'absolute', left: x, top: y, width, height, borderRadius: width / 2, backgroundColor: Signal.ink }, style]} />;
};

export const ScanReveal: React.FC<Props> = ({ payload, frame, result, save, onSave, onOpen, onAgain }) => {
  const reduce = useReducedMotion();
  const insets = useSafeAreaInsets();
  const { width: screenW, height: screenH } = useWindowDimensions();
  const scrim = useSharedValue(0);
  const fold = useSharedValue(0);
  const beat = useSharedValue(0);
  const open = useSharedValue(0);
  const words = useSharedValue(0);
  const shown = useRef(Date.now());

  // The code folds away as soon as it reads; the logo then beats until the lookup answers.
  useEffect(() => {
    // Reduce Motion: the dark backdrop and the logo appear at once, with no fold and no beat.
    if (reduce) { scrim.value = SCRIM; fold.value = 1; return undefined; }
    scrim.value = withTiming(SCRIM, { duration: Motion.duration.base, easing: Motion.ease.decelerate });
    fold.value = withTiming(1, { duration: FOLD_MS, easing: Motion.ease.linear });
    beat.value = withDelay(FOLD_MS, withRepeat(withSequence(
      withTiming(1, { duration: Motion.duration.luvsHeartIn * 2, easing: Motion.ease.decelerate }),
      withTiming(0, { duration: Motion.duration.luvsHeartHold, easing: Motion.ease.standard }),
      withTiming(0, { duration: Motion.duration.slow }),
    ), -1, false));
    return () => { cancelAnimation(beat); };
  }, [reduce, scrim, fold, beat]);

  // The answer: the logo opens into the cover and rises, then the words arrive.
  useEffect(() => {
    if (!result) return;
    cancelAnimation(beat);
    // Reduce Motion: the cover and the words are simply there.
    if (reduce) { beat.value = 0; open.value = 1; words.value = 1; return; }
    beat.value = withTiming(0, { duration: Motion.duration.fast });
    // The cover opens as the last bars fold, never later: a slow lookup has already let the fold finish.
    const wait = Math.max(0, FOLD_MS - Motion.duration.base - (Date.now() - shown.current));
    open.value = withDelay(wait, withTiming(1, { duration: Motion.duration.revealCover, easing: Motion.ease.morph }));
    words.value = withDelay(wait + Motion.duration.revealCover * 0.6, withTiming(1, { duration: Motion.duration.revealWords, easing: Motion.ease.decelerate }));
  }, [result, reduce, beat, open, words]);

  const k = frame.width / CODE_WIDTH;
  const levels = encodeLuvCode(payload);
  const bars = levels ? luvCodeLayout(levels).bars : [];
  // Short screens: the cover shrinks so the words always end above the action dock.
  const topLimit = insets.top + Space.xl;
  const wordsBottom = screenH - insets.bottom - DOCK_H - Space.md;
  const coverRoom = wordsBottom - WORDS_H - Space.lg - topLimit;
  const cover = Math.max(MIN_COVER, Math.min(screenW * 0.56, 240, coverRoom));
  const coverX = (screenW - cover) / 2;
  const coverY = Math.max(topLimit, Math.min(Math.max(insets.top + Space.xxl * 2, screenH * 0.36 - cover / 2), wordsBottom - WORDS_H - Space.lg - cover));
  // Where the logo is in the camera's frame, relative to where the cover comes to rest.
  const logoSize = MARK.size * k;
  const fromX = frame.x + (MARK.x + MARK.size / 2) * k - (coverX + cover / 2);
  const fromY = frame.y + (MARK.y + MARK.size / 2) * k - (coverY + cover / 2);
  const fromScale = logoSize / cover;

  const scrimStyle = useAnimatedStyle(() => ({ opacity: scrim.value }));
  const card = useAnimatedStyle(() => ({
    opacity: 1 - fold.value,
    transform: reduce ? [] : [{ scale: 1 - 0.04 * fold.value }] as const,
  }));
  const box = useAnimatedStyle(() => {
    const t = reduce ? 1 : open.value;
    const pulse = 1 + 0.1 * beat.value;
    return {
      transform: [
        { translateX: interpolate(t, [0, 1], [fromX, 0]) },
        { translateY: interpolate(t, [0, 1], [fromY, 0]) },
        { scale: interpolate(t, [0, 1], [fromScale, 1]) * pulse },
      ] as const,
    };
  });
  const logo = useAnimatedStyle(() => ({
    opacity: reduce ? 1 - open.value : interpolate(open.value, [0, 0.55], [1, 0], 'clamp'),
  }));
  const art = useAnimatedStyle(() => ({
    opacity: reduce ? open.value : interpolate(open.value, [0.15, 0.7], [0, 1], 'clamp'),
  }));
  const wordsStyle = useAnimatedStyle(() => ({
    opacity: words.value,
    transform: reduce ? [] : [{ translateY: (1 - words.value) * Space.lg }],
  }));

  const note = saveNote(save);
  const song = result?.kind !== 'playlist';
  return (
    <View style={StyleSheet.absoluteFill} accessibilityViewIsModal>
      <Animated.View pointerEvents="none" style={[StyleSheet.absoluteFill, { backgroundColor: Surface.scrim }, scrimStyle]} />

      {/* The code as the camera saw it, laid over the frame, folding away. */}
      <Animated.View pointerEvents="none" style={[styles.card, { left: frame.x, top: frame.y, width: frame.width, height: frame.height, borderRadius: 14 * k }, card]}>
        {bars.map((bar, i) => (
          <FoldBar key={i} index={i} x={bar.x * k} y={bar.y * k} width={bar.width * k} height={bar.height * k} fold={fold} reduce={reduce} />
        ))}
      </Animated.View>

      {/* The logo, then the cover: one box that moves from the code to the middle of the screen. */}
      <Animated.View pointerEvents="none" style={[{ position: 'absolute', left: coverX, top: coverY, width: cover, height: cover }, box]}>
        <Animated.View style={[StyleSheet.absoluteFill, styles.art, art]}>
          {result ? <Artwork uri={resultCover(result)} title={resultTitle(result)} size={cover} style={StyleSheet.absoluteFill} /> : null}
        </Animated.View>
        <Animated.View style={[StyleSheet.absoluteFill, logo]}>
          <Svg width={cover} height={cover} viewBox={`${MARK.x} ${MARK.y} ${MARK.size} ${MARK.size}`}>
            <Path d={LUV_LOGO_PATH} fill={Signal.ink} fillRule="evenodd" />
          </Svg>
        </Animated.View>
      </Animated.View>

      {result ? (
        <Animated.View style={[styles.words, { top: coverY + cover + Space.lg }, wordsStyle]} accessibilityLiveRegion="polite">
          <Text variant="page" align="center" numberOfLines={2}>{resultTitle(result)}</Text>
          <Text variant="secondary" tone="secondary" align="center" numberOfLines={1}>{resultSubtitle(result)}</Text>
          <Text variant="lead" align="center" style={styles.question}>{song ? 'Play this song?' : 'Open this playlist?'}</Text>
        </Animated.View>
      ) : null}

      {result ? (
        <Animated.View style={[styles.actions, { paddingBottom: insets.bottom + Space.lg }, wordsStyle]}>
          {note ? <Text variant="secondary" tone="secondary" align="center">{note}</Text> : null}
          <Button block label={song ? 'Play' : 'Open playlist'} icon={song ? 'play' : 'albums-outline'} variant="primary" style={styles.action} onPress={onOpen} />
          <Button block label={saveLabel(save)} icon={save === 'saved' ? 'checkmark' : 'add'} variant="secondary" style={styles.action}
            disabled={save === 'saving' || save === 'saved'} onPress={onSave} />
          <TextButton label="Scan another" onPress={onAgain} />
        </Animated.View>
      ) : null}
    </View>
  );
};

const styles = StyleSheet.create({
  card: { position: 'absolute', backgroundColor: Signal.accentDeep, overflow: 'hidden' },
  art: { overflow: 'hidden', borderRadius: Radius.art },
  words: { position: 'absolute', left: GUTTER, right: GUTTER, alignItems: 'center', gap: Space.xs },
  question: { marginTop: Space.md },
  actions: { position: 'absolute', left: GUTTER, right: GUTTER, bottom: 0, gap: Space.sm, alignItems: 'stretch' },
  action: { minHeight: Control.target },
});
