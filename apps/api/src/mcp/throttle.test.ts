import assert from 'node:assert/strict';
import test from 'node:test';

import { ToolThrottle } from './throttle.js';

test('allows up to the limit per key in a window, then refuses until the window passes', () => {
  let now = 1_000;
  const throttle = new ToolThrottle(2, 60_000, () => now);
  assert.equal(throttle.take('a'), true);
  assert.equal(throttle.take('a'), true);
  assert.equal(throttle.take('a'), false);
  assert.equal(throttle.take('b'), true, 'each key has its own allowance');
  now += 60_000;
  assert.equal(throttle.take('a'), true);
});

test('keeps at most maxKeys keys in memory', () => {
  let now = 0;
  const throttle = new ToolThrottle(1, 60_000, () => now, 3);
  for (const key of ['a', 'b', 'c', 'd']) {
    now += 1;
    throttle.take(key);
  }
  // 'a' was dropped as the oldest, so it starts a fresh window.
  assert.equal(throttle.take('a'), true);
  assert.equal(throttle.take('d'), false);
});
