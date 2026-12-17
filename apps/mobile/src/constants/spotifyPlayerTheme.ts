/**
 * Settings → Player → Player layout → Spotify: the stacked Now Playing and its lyrics card. Its own small set of
 * values, kept beside the app's tokens (allegraTheme) so the components themselves hold no raw colours or sizes.
 * Colour still comes from the cover (components/player/spotify/spotifyRoom.ts); these are the fixed parts.
 */
import type { TextStyle } from 'react-native';
import { Space, TypeScale } from './allegraTheme';

export const SpotifyInk = {
  /** The room's floor: the cover's colour fades down into this. */
  floor: '#121212',
  /** Sung and singing lines, the title, the filled part of the progress line. */
  bright: '#FFFFFF',
  /** Lines already sung: still white, a step back from the one being sung. */
  sung: 'rgba(255, 255, 255, 0.72)',
  /** Lines still to come on the lyrics colour: dark ink, as on the card. */
  upcoming: 'rgba(0, 0, 0, 0.82)',
  /** Secondary text over the room (artist, times, "Now playing"). */
  soft: 'rgba(255, 255, 255, 0.7)',
  /** A control that is off (shuffle, repeat). */
  idle: 'rgba(255, 255, 255, 0.7)',
  /** The progress line's empty part. */
  track: 'rgba(255, 255, 255, 0.3)',
  /** Ink on the white play button. */
  onBright: '#000000',
  /** A light shade over the top of the room so the header reads on a pale cover. */
  topShade: 'rgba(0, 0, 0, 0.18)',
  transparentShade: 'rgba(0, 0, 0, 0)',
  /** Darkens a canvas video under the controls. */
  canvasScrim: 'rgba(0, 0, 0, 0.55)',
} as const;

/**
 * The stacked layout's type. Sizes that match a step of the app's TypeScale use it. The rest (the 22 title, the
 * 20 and 26 lyric lines, the 17 live line, the 16 card title and the 11 times) are this layout's own sizes, set
 * to the proportions of the stacked player, the same way PlayerType keeps the regular player's 16 and 11 here
 * in constants rather than in the shared scale; adding them to TypeScale would make them app-wide steps.
 */
export const SpotifyType = {
  title: { fontSize: 22, lineHeight: 28, fontWeight: '700' },
  artist: { fontSize: TypeScale.body, lineHeight: 20, fontWeight: '400' },
  header: { fontSize: TypeScale.caption, lineHeight: 16, fontWeight: '700' },
  time: { fontSize: 11, lineHeight: 14, fontWeight: '400', fontVariant: ['tabular-nums'] },
  cardTitle: { fontSize: 16, lineHeight: 22, fontWeight: '700' },
  cardLine: { fontSize: 20, lineHeight: 27, fontWeight: '700' },
  fullLine: { fontSize: 26, lineHeight: 34, fontWeight: '700' },
  fullTitle: { fontSize: TypeScale.body, lineHeight: 20, fontWeight: '700' },
  fullArtist: { fontSize: TypeScale.secondary, lineHeight: 18, fontWeight: '400' },
  empty: { fontSize: TypeScale.body, lineHeight: 21, fontWeight: '600' },
  /** The live line under the cover (Spotify, 2026): the line being sung, large enough to read at a glance. */
  liveLine: { fontSize: 17, lineHeight: 22, fontWeight: '700' },
} satisfies Record<string, TextStyle>;

export const SpotifyMetrics = {
  /** Space either side of the cover and the controls. */
  gutter: Space.lg,
  /** Header row under the status bar: chevron, "Now playing", more. */
  header: 56,
  coverRadius: 8,
  /** Title row, progress, transport and the device row, stacked under the cover (with their gaps). */
  belowCover: 270,
  /** Smallest lyrics card worth showing; with less room the cover shrinks to make it. */
  minCard: 96,
  /** The live line under the cover: room for two lines of it, and its gap. */
  liveLine: 52,
  cardRadius: 12,
  playButton: 64,
  playGlyph: 30,
  skipGlyph: 34,
  modeGlyph: 24,
  rowGlyph: 22,
  track: 4,
  thumb: 12,
  /** The draggable band around the thin progress line. */
  scrubTarget: 32,
  /** Gap between lyric lines. */
  lineGap: 10,
  /** Where the sung line rests: a share of the visible lyrics from the top. */
  cardAnchor: 0.12,
  fullAnchor: 0.3,
  /** The full lyrics' footer: progress, times and the play button. */
  fullFooter: 150,
} as const;

export const SpotifyMotion = {
  /** A touched lyrics list stops following the song for this long. */
  followPauseMs: 4000,
  /** After a seek, the progress line ignores stale reports for this long. */
  seekSettleMs: 280,
} as const;
