/**
 * The words that mark another recording of a song (karaoke, cover, lofi, live…). Shared by catalog matching
 * (resolver.ts) and search ranking, so both agree on what counts as a version nobody asked for.
 */

/**
 * Words that mark a different recording of a song. A catalog candidate carrying
 * one is rejected unless the YouTube Music title asked for it too.
 */
export const VARIANT_MARKERS = [
  'cover', 'karaoke', 'instrumental', 'lofi', 'lo-fi', 'slowed', 'reverb', 'sped up',
  'speed up', 'nightcore', '8d', 'remix', 'reprise', 'unplugged', 'acoustic', 'live',
  'mashup', 'rendition', 'tribute', 'female version', 'male version', 'piano version',
  'flute', 'violin', 'ringtone', 'bgm',
];

/** Lower case, with hyphens and other separators as single spaces, so "sped-up" and "sped up" read the same. */
const spaced = (text: string): string => text.toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim();

/** Spellings of one version, so "lofi" in a query and "Lo-Fi" in a title name the same marker. */
const SAME_VERSION: Readonly<Record<string, string>> = { 'lo-fi': 'lofi', 'speed up': 'sped up' };

const MARKERS_SPACED = VARIANT_MARKERS.map(marker => ({ marker: SAME_VERSION[marker] ?? marker, spaced: spaced(marker) }));

export const variantsIn = (title: string): string[] => {
  const t = ` ${spaced(title)} `;
  const found = MARKERS_SPACED.filter(m => t.includes(` ${m.spaced} `) || t.includes(` ${m.spaced}ed `)).map(m => m.marker);
  return [...new Set(found)];
};
