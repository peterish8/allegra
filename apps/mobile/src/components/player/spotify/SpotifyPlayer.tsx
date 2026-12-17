/**
 * Settings → Player → Player layout → Spotify: the Now Playing screen as one stacked column, the way Spotify lays
 * it out. A big square cover under a slim header, the title and artist with the heart beside them, a thin
 * progress line, the transport row (shuffle, previous, a white play button, next, repeat), a row of extras
 * (devices, sleep timer, share, Up next) and a lyrics card in the cover's colour that opens the full lyrics.
 *
 * Only the look is new. Every action calls the same player functions the regular layout uses, and the player
 * screen keeps its gestures (swipe down to close, swipe up for lyrics, swipe the cover to skip, double-tap the
 * cover to seek), its sheets, Up next and ambient mode. The screen puts its cover gestures over `geometry`'s
 * square, which is exactly where this draws the cover.
 */
import { Ionicons, MaterialCommunityIcons } from '@expo/vector-icons';
import { LinearGradient } from 'expo-linear-gradient';
import React, { useEffect, useMemo, useState } from 'react';
import { ActivityIndicator, ScrollView, StyleSheet, Text, useWindowDimensions, View } from 'react-native';
import Animated, { FadeIn, SharedValue, useAnimatedStyle, useReducedMotion } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Motion, Space } from '../../../constants/allegraTheme';
import { SpotifyInk, SpotifyMetrics, SpotifyType } from '../../../constants/spotifyPlayerTheme';
import { usePlaybackStatus } from '../../../hooks/usePlaybackStatus';
import type { CanvasArtwork } from '../../../services/canvas/types';
import { usePlaybackModesStore } from '../../../store/playbackModesStore';
import Artwork from '../../allegra/Artwork';
import { MorphIcon, Tactile } from '../../allegra/motion';
import { useArtworkPalette } from '../../allegra/useArtworkPalette';
import CanvasVideoLayer from '../../CanvasVideoLayer';
import SpotifyLyricLines, { type ShownLine } from './SpotifyLyricLines';
import SpotifyScrubber from './SpotifyScrubber';
import { spotifyRoom } from './spotifyRoom';
import { useSungLine } from './useSungLine';
import { lineStart } from './lyricLines';
import type { SpotifyGeometry } from './spotifyLayout';

export interface SpotifyPlayerProps {
  geometry: SpotifyGeometry;
  title?: string;
  artist?: string;
  coverUri?: string;
  /** The cover arriving during a swipe to the next or previous song. */
  incomingCoverUri?: string;
  /** Colours to fall back on while the cover's own are read. */
  gradientColors?: string[];
  stageX: SharedValue<number>;
  canvas: CanvasArtwork | null;
  playing: boolean;
  liked: boolean;
  likeSaving: boolean;
  lines: readonly ShownLine[];
  /** The lyrics card follows the song only while it is on screen. */
  lyricsLive: boolean;
  together: number | null;
  sleepText: string | null;
  onClose: () => void;
  onMore: () => void;
  onTogether: () => void;
  onToggleLike: () => void;
  onTogglePlay: () => void;
  onRetry: () => void;
  onNext: () => void;
  onPrevious: () => void;
  onSeek: (seconds: number) => unknown;
  onAlbum: () => void;
  onArtist?: () => void;
  onDevices: () => void;
  onTimer: () => void;
  onShare: () => void;
  onQueue: () => void;
  onOpenLyrics: () => void;
  onFindLyrics: () => void;
}

const HIT = 12;

/**
 * Spotify's 2026 Now Playing lyrics: the line being sung, right under the cover, without opening anything. Each new
 * line fades in (at once under Reduce Motion); a tap opens the full lyrics.
 */
