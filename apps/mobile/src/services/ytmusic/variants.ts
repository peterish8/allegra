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

export const variantsIn = (title: string): string[] => {
  const t = ` ${title.toLowerCase().replace(/[^a-z0-9 -]/g, ' ')} `;
  return VARIANT_MARKERS.filter(m => t.includes(` ${m} `) || t.includes(` ${m}ed `));
};
