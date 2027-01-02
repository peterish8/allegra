/**
 * Friends: a handle, asking and accepting, and the way out. Moments, knocks and nearby live beside this file and all of them
 * ask `areFriends` before showing one listener anything of another. People are named by their handle; no user id leaves here.
 */
import { RateLimiter } from '@convex-dev/rate-limiter';
import { ConvexError, v, type Infer } from 'convex/values';

import { REPORT_DETAILS_MAX } from '../packages/shared/legal';
import { components } from './_generated/api';
import type { Doc } from './_generated/dataModel';
import { mutation, query, type MutationCtx, type QueryCtx } from './_generated/server';
import { dropFaces } from './faces';
import { liveAuthUserId } from './liveUser';
import { profileFlow } from './schema';

const HOUR = 60 * 60 * 1000;
const DAY = 24 * HOUR;
const limiter = new RateLimiter(components.rateLimiter, {
  handle: { kind: 'fixed window', rate: 10, period: HOUR },
  search: { kind: 'fixed window', rate: 60, period: HOUR },
  ask: { kind: 'fixed window', rate: 20, period: DAY },
  report: { kind: 'fixed window', rate: 10, period: DAY },
  moment: { kind: 'fixed window', rate: 10, period: DAY },
  react: { kind: 'fixed window', rate: 120, period: HOUR },
  playing: { kind: 'fixed window', rate: 120, period: HOUR },
  knock: { kind: 'fixed window', rate: 6, period: HOUR },
  nearbyOpen: { kind: 'fixed window', rate: 40, period: HOUR },
  nearbyWho: { kind: 'fixed window', rate: 120, period: HOUR },
  face: { kind: 'fixed window', rate: 10, period: HOUR },
  flow: { kind: 'fixed window', rate: 60, period: HOUR }
});

export const HANDLE_CHANGE_MS = 14 * DAY;
export const MAX_FRIENDS = 200;
export const MAX_ASKS = 20;
const MAX_BLOCKS = 500;
/** Rows of one kind removed per erase pass. */
const BATCH = 200;
const RESERVED = new Set(['admin', 'administrator', 'support', 'help', 'official', 'moderator', 'mod', 'system', 'root', 'security', 'staff', 'team', 'api', 'null', 'undefined', 'everyone', 'here', 'me', 'you']);

export function fail(code: string, message: string): never {
  throw new ConvexError({ code, message });
}

export async function requireUser(ctx: QueryCtx | MutationCtx): Promise<string> {
  const id = await liveAuthUserId(ctx);
  if (!id) fail('unauthenticated', 'Sign in to use friends.');
  return id;
}

export async function limit(ctx: MutationCtx, name: 'handle' | 'search' | 'ask' | 'report' | 'moment' | 'react' | 'playing' | 'knock' | 'nearbyOpen' | 'nearbyWho' | 'face' | 'flow', userId: string): Promise<void> {
  const result = await limiter.limit(ctx, name, { key: userId });
  if (!result.ok) fail('rate_limited', 'That is a lot at once. Try again later.');
}

export function handleRow(ctx: QueryCtx | MutationCtx, userId: string): Promise<Doc<'handles'> | null> {
  return ctx.db.query('handles').withIndex('by_userId', q => q.eq('userId', userId)).unique();
}

const named = (ctx: QueryCtx | MutationCtx, name: string): Promise<Doc<'handles'> | null> =>
  ctx.db.query('handles').withIndex('by_name', q => q.eq('name', name.trim().toLowerCase().replace(/^@/, ''))).unique();

/** The caller with a handle, which is also where they said they are 16 or over. */
export async function requireNamed(ctx: QueryCtx | MutationCtx): Promise<Doc<'handles'>> {
  const row = await handleRow(ctx, await requireUser(ctx));
  if (!row) fail('needs_name', 'Choose your name first.');
  return row;
}