const LiveLine: React.FC<{ lines: readonly ShownLine[]; live: boolean; onPress: () => void }> = ({ lines, live, onPress }) => {
  const reduce = useReducedMotion();
  const shown = useMemo(() => lines.filter(line => line.text.trim().length > 0), [lines]);
  const timestamps = useMemo(() => shown.map(lineStart), [shown]);
  const active = useSungLine(timestamps, live);
  const text = active >= 0 ? shown[active]?.text ?? '' : '';
  return (
    <Tactile onPress={onPress} pressScale={0.98} accessibilityRole="button" accessibilityLabel={text || 'Lyrics'} accessibilityHint="Opens the full lyrics" style={styles.liveLine}>
      <Animated.Text key={`${active}`} entering={reduce ? undefined : FadeIn.duration(Motion.duration.base)} style={styles.liveText} numberOfLines={2}>
        {text}
      </Animated.Text>
    </Tactile>
  );
};

/** A white glyph that is lit (on) or dimmed (off), with a small dot under it while on. */
const ModeGlyph: React.FC<{ on: boolean; children: React.ReactNode }> = ({ on, children }) => (
  <View style={styles.mode}>
    {children}
    <View style={[styles.modeDot, !on && styles.modeDotOff]} />
  </View>
);

export const SpotifyPlayer: React.FC<SpotifyPlayerProps> = props => {
  const {
    geometry, title, artist, coverUri, incomingCoverUri, gradientColors, stageX, canvas, playing, liked, likeSaving, lines,
    lyricsLive, together, sleepText,
  } = props;
  const insets = useSafeAreaInsets();
  const { width } = useWindowDimensions();
  const palette = useArtworkPalette(coverUri, gradientColors);
  const room = useMemo(() => spotifyRoom(palette.primary), [palette.primary]);
  const status = usePlaybackStatus();
  const shuffle = usePlaybackModesStore(s => s.shuffle);
  const setShuffle = usePlaybackModesStore(s => s.setShuffle);
  const repeatMode = usePlaybackModesStore(s => s.repeatMode);
  const setRepeatMode = usePlaybackModesStore(s => s.setRepeatMode);
  const [canvasShown, setCanvasShown] = useState(false);
  // A new canvas (or none) starts hidden: the cover shows until that video says it is on screen.
  useEffect(() => { setCanvasShown(false); }, [canvas]);
  const coverHidden = canvas !== null && canvasShown;
  const hasLyrics = lines.some(line => line.text.trim().length > 0);

  const coverStyle = useAnimatedStyle(() => ({ transform: [{ translateX: stageX.value }] }));
  const incomingStyle = useAnimatedStyle(() => {
    const x = stageX.value;
    return { transform: [{ translateX: x - (x < 0 ? -1 : 1) * width }] };
  });

  const cycleRepeat = () => setRepeatMode(repeatMode === 'off' ? 'all' : repeatMode === 'all' ? 'one' : 'off');
  const repeatIcon = repeatMode === 'one' ? 'repeat-once' : 'repeat';
  const repeatLabel = repeatMode === 'off' ? 'Repeat is off' : repeatMode === 'all' ? 'Repeating the queue' : 'Repeating this song';
  const play = status === 'error' ? props.onRetry : props.onTogglePlay;
  const coverFrame = { top: geometry.coverTop, left: geometry.coverLeft, width: geometry.coverSize, height: geometry.coverSize };

  const columnTop = geometry.coverTop + geometry.coverSize - insets.top - SpotifyMetrics.header;
  const columnBottom = insets.bottom + Space.md;
  const column = (
    <>
      {geometry.liveLine ? <LiveLine lines={lines} live={lyricsLive} onPress={props.onOpenLyrics} /> : null}
      <View style={styles.titleRow}>
        <View style={styles.titleText}>
          <Tactile onPress={props.onAlbum} pressScale={0.98} accessibilityRole="button" accessibilityLabel={title ?? ''} accessibilityHint="Opens the album">
            <Text style={styles.title} numberOfLines={1}>{title ?? ''}</Text>
          </Tactile>
          <Tactile onPress={props.onArtist} disabled={!props.onArtist} pressScale={0.98} accessibilityRole="button" accessibilityLabel={artist ?? ''} accessibilityHint="Opens the artist">
            <Text style={styles.artist} numberOfLines={1}>{artist ?? ''}</Text>
          </Tactile>
        </View>
        <Tactile onPress={props.onToggleLike} hitSlop={HIT} haptic="select" accessibilityRole="button" accessibilityLabel={liked ? 'Remove from Liked songs' : 'Add to Liked songs'} accessibilityState={{ selected: liked, busy: likeSaving }} style={styles.rowButton}>
          <MorphIcon on={liked} onIcon="heart" offIcon="heart-outline" size={SpotifyMetrics.modeGlyph + 2} color={SpotifyInk.bright} />
        </Tactile>
      </View>

      <SpotifyScrubber onSeek={props.onSeek} />

      <View style={styles.transport}>
        <Tactile onPress={() => setShuffle(!shuffle)} hitSlop={HIT} haptic="select" accessibilityRole="button" accessibilityLabel={shuffle ? 'Shuffle is on' : 'Shuffle is off'} accessibilityState={{ selected: shuffle }} style={styles.rowButton}>
          <ModeGlyph on={shuffle}>
            <MaterialCommunityIcons name="shuffle-variant" size={SpotifyMetrics.modeGlyph} color={shuffle ? SpotifyInk.bright : SpotifyInk.idle} />
          </ModeGlyph>
        </Tactile>
        <Tactile onPress={props.onPrevious} hitSlop={HIT} haptic="light" accessibilityRole="button" accessibilityLabel="Previous" style={styles.rowButton}>
          <Ionicons name="play-skip-back" size={SpotifyMetrics.skipGlyph} color={SpotifyInk.bright} />
        </Tactile>
        <Tactile onPress={play} haptic="light" accessibilityRole="button" accessibilityLabel={status === 'error' ? 'Try again' : playing ? 'Pause' : 'Play'} style={styles.play}>
          {status === 'loading' ? (
            <ActivityIndicator color={SpotifyInk.onBright} />
          ) : (
            <Ionicons name={status === 'error' ? 'refresh' : playing ? 'pause' : 'play'} size={SpotifyMetrics.playGlyph} color={SpotifyInk.onBright} style={!playing && status !== 'error' ? styles.playNudge : undefined} />
          )}
        </Tactile>
        <Tactile onPress={props.onNext} hitSlop={HIT} haptic="light" accessibilityRole="button" accessibilityLabel="Next" style={styles.rowButton}>
          <Ionicons name="play-skip-forward" size={SpotifyMetrics.skipGlyph} color={SpotifyInk.bright} />
        </Tactile>
        <Tactile onPress={cycleRepeat} hitSlop={HIT} haptic="select" accessibilityRole="button" accessibilityLabel={repeatLabel} accessibilityState={{ selected: repeatMode !== 'off' }} style={styles.rowButton}>
          <ModeGlyph on={repeatMode !== 'off'}>
            <MaterialCommunityIcons name={repeatIcon} size={SpotifyMetrics.modeGlyph} color={repeatMode === 'off' ? SpotifyInk.idle : SpotifyInk.bright} />
          </ModeGlyph>
        </Tactile>
      </View>

      <View style={styles.extras}>
        <Tactile onPress={props.onDevices} hitSlop={HIT} accessibilityRole="button" accessibilityLabel="Devices" style={styles.rowButton}>
          <MaterialCommunityIcons name="monitor-speaker" size={SpotifyMetrics.rowGlyph} color={SpotifyInk.soft} />
        </Tactile>
        <View style={styles.extrasEnd}>
          <Tactile onPress={props.onTimer} hitSlop={HIT} accessibilityRole="button" accessibilityLabel={sleepText ? `Sleep timer, ${sleepText}` : 'Sleep timer'} style={styles.timer}>
            <Ionicons name="moon-outline" size={SpotifyMetrics.rowGlyph - 2} color={sleepText ? SpotifyInk.bright : SpotifyInk.soft} />
            {sleepText ? <Text style={styles.timerText}>{sleepText}</Text> : null}
          </Tactile>
          <Tactile onPress={props.onShare} hitSlop={HIT} accessibilityRole="button" accessibilityLabel="Share" style={styles.rowButton}>
            <Ionicons name="share-social-outline" size={SpotifyMetrics.rowGlyph} color={SpotifyInk.soft} />
          </Tactile>
          <Tactile onPress={props.onQueue} hitSlop={HIT} accessibilityRole="button" accessibilityLabel="Up next" style={styles.rowButton}>
            <Ionicons name="list" size={SpotifyMetrics.rowGlyph} color={SpotifyInk.soft} />
          </Tactile>
        </View>
      </View>

      <Tactile
        onPress={hasLyrics ? props.onOpenLyrics : props.onFindLyrics}
        pressScale={0.98}
        accessibilityRole="button"
        accessibilityLabel={hasLyrics ? 'Lyrics, opens the full lyrics' : 'Find lyrics for this song'}
        wrapperStyle={geometry.scroll ? styles.cardWrapFixed : styles.cardWrap}
        style={[styles.card, { backgroundColor: room.lyrics }]}
      >
        <View style={styles.cardHead}>
          <Text style={styles.cardTitle}>Lyrics</Text>
          <Ionicons name={hasLyrics ? 'expand-outline' : 'search'} size={SpotifyMetrics.rowGlyph - 4} color={SpotifyInk.bright} />
        </View>
        {hasLyrics ? (
          <View style={styles.cardLines}>
            <SpotifyLyricLines lines={lines} variant="card" live={lyricsLive} />
          </View>
        ) : (
          <Text style={styles.empty}>No lyrics yet. Tap to find them.</Text>
        )}
      </Tactile>
    </>
  );

  return (
    <View style={StyleSheet.absoluteFill}>
      <LinearGradient colors={[room.top, room.middle, room.bottom]} locations={[0, 0.55, 1]} style={StyleSheet.absoluteFill} />
      {canvas ? (
        <View pointerEvents="none" style={StyleSheet.absoluteFill}>
          <CanvasVideoLayer canvas={canvas} playing={playing} scrimStrength={0.5} onVisibleChange={setCanvasShown} />
        </View>
      ) : null}
      <LinearGradient pointerEvents="none" colors={[SpotifyInk.topShade, SpotifyInk.transparentShade]} style={[styles.topShade, { height: insets.top + SpotifyMetrics.header * 2 }]} />

      <View style={[styles.header, { marginTop: insets.top }]}>
        <Tactile onPress={props.onClose} hitSlop={HIT} accessibilityRole="button" accessibilityLabel="Close player" style={styles.headerButton}>
          <Ionicons name="chevron-down" size={SpotifyMetrics.rowGlyph + 4} color={SpotifyInk.bright} />
        </Tactile>
        <Text style={styles.headerText} numberOfLines={1}>Now playing</Text>
        <View style={styles.headerEnd}>
          {together !== null ? (
            <Tactile onPress={props.onTogether} hitSlop={HIT} accessibilityRole="button" accessibilityLabel={`Listening together, ${together} here`} style={styles.headerButton}>
              <Ionicons name="people-outline" size={SpotifyMetrics.rowGlyph} color={SpotifyInk.bright} />
            </Tactile>
          ) : null}
          <Tactile onPress={props.onMore} hitSlop={HIT} accessibilityRole="button" accessibilityLabel="More" style={styles.headerButton}>
            <Ionicons name="ellipsis-horizontal" size={SpotifyMetrics.rowGlyph} color={SpotifyInk.bright} />
          </Tactile>
        </View>
      </View>

      {/* The cover; the screen's swipe and double-tap area lies exactly over this square. */}
      <Animated.View pointerEvents="none" style={[styles.cover, coverFrame, { opacity: coverHidden ? 0 : 1 }, coverStyle]}>
        <Artwork uri={coverUri} title={title ?? ''} artist={artist} size={geometry.coverSize} priority="high" continuous quiet style={StyleSheet.absoluteFill} />
      </Animated.View>
      {incomingCoverUri ? (
        <Animated.View pointerEvents="none" style={[styles.cover, coverFrame, incomingStyle]}>
          <Artwork uri={incomingCoverUri} title={title ?? ''} artist={artist} size={geometry.coverSize} priority="high" quiet style={StyleSheet.absoluteFill} />
        </Animated.View>
      ) : null}

      {geometry.scroll ? (
        // Too short for everything: the column scrolls rather than pushing the lyrics card off the screen.
        <ScrollView style={[styles.columnScroll, { marginTop: columnTop }]} contentContainerStyle={[styles.columnContent, { paddingBottom: columnBottom }]} showsVerticalScrollIndicator={false}>
          {column}
        </ScrollView>
      ) : (
        <View style={[styles.column, { marginTop: columnTop, paddingBottom: columnBottom }]}>{column}</View>
      )}
    </View>
  );
};

