/**
 * Move to a new phone without an account: LuvLyrics uploads one encrypted backup, the new phone
 * downloads it once with the transfer code, and it is gone.
 *
 * What the server can and cannot see:
 * - It stores only ciphertext. The AES-256-GCM key is derived from the transfer code on the phones
 *   (apps/mobile/src/services/transfer/transferCrypto.ts) and never sent.
 * - It files the backup under `lookup`, a 64-hex HKDF output of the code. That id cannot be turned
 *   back into the code or the key. It travels in a header or a POST body, never in a URL, so it is
 *   not written to request logs, and nothing here logs it or the backup.
 *
 * Limits: one backup is at most 16 MB and lives ten minutes; the first download deletes it; new
 * uploads and failed lookups are rate-limited for the whole deployment (there is no account to
 * limit by), and at most MAX_LIVE_TRANSFERS backups (MAX_LIVE_BYTES in all) wait at once. The code
 * has 75 random bits, so the limits are a second wall, not the only one.
 *
 * Routes (convex/http.ts, on the deployment's .convex.site host):
 *   POST /transfer/send     body: encrypted bytes, header X-Transfer-Id: <lookup>  → { expiresAtMs }
 *   POST /transfer/receive  body: { "id": "<lookup>" }                           → encrypted bytes
 *   POST /transfer/cancel   body: { "id": "<lookup>" }                           → { ok: true }
 */
import { MINUTE, RateLimiter } from '@convex-dev/rate-limiter';
import { v } from 'convex/values';

import { components, internal } from './_generated/api';
import type { Id } from './_generated/dataModel';
import { httpAction, internalMutation, type MutationCtx } from './_generated/server';

export const TRANSFER_TTL_MS = 10 * MINUTE;
/** Under the 20 MB limit Convex puts on an HTTP action's request and response. */
export const MAX_TRANSFER_BYTES = 16 * 1024 * 1024;
/** "LLM1" + 12-byte nonce + 16-byte tag: anything shorter is not a sealed backup. */
const MIN_TRANSFER_BYTES = 32;
const MAGIC = [0x4c, 0x4c, 0x4d, 0x31];
const LOOKUP = /^[0-9a-f]{64}$/;
const MAX_JSON_BODY = 256;
/**
 * A ceiling on what waits on the server at once, across everyone. Uploads need no account, so this
 * is what stops one caller from filling storage: past it, new uploads get "busy" until old ones
 * are taken or expire (ten minutes at most).
 */
export const MAX_LIVE_TRANSFERS = 40;
export const MAX_LIVE_BYTES = 256 * 1024 * 1024;

const limiter = new RateLimiter(components.rateLimiter, {
  // Deployment-wide: there is no account or device id to key on, and both would be free to forge.
  transferSend: { kind: 'token bucket', rate: 30, period: MINUTE, capacity: 30 },
  transferMiss: { kind: 'fixed window', rate: 60, period: MINUTE }
});
const EVERYONE = 'all';

const lookupArg = v.string();

const assertLookup = (lookup: string): void => {
  if (!LOOKUP.test(lookup)) throw new Error('bad transfer id');
};

async function deleteFile(ctx: MutationCtx, storageId: Id<'_storage'>): Promise<void> {
  if (await ctx.db.system.get(storageId)) await ctx.storage.delete(storageId);
}

/**
 * Before storing an upload: a rate-limit token, room under the storage ceiling and an unused id.
 * Returns a status, never throws, so the token is kept.
 */
export const reserve = internalMutation({
  args: { lookup: lookupArg, size: v.number() },
  handler: async (ctx, { lookup, size }): Promise<'ok' | 'rate_limited' | 'taken'> => {
    assertLookup(lookup);
    const status = await limiter.limit(ctx, 'transferSend', { key: EVERYONE });
    if (!status.ok) return 'rate_limited';
    const live = await ctx.db
      .query('transfers')
      .withIndex('by_expires', (q) => q.gt('expiresAtMs', Date.now()))
      .take(MAX_LIVE_TRANSFERS);
    const liveBytes = live.reduce((sum, row) => sum + row.size, 0);
    if (live.length >= MAX_LIVE_TRANSFERS || liveBytes + size > MAX_LIVE_BYTES) return 'rate_limited';
    const existing = await ctx.db.query('transfers').withIndex('by_lookup', (q) => q.eq('lookup', lookup)).first();
    return existing ? 'taken' : 'ok';
  }
});

