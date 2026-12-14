/**
 * The V6 shell's geometry: the nav bar, the mini player above it and the list clearance they leave.
 * Insets are counted once here and shared by the native bar, the mini player and every screen's clearance,
 * so changing a height below moves all of them together.
 *
 * 1.74.0 (owner's Spotify reference): the mini player is a floating card, `MINI_CARD_HEIGHT` tall, resting
 * `MINI_NAV_GAP` above the navigation. The cover sits centred with equal margins above and below it; the band under
 * the cover is the seek line's touch strip (the line itself runs along the card's bottom edge), so the slider adds no
 * height. Large text (fontScale >= 1.6) keeps a taller card.
 */
/** The strip under the cover, inside the card, where the seek line is grabbed (MiniScrubber). */
export const SEEK_BAND_HEIGHT = 10;
export const MINI_COVER_SIZE = 44;
/** The card: band above the cover (row padding), the cover, and the band under it. */
export const MINI_CARD_HEIGHT = SEEK_BAND_HEIGHT + MINI_COVER_SIZE + SEEK_BAND_HEIGHT;
export const MINI_CARD_HEIGHT_LARGE_TEXT = 82;
/** Between the card's bottom edge and the navigation; the seek strip also reaches down into it. */
export const MINI_NAV_GAP = 8;
export const NAV_BAR_HEIGHT = 56;
const NAV_LABEL_SP = 12;

/** Grows the shell tab target when system text grows; the normal 56dp geometry stays unchanged. */
export const navBarHeight = (fontScale = 1): number =>
  Math.max(NAV_BAR_HEIGHT, Math.ceil(6 + 24 + 4 + NAV_LABEL_SP * Math.max(1, fontScale) * 1.3 + 4));

export const miniCardHeight = (fontScale = 1): number => (fontScale >= 1.6 ? MINI_CARD_HEIGHT_LARGE_TEXT : MINI_CARD_HEIGHT);

/** The card's row: everything above the seek band (its top padding mirrors the band, so the cover is centred). */
export const miniRowHeight = (fontScale = 1): number => miniCardHeight(fontScale) - SEEK_BAND_HEIGHT;

export const shellNavHeight = (screenHeight: number, bottomInset: number, fontScale = 1): number => {
  const navHeight = navBarHeight(fontScale);
  return screenHeight < 700 ? navHeight + Math.max(8, bottomInset) : navHeight + bottomInset;
};

export const shellHeight = (screenHeight: number, bottomInset: number, hasSong: boolean, fontScale = 1): number =>
  shellNavHeight(screenHeight, bottomInset, fontScale) + (hasSong ? MINI_NAV_GAP + miniCardHeight(fontScale) : 0);

/** Where the closed player sheet rests: on the mini player card's top edge, measured from the screen's top. */
export const miniSheetRestY = (screenHeight: number, windowHeight: number, bottomInset: number, fontScale = 1): number =>
  screenHeight - shellNavHeight(windowHeight, bottomInset, fontScale) - MINI_NAV_GAP - miniCardHeight(fontScale);

/**
 * The Create sheet's card: it rests `gap` above the mini player when one is showing (the pill is drawn over the tab
 * bar's host, so a card at the bar's top had its last row hidden under it), else `gap` above the bar. Its height is
 * capped so every row stays reachable under the status bar; past the cap the rows scroll.
 */
export const createSheetFrame = (
  screenHeight: number, insets: { top: number; bottom: number }, pillShowing: boolean, fontScale: number, gap: number,
): { bottom: number; maxHeight: number } => {
  const bottom = shellHeight(screenHeight, insets.bottom, pillShowing, fontScale) + gap;
  return { bottom, maxHeight: Math.max(0, screenHeight - bottom - insets.top - gap) };
};
