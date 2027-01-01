/**
 * A listener's profile picture. The bytes live on Cloudflare (workers/faces); here is only which picture is whose, and the
 * permits to put one there or take it away. Friends are sent its address (`personOf` in friends.ts), nobody else is.
 */
import { v } from 'convex/values';

import { internal } from './_generated/api';
import { internalAction, internalMutation, mutation, type MutationCtx } from './_generated/server';
import { fail, handleRow, limit, requireNamed, requireUser } from './friends';

const PERMIT_MS = 5 * 60 * 1000;
const TRIES = 6;
const hex = (bytes: Uint8Array): string => Array.from(bytes, b => b.toString(16).padStart(2, '0')).join('');

async function permit(method: 'PUT' | 'DELETE', face: string): Promise<string | null> {
  const home = process.env.FACES_URL;
  const secret = process.env.FACES_SECRET;
  if (!home || !secret) return null;
  const until = Date.now() + PERMIT_MS;
  const key = await crypto.subtle.importKey('raw', new TextEncoder().encode(secret), { name: 'HMAC', hash: 'SHA-256' }, false, ['sign']);
  const sig = await crypto.subtle.sign('HMAC', key, new TextEncoder().encode(`${method}\n${face}\n${until}`));
  return `${home}/${face}?until=${until}&sig=${hex(new Uint8Array(sig))}`;
}

/** Takes pictures off Cloudflare, once this change has been kept. */
export async function dropFaces(ctx: MutationCtx, ...faces: (string | undefined)[]): Promise<void> {
  for (const face of faces) if (face) await ctx.scheduler.runAfter(0, internal.faces.drop, { face, tries: 0 });
}

/** Where the phone may put a new picture. It is not shown to anybody before `finish`. */
export const begin = mutation({
  args: {},
  returns: v.object({ face: v.string(), url: v.string() }),
  handler: async (ctx) => {
    const mine = await requireNamed(ctx);
    await limit(ctx, 'face', mine.userId);
    const face = hex(crypto.getRandomValues(new Uint8Array(16)));
    const url = await permit('PUT', face);
    if (!url) fail('faces_off', 'Pictures are not available right now.');
    await dropFaces(ctx, mine.pendingFace);
    await ctx.db.patch(mine._id, { pendingFace: face });
    return { face, url };
  }
});

/** The picture has arrived: it takes the place of the one before. */
export const finish = mutation({
  args: { face: v.string() },
  returns: v.null(),
  handler: async (ctx, args) => {
    const mine = await requireNamed(ctx);
    if (mine.face === args.face) return null;
    if (mine.pendingFace !== args.face) fail('not_found', 'That picture didn’t arrive. Try again.');
    await dropFaces(ctx, mine.face);
    await ctx.db.patch(mine._id, { face: args.face, pendingFace: undefined });
    return null;
  }
});

async function clear(ctx: MutationCtx, userId: string): Promise<void> {
  const row = await handleRow(ctx, userId);
  if (!row) return;
  await dropFaces(ctx, row.face, row.pendingFace);
  await ctx.db.patch(row._id, { face: undefined, pendingFace: undefined });
}

export const remove = mutation({
  args: {},
  returns: v.null(),
  handler: async (ctx) => { await clear(ctx, await requireUser(ctx)); return null; }
});

/** For a picture somebody reported: `npx convex run faces:takeDown '{"name":"their_name"}'`. */
export const takeDown = internalMutation({
  args: { name: v.string() },
  returns: v.null(),
  handler: async (ctx, args) => {
    const row = await ctx.db.query('handles').withIndex('by_name', q => q.eq('name', args.name)).unique();
    if (row) await clear(ctx, row.userId);
    return null;
  }
});

/** A picture its owner gave up has to go, so one that could not be reached is tried again, later each time. */
export const drop = internalAction({
  args: { face: v.string(), tries: v.number() },
  returns: v.null(),
  handler: async (ctx, args): Promise<null> => {
    const url = await permit('DELETE', args.face);
    if (!url) return null;
    const gone = await fetch(url, { method: 'DELETE', signal: AbortSignal.timeout(10_000) }).then(r => r.ok, () => false);
    if (!gone && args.tries < TRIES) await ctx.scheduler.runAfter(60_000 * 4 ** args.tries, internal.faces.drop, { face: args.face, tries: args.tries + 1 });
    return null;
  }
});
