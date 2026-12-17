/* eslint-disable react-hooks/rules-of-hooks -- Hooks run against the deterministic adapter below, without a renderer. */
const mockSetHold = jest.fn();
const mockEffects: (() => void)[] = [];
const mockCleanups: (() => void)[] = [];
const mockJS: (() => void)[] = [];
const mockCompletions: ((finished: boolean) => void)[] = [];
const mockTimings: { target: number; config: { duration?: number; easing?: unknown } }[] = [];
const mockSprings: number[] = [];
jest.mock('react', () => ({
  useState: (initial: unknown) => [typeof initial === 'function' ? initial() : initial, mockSetHold],
  useRef: (current: unknown) => ({ current }),
  useCallback: (fn: unknown) => fn,
  useMemo: (make: () => unknown) => make(),
  useLayoutEffect: (effect: (() => (() => void) | undefined)) => mockEffects.push(() => { const cleanup = effect(); if (cleanup) mockCleanups.push(cleanup); }),
  useEffect: (effect: () => (() => void) | undefined) => mockEffects.push(() => { const cleanup = effect(); if (cleanup) mockCleanups.push(cleanup); }),
}));
jest.mock('react-native-reanimated', () => ({
  ReduceMotion: { Never: 'never' },
  useSharedValue: (value: unknown) => ({ value }),
  useDerivedValue: (read: () => number) => ({ get value() { return read(); } }),
  useAnimatedReaction: jest.fn(),
  cancelAnimation: jest.fn(),
  runOnJS: (fn: (...args: unknown[]) => void) => (...args: unknown[]) => mockJS.push(() => fn(...args)),
  withSpring: (target: number, _config: unknown, done?: (finished: boolean) => void) => { mockSprings.push(target); if (done) mockCompletions.push(done); return target; },
  withTiming: (target: number, config: { duration?: number; easing?: unknown }, done?: (finished: boolean) => void) => { mockTimings.push({ target, config }); if (done) mockCompletions.push(done); return target; },
}));
jest.mock('../constants/allegraTheme', () => ({ Motion: { spring: { player: {} }, duration: { fast: 160 }, sheet: { ms: 320, minMs: 160, ease: 'sheet-ease' } } }));
jest.mock('../components/allegra/physics', () => ({ rubberBand: (y: number) => y }));
jest.mock('./playerSheet', () => ({ takeOpenTracking: () => false, takeOpenVelocity: () => 0 }));
jest.mock('./sheetProgress', () => { let next = 0; return ({ nextSheetSession: () => ++next, playerSheetSession: { value: 0 }, playerSheetProgress: { value: 0 }, playerDrag: { mounted: { value: false }, tracking: { value: false }, y: { value: 0 }, velocity: { value: 0 }, ended: { value: 0 } } }); });

import { beginSheetDrag, settleSheet, usePlayerSheetMotion } from './usePlayerSheetMotion';
import { sheetYForDrag } from './playerTransition';
import { playerSheetProgress, playerSheetSession } from './sheetProgress';

function mount(reduced = false, revealMini = jest.fn()) {
  const motion = usePlayerSheetMotion(600, false, reduced, revealMini);
  mockEffects.splice(0).forEach(effect => effect());
  return motion;
}
function drainJS() { mockJS.splice(0).forEach(task => task()); }
beforeEach(() => { mockSetHold.mockClear(); mockEffects.length = 0; mockCleanups.length = 0; mockJS.length = 0; mockCompletions.length = 0; mockTimings.length = 0; mockSprings.length = 0; });

// 1.74.0 (owner: "very simple easing, no complex animation, feel native"): one eased timing both ways, on the UI thread.
it('opens and closes on one eased timing, never a spring', () => {
  const motion = mount();
  expect(mockTimings[0]).toEqual({ target: 0, config: expect.objectContaining({ duration: 320, easing: 'sheet-ease' }) });
  motion.animateClose();
  expect(mockTimings[1]).toEqual({ target: 600, config: expect.objectContaining({ duration: 320, easing: 'sheet-ease' }) });
  expect(mockSprings).toHaveLength(0);
});

