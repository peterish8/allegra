/**
 * The few colours JavaScript has to hold as literals: canvas drawing (the Blend share cards), palettes handed to
 * the shaders, and generated gradients. Everything else reads tokens.css. `colors.test.ts` keeps `BRAND` equal to
 * the tokens it mirrors, so a colour change is made in tokens.css and here, and nowhere else.
 */
export const BRAND = {
  wave: '#e0e0e0',
  accent: '#d4d4d4',
  accentBright: '#f5f5f5',
  accentDeep: '#494949',
  /** Additional neutral tone for illustrations. */
  blue: '#a8a8a8'
} as const;

/** Cover art for the guided tours: a bright top-left into a deep bottom-right, in turn. */
export const TOUR_COVERS = [
  `linear-gradient(145deg, ${BRAND.accent}, ${BRAND.accentDeep})`,
  `linear-gradient(145deg, ${BRAND.wave}, #555555)`,
  `linear-gradient(145deg, ${BRAND.blue}, #383838)`,
  'linear-gradient(145deg, #bcbcbc, #424242)',
  'linear-gradient(145deg, #cccccc, #505050)'
] as const;

/** What the Blend share cards are drawn with. */
export const SHARE_CARD = {
  ink: '#ffffff',
  ground: '#0e0e0e',
  groundTop: '#121212',
  groundDeep: '#0a0a0a',
  disc: '#f2f2f2',
  discMuted: '#8f8f8f'
} as const;
