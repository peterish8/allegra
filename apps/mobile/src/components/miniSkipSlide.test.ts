import * as fs from 'fs';
import * as path from 'path';
import { miniSwipe, swipeFollow } from '../playback/miniSwipe';

const read = (...p: string[]) => fs.readFileSync(path.join(__dirname, ...p), 'utf8');

// Owner, 2026-11-13: playback controls on Android's main thread. The Kotlin rule (MiniSwipe.kt) must agree with
// miniSwipe.ts; these are the cases MiniSwipeTest.kt checks, so the two files are tested against the same numbers.
describe('the Kotlin swipe rule agrees with the JavaScript one', () => {
  const W = 300;
  const cases: [number, number, number, number, boolean, 'next' | 'previous' | null][] = [
    [-80, 4, -100, W, false, 'next'],
    [80, 4, 100, W, false, 'previous'],
    [-30, 2, -100, W, false, null],
    [-30, 2, -1200, W, false, 'next'],
    [-30, 2, 1200, W, false, null],
    [-10, 1, -1200, W, false, null],
    [-90, 120, -2000, W, false, null],
    [-60, 60, -2000, W, false, null],
    [-100, 2, -100, 600, false, null],
    [-140, 2, -100, 600, false, 'next'],
    [-80, 4, -100, W, true, 'previous'],
    [80, 4, 100, W, true, 'next'],
  ];
  test.each(cases)('dx %d dy %d vx %d width %d rtl %s -> %s', (dx, dy, vx, width, rtl, expected) => {
    expect(miniSwipe(dx, dy, vx, width, rtl)).toBe(expected);
  });
  test('follow is half the finger, capped at 48', () => {
    expect(swipeFollow(-40)).toBe(-20);
    expect(swipeFollow(500)).toBe(48);
  });
  test('the Kotlin file holds the same constants', () => {
    const kotlin = fs.readFileSync(path.join(__dirname, '..', '..', 'android', 'app', 'src', 'main', 'java', 'com', 'lyricflow', 'app', 'playback', 'MiniSwipe.kt'), 'utf8');
    expect(kotlin).toContain('FLICK_VELOCITY = 800f');
    expect(kotlin).toContain('MIN_DISTANCE = 56f');
    expect(kotlin).toContain('FLICK_DISTANCE = 24f');
    expect(kotlin).toContain('FOLLOW_MAX = 48f');
  });
});

// Owner, 1.76.0: the "Native mini player swipes" option felt bad, so it is gone. The pill's own swipe always skips,
// with one simple slide: the song slides out and fades, the next slides in from the other side and fades up.
describe('the pill swipe', () => {
  const pill = read('PillPlayer.tsx');
  test('has no native swipe option left', () => {
    expect(pill).not.toMatch(/NativeSwipeSkip|nativeSwipe/);
    expect(fs.existsSync(path.join(__dirname, 'NativeSwipeSkip.tsx'))).toBe(false);
    const android = path.join(__dirname, '..', '..', 'android', 'app', 'src', 'main', 'java', 'com', 'lyricflow', 'app');
    expect(fs.existsSync(path.join(android, 'views', 'NativeSwipeSkipView.kt'))).toBe(false);
    expect(fs.existsSync(path.join(android, 'modules', 'NativeSwipeSkipModule.kt'))).toBe(false);
    expect(read('..', 'store', 'settingsStore.ts')).not.toMatch(/nativeMiniSwipe/);
    expect(read('..', 'screens', 'SettingsScreen.tsx')).not.toMatch(/Native mini player swipes/);
  });
  test('slides out and fades, then slides in from the other side', () => {
    expect(pill).toMatch(/shift\.value = withTiming\(dir \* SKIP_OUT_TO, \{ duration: SKIP_OUT_MS, easing: Motion\.ease\.accelerate \}\)/);
    expect(pill).toMatch(/fade\.value = withTiming\(SKIP_OUT_FADE, \{ duration: SKIP_OUT_MS \}\)/);
    expect(pill).toMatch(/shift\.value = -pending\.dir \* SKIP_IN_FROM;\s+fade\.value = 0;\s+settle\(Motion\.duration\.base\);/);
  });
});
