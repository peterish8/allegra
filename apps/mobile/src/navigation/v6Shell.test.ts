import {
  MINI_CARD_HEIGHT, MINI_COVER_SIZE, MINI_NAV_GAP, NAV_BAR_HEIGHT, SEEK_BAND_HEIGHT, createSheetFrame, miniCardHeight,
  miniRowHeight, miniSheetRestY, navBarHeight, shellHeight, shellNavHeight,
} from './v6Shell';

it('uses the compact navigation below 700 while preserving larger safe areas', () => {
  expect(shellNavHeight(699, 0)).toBe(64);
  expect(shellNavHeight(700, 16)).toBe(72);
  expect(shellNavHeight(699, 24)).toBe(80);
});

// 1.74.0 (owner's Spotify reference): the mini player is a floating card, 64dp tall, resting a small gap above the
// navigation. Its seek line runs along the card's bottom edge inside that height; nothing is added for the slider.
describe('floating mini player geometry', () => {
  it('is a 56 to 64dp card with a 42 to 46dp cover and a 4 to 8dp gap above the navigation', () => {
    expect(MINI_CARD_HEIGHT).toBeGreaterThanOrEqual(56);
    expect(MINI_CARD_HEIGHT).toBeLessThanOrEqual(64);
    expect(MINI_COVER_SIZE).toBeGreaterThanOrEqual(42);
    expect(MINI_COVER_SIZE).toBeLessThanOrEqual(46);
    expect(MINI_NAV_GAP).toBeGreaterThanOrEqual(4);
    expect(MINI_NAV_GAP).toBeLessThanOrEqual(8);
  });

  it('keeps the seek band inside the card, under the row, with the cover centred between equal margins', () => {
    expect(miniRowHeight(1) + SEEK_BAND_HEIGHT).toBe(MINI_CARD_HEIGHT);
    // The row's top padding matches the band below it, so the cover sits centred in the card.
    expect(miniRowHeight(1) - SEEK_BAND_HEIGHT).toBe(MINI_COVER_SIZE);
  });

  it('grows the card for large text without touching normal text', () => {
    expect(miniCardHeight(1)).toBe(MINI_CARD_HEIGHT);
    expect(miniCardHeight(1.3)).toBe(MINI_CARD_HEIGHT);
    expect(miniCardHeight(1.6)).toBeGreaterThan(MINI_CARD_HEIGHT);
    expect(miniRowHeight(1.6) + SEEK_BAND_HEIGHT).toBe(miniCardHeight(1.6));
  });

  it('reserves the navigation, the gap and the card for list clearance', () => {
    expect(shellHeight(800, 16, false, 1)).toBe(72);
    expect(shellHeight(800, 16, true, 1)).toBe(72 + MINI_NAV_GAP + MINI_CARD_HEIGHT);
    expect(shellHeight(800, 16, true, 2)).toBe(navBarHeight(2) + 16 + MINI_NAV_GAP + miniCardHeight(2));
    // Nothing but the bottom inset is counted twice: the nav height already holds it.
    expect(shellHeight(800, 48, true, 1) - shellHeight(800, 16, true, 1)).toBe(32);
  });

  it('rests the closed player sheet on the card’s top edge', () => {
    // screen 900, window 860, inset 24: nav 56 + 24 = 80 from the bottom, then the gap and the card.
    expect(miniSheetRestY(900, 860, 24, 1)).toBe(900 - 80 - MINI_NAV_GAP - MINI_CARD_HEIGHT);
    expect(miniSheetRestY(900, 860, 24, 2)).toBe(900 - navBarHeight(2) - 24 - MINI_NAV_GAP - miniCardHeight(2));
  });
});

it('grows the navigation target with system text and reserves the same height above the gesture inset', () => {
  expect(NAV_BAR_HEIGHT).toBe(56);
  expect(navBarHeight(1)).toBe(56);
  expect(navBarHeight(1.3)).toBe(59);
  expect(navBarHeight(2)).toBe(70);
  expect(shellNavHeight(800, 24, 2)).toBe(navBarHeight(2) + 24);
  expect(shellHeight(800, 24, false, 2)).toBe(navBarHeight(2) + 24);
});
// The Create sheet is drawn in the tab bar's host and the mini player over it: resting on the bar hid its last row.
it('rests the Create card above the mini player when one is showing, and on the bar when none is', () => {
  const insets = { top: 24, bottom: 16 };
  expect(createSheetFrame(800, insets, true, 1, 8).bottom).toBe(shellHeight(800, 16, true, 1) + 8);
  expect(createSheetFrame(800, insets, false, 1, 8).bottom).toBe(shellNavHeight(800, 16) + 8);
  expect(createSheetFrame(800, insets, true, 2, 8).bottom).toBe(shellHeight(800, 16, true, 2) + 8);
});

it('caps the Create card under the status bar so every row stays reachable (it scrolls past the cap)', () => {
  const { bottom, maxHeight } = createSheetFrame(640, { top: 24, bottom: 0 }, true, 2, 8);
  expect(bottom + maxHeight).toBe(640 - 24 - 8);
  expect(createSheetFrame(100, { top: 24, bottom: 0 }, true, 2, 8).maxHeight).toBe(0);
});
