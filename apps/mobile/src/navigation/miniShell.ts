import { Radius, Space } from '../constants/allegraTheme';

/**
 * The collapsed mini player's outline, shared with the player sheet's resting shape.
 *
 * 1.74.0 (owner's Spotify reference): the mini player is a floating card, `MINI_SHELL_SIDE_INSET` in from both screen
 * edges with all four corners rounded, resting a small gap above the navigation (v6Shell MINI_NAV_GAP).
 *
 * The player sheet (NowPlayingScreen, ConnectRemotePlayer) opens out of that card and closes back onto it. When the two
 * outlines differed (a full-width stub under an inset pill, before 1.41), the end of every close showed two mini
 * players until the route popped. So the sheet takes the card's shape at rest: `sheetShapeAt` narrows it to the card's
 * width (a scaleX, a transform, not a layout change) and rounds its bottom corners, and both undo themselves over the
 * first quarter of the travel, so an open sheet is full width with a square bottom.
 */
export const MINI_CARD_RADIUS = Radius.panel;
export const SHEET_TOP_RADIUS = MINI_CARD_RADIUS;

/** The card's distance from each screen edge. */
export const MINI_SHELL_SIDE_INSET = Space.xs;

/** The card's own horizontal padding: the cover's distance from its left edge, the play button's from its right. */
export const MINI_CONTENT_PADDING = Space.xs;

/** The card's outline inside the full-width mini player shell. */
export const miniShellOutline = {
  left: MINI_SHELL_SIDE_INSET,
  right: MINI_SHELL_SIDE_INSET,
  borderRadius: MINI_CARD_RADIUS,
} as const;

/** How much of the sheet's travel it takes to go from the card's shape to the full sheet. */
const SHAPE_TRAVEL = 0.25;

/** The horizontal scale that narrows a full-width sheet to the card's width; 1 until the width is known. */
export const sheetRestScaleX = (width: number): number => {
  'worklet';
  return width > 4 * MINI_SHELL_SIDE_INSET ? (width - 2 * MINI_SHELL_SIDE_INSET) / width : 1;
};

/** The sheet's shape at `progress` (0 closed on the card, 1 open): its horizontal scale and bottom corner radius. */
export function sheetShapeAt(progress: number, width: number): { scaleX: number; bottomRadius: number } {
  'worklet';
  const p = Math.max(0, Math.min(1, progress));
  const t = Math.min(1, p / SHAPE_TRAVEL);
  // Decelerating: most of the widening happens as the sheet leaves the card.
  const eased = 1 - (1 - t) * (1 - t);
  const rest = sheetRestScaleX(width);
  return eased >= 1 ? { scaleX: 1, bottomRadius: 0 } : { scaleX: rest + (1 - rest) * eased, bottomRadius: MINI_CARD_RADIUS * (1 - eased) };
}

export interface SheetClipFrame {
  borderBottomLeftRadius: number;
  borderBottomRightRadius: number;
  transform: [{ translateY: number }, { scaleX: number }];
}

/**
 * The player sheet's clip at `progress`: lifted by `restLift` at rest (cut at the card's bottom edge, the bar under it)
 * and, when `shaped`, narrowed to the card and rounded at the bottom (`sheetShapeAt`). Both sheets draw exactly this,
 * so a close always lands on the mini player. With reduced motion nothing moves or narrows.
 */
export function sheetClipFrame(progress: number, width: number, restLift: number, shaped: boolean, reduceMotion: boolean): SheetClipFrame {
  'worklet';
  const shape = shaped && !reduceMotion ? sheetShapeAt(progress, width) : { scaleX: 1, bottomRadius: 0 };
  return {
    borderBottomLeftRadius: shape.bottomRadius,
    borderBottomRightRadius: shape.bottomRadius,
    transform: [{ translateY: reduceMotion ? 0 : (progress - 1) * restLift }, { scaleX: shape.scaleX }],
  };
}
