import { readFileSync } from 'fs';
import { join } from 'path';
import { Radius, Space } from '../constants/allegraTheme';
import {
  MINI_CARD_RADIUS, MINI_CONTENT_PADDING, MINI_SHELL_SIDE_INSET, SHEET_TOP_RADIUS, miniShellOutline, sheetClipFrame, sheetRestScaleX, sheetShapeAt,
} from './miniShell';

// The theme builds its curves with Reanimated's Easing, which Jest cannot load here; only the numbers matter.
jest.mock('react-native-reanimated', () => {
  const curve = (): unknown => curve;
  return { Easing: new Proxy({}, { get: () => curve }) };
});

const source = (path: string) => readFileSync(join(__dirname, '..', path), 'utf8');

// 1.74.0 (owner's Spotify reference): the mini player floats in from both edges with all four corners rounded. The
// closed player sheet must land on exactly that shape, or the end of every close shows two mini players (the bug the
// old full-width outline fixed). The sheet now narrows and rounds its bottom corners as it comes down.
describe('floating mini player outline', () => {
  it('sits 8 to 10dp in from both edges with 8 to 12dp corners all round', () => {
    expect(MINI_SHELL_SIDE_INSET).toBeGreaterThanOrEqual(8);
    expect(MINI_SHELL_SIDE_INSET).toBeLessThanOrEqual(10);
    expect(MINI_CARD_RADIUS).toBeGreaterThanOrEqual(8);
    expect(MINI_CARD_RADIUS).toBeLessThanOrEqual(12);
    expect(miniShellOutline).toEqual({ left: MINI_SHELL_SIDE_INSET, right: MINI_SHELL_SIDE_INSET, borderRadius: MINI_CARD_RADIUS });
    expect(MINI_CONTENT_PADDING).toBe(Space.xs);
  });

  it('gives the sheet the card’s corners, so the close lands on one shape', () => {
    expect(SHEET_TOP_RADIUS).toBe(MINI_CARD_RADIUS);
    expect(MINI_CARD_RADIUS).toBe(Radius.panel);
  });

  it('narrows the resting sheet to the card’s width', () => {
    expect(sheetRestScaleX(400)).toBeCloseTo((400 - 2 * MINI_SHELL_SIDE_INSET) / 400, 6);
    // A layout that has not been measured yet draws full width rather than collapsing.
    expect(sheetRestScaleX(0)).toBe(1);
    expect(sheetRestScaleX(10)).toBe(1);
  });

  it('is the card at rest and the full-width square-bottomed sheet once it has risen', () => {
    const rest = sheetShapeAt(0, 400);
    expect(rest.scaleX).toBeCloseTo(sheetRestScaleX(400), 6);
    expect(rest.bottomRadius).toBe(MINI_CARD_RADIUS);
    const open = sheetShapeAt(1, 400);
    expect(open.scaleX).toBe(1);
    expect(open.bottomRadius).toBe(0);
    // It widens early in the travel and never overshoots.
    expect(sheetShapeAt(0.3, 400).scaleX).toBe(1);
    const mid = sheetShapeAt(0.1, 400);
    expect(mid.scaleX).toBeGreaterThan(rest.scaleX);
    expect(mid.scaleX).toBeLessThan(1);
    expect(sheetShapeAt(-1, 400)).toEqual(rest);
    expect(sheetShapeAt(2, 400)).toEqual(open);
  });

  it('is the outline the pill draws and both player sheets shape themselves to', () => {
    const pill = source('components/PillPlayer.tsx');
    expect(pill).toMatch(/card: \{[^}]*\.\.\.miniShellOutline/);
    for (const sheet of ['screens/NowPlayingScreen.tsx', 'components/connect/ConnectRemotePlayer.tsx']) {
      const text = source(sheet);
      expect(text).toMatch(/borderTopLeftRadius: SHEET_TOP_RADIUS/);
      expect(text).toMatch(/borderTopRightRadius: SHEET_TOP_RADIUS/);
      // The clip style is the tested frame itself, not a copy that could drop its scale or corners.
      expect(text).toMatch(/useAnimatedStyle\(\(\) => sheetClipFrame\(progress\.value, windowW, restLift, pillNav, reduceMotion\)\)/);
      expect(text).toMatch(/style=\{\[[^\]]*sheetClipStyle/);
      expect(text).toMatch(/miniSheetRestY\(/);
      expect(text).toMatch(/<MiniPlayerBackground /);
    }
  });
});

describe('the player sheet clip', () => {
  it('rests narrowed to the card, rounded at the bottom and lifted above the bar', () => {
    const rest = sheetClipFrame(0, 400, 80, true, false);
    expect(rest.transform[0].translateY).toBe(-80);
    expect(rest.transform[1].scaleX).toBe(sheetShapeAt(0, 400).scaleX);
    expect(rest.transform[1].scaleX).toBeLessThan(1);
    expect(rest.borderBottomLeftRadius).toBe(MINI_CARD_RADIUS);
    expect(rest.borderBottomRightRadius).toBe(MINI_CARD_RADIUS);
  });

  it('is the full-width, square-bottomed sheet once open', () => {
    expect(sheetClipFrame(1, 400, 80, true, false)).toEqual({
      borderBottomLeftRadius: 0, borderBottomRightRadius: 0, transform: [{ translateY: 0 }, { scaleX: 1 }],
    });
  });

  it('follows the shape on the way up', () => {
    const mid = sheetClipFrame(0.1, 400, 80, true, false);
    const shape = sheetShapeAt(0.1, 400);
    expect(mid.transform[1].scaleX).toBe(shape.scaleX);
    expect(mid.borderBottomLeftRadius).toBe(shape.bottomRadius);
    expect(mid.transform[0].translateY).toBeCloseTo(-72);
  });

  it('keeps the full width without the floating card, and moves nothing with reduced motion', () => {
    const classic = sheetClipFrame(0, 400, 80, false, false);
    expect(classic.transform[1].scaleX).toBe(1);
    expect(classic.borderBottomLeftRadius).toBe(0);
    expect(classic.transform[0].translateY).toBe(-80);
    expect(sheetClipFrame(0, 400, 80, true, true)).toEqual({
      borderBottomLeftRadius: 0, borderBottomRightRadius: 0, transform: [{ translateY: 0 }, { scaleX: 1 }],
    });
  });
});
