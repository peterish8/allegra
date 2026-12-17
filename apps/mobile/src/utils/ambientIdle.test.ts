import {
  ambientClock,
  ambientIdleLabel,
  ambientShift,
  msToNextMinute,
  canAutoAmbient,
  DEFAULT_AMBIENT_IDLE_SECONDS,
  nextAmbientRepeat,
  normalizeAmbientIdleSeconds,
  type AutoAmbientState,
} from './ambientIdle';

const ready: AutoAmbientState = { enabled: true, focused: true, appActive: true, playing: true, ambient: false, busy: false };

describe('auto ambient mode', () => {
  it('counts down only while a song plays on Now Playing, in front, with nothing open', () => {
    expect(canAutoAmbient(ready)).toBe(true);
    expect(canAutoAmbient({ ...ready, enabled: false })).toBe(false);
    expect(canAutoAmbient({ ...ready, focused: false })).toBe(false);
    expect(canAutoAmbient({ ...ready, appActive: false })).toBe(false);
    expect(canAutoAmbient({ ...ready, playing: false })).toBe(false);
    expect(canAutoAmbient({ ...ready, ambient: true })).toBe(false);
    expect(canAutoAmbient({ ...ready, busy: true })).toBe(false);
  });

  it('keeps the delay to the offered choices, 30 seconds by default', () => {
    expect(DEFAULT_AMBIENT_IDLE_SECONDS).toBe(30);
    expect(normalizeAmbientIdleSeconds(60)).toBe(60);
    expect(normalizeAmbientIdleSeconds(45)).toBe(30);
    expect(normalizeAmbientIdleSeconds('15')).toBe(30);
    expect(normalizeAmbientIdleSeconds(undefined)).toBe(30);
    expect(ambientIdleLabel(15)).toBe('15 s');
    expect(ambientIdleLabel(120)).toBe('2 min');
  });

  it('cycles repeat off, all, one and back', () => {
    expect(nextAmbientRepeat('off')).toBe('all');
    expect(nextAmbientRepeat('all')).toBe('one');
    expect(nextAmbientRepeat('one')).toBe('off');
  });

  it('shows the clock in 12 or 24 hour style', () => {
    expect(ambientClock(new Date(2026, 11, 17, 21, 5), false)).toBe('21:05');
    expect(ambientClock(new Date(2026, 11, 17, 21, 5), true)).toBe('9:05');
    expect(ambientClock(new Date(2026, 11, 17, 9, 5), false)).toBe('09:05');
    expect(ambientClock(new Date(2026, 11, 17, 0, 30), true)).toBe('12:30');
  });

  it('moves the content a few points in a loop, never far', () => {
    for (let step = -3; step < 20; step++) {
      const { x, y } = ambientShift(step);
      expect(Math.abs(x)).toBeLessThanOrEqual(6);
      expect(Math.abs(y)).toBeLessThanOrEqual(6);
    }
    expect(ambientShift(8)).toEqual(ambientShift(0));
    for (let step = 0; step < 8; step++) {
      expect(ambientShift(step + 1)).not.toEqual(ambientShift(step));
    }
  });

  it('hands out a copy, so changing it moves nothing later', () => {
    const first = ambientShift(1);
    first.x = 99;
    expect(ambientShift(1).x).not.toBe(99);
  });

  it('wakes the clock right as the minute turns', () => {
    expect(msToNextMinute(new Date(2026, 11, 17, 21, 5, 0, 0))).toBe(60000);
    expect(msToNextMinute(new Date(2026, 11, 17, 21, 5, 59, 500))).toBe(500);
  });
});
