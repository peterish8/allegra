/**
 * Where the stacked layout puts the cover. The cover is as wide as the screen allows (less the gutters) and
 * shrinks on short screens so the title, progress, transport, device row and at least a strip of the lyrics card
 * still fit under it. The rest of the column flows on its own; only the cover's size and place are fixed here,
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
}

/** Never smaller than this, however short the screen: below it the cover stops reading as the song. */
export const MIN_COVER = 160;

/** `liveLine`: the song has timed lyrics, so the line being sung shows under the cover and takes its room. */
export const spotifyGeometry = (width: number, height: number, topInset: number, bottomInset: number, liveLine = false): SpotifyGeometry => {
  const coverTop = topInset + SpotifyMetrics.header + Space.xs;
  const widest = Math.max(0, width - 2 * SpotifyMetrics.gutter);
  const room = height - bottomInset - coverTop - SpotifyMetrics.belowCover - (liveLine ? SpotifyMetrics.liveLine : 0) - SpotifyMetrics.minCard - Space.md;
  const coverSize = Math.round(Math.max(Math.min(MIN_COVER, widest), Math.min(widest, room)));
  return { coverTop, coverSize, coverLeft: Math.round((width - coverSize) / 2), liveLine };
};
