/**
 * Listening now, and knocking. Listening now is one row per person, written only on a change of song and only when they turned
 * it on. A knock lives a minute. Letting somebody in hands them the code of a LuvLink room the receiver hosts; "later" looks to
 * the knocker exactly like no answer at all.
 */
import { v } from 'convex/values';

import { internal } from './_generated/api';
import type { Doc, Id } from './_generated/dataModel';
import { internalMutation, mutation, query, type MutationCtx } from './_generated/server';
import { areFriends, friendsOf, fail, handleRow, limit, person, personOf, requireFriend, requireNamed, requireUser } from './friends';
import { hashCode } from './luvLink';
import { checkShared } from './moments';
import { songSnapshot } from './schema';

export const KNOCK_MS = 60_000;
/** Once let in, the code stays long enough to be read and used. */
const LET_IN_MS = 30_000;
const MOST_LISTENING_MS = 15 * 60_000;

/** Told on a new song, on a pause (no song) and nowhere else: no heartbeat. */
export const playing = mutation({
  args: { song: v.union(songSnapshot, v.null()), positionSec: v.optional(v.number()) },
  returns: v.boolean(),
  handler: async (ctx, args) => {
    const mine = await requireNamed(ctx);
    const row = await ctx.db.query('listening').withIndex('by_userId', q => q.eq('userId', mine.userId)).unique();
    if (!args.song || !mine.showListening) {
      if (row) await ctx.db.delete(row._id);
      return false;
    }
    checkShared(args.song);
    await limit(ctx, 'playing', mine.userId);
    const now = Date.now();
    const at = Number.isFinite(args.positionSec) ? Math.max(0, args.positionSec ?? 0) : 0;
    const until = now + Math.min(MOST_LISTENING_MS, Math.max(0, args.song.duration - at) * 1000 + 60_000);
    const value = { userId: mine.userId, song: args.song, startedAt: now, until };
    if (row) await ctx.db.replace(row._id, value); else await ctx.db.insert('listening', value);
    return true;
  }
});

const nowRow = (ctx: MutationCtx, userId: string) => ctx.db.query('listening').withIndex('by_userId', q => q.eq('userId', userId)).unique();

/** Friends who are listening. A query does not rerun when time passes: compare `until`. */
export const listening = query({
  args: {},
  returns: v.array(v.object({ from: person, song: songSnapshot, startedAt: v.number(), until: v.number() })),
  handler: async (ctx) => {
    const me = await requireUser(ctx);
    const out = [];
    for (const friend of await friendsOf(ctx, me)) {
      const row = await ctx.db.query('listening').withIndex('by_userId', q => q.eq('userId', friend.userId)).unique();
      if (row && row.until > Date.now() && friend.showListening) out.push({ from: personOf(friend), song: row.song, startedAt: row.startedAt, until: row.until });
    }
    return out;
  }
});

/** A friend who is listening now, or one whose phone is beside this one and said so with its token. */
export const knock = mutation({
  args: { name: v.string(), token: v.optional(v.string()) },
  returns: v.object({ id: v.id('knocks'), endsAt: v.number() }),
  handler: async (ctx, args) => {
    const me = (await requireNamed(ctx)).userId;
    const other = await requireFriend(ctx, me, args.name);
    const now = Date.now();
    const open = await ctx.db.query('knocks').withIndex('by_fromId_and_toId', q => q.eq('fromId', me).eq('toId', other.userId)).take(5);
    const live = open.find(row => row.endsAt > now);
    if (live) return { id: live._id, endsAt: live.endsAt };
    const token = args.token;
    const near = token ? await ctx.db.query('nearby').withIndex('by_token', q => q.eq('token', token)).unique() : null;
    const here = near !== null && near.userId === other.userId && near.expiresAt > now;
    const row = await nowRow(ctx, other.userId);
    if (!here && !(row && row.until > now && other.showListening)) fail('not_listening', 'They are not listening right now.');
    await limit(ctx, 'knock', me);
    const endsAt = now + KNOCK_MS;
    const id = await ctx.db.insert('knocks', { fromId: me, toId: other.userId, createdAt: now, endsAt, later: false });
    await ctx.scheduler.runAt(endsAt, internal.knocks.end, { id });
    return { id, endsAt };
  }
});

export const incoming = query({
  args: {},
  returns: v.array(v.object({ id: v.id('knocks'), from: person, createdAt: v.number(), endsAt: v.number() })),
  handler: async (ctx) => {
    const me = await requireUser(ctx);
    const rows = await ctx.db.query('knocks').withIndex('by_toId_and_endsAt', q => q.eq('toId', me).gt('endsAt', Date.now())).take(20);
    const out = [];
    for (const row of rows) {
      if (row.later || row.code || !(await areFriends(ctx, me, row.fromId))) continue;
      const from = await handleRow(ctx, row.fromId);
      if (from) out.push({ id: row._id, from: personOf(from), createdAt: row.createdAt, endsAt: row.endsAt });
    }
    return out;
  }
});

