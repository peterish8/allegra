import assert from 'node:assert/strict';
import { createHmac } from 'node:crypto';
import test from 'node:test';

import worker from '../../workers/faces/index.mjs';

const FACE = 'a'.repeat(32);
const SECRET = 'a test secret';
const JPEG = new Uint8Array([0xff, 0xd8, 0xff, 0xe0, 1, 2, 3]);
function store() {
  const kept = new Map();
  return { kept, FACES_SECRET: SECRET, FACES: { get: async (k) => kept.get(k) ?? null, put: async (k, v) => { kept.set(k, v); }, delete: async (k) => { kept.delete(k); } } };
}
/** Signed just as convex/faces.ts signs. */
function call(env, method, { body, until = Date.now() + 60_000, signed = method, secret = SECRET, length } = {}) {
  const sig = createHmac('sha256', secret).update(`${signed}\n${FACE}\n${until}`).digest('hex');
  const headers = body ? { 'Content-Length': String(length ?? body.length) } : {};
  return worker.fetch(new Request(`https://faces.test/${FACE}?until=${until}&sig=${sig}`, { method, body, headers }), env);
}

test('keeps a permitted picture, shows it and takes it away', async () => {
  const env = store();
  assert.equal((await call(env, 'GET')).status, 404);
  assert.equal((await call(env, 'PUT', { body: JPEG })).status, 201);
  const seen = await worker.fetch(new Request(`https://faces.test/${FACE}`), env);
  assert.equal(seen.headers.get('content-type'), 'image/jpeg');
  assert.equal(seen.headers.get('x-content-type-options'), 'nosniff');
  assert.deepEqual(new Uint8Array(await seen.arrayBuffer()), JPEG);
  assert.equal((await call(env, 'DELETE')).status, 204);
  assert.equal(env.kept.size, 0);
});

test('refuses a permit that is wrong, old, for another act or missing', async () => {
  const env = store();
  for (const wrong of [{ secret: 'guess' }, { until: Date.now() - 1 }, { signed: 'DELETE' }]) assert.equal((await call(env, 'PUT', { body: JPEG, ...wrong })).status, 403);
  assert.equal((await worker.fetch(new Request(`https://faces.test/${FACE}`, { method: 'DELETE' }), env)).status, 403);
  assert.equal((await call({ ...env, FACES_SECRET: undefined }, 'PUT', { body: JPEG })).status, 403);
  assert.equal(env.kept.size, 0);
});

test('takes only small pictures, whatever the sender calls them', async () => {
  const env = store();
  const big = new Uint8Array(300 * 1024 + 1);
  big.set(JPEG);
  assert.equal((await call(env, 'PUT', { body: new TextEncoder().encode('<svg onload=alert(1)>') })).status, 415);
  assert.equal((await call(env, 'PUT', { body: big })).status, 413);
  assert.equal((await call(env, 'PUT', { body: big, length: 10 })).status, 413);
  assert.equal((await call(env, 'POST', { body: JPEG })).status, 405);
  assert.equal((await worker.fetch(new Request('https://faces.test/elsewhere'), env)).status, 404);
  assert.equal(env.kept.size, 0);
});
