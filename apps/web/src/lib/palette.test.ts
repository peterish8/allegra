import assert from 'node:assert/strict';
import test from 'node:test';

import { darkStripFromPixels, DEFAULT_PALETTE, paletteFromPixels } from './palette';

test('cover palettes use neutral tones even for saturated artwork', () => {
  const palette = paletteFromPixels(new Uint8ClampedArray([255, 0, 0, 255, 0, 255, 0, 255, 0, 0, 255, 255]));
  for (const tone of Object.values(palette)) {
    assert.match(tone, /^#([0-9a-f]{2})\1\1$/);
  }
  assert.notDeepEqual(paletteFromPixels(new Uint8ClampedArray([0, 0, 0, 255])), paletteFromPixels(new Uint8ClampedArray([255, 255, 255, 255])));
});

test('transparent covers use the default palette', () => {
  assert.deepEqual(paletteFromPixels(new Uint8ClampedArray([255, 0, 0, 0])), DEFAULT_PALETTE);
});

test('song strips use a dark version of visible artwork colors', () => {
  assert.equal(darkStripFromPixels(new Uint8ClampedArray([255, 0, 0, 255, 0, 255, 0, 0])), '#410e0e');
  assert.equal(darkStripFromPixels(new Uint8ClampedArray([0, 255, 0, 0])), null);
});
