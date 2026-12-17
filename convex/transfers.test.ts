/// <reference types="vite/client" />
import { convexTest } from 'convex-test';
import presenceTest from '@convex-dev/presence/test';
import rateLimiterTest from '@convex-dev/rate-limiter/test';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { internal } from './_generated/api';
import schema from './schema';
import { MAX_LIVE_TRANSFERS, MAX_TRANSFER_BYTES, TRANSFER_TTL_MS } from './transfers';

const modules = {
  ...import.meta.glob('./**/*.ts'),
  ...import.meta.glob('./_generated/*.js')
};

function backend() {
  const t = convexTest(schema, modules);
  presenceTest.register(t);
  rateLimiterTest.register(t);
  return t;
}

type Backend = ReturnType<typeof backend>;

const id = (n: number): string => n.toString(16).padStart(64, '0');

/** Looks like a sealed backup: the LLM1 magic, then opaque bytes. */
function sealed(size = 64): Uint8Array<ArrayBuffer> {
  const bytes = new Uint8Array(size);
  bytes.set([0x4c, 0x4c, 0x4d, 0x31]);
  for (let i = 4; i < size; i++) bytes[i] = (i * 31) & 0xff;
  return bytes;
}

// ArrayBuffer-backed: fetch bodies and Blob parts refuse a view that could be a SharedArrayBuffer.
const send = (t: Backend, lookup: string, body: Uint8Array<ArrayBuffer>) =>
  t.fetch('/transfer/send', {
    method: 'POST',
    headers: { 'Content-Type': 'application/octet-stream', 'X-Transfer-Id': lookup },
    body
  });

const receive = (t: Backend, lookup: unknown) =>
  t.fetch('/transfer/receive', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ id: lookup }) });

const counts = (t: Backend) =>
  t.run(async (ctx) => ({
    rows: (await ctx.db.query('transfers').collect()).length,
    files: (await ctx.db.system.query('_storage').collect()).length
  }));

describe('phone transfers', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });
  afterEach(() => {
    vi.useRealTimers();
  });

  it('hands the exact bytes to the first download, then forgets them', async () => {
    const t = backend();
    const body = sealed(4096);
    const sent = await send(t, id(1), body);
    expect(sent.status).toBe(200);
    const { expiresAtMs } = (await sent.json()) as { expiresAtMs: number };
    expect(expiresAtMs - Date.now()).toBeLessThanOrEqual(TRANSFER_TTL_MS);
    expect(expiresAtMs - Date.now()).toBeGreaterThan(TRANSFER_TTL_MS - 5_000);
    expect(sent.headers.get('cache-control')).toBe('no-store');

    const got = await receive(t, id(1));
    expect(got.status).toBe(200);
    expect(new Uint8Array(await got.arrayBuffer())).toEqual(body);

    expect((await receive(t, id(1))).status).toBe(404);
    expect(await counts(t)).toEqual({ rows: 0, files: 0 });
    await t.finishAllScheduledFunctions(vi.runAllTimers);
  });

  it('deletes an unused backup after ten minutes', async () => {
    const t = backend();
    expect((await send(t, id(2), sealed())).status).toBe(200);
    expect(await counts(t)).toEqual({ rows: 1, files: 1 });

    vi.advanceTimersByTime(TRANSFER_TTL_MS + 1000);
    await t.finishAllScheduledFunctions(vi.runAllTimers);

    expect(await counts(t)).toEqual({ rows: 0, files: 0 });
    expect((await receive(t, id(2))).status).toBe(404);
  });

  it('lets the old phone stop sharing', async () => {
    const t = backend();
    await send(t, id(3), sealed());
    const stopped = await t.fetch('/transfer/cancel', { method: 'POST', body: JSON.stringify({ id: id(3) }) });
    expect(stopped.status).toBe(200);
    expect(await counts(t)).toEqual({ rows: 0, files: 0 });
    expect((await receive(t, id(3))).status).toBe(404);
    await t.finishAllScheduledFunctions(vi.runAllTimers);
  });

  it('refuses ids, bodies and sizes that are not a sealed backup', async () => {
    const t = backend();
    expect((await send(t, 'not-hex', sealed())).status).toBe(400);
    expect((await send(t, id(0xabc).toUpperCase(), sealed())).status).toBe(400);
    expect((await send(t, id(4), new TextEncoder().encode('{"songs":[]}'.padEnd(64, ' ')))).status).toBe(400);
    expect((await send(t, id(4), sealed(16))).status).toBe(400);
    expect((await send(t, id(4), sealed(MAX_TRANSFER_BYTES + 1))).status).toBe(413);

    expect((await receive(t, '../../etc')).status).toBe(400);
    expect((await receive(t, { $gt: '' })).status).toBe(400);
    const huge = await t.fetch('/transfer/receive', { method: 'POST', body: JSON.stringify({ id: id(4), pad: 'x'.repeat(1000) }) });
    expect(huge.status).toBe(400);
    const notJson = await t.fetch('/transfer/receive', { method: 'POST', body: 'id=' + id(4) });
    expect(notJson.status).toBe(400);

    expect(await counts(t)).toEqual({ rows: 0, files: 0 });
  });

  it('never lets a second upload replace a waiting backup', async () => {
    const t = backend();
    const first = sealed(100);
    await send(t, id(5), first);
    expect((await send(t, id(5), sealed(200))).status).toBe(409);
    expect(new Uint8Array(await (await receive(t, id(5))).arrayBuffer())).toEqual(first);
    expect(await counts(t)).toEqual({ rows: 0, files: 0 });
    await t.finishAllScheduledFunctions(vi.runAllTimers);
  });

  it('slows down anyone guessing codes', async () => {
    const t = backend();
    await send(t, id(6), sealed());
    let limited = 0;
    for (let n = 100; n < 170; n++) {
      if ((await receive(t, id(n))).status === 429) limited++;
    }
    expect(limited).toBeGreaterThan(0);
    // Guessers being slowed down do not lock out the person who has the real code.
    expect((await receive(t, id(6))).status).toBe(200);
    vi.advanceTimersByTime(61_000);
    expect((await receive(t, id(170))).status).toBe(404);
    await t.finishAllScheduledFunctions(vi.runAllTimers);
  });

  it('turns new uploads away once too much is waiting, so no one can fill storage', async () => {
    const t = backend();
    await t.run(async (ctx) => {
      for (let n = 0; n < MAX_LIVE_TRANSFERS; n++) {
        const storageId = await ctx.storage.store(new Blob([sealed()]));
        await ctx.db.insert('transfers', { lookup: id(1000 + n), storageId, size: 64, expiresAtMs: Date.now() + TRANSFER_TTL_MS });
      }
    });
    expect((await send(t, id(8), sealed())).status).toBe(429);
    vi.advanceTimersByTime(TRANSFER_TTL_MS + 1000);
    await t.mutation(internal.transfers.sweep, {});
    expect((await send(t, id(8), sealed())).status).toBe(200);
    await t.finishAllScheduledFunctions(vi.runAllTimers);
  });

  it('sweeps rows whose scheduled delete was missed', async () => {
    const t = backend();
    await t.run(async (ctx) => {
      const storageId = await ctx.storage.store(new Blob([sealed()]));
      await ctx.db.insert('transfers', { lookup: id(7), storageId, size: 64, expiresAtMs: Date.now() - 1 });
    });
    await t.mutation(internal.transfers.sweep, {});
    expect(await counts(t)).toEqual({ rows: 0, files: 0 });
  });
});