it('settles a half-way release on the same curve, in part of the time', () => {
  const motion = mount();
  motion.sheetY.value = 300;
  settleSheet(motion.controls, 0);
  const last = mockTimings[mockTimings.length - 1];
  expect(last.config.easing).toBe('sheet-ease');
  expect(last.config.duration).toBeLessThan(320);
  expect(mockSprings).toHaveLength(0);
});

it('reveals the mini only after the close completes, and never for an interrupted close', () => {
  const revealMini = jest.fn();
  const motion = mount(false, revealMini);
  motion.animateClose();
  drainJS();
  expect(revealMini).not.toHaveBeenCalled();
  mockCompletions[0](true);
  beginSheetDrag(motion.controls);
  drainJS();
  expect(revealMini).not.toHaveBeenCalled();
  motion.animateClose();
  mockCompletions[1](true);
  drainJS();
  expect(revealMini).toHaveBeenCalledTimes(1);
  expect(mockSetHold).toHaveBeenCalledWith(false);
});

it('keeps the route until the return animation finishes', () => {
  const motion = mount();
  motion.animateClose(900);
  drainJS();
  expect(mockSetHold).not.toHaveBeenCalled();
  mockCompletions[0](true);
  drainJS();
  expect(mockSetHold).toHaveBeenCalledWith(false);
});

it('ignores an old completion already queued on JS when the closing player is grabbed again', () => {
  const motion = mount();
  motion.animateClose();
  mockCompletions[0](true);
  beginSheetDrag(motion.controls);
  motion.sheetY.value = 200;
  settleSheet(motion.controls, -900);
  drainJS();
  expect(mockSetHold).not.toHaveBeenCalled();
  expect(motion.sheetY.value).toBe(0);
});

it('does not remove a route for a cancelled animation or after unmount', () => {
  const motion = mount();
  motion.animateClose();
  mockCompletions[0](false);
  drainJS();
  expect(mockSetHold).not.toHaveBeenCalled();
  mockCompletions[0](true);
  mockCleanups.forEach(cleanup => cleanup());
  drainJS();
  expect(mockSetHold).not.toHaveBeenCalled();
});

it('settles a cancelled drag from its current position and retains dismissal under reduced motion', () => {
  const motion = mount(true);
  beginSheetDrag(motion.controls);
  motion.sheetY.value = 400;
  settleSheet(motion.controls, 0);
  expect(motion.closing.value).toBe(true);
  mockCompletions[0](true);
  drainJS();
  expect(mockSetHold).toHaveBeenCalledWith(false);
});

// Regression (1.69.0): a close can be caught mid-flight and turned around from the frame it is on.
it('turns a close around from the current frame when grabbed, and reopens without removing the route', () => {
  const motion = mount();
  motion.animateClose(600);
  motion.sheetY.value = 350; // the spring's current frame when the finger lands
  const grab = beginSheetDrag(motion.controls);
  expect(grab).toBe(350);
  expect(motion.closing.value).toBe(false);
  motion.sheetY.value = sheetYForDrag(grab, -100, 600);
  expect(motion.sheetY.value).toBe(250);
  settleSheet(motion.controls, -200);
  mockCompletions.forEach(done => done(true));
  drainJS();
  expect(motion.sheetY.value).toBe(0);
  expect(mockSetHold).not.toHaveBeenCalled();
});

it('closes onto the mini player when a reversal ends heading down', () => {
  const motion = mount();
  const grab = beginSheetDrag(motion.controls);
  motion.sheetY.value = sheetYForDrag(grab, 500, 600);
  motion.sheetY.value = sheetYForDrag(grab, 380, 600); // came back up a little
  settleSheet(motion.controls, 300);
  expect(motion.closing.value).toBe(true);
  expect(motion.sheetY.value).toBe(600);
  mockCompletions[mockCompletions.length - 1](true);
  drainJS();
  expect(mockSetHold).toHaveBeenCalledWith(false);
});