const link = (ctx: QueryCtx | MutationCtx, a: string, b: string): Promise<Doc<'friendships'> | null> =>
  ctx.db.query('friendships').withIndex('by_userId_and_otherId', q => q.eq('userId', a).eq('otherId', b)).unique();

const blockRow = (ctx: QueryCtx | MutationCtx, a: string, b: string): Promise<Doc<'blocks'> | null> =>
  ctx.db.query('blocks').withIndex('by_userId_and_otherId', q => q.eq('userId', a).eq('otherId', b)).unique();

async function blockedEither(ctx: QueryCtx | MutationCtx, a: string, b: string): Promise<boolean> {
  return !!(await blockRow(ctx, a, b)) || !!(await blockRow(ctx, b, a));
}

/** The one rule: everything that shows one listener something of another goes through this. */
export async function areFriends(ctx: QueryCtx | MutationCtx, a: string, b: string): Promise<boolean> {
  return a !== b && (await link(ctx, a, b))?.state === 'friends' && !(await blockedEither(ctx, a, b));
}

/** Live queries run this, so it reads no more than it must: blocking somebody ends the friendship in the same step. */
export async function friendsOf(ctx: QueryCtx | MutationCtx, userId: string): Promise<Doc<'handles'>[]> {
  const rows = await ctx.db.query('friendships').withIndex('by_userId_and_state', q => q.eq('userId', userId).eq('state', 'friends')).take(MAX_FRIENDS);
  const out: Doc<'handles'>[] = [];
  for (const row of rows) {
    const handle = await handleRow(ctx, row.otherId);
    if (handle) out.push(handle);
  }
  return out;
}

/** The friend behind a handle, or a refusal that says no more than "not found". */
export async function requireFriend(ctx: QueryCtx | MutationCtx, me: string, name: string): Promise<Doc<'handles'>> {
  const other = await named(ctx, name);
  if (!other || !(await areFriends(ctx, me, other.userId))) fail('not_found', 'You can only do that with a friend.');
  return other;
}

export const person = v.object({ name: v.string(), displayName: v.string(), picture: v.optional(v.string()), flow: v.optional(profileFlow) });
const pictureOf = (row: Doc<'handles'>): { picture?: string } => row.face && process.env.FACES_URL ? { picture: `${process.env.FACES_URL}/${row.face}` } : {};
/** The colours they chose, which stand where there is no picture. */
export const flowOf = (row: Doc<'handles'> | null): { flow?: Infer<typeof profileFlow> } => row?.flow ? { flow: row.flow } : {};
/** Somebody who is not a friend (yet): no picture and no colours. */
const strangerOf = (row: Doc<'handles'>) => ({ name: row.name, displayName: row.displayName });
/** A friend, or the listener themselves. */
export const personOf = (row: Doc<'handles'>) => ({ ...strangerOf(row), ...pictureOf(row), ...flowOf(row) });

/** Removes the knocks between two people: they are in one room now, or no longer friends. */
export async function forgetKnocks(ctx: MutationCtx, a: string, b: string): Promise<void> {
  for (const [from, to] of [[a, b], [b, a]] as const) {
    const rows = await ctx.db.query('knocks').withIndex('by_fromId_and_toId', q => q.eq('fromId', from).eq('toId', to)).take(20);
    for (const row of rows) await ctx.db.delete(row._id);
  }
}

/** A name other people read: no line breaks, and nothing unseen or turning the text around that could pass for somebody else. */
const shownName = (typed: string): string => [...typed.normalize('NFC').replace(/\s+/gu, ' ').replace(/[\p{Cc}\p{Cs}\p{Zl}\p{Zp}\u{ad}\u{61c}\u{200b}\u{200e}\u{200f}\u{202a}-\u{202e}\u{2060}-\u{206f}\u{feff}]/gu, '').trim()].slice(0, 40).join('').trim();

