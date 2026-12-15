import type { Palette } from './palette';

/** Session tone controls the DJ's motion and neutral lighting. */
export type DjTone = 'amber' | 'violet' | 'blue' | 'coral';

export function djToneFor(vibe: string, energy: number): DjTone {
  if (energy >= 4 || /hype|upbeat|energetic|workout|party/i.test(vibe)) return 'coral';
  if (/late|night|dream|melanchol|romantic/i.test(vibe)) return 'violet';
  if (/focus|calm|chill|easy|study/i.test(vibe)) return 'blue';
  return 'amber';
}

/**
 * Neutral lighting when no cover is playing, with a distinct range per tone.
 */
const TONE_PALETTES: Readonly<Record<DjTone, Palette>> = {
  amber: { primary: '#888888', secondary: '#666666', tertiary: '#444444' },
  violet: { primary: '#777777', secondary: '#555555', tertiary: '#393939' },
  blue: { primary: '#696969', secondary: '#505050', tertiary: '#383838' },
  coral: { primary: '#999999', secondary: '#707070', tertiary: '#505050' }
};

export function djTonePalette(tone: string): Palette {
  return TONE_PALETTES[tone as DjTone] ?? TONE_PALETTES.amber;
}
