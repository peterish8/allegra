/**
 * The stacked layout's colours, all taken from the cover: the room fades from a deep tone of the cover's colour
 * down to the floor, and the lyrics card (and the full lyrics behind it) is a mid tone of the same colour, chosen by
 * luminance so the lines still to come read in dark ink and the sung lines read in white, whatever the hue.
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

/** WCAG relative luminance of a #rrggbb colour. */
export const luminance = (hex: string): number => {
  const channel = (at: number) => parseInt(hex.slice(at, at + 2), 16);
  const lin = (c: number) => {
    const v = c / 255;
    return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4;
  };
  return 0.2126 * lin(channel(1)) + 0.7152 * lin(channel(3)) + 0.0722 * lin(channel(5));
};

/** WCAG contrast ratio between two luminances. */
export const contrast = (a: number, b: number): number => (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);

/**
 * The lyrics colour's luminance: where white and near-black ink read equally well (about 4.5:1 each). HSL
 * lightness alone can't promise that, since a yellow is far brighter than a blue at the same lightness, so the
 * lightness is searched for this luminance at the cover's hue and saturation.
 */
const LYRICS_LUMINANCE = 0.18;

const lyricsTone = (hue: number, sat: number): string => {
  let lo = 0;
  let hi = 1;
  for (let i = 0; i < 20; i += 1) {
    const mid = (lo + hi) / 2;
    if (luminance(hslToHex(hue, sat, mid)) < LYRICS_LUMINANCE) lo = mid;
    else hi = mid;
  }
  return hslToHex(hue, sat, (lo + hi) / 2);
};

export const spotifyRoom = (primary: string): SpotifyRoom => {
  const { hue, sat, light } = hexToHsl(primary);
  const grey = sat < GREY;
  const roomSat = grey ? sat : clamp(sat, 0.25, 0.55);
  const top = hslToHex(hue, roomSat, clamp(light * 0.72, 0.2, 0.34));
  const middle = hslToHex(hue, roomSat * 0.8, clamp(light * 0.32, 0.1, 0.16));
  const lyrics = lyricsTone(hue, grey ? sat : clamp(sat, 0.3, 0.6));
  return { top, middle, bottom: SpotifyInk.floor, lyrics };
};