/** Null when nobody is signed in, so a guest's phone can still tell that this server has friends at all. */
export const me = query({
  args: {},
  returns: v.union(v.null(), v.object({ name: v.union(v.string(), v.null()), displayName: v.string(), showListening: v.boolean(), changeAtMs: v.number(), picture: v.optional(v.string()), flow: v.optional(profileFlow), pictures: v.boolean() })),
  handler: async (ctx) => {
    const userId = await liveAuthUserId(ctx);
    if (!userId) return null;
    const row = await handleRow(ctx, userId);
    // Whether this server has anywhere to keep a picture, so a phone never offers what cannot work.
    const pictures = !!process.env.FACES_URL && !!process.env.FACES_SECRET;
    return row
      ? { ...personOf(row), showListening: row.showListening, changeAtMs: row.changedAt + HANDLE_CHANGE_MS, pictures }
      : { name: null, displayName: '', showListening: false, changeAtMs: 0, pictures };
  }
});

export const claim = mutation({
  args: { name: v.string(), displayName: v.optional(v.string()), adult: v.optional(v.boolean()) },
  returns: v.string(),
  handler: async (ctx, args) => {
    const userId = await requireUser(ctx);
    await limit(ctx, 'handle', userId);
    const name = args.name.trim().toLowerCase().replace(/^@/, '');
    if (!/^[a-z0-9._]{3,20}$/.test(name)) fail('invalid_name', 'Use 3 to 20 letters, numbers, dots or underscores.');
    const bare = name.replace(/[._]/g, '');
    if (RESERVED.has(bare) || bare.startsWith('allegra') || bare.startsWith('luvlyrics')) fail('name_reserved', 'That name is kept back. Choose another.');
    const mine = await handleRow(ctx, userId);
    const now = Date.now();
    const displayName = shownName(args.displayName ?? mine?.displayName ?? '') || name;
    // The same handle again: only the name that is shown may have changed, and that is not held back for 14 days.
    if (mine?.name === name) {
      if (displayName !== mine.displayName) await ctx.db.patch(mine._id, { displayName });
      return name;
    }
    if (!mine && args.adult !== true) fail('needs_adult', 'Friends is for people who are 16 or over.');
    if (mine && now < mine.changedAt + HANDLE_CHANGE_MS) fail('too_soon', 'You can change your name once every 14 days.');
    if (await named(ctx, name)) fail('name_taken', 'Somebody already has that name.');
    if (mine) await ctx.db.patch(mine._id, { name, displayName, changedAt: now });
    else await ctx.db.insert('handles', { userId, name, displayName, adultAt: now, changedAt: now, showListening: false });
    return name;
  }
});

export const setShowListening = mutation({
  args: { on: v.boolean() },
  returns: v.null(),
  handler: async (ctx, args) => {
    const row = await requireNamed(ctx);
    await ctx.db.patch(row._id, { showListening: args.on });
    if (!args.on) {
      const playing = await ctx.db.query('listening').withIndex('by_userId', q => q.eq('userId', row.userId)).unique();
      if (playing) await ctx.db.delete(playing._id);
    }
    return null;
  }
});

/** The colours friends see in the listener's circle. */
export const setFlow = mutation({
  args: { flow: profileFlow },
  returns: v.null(),
  handler: async (ctx, args) => {
    const row = await requireNamed(ctx);
    if (row.flow === args.flow) return null;
    await limit(ctx, 'flow', row.userId);
    await ctx.db.patch(row._id, { flow: args.flow });
    return null;
  }
});

