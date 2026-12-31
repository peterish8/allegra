import assert from 'node:assert/strict';
import { test } from 'node:test';

import { pickStreamKbps, StreamQuality } from './streamQuality';

test('a good or unknown connection keeps the best version', () => {
  assert.equal(pickStreamKbps({}, 0), null);
  assert.equal(pickStreamKbps({ effectiveType: '4g', downlink: 10 }, 0), null);
});

test('weak connections and data saver get smaller files', () => {
  assert.equal(pickStreamKbps({ saveData: true, effectiveType: '4g' }, 0), 64);
  assert.equal(pickStreamKbps({ effectiveType: '2g' }, 0), 64);
  assert.equal(pickStreamKbps({ effectiveType: '3g' }, 0), 128);
  assert.equal(pickStreamKbps({ downlink: 0.6 }, 0), 128);
});

test('a wait makes the next song lighter and never changes the one that is playing', () => {
  let now = 0;
  const quality = new StreamQuality(() => ({}), () => now);
  assert.equal(quality.urlFor('/api/stream/a'), '/api/stream/a');
  quality.stalled();
  assert.equal(quality.urlFor('/api/stream/a'), '/api/stream/a');
  assert.equal(quality.urlFor('/api/stream/b'), '/api/stream/b?quality=128');
  quality.stalled();
  assert.equal(quality.urlFor('/api/stream/c'), '/api/stream/c?quality=64');
  now = 200_000;
  assert.equal(quality.urlFor('/api/stream/d'), '/api/stream/d');
});

test('addresses that are not our stream are left alone', () => {
  const quality = new StreamQuality(() => ({ saveData: true }));
  assert.equal(quality.urlFor('blob:https://x/1'), 'blob:https://x/1');
  assert.equal(quality.urlFor(''), '');
});