/** Files a stored upload under its id and schedules its deletion. */
export const record = internalMutation({
  args: { lookup: lookupArg, storageId: v.id('_storage'), size: v.number() },
  handler: async (ctx, { lookup, storageId, size }): Promise<{ status: 'ok'; expiresAtMs: number } | { status: 'taken' }> => {
    assertLookup(lookup);
    const existing = await ctx.db.query('transfers').withIndex('by_lookup', (q) => q.eq('lookup', lookup)).first();
    if (existing) {
      await deleteFile(ctx, storageId);
      return { status: 'taken' };
    }
    const expiresAtMs = Date.now() + TRANSFER_TTL_MS;
    const id = await ctx.db.insert('transfers', { lookup, storageId, size, expiresAtMs });
    await ctx.scheduler.runAfter(TRANSFER_TTL_MS, internal.transfers.expire, { id });
    return { status: 'ok', expiresAtMs };
  }
});

/**
 * Hands out a backup once: the row goes in the same transaction, so two phones racing with the
 * same code cannot both get it. A miss spends one of the deployment's failed-lookup tokens.
 */
export const take = internalMutation({
  args: { lookup: lookupArg },
  handler: async (ctx, { lookup }): Promise<{ status: 'ok'; storageId: Id<'_storage'> } | { status: 'not_found' | 'rate_limited' }> => {
    assertLookup(lookup);
    const row = await ctx.db.query('transfers').withIndex('by_lookup', (q) => q.eq('lookup', lookup)).first();
    if (row && row.expiresAtMs > Date.now()) {
      await ctx.db.delete(row._id);
      // The HTTP action deletes the file as soon as it has read it; this is the backstop if it never gets there.
      await ctx.scheduler.runAfter(MINUTE, internal.transfers.dropFile, { storageId: row.storageId });
      return { status: 'ok', storageId: row.storageId };
    }
    if (row) {
      await ctx.db.delete(row._id);
      await deleteFile(ctx, row.storageId);
    }
    const status = await limiter.limit(ctx, 'transferMiss', { key: EVERYONE });
    return { status: status.ok ? 'not_found' : 'rate_limited' };
  }
});

/** The old phone stopped sharing. */
export const cancel = internalMutation({
  args: { lookup: lookupArg },
  handler: async (ctx, { lookup }) => {
    assertLookup(lookup);
    const row = await ctx.db.query('transfers').withIndex('by_lookup', (q) => q.eq('lookup', lookup)).first();
    if (row) {
      await ctx.db.delete(row._id);
      await deleteFile(ctx, row.storageId);
    }
    return null;
  }
});

export const expire = internalMutation({
  args: { id: v.id('transfers') },
  handler: async (ctx, { id }) => {
    const row = await ctx.db.get(id);
    if (!row) return null;
    await ctx.db.delete(id);
    await deleteFile(ctx, row.storageId);
    return null;
  }
});

export const dropFile = internalMutation({
  args: { storageId: v.id('_storage') },
  handler: async (ctx, { storageId }) => {
    await deleteFile(ctx, storageId);
    return null;
  }
});

/** Cron backstop for anything the scheduled expiry missed. */
export const sweep = internalMutation({
  args: {},
  handler: async (ctx) => {
    const stale = await ctx.db.query('transfers').withIndex('by_expires', (q) => q.lt('expiresAtMs', Date.now())).take(100);
    for (const row of stale) {
      await ctx.db.delete(row._id);
      await deleteFile(ctx, row.storageId);
    }
    return null;
  }
});

// ── HTTP ────────────────────────────────────────────────────────────────────

const NO_STORE = { 'Cache-Control': 'no-store', 'X-Content-Type-Options': 'nosniff' };