/** A mutation so that it can be limited. The exact start of a handle, three letters at least, ten people at most. */
export const search = mutation({
  args: { prefix: v.string() },
  returns: v.array(person),
  handler: async (ctx, args) => {
    const mine = await requireNamed(ctx);
    const prefix = args.prefix.trim().toLowerCase().replace(/^@/, '');
    if (!/^[a-z0-9._]{3,20}$/.test(prefix)) return [];
    await limit(ctx, 'search', mine.userId);
    const rows = await ctx.db.query('handles').withIndex('by_name', q => q.gte('name', prefix).lt('name', `${prefix}\uffff`)).take(20);
    const out: { name: string; displayName: string }[] = [];
    for (const row of rows) {
      if (out.length === 10) break;
      if (row.userId !== mine.userId && !(await blockedEither(ctx, mine.userId, row.userId))) out.push(strangerOf(row));
    }
    return out;
  }
});

export const list = query({
  args: {},
  returns: v.object({ friends: v.array(person), asks: v.array(person), sent: v.array(person), blocked: v.array(person) }),
  handler: async (ctx) => {
    const userId = await requireUser(ctx);
    const inState = async (state: 'sent' | 'received') => {
      const rows = await ctx.db.query('friendships').withIndex('by_userId_and_state', q => q.eq('userId', userId).eq('state', state)).take(50);
      const out: { name: string; displayName: string }[] = [];
      for (const row of rows) {
        const handle = await handleRow(ctx, row.otherId);
        if (handle && !(await blockedEither(ctx, userId, row.otherId))) out.push(strangerOf(handle));
      }
      return out;
    };
    const blocks = await ctx.db.query('blocks').withIndex('by_userId_and_otherId', q => q.eq('userId', userId)).take(MAX_BLOCKS);
    return {
      friends: (await friendsOf(ctx, userId)).map(personOf),
      asks: await inState('received'),
      sent: await inState('sent'),
      // The name as it was when they were blocked: blocking somebody is not a way to follow their new one.
      blocked: blocks.map(row => ({ name: row.name, displayName: row.displayName }))
    };
  }
});

async function makeFriends(ctx: MutationCtx, a: string, b: string): Promise<void> {
  for (const id of [a, b]) {
    const rows = await ctx.db.query('friendships').withIndex('by_userId_and_state', q => q.eq('userId', id).eq('state', 'friends')).take(MAX_FRIENDS);
    if (rows.length >= MAX_FRIENDS) fail('friends_full', id === a ? 'You have as many friends as there is room for.' : 'They have no room for more friends.');
  }
  const createdAt = Date.now();
  for (const [userId, otherId] of [[a, b], [b, a]] as const) {
    const row = await link(ctx, userId, otherId);
    if (row) await ctx.db.patch(row._id, { state: 'friends', createdAt });
    else await ctx.db.insert('friendships', { userId, otherId, state: 'friends', createdAt });
  }
}

export const ask = mutation({
  args: { name: v.string() },
  returns: v.union(v.literal('asked'), v.literal('friends')),
  handler: async (ctx, args) => {
    const mine = await requireNamed(ctx);
    const me = mine.userId;
    const other = await named(ctx, args.name);
    // Blocked either way reads the same as nobody, as it does in search.
    if (!other || other.userId === me || await blockedEither(ctx, me, other.userId)) fail('not_found', 'Nobody has that name.');
    const own = await link(ctx, me, other.userId);
    if (own?.state === 'friends') return 'friends' as const;
    const theirs = await link(ctx, other.userId, me);
    if (own?.state === 'received' || theirs?.state === 'sent') { await makeFriends(ctx, me, other.userId); return 'friends' as const; }
    if (own) return 'asked' as const;
    const open = await ctx.db.query('friendships').withIndex('by_userId_and_state', q => q.eq('userId', me).eq('state', 'sent')).take(MAX_ASKS);
    if (open.length >= MAX_ASKS) fail('asks_full', 'You have a lot of asks waiting. Take one back first.');
    await limit(ctx, 'ask', me);
    const createdAt = Date.now();
    await ctx.db.insert('friendships', { userId: me, otherId: other.userId, state: 'sent', createdAt });
    await ctx.db.insert('friendships', { userId: other.userId, otherId: me, state: 'received', createdAt });
    return 'asked' as const;
  }
});