it('keeps a reopened player when a completed close is grabbed before route removal', () => {
  const motion = mount();
  motion.animateClose();
  mockCompletions[0](true);
  drainJS();
  expect(motion.shouldLeave()).toBe(true);
  beginSheetDrag(motion.controls);
  expect(motion.shouldLeave()).toBe(false);
  expect(motion.handedOff.value).toBe(false);
});

it('does not reveal or reset a newer player when an old close or cleanup arrives', () => {
  const reveal = jest.fn();
  const old = mount(false, reveal);
  const oldCleanups = mockCleanups.splice(0);
  old.animateClose();
  mockCompletions[0](true);
  const fresh = mount();
  playerSheetProgress.value = 1;
  drainJS();
  expect(reveal).not.toHaveBeenCalled();
  expect(old.shouldLeave()).toBe(false);
  oldCleanups.forEach(cleanup => cleanup());
  expect(playerSheetSession.value).toBe(fresh.session);
  expect(playerSheetProgress.value).toBe(1);
});

it('releases the handover when the owning sheet unmounts', () => {
  mount();
  playerSheetProgress.value = 1;
  mockCleanups.forEach(cleanup => cleanup());
  expect(playerSheetSession.value).toBe(0);
  expect(playerSheetProgress.value).toBe(0);
});

it('hands off the pill on the closing frame and keeps the classic bar until navigation', () => {
  const pill = mount();
  pill.animateClose();
  mockCompletions[0](true);
  expect(pill.handedOff.value).toBe(true);
  const classic = usePlayerSheetMotion(600, false, false, jest.fn(), false);
  mockEffects.splice(0).forEach(effect => effect());
  classic.animateClose();
  mockCompletions[1](true);
  expect(classic.handedOff.value).toBe(false);
});

// Owner, 1.76.0: a drag from the mini player never leaves the sheet half open. A flick that ends before the route
// mounts still settles from where the finger let go, by distance and speed, up to the player or back down.
describe('a drag released before the sheet mounts', () => {
  const sheetModule = jest.requireMock('./playerSheet') as { takeOpenTracking: () => boolean };
  const progressModule = jest.requireMock('./sheetProgress') as { playerDrag: { tracking: { value: boolean }; y: { value: number }; velocity: { value: number } } };
  afterEach(() => {
    sheetModule.takeOpenTracking = () => false;
    progressModule.playerDrag.velocity.value = 0;
    progressModule.playerDrag.y.value = 0;
  });

  it('opens when the flick was upward', () => {
    sheetModule.takeOpenTracking = () => true;
    progressModule.playerDrag.tracking.value = false;
    progressModule.playerDrag.y.value = 420;
    progressModule.playerDrag.velocity.value = -1400;
    const motion = mount();
    expect(motion.sheetY.value).toBe(0);
    expect(mockTimings[mockTimings.length - 1].target).toBe(0);
  });

  it('goes back down when the finger came back before letting go', () => {
    sheetModule.takeOpenTracking = () => true;
    progressModule.playerDrag.tracking.value = false;
    progressModule.playerDrag.y.value = 520;
    progressModule.playerDrag.velocity.value = 900;
    mount();
    expect(mockTimings[mockTimings.length - 1].target).toBe(600);
  });

  // With no flick, the side of the midpoint decides; a slow drift (under the fling speed) can't pull it across.
  it.each([
    ['still, above the midpoint', 240, 0, 0],
    ['still, below the midpoint', 360, 0, 600],
    ['drifting down slowly, above the midpoint', 240, 300, 0],
    ['drifting up slowly, below the midpoint', 360, -300, 600],
  ])('settles from where it was let go: %s', (_name, y, velocity, target) => {
    sheetModule.takeOpenTracking = () => true;
    progressModule.playerDrag.tracking.value = false;
    progressModule.playerDrag.y.value = y;
    progressModule.playerDrag.velocity.value = velocity;
    const motion = mount();
    expect(mockTimings[mockTimings.length - 1].target).toBe(target);
    expect(motion.sheetY.value).toBe(target);
  });
});