const json = (status: number, body: Record<string, unknown>): Response =>
  new Response(JSON.stringify(body), { status, headers: { ...NO_STORE, 'Content-Type': 'application/json' } });

/**
 * The request body, or null once it passes max bytes. The cap holds while reading, so a body
 * with a missing or false Content-Length is never buffered past it.
 */
async function readCapped(request: Request, max: number): Promise<Uint8Array<ArrayBuffer> | null> {
  const declared = request.headers.get('content-length');
  if (declared !== null) {
    const n = Number(declared);
    if (!Number.isFinite(n) || n < 0 || n > max) return null;
  }
  if (!request.body) return new Uint8Array(new ArrayBuffer(0));
  const reader = request.body.getReader();
  const chunks: Uint8Array[] = [];
  let total = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    total += value.byteLength;
    if (total > max) {
      await reader.cancel().catch(() => undefined);
      return null;
    }
    chunks.push(value);
  }
  const out = new Uint8Array(new ArrayBuffer(total));
  let at = 0;
  for (const chunk of chunks) {
    out.set(chunk, at);
    at += chunk.byteLength;
  }
  return out;
}

/** The id from a tiny JSON body, or null. Bounded before parsing. */
async function readId(request: Request): Promise<string | null> {
  const raw = await readCapped(request, MAX_JSON_BODY);
  if (!raw) return null;
  try {
    const body: unknown = JSON.parse(new TextDecoder().decode(raw));
    if (typeof body !== 'object' || body === null) return null;
    const id = (body as { id?: unknown }).id;
    return typeof id === 'string' && LOOKUP.test(id) ? id : null;
  } catch {
    return null;
  }
}

export const sendTransfer = httpAction(async (ctx, request) => {
  const lookup = request.headers.get('x-transfer-id') ?? '';
  if (!LOOKUP.test(lookup)) return json(400, { error: 'bad_request' });
  const bytes = await readCapped(request, MAX_TRANSFER_BYTES);
  if (!bytes) return json(413, { error: 'too_large' });
  if (bytes.byteLength < MIN_TRANSFER_BYTES || MAGIC.some((b, i) => bytes[i] !== b)) return json(400, { error: 'bad_request' });

  const reserved = await ctx.runMutation(internal.transfers.reserve, { lookup, size: bytes.byteLength });
  if (reserved === 'rate_limited') return json(429, { error: 'rate_limited' });
  if (reserved === 'taken') return json(409, { error: 'taken' });

  const storageId = await ctx.storage.store(new Blob([bytes], { type: 'application/octet-stream' }));
  let recorded: { status: 'ok'; expiresAtMs: number } | { status: 'taken' };
  try {
    recorded = await ctx.runMutation(internal.transfers.record, { lookup, storageId, size: bytes.byteLength });
  } catch (error) {
    // Without its row nothing would ever delete this file.
    await ctx.runMutation(internal.transfers.dropFile, { storageId }).catch(() => undefined);
    throw error;
  }
  if (recorded.status !== 'ok') return json(409, { error: 'taken' });
  return json(200, { expiresAtMs: recorded.expiresAtMs });
});

export const receiveTransfer = httpAction(async (ctx, request) => {
  const lookup = await readId(request);
  if (!lookup) return json(400, { error: 'bad_request' });
  const taken = await ctx.runMutation(internal.transfers.take, { lookup });
  if (taken.status === 'rate_limited') return json(429, { error: 'rate_limited' });
  if (taken.status !== 'ok') return json(404, { error: 'not_found' });

  const blob = await ctx.storage.get(taken.storageId);
  if (!blob) return json(404, { error: 'not_found' });
  const bytes = await blob.arrayBuffer();
  await ctx.runMutation(internal.transfers.dropFile, { storageId: taken.storageId });
  return new Response(bytes, { status: 200, headers: { ...NO_STORE, 'Content-Type': 'application/octet-stream' } });
});

export const cancelTransfer = httpAction(async (ctx, request) => {
  const lookup = await readId(request);
  if (!lookup) return json(400, { error: 'bad_request' });
  await ctx.runMutation(internal.transfers.cancel, { lookup });
  return json(200, { ok: true });
});
