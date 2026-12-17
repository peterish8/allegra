/**
 * Where the stacked layout puts the cover. The cover is as wide as the screen allows (less the gutters) and
 * shrinks on short screens so the title, progress, transport, device row and at least a strip of the lyrics card
 * still fit under it, and on a screen too short even for the smallest cover the column under it scrolls. The rest of the column flows on its own; only the cover's size and place are fixed here,
 * because the cover's swipe and double-tap area sits exactly over it.
 */
import { Space } from '../../../constants/allegraTheme';
import { SpotifyMetrics } from '../../../constants/spotifyPlayerTheme';

export interface SpotifyGeometry {
  /** The cover's top edge, from the top of the player. */
  coverTop: number;
  coverSize: number;
  coverLeft: number;
  /** Whether the live line shows under the cover. */
  liveLine: boolean;
  /**
   * Too short for everything even with the smallest cover (split screen, a small window): the column under the
   * cover scrolls, with the lyrics card at its smallest, instead of pushing the card off the screen.
   */
  scroll: boolean;
}

/** The smallest cover: below it the cover stops reading as the song, and the column scrolls instead. */
export const MIN_COVER = 120;

/** The room left for the cover once everything under it has its share. */
const roomFor = (height: number, bottomInset: number, coverTop: number, liveLine: boolean): number =>
  height - bottomInset - coverTop - SpotifyMetrics.belowCover - (liveLine ? SpotifyMetrics.liveLine : 0) - SpotifyMetrics.minCard
  // The lyrics card's top margin and the column's bottom padding.
  - 2 * Space.md;

/**
 * `liveLine`: the song has timed lyrics, so the line being sung shows under the cover and takes its room. On a
 * screen too short for it, the live line goes first: the lyrics card already shows the same line.
 */
export const spotifyGeometry = (width: number, height: number, topInset: number, bottomInset: number, liveLine = false): SpotifyGeometry => {
  const coverTop = topInset + SpotifyMetrics.header + Space.xs;
  const widest = Math.max(0, width - 2 * SpotifyMetrics.gutter);
  let live = liveLine;
  let room = roomFor(height, bottomInset, coverTop, live);
  if (live && room < MIN_COVER) {
    live = false;
    room = roomFor(height, bottomInset, coverTop, false);
  }
  const coverSize = Math.round(Math.max(Math.min(MIN_COVER, widest), Math.min(widest, room)));
  return { coverTop, coverSize, coverLeft: Math.round((width - coverSize) / 2), liveLine: live, scroll: room < Math.min(MIN_COVER, widest) };
};
