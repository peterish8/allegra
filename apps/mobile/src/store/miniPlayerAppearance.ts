/**
 * Settings → Player → Mini-player appearance (1.74.0, owner). Animated Glow is the mini player's existing glow
 * (MiniPlayerGlow, unchanged); Solid is one opaque colour from the cover (MiniPlayerSolid). It changes only the
 * mini player and its landing shape in the closing player sheet.
 */
export type MiniPlayerAppearance = 'animated-glow' | 'solid';

export const DEFAULT_MINI_PLAYER_APPEARANCE: MiniPlayerAppearance = 'animated-glow';

export const MINI_PLAYER_APPEARANCES: readonly { value: MiniPlayerAppearance; label: string; hint: string }[] = [
  { value: 'animated-glow', label: 'Animated Glow', hint: 'Our signature animated glow, from the colours of the cover.' },
  { value: 'solid', label: 'Solid', hint: 'A clean, opaque background that matches the current album artwork.' },
];

/** A saved value from an older release or a damaged file reads as the default. */
export const normalizeMiniPlayerAppearance = (value: unknown): MiniPlayerAppearance =>
  (value === 'solid' ? 'solid' : DEFAULT_MINI_PLAYER_APPEARANCE);