/** The caller's own open knocks. Nothing here tells "later" from silence. */
export const sent = query({
  args: {},
  returns: v.array(v.object({ id: v.id('knocks'), to: person, endsAt: v.number(), code: v.optional(v.string()) })),
  handler: async (ctx) => {
    const me = await requireUser(ctx);
    const rows = await ctx.db.query('knocks').withIndex('by_fromId_and_toId', q => q.eq('fromId', me)).take(50);
    const out = [];
    for (const row of rows) {
      if (row.endsAt <= Date.now() || !(await areFriends(ctx, me, row.toId))) continue;
      const to = await handleRow(ctx, row.toId);
      if (to) out.push({ id: row._id, to: personOf(to), endsAt: row.endsAt, ...(row.code ? { code: row.code } : {}) });
    }
    return out;
  }
});

/** A knock at the caller's own door that is still open and from a friend. */
async function atMyDoor(ctx: MutationCtx, me: string, id: Id<'knocks'>): Promise<Doc<'knocks'>> {
  const row = await ctx.db.get(id);
  if (!row || row.toId !== me || row.endsAt <= Date.now() || !(await areFriends(ctx, me, row.fromId))) fail('knock_gone', 'That knock has ended.');
  return row;
}

/** Called after the receiver's app made a LuvLink room: only the host of the room behind the code can hand it on. */
export const letIn = mutation({
  args: { id: v.id('knocks'), code: v.string() },
  returns: v.null(),
  handler: async (ctx, args) => {
    const me = await requireUser(ctx);
    const row = await atMyDoor(ctx, me, args.id);
    const code = args.code.trim().toUpperCase();
    const codeHash = await hashCode(code);
    const invite = await ctx.db.query('luvLinkInvites').withIndex('by_codeHash', q => q.eq('codeHash', codeHash)).unique();
    const room = invite ? await ctx.db.get(invite.roomId) : null;
    const now = Date.now();
    if (!invite || invite.revokedAtMs !== undefined || invite.expiresAtMs <= now || !room || room.status !== 'active' || room.expiresAtMs <= now || room.hostUserId !== me) {
      fail('not_your_room', 'Start your own LuvLink to let them in.');
    }
    const endsAt = Math.max(row.endsAt, now + LET_IN_MS);
    await ctx.db.patch(row._id, { code, endsAt });
    await ctx.scheduler.runAt(endsAt, internal.knocks.end, { id: row._id });
    return null;
  }
});

/** Hides the knock here and changes nothing the knocker can see. */
export const later = mutation({
  args: { id: v.id('knocks') },
  returns: v.null(),
  handler: async (ctx, args) => {
    const me = await requireUser(ctx);
    const row = await atMyDoor(ctx, me, args.id);
    await ctx.db.patch(row._id, { later: true });
    return null;
  }
});

/** The knocker takes it back, or is in. */
export const cancel = mutation({
  args: { id: v.id('knocks') },
  returns: v.null(),
  handler: async (ctx, args) => {
    const me = await requireUser(ctx);
    const row = await ctx.db.get(args.id);
    if (row && row.fromId === me) await ctx.db.delete(row._id);
    return null;
  }
});

export const end = internalMutation({
  args: { id: v.id('knocks') },
  returns: v.null(),
  handler: async (ctx, args) => {
    const row = await ctx.db.get(args.id);
    // Letting in moves the end on, and schedules this again.
    if (row && row.endsAt <= Date.now()) await ctx.db.delete(row._id);
    return null;
  }
});

/** Everything here and in nearby.ts that has run out, by index. */
export const sweep = internalMutation({
  args: {},
  returns: v.null(),
  handler: async (ctx) => {
    const now = Date.now();
    const playingRows = await ctx.db.query('listening').withIndex('by_until', q => q.lt('until', now)).take(200);
    const knockRows = await ctx.db.query('knocks').withIndex('by_endsAt', q => q.lt('endsAt', now)).take(200);
    const tokens = await ctx.db.query('nearby').withIndex('by_expiresAt', q => q.lt('expiresAt', now)).take(200);
    for (const row of [...playingRows, ...knockRows, ...tokens]) await ctx.db.delete(row._id);
    if ([playingRows, knockRows, tokens].some(rows => rows.length === 200)) await ctx.scheduler.runAfter(0, internal.knocks.sweep, {});
    return null;
  }
});
