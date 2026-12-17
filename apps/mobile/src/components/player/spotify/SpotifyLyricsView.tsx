/**
 * The stacked layout's full lyrics: the whole screen in the cover's lyrics colour, the song's name at the top,
 * the lines in large type (tap one to play from there), and the progress line and play button in a footer.
 * A swipe down that starts in the footer, the chevron or Back goes back to the player, as with the regular
 * fullscreen lyrics. It fades in on the player's own lyrics motion (`lyricsP`), so Reduce Motion is honoured there.
 */
import { Ionicons } from '@expo/vector-icons';
import { LinearGradient } from 'expo-linear-gradient';
import React, { useMemo } from 'react';
import { ActivityIndicator, StyleSheet, Text, View } from 'react-native';
import Animated, { SharedValue, useAnimatedStyle, useReducedMotion } from 'react-native-reanimated';
import { useSafeAreaInsets } from 'react-native-safe-area-context';
import { Space } from '../../../constants/allegraTheme';
import { SpotifyInk, SpotifyMetrics, SpotifyType } from '../../../constants/spotifyPlayerTheme';
import { usePlaybackStatus } from '../../../hooks/usePlaybackStatus';
import { Tactile } from '../../allegra/motion';
import { useArtworkPalette } from '../../allegra/useArtworkPalette';
import { fullscreenClearance } from '../fullscreenFooter';
import SpotifyLyricLines, { type ShownLine } from './SpotifyLyricLines';
import SpotifyScrubber from './SpotifyScrubber';
import { spotifyRoom } from './spotifyRoom';

interface Props {
  open: boolean;
  lyricsP: SharedValue<number>;
  title?: string;
  artist?: string;
  coverUri?: string;
  gradientColors?: string[];
  lines: readonly ShownLine[];
  playing: boolean;
  onClose: () => void;
  onFindLyrics: () => void;
  onLineTap: (timestamp: number) => void;
  onTogglePlay: () => void;
  onRetry: () => void;
  onSeek: (seconds: number) => unknown;
}

const HIT = 12;
/** How far the lyrics rise as they come in. */
const RISE = 32;
const FOOTER_PLAY = 48;

const SpotifyLyricsView: React.FC<Props> = ({ open, lyricsP, title, artist, coverUri, gradientColors, lines, playing, onClose, onFindLyrics, onLineTap, onTogglePlay, onRetry, onSeek }) => {
  const insets = useSafeAreaInsets();
  const reduceMotion = useReducedMotion();
  const palette = useArtworkPalette(coverUri, gradientColors);
  const color = useMemo(() => spotifyRoom(palette.primary).lyrics, [palette.primary]);
  const status = usePlaybackStatus();
  const footer = fullscreenClearance(insets.bottom);
  const hasLyrics = lines.some(line => line.text.trim().length > 0);

  const style = useAnimatedStyle(() => ({
    opacity: lyricsP.value,
    transform: [{ translateY: reduceMotion ? 0 : (1 - lyricsP.value) * RISE }],
  }));

  return (
    <Animated.View pointerEvents={open ? 'auto' : 'none'} style={[StyleSheet.absoluteFill, { backgroundColor: color }, style]}>
      <View style={[styles.header, { marginTop: insets.top }]}>
        <Tactile onPress={onClose} hitSlop={HIT} accessibilityRole="button" accessibilityLabel="Back to the player" style={styles.headerButton}>
          <Ionicons name="chevron-down" size={SpotifyMetrics.rowGlyph + 4} color={SpotifyInk.bright} />
        </Tactile>
        <View style={styles.headerText}>
          <Text style={styles.title} numberOfLines={1}>{title ?? ''}</Text>
          <Text style={styles.artist} numberOfLines={1}>{artist ?? ''}</Text>
        </View>
        <Tactile onPress={onFindLyrics} hitSlop={HIT} accessibilityRole="button" accessibilityLabel="Find other lyrics" style={styles.headerButton}>
          <Ionicons name="search" size={SpotifyMetrics.rowGlyph} color={SpotifyInk.bright} />
        </Tactile>
      </View>

      <View style={styles.lines}>
        {hasLyrics ? (
          <SpotifyLyricLines lines={lines} variant="full" live={open} onLineTap={onLineTap} topInset={Space.md} bottomInset={footer + Space.xl} />
        ) : (
          <Tactile onPress={onFindLyrics} accessibilityRole="button" accessibilityLabel="Find lyrics for this song" style={styles.emptyButton}>
            <Text style={styles.empty}>No lyrics for this song yet. Tap to find them.</Text>
          </Tactile>
        )}
      </View>

      <View style={[styles.footer, { height: footer, paddingBottom: Math.max(insets.bottom, Space.xs) }]}>
        <LinearGradient pointerEvents="none" colors={[`${color}00`, color]} locations={[0, 0.35]} style={StyleSheet.absoluteFill} />
        <SpotifyScrubber onSeek={onSeek} />
        <View style={styles.footerRow}>
          <Tactile onPress={status === 'error' ? onRetry : onTogglePlay} haptic="light" accessibilityRole="button" accessibilityLabel={status === 'error' ? 'Try again' : playing ? 'Pause' : 'Play'} style={styles.play}>
            {status === 'loading' ? (
              <ActivityIndicator color={SpotifyInk.onBright} />
            ) : (
              <Ionicons name={status === 'error' ? 'refresh' : playing ? 'pause' : 'play'} size={SpotifyMetrics.playGlyph - 6} color={SpotifyInk.onBright} style={!playing && status !== 'error' ? styles.playNudge : undefined} />
            )}
          </Tactile>
        </View>
      </View>
    </Animated.View>
  );
};

const styles = StyleSheet.create({
  header: { height: SpotifyMetrics.header, flexDirection: 'row', alignItems: 'center', paddingHorizontal: SpotifyMetrics.gutter - Space.xs },
  headerButton: { minWidth: 40, height: 40, alignItems: 'center', justifyContent: 'center' },
  headerText: { flex: 1, alignItems: 'center', paddingHorizontal: Space.xs },
  title: { ...SpotifyType.fullTitle, color: SpotifyInk.bright },
  artist: { ...SpotifyType.fullArtist, color: SpotifyInk.soft },
  lines: { flex: 1, paddingHorizontal: SpotifyMetrics.gutter },
  emptyButton: { paddingTop: Space.xl },
  empty: { ...SpotifyType.empty, color: SpotifyInk.bright },
  footer: {
    position: 'absolute',
    left: 0,
    right: 0,
    bottom: 0,
    paddingHorizontal: SpotifyMetrics.gutter,
    paddingTop: Space.sm,
    justifyContent: 'flex-end',
  },
  footerRow: { flexDirection: 'row', justifyContent: 'center', marginTop: Space.xxs },
  play: {
    width: FOOTER_PLAY,
    height: FOOTER_PLAY,
    borderRadius: FOOTER_PLAY / 2,
    backgroundColor: SpotifyInk.bright,
    alignItems: 'center',
    justifyContent: 'center',
  },
  playNudge: { marginLeft: 2 },
});

export default SpotifyLyricsView;