export const answer = mutation({
  args: { name: v.string(), yes: v.boolean() },
  returns: v.null(),
  handler: async (ctx, args) => {
    const me = (await requireNamed(ctx)).userId;
    const other = await named(ctx, args.name);
    const own = other ? await link(ctx, me, other.userId) : null;
    if (!other || own?.state !== 'received' || await blockedEither(ctx, me, other.userId)) fail('not_found', 'That ask is gone.');
    // No is silent: their side stays "asked", and asking again adds nothing.
    if (args.yes) await makeFriends(ctx, me, other.userId); else await ctx.db.delete(own._id);
    return null;
  }
});

/** Ends a friendship or takes back an ask. */
async function dropSharedRooms(ctx: MutationCtx, me: string, other: string) {
  for (const owner of [me, other]) {
    const guest = owner === me ? other : me;
    const rows = await ctx.db.query('luvLinkGuests').withIndex('by_owner_guest', q => q.eq('owner', owner).eq('guest', guest)).take(6);
    for (const row of rows) {
      const home = await ctx.db.get(row.home);
      const session = home?.session && await ctx.db.get(home.session);
      if (session?.status === 'active') {
        await ctx.db.patch(session._id, { status: 'closed', closedAtMs: Date.now(), revision: session.revision + 1 });
      }
      await ctx.db.delete(row._id);
    }
  }
}

export const remove = mutation({
  args: { name: v.string() },
  returns: v.null(),
  handler: async (ctx, args) => {
    const me = await requireUser(ctx);
    const other = await named(ctx, args.name);
    const own = other ? await link(ctx, me, other.userId) : null;
    if (!other || !own) return null;
    await ctx.db.delete(own._id);
    if (own.state !== 'received') {
      if (own.state === 'friends') await dropSharedRooms(ctx, me, other.userId);
      const theirs = await link(ctx, other.userId, me);
      if (theirs) await ctx.db.delete(theirs._id);
      await forgetKnocks(ctx, me, other.userId);
    }
    return null;
  }
});

export const block = mutation({
  args: { name: v.string() },
  returns: v.null(),
  handler: async (ctx, args) => {
    const me = await requireUser(ctx);
    const other = await named(ctx, args.name);
    if (!other || other.userId === me) fail('not_found', 'Nobody has that name.');
    if (!(await blockRow(ctx, me, other.userId))) {
      const held = await ctx.db.query('blocks').withIndex('by_userId_and_otherId', q => q.eq('userId', me)).take(MAX_BLOCKS);
      if (held.length >= MAX_BLOCKS) fail('blocks_full', 'Your blocked list is full.');
      await ctx.db.insert('blocks', { userId: me, otherId: other.userId, name: other.name, displayName: other.displayName });
    }
    await dropSharedRooms(ctx, me, other.userId);
    for (const row of [await link(ctx, me, other.userId), await link(ctx, other.userId, me)]) if (row) await ctx.db.delete(row._id);
    await forgetKnocks(ctx, me, other.userId);
    return null;
  }
});

export const unblock = mutation({
  args: { name: v.string() },
  returns: v.null(),
  handler: async (ctx, args) => {
    const me = await requireUser(ctx);
    const rows = await ctx.db.query('blocks').withIndex('by_userId_and_otherId', q => q.eq('userId', me)).take(MAX_BLOCKS);
    for (const row of rows) if (row.name === args.name.trim().toLowerCase()) await ctx.db.delete(row._id);
    return null;
  }
});

export const reportReason = v.union(v.literal('copyright'), v.literal('illegal'), v.literal('abuse'), v.literal('other'));

