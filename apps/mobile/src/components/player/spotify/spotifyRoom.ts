/**
 * The stacked layout's colours, all taken from the cover: the room fades from a deep tone of the cover's colour
 * down to the floor, and the lyrics card (and the full lyrics behind it) is a mid tone of the same colour, light
 * enough that the lines still to come read in dark ink and dark enough that the sung lines read in white.
 */
import { SpotifyInk } from '../../../constants/spotifyPlayerTheme';
import { hexToHsl, hslToHex } from '../../allegra/palette';

export interface SpotifyRoom {
  /** The top of the room, behind the header and the cover. */
  top: string;
  /** Halfway down, where the controls start. */
  middle: string;
  /** The floor under the controls. */
  bottom: string;
  /** The lyrics card and the full lyrics. */
  lyrics: string;
}

const clamp = (v: number, lo: number, hi: number) => Math.min(hi, Math.max(lo, v));

/** Below this saturation a cover reads as grey, and its tones stay grey instead of picking up a stray hue. */
const GREY = 0.08;

export const spotifyRoom = (primary: string): SpotifyRoom => {
  const { hue, sat, light } = hexToHsl(primary);
  const grey = sat < GREY;
  const roomSat = grey ? sat : clamp(sat, 0.25, 0.55);
  const top = hslToHex(hue, roomSat, clamp(light * 0.72, 0.2, 0.34));
  const middle = hslToHex(hue, roomSat * 0.8, clamp(light * 0.32, 0.1, 0.16));
  const lyrics = hslToHex(hue, grey ? sat : clamp(sat, 0.3, 0.6), clamp(light, 0.36, 0.46));
  return { top, middle, bottom: SpotifyInk.floor, lyrics };
};