const styles = StyleSheet.create({
  topShade: { position: 'absolute', top: 0, left: 0, right: 0 },
  header: {
    height: SpotifyMetrics.header,
    flexDirection: 'row',
    alignItems: 'center',
    paddingHorizontal: SpotifyMetrics.gutter - Space.xs,
  },
  headerButton: { minWidth: 40, height: 40, alignItems: 'center', justifyContent: 'center' },
  headerText: { ...SpotifyType.header, color: SpotifyInk.bright, flex: 1, textAlign: 'center' },
  headerEnd: { flexDirection: 'row', alignItems: 'center', minWidth: 40, justifyContent: 'flex-end' },
  cover: {
    position: 'absolute',
    borderRadius: SpotifyMetrics.coverRadius,
    overflow: 'hidden',
  },
  column: { flex: 1, paddingHorizontal: SpotifyMetrics.gutter },
  columnScroll: { flex: 1 },
  columnContent: { paddingHorizontal: SpotifyMetrics.gutter },
  liveLine: { height: SpotifyMetrics.liveLine - Space.xs, marginTop: Space.xs, justifyContent: 'flex-end' },
  liveText: { ...SpotifyType.liveLine, color: SpotifyInk.bright },
  titleRow: { flexDirection: 'row', alignItems: 'center', marginTop: Space.lg, marginBottom: Space.sm },
  titleText: { flex: 1, marginRight: Space.md },
  title: { ...SpotifyType.title, color: SpotifyInk.bright },
  artist: { ...SpotifyType.artist, color: SpotifyInk.soft },
  rowButton: { minWidth: 40, height: 40, alignItems: 'center', justifyContent: 'center' },
  transport: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', marginTop: Space.xs },
  mode: { alignItems: 'center' },
  modeDot: { width: 4, height: 4, borderRadius: 2, marginTop: 2, backgroundColor: SpotifyInk.bright },
  modeDotOff: { opacity: 0 },
  play: {
    width: SpotifyMetrics.playButton,
    height: SpotifyMetrics.playButton,
    borderRadius: SpotifyMetrics.playButton / 2,
    backgroundColor: SpotifyInk.bright,
    alignItems: 'center',
    justifyContent: 'center',
  },
  // The play triangle's weight sits left of its box; a nudge centres it in the circle.
  playNudge: { marginLeft: 3 },
  extras: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', marginTop: Space.md },
  extrasEnd: { flexDirection: 'row', alignItems: 'center', gap: Space.sm },
  timer: { flexDirection: 'row', alignItems: 'center', height: 40, gap: Space.xxs },
  timerText: { ...SpotifyType.time, color: SpotifyInk.bright },
  cardWrap: { flex: 1, marginTop: Space.md, minHeight: SpotifyMetrics.minCard },
  cardWrapFixed: { marginTop: Space.md, height: SpotifyMetrics.minCard },
  card: {
    flex: 1,
    borderRadius: SpotifyMetrics.cardRadius,
    paddingHorizontal: Space.md,
    paddingTop: Space.md,
    overflow: 'hidden',
  },
  cardHead: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', marginBottom: Space.sm },
  cardTitle: { ...SpotifyType.cardTitle, color: SpotifyInk.bright },
  cardLines: { flex: 1 },
  empty: { ...SpotifyType.empty, color: SpotifyInk.bright },
});

export default SpotifyPlayer;