/** Reports share the table and the officer's tools with shared playlists: `code` says what was reported (`person:`, `moment:`). */
export async function fileReport(ctx: MutationCtx, code: string, ownerId: string, reason: 'copyright' | 'illegal' | 'abuse' | 'other', details: string): Promise<void> {
  const held = await ctx.db.query('reports').withIndex('by_code', q => q.eq('code', code)).take(20);
  if (held.length >= 20) return;
  await ctx.db.insert('reports', {
    code, ownerId, libraryId: '', reason, ...(details ? { details: details.slice(0, REPORT_DETAILS_MAX) } : {}), createdAt: Date.now(), status: 'open'
  });
}

export const report = mutation({
  args: { name: v.string(), reason: reportReason, details: v.optional(v.string()) },
  returns: v.null(),
  handler: async (ctx, args) => {
    const me = await requireUser(ctx);
    const other = await named(ctx, args.name);
    if (!other || other.userId === me) fail('not_found', 'Nobody has that name.');
    await limit(ctx, 'report', me);
    await fileReport(ctx, `person:${other.userId}`, other.userId, args.reason, [`@${other.name} (${other.displayName})`, pictureOf(other).picture, args.details].filter(Boolean).join(' '));
    return null;
  }
});

/** Everything about one listener, both sides of every pair, a batch at a time (convex/account.ts). True when rows may remain. */
export async function eraseFriends(ctx: MutationCtx, userId: string): Promise<boolean> {
  let more = false;
  const drop = async <T extends 'luvLinkHomes' | 'handles' | 'friendships' | 'blocks' | 'moments' | 'momentReactions' | 'listening' | 'knocks' | 'nearby'>(rows: Doc<T>[]) => {
    for (const row of rows) await ctx.db.delete(row._id);
    more ||= rows.length === BATCH;
  };
  const mine = await handleRow(ctx, userId);
  await drop(await ctx.db.query('luvLinkHomes').withIndex('by_owner', q => q.eq('owner', userId)).take(BATCH));
  for (const index of ['by_owner_guest', 'by_guest'] as const) {
    const rows = index === 'by_guest'
      ? await ctx.db.query('luvLinkGuests').withIndex('by_guest', q => q.eq('guest', userId)).take(BATCH)
      : await ctx.db.query('luvLinkGuests').withIndex('by_owner_guest', q => q.eq('owner', userId)).take(BATCH);
    for (const row of rows) await ctx.db.delete(row._id);
    more ||= rows.length === BATCH;
  }
  if (mine) await dropFaces(ctx, mine.face, mine.pendingFace);
  await drop(mine ? [mine] : []);
  await drop(await ctx.db.query('friendships').withIndex('by_userId_and_otherId', q => q.eq('userId', userId)).take(BATCH));
  await drop(await ctx.db.query('friendships').withIndex('by_otherId', q => q.eq('otherId', userId)).take(BATCH));
  await drop(await ctx.db.query('blocks').withIndex('by_userId_and_otherId', q => q.eq('userId', userId)).take(BATCH));
  await drop(await ctx.db.query('blocks').withIndex('by_otherId', q => q.eq('otherId', userId)).take(BATCH));
  await drop(await ctx.db.query('moments').withIndex('by_userId_and_createdAt', q => q.eq('userId', userId)).take(BATCH));
  await drop(await ctx.db.query('momentReactions').withIndex('by_userId', q => q.eq('userId', userId)).take(BATCH));
  await drop(await ctx.db.query('momentReactions').withIndex('by_ownerId', q => q.eq('ownerId', userId)).take(BATCH));
  await drop(await ctx.db.query('listening').withIndex('by_userId', q => q.eq('userId', userId)).take(BATCH));
  await drop(await ctx.db.query('knocks').withIndex('by_fromId_and_toId', q => q.eq('fromId', userId)).take(BATCH));
  await drop(await ctx.db.query('knocks').withIndex('by_toId_and_endsAt', q => q.eq('toId', userId)).take(BATCH));
  await drop(await ctx.db.query('nearby').withIndex('by_userId', q => q.eq('userId', userId)).take(BATCH));
  return more;
}
