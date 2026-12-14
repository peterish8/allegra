import { readFileSync } from 'fs';
import { join } from 'path';
import { Radius, Space } from '../constants/allegraTheme';
import {
  MINI_CARD_RADIUS, MINI_CONTENT_PADDING, MINI_SHELL_SIDE_INSET, SHEET_TOP_RADIUS, miniShellOutline, sheetRestScaleX, sheetShapeAt,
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
      expect(text).toMatch(/sheetShapeAt\(/);
      expect(text).toMatch(/miniSheetRestY\(/);
      expect(text).toMatch(/<MiniPlayerBackground /);
    }
  });
});
