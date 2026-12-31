/**
 * A moment: one second of one song, left for friends for a day. One is live at a time; the rest is the owner's private diary.
 * Friends read only the live one, and every read of somebody else's goes through `areFriends`.
 */
import { v, type Infer } from 'convex/values';

import type { Doc, Id } from './_generated/dataModel';
import { mutation, query, type MutationCtx, type QueryCtx } from './_generated/server';
import { areFriends, fail, fileReport, friendsOf, handleRow, limit, person, personOf, reportReason, requireNamed, requireUser } from './friends';
import { assertSongSnapshot, momentEmoji, songSnapshot } from './schema';

export const MOMENT_MS = 24 * 60 * 60 * 1000;

/** A song one listener may put in front of another. The artwork is loaded by their phone, so only https. */
export function checkShared(song: Infer<typeof songSnapshot>): void {
  const reject = (): never => fail('invalid_song', 'That song cannot be shared.');
  assertSongSnapshot(song, reject);
  if (song.artwork !== '' && !song.artwork.startsWith('https://')) reject();
}

const reaction = v.object({ name: v.string(), displayName: v.string(), emoji: v.optional(momentEmoji), song: v.optional(songSnapshot) });
const moment = v.object({
  id: v.id('moments'), song: songSnapshot, startSec: v.number(), line: v.optional(v.string()), words: v.optional(v.string()),
  createdAt: v.number(), endsAt: v.number()
});
const shape = (row: Doc<'moments'>) => ({
  id: row._id, song: row.song, startSec: row.startSec, ...(row.line ? { line: row.line } : {}), ...(row.words ? { words: row.words } : {}),
  createdAt: row.createdAt, endsAt: row.endsAt
});

async function reactionsTo(ctx: QueryCtx, row: Doc<'moments'>, most: number) {
  const rows = await ctx.db.query('momentReactions').withIndex('by_momentId_and_userId', q => q.eq('momentId', row._id)).take(most);
  const out: Infer<typeof reaction>[] = [];
  for (const r of rows) {
    // A former friend's sticker goes with the friendship.
    if (!(await areFriends(ctx, row.userId, r.userId))) continue;
    const who = await handleRow(ctx, r.userId);
    if (who) out.push({ ...personOf(who), ...(r.emoji ? { emoji: r.emoji } : {}), ...(r.song ? { song: r.song } : {}) });
  }
  return out;
}

const newest = (ctx: QueryCtx | MutationCtx, userId: string) =>
  ctx.db.query('moments').withIndex('by_userId_and_createdAt', q => q.eq('userId', userId)).order('desc').first();

export const leave = mutation({
  args: { song: songSnapshot, startSec: v.number(), line: v.optional(v.string()), words: v.optional(v.string()) },
  returns: v.id('moments'),
  handler: async (ctx, args) => {
    const me = (await requireNamed(ctx)).userId;
    checkShared(args.song);
    const line = args.line?.trim() ?? '';
    const words = args.words?.trim() ?? '';
    if (line.length > 140 || /[\r\n]/.test(line)) fail('invalid_line', 'A moment holds one line of up to 140 characters.');
    if (words.length > 60) fail('invalid_words', 'Keep your words to 60 characters.');
    if (!Number.isFinite(args.startSec) || args.startSec < 0 || args.startSec > 24 * 60 * 60) fail('invalid_song', 'That second is not in the song.');
    await limit(ctx, 'moment', me);
    const now = Date.now();
    const old = await newest(ctx, me);
    if (old && old.endsAt > now) await ctx.db.patch(old._id, { endsAt: now });
    return await ctx.db.insert('moments', {
      userId: me, song: args.song, startSec: args.startSec, ...(line ? { line } : {}), ...(words ? { words } : {}), createdAt: now, endsAt: now + MOMENT_MS
    });
  }
});

export const mine = query({
  args: {},
  returns: v.union(v.null(), v.object({ moment, reactions: v.array(reaction) })),
  handler: async (ctx) => {
    const me = await requireUser(ctx);
    const row = await newest(ctx, me);
    if (!row || row.endsAt <= Date.now()) return null;
    return { moment: shape(row), reactions: await reactionsTo(ctx, row, 200) };
  }
});

/** Each friend's live moment, newest first, with what the caller already answered. A query does not rerun when time passes: compare endsAt. */
export const friends = query({
  args: {},
  returns: v.array(v.object({ from: person, moment, mine: v.union(v.null(), momentEmoji, v.literal('song')) })),
  handler: async (ctx) => {
    const me = await requireUser(ctx);
    const out = [];
    for (const friend of await friendsOf(ctx, me)) {
      const row = await newest(ctx, friend.userId);
      if (!row || row.endsAt <= Date.now()) continue;
      const own = await ctx.db.query('momentReactions').withIndex('by_momentId_and_userId', q => q.eq('momentId', row._id).eq('userId', me)).unique();
      out.push({ from: personOf(friend), moment: shape(row), mine: own ? own.emoji ?? ('song' as const) : null });
    }
    return out.sort((a, b) => b.moment.createdAt - a.moment.createdAt);
  }
});

/** The owner's own past moments, ten at a time; `before` is the oldest createdAt already shown. */
export const diary = query({
  args: { before: v.optional(v.number()) },
  returns: v.object({ items: v.array(v.object({ moment, reactions: v.array(reaction) })), more: v.boolean() }),
  handler: async (ctx, args) => {
    const me = await requireUser(ctx);
    const rows = await ctx.db.query('moments')
      .withIndex('by_userId_and_createdAt', q => q.eq('userId', me).lt('createdAt', args.before ?? Number.MAX_SAFE_INTEGER))
      .order('desc').take(11);
    const items = [];
    for (const row of rows.slice(0, 10)) items.push({ moment: shape(row), reactions: await reactionsTo(ctx, row, 20) });
    return { items, more: rows.length > 10 };
  }
});

/** Deletes a moment and what was said to it. */
export async function removeMoment(ctx: MutationCtx, id: Id<'moments'>): Promise<void> {
  const reactions = await ctx.db.query('momentReactions').withIndex('by_momentId_and_userId', q => q.eq('momentId', id)).take(500);
  for (const r of reactions) await ctx.db.delete(r._id);
  await ctx.db.delete(id);
}

export const remove = mutation({
  args: { id: v.id('moments') },
  returns: v.null(),
  handler: async (ctx, args) => {
    const me = await requireUser(ctx);
    const row = await ctx.db.get(args.id);
    if (row && row.userId === me) await removeMoment(ctx, row._id);
    return null;
  }
});

/** A live moment of a friend's, or the same "gone" whatever the reason. */
async function theirs(ctx: MutationCtx, me: string, id: Id<'moments'>): Promise<Doc<'moments'>> {
  const row = await ctx.db.get(id);
  if (!row || row.endsAt <= Date.now() || !(await areFriends(ctx, me, row.userId))) fail('moment_gone', 'That moment is gone.');
  return row;
}

/** One answer per friend per moment: a sticker or a song back. A new one takes the old one's place. */
export const react = mutation({
  args: { id: v.id('moments'), emoji: v.optional(momentEmoji), song: v.optional(songSnapshot) },
  returns: v.null(),
  handler: async (ctx, args) => {
    const me = (await requireNamed(ctx)).userId;
    if ((args.emoji === undefined) === (args.song === undefined)) fail('invalid_reaction', 'Send one sticker or one song.');
    if (args.song) checkShared(args.song);
    const row = await theirs(ctx, me, args.id);
    await limit(ctx, 'react', me);
    const value = { momentId: row._id, ownerId: row.userId, userId: me, ...(args.emoji ? { emoji: args.emoji } : {}), ...(args.song ? { song: args.song } : {}), createdAt: Date.now() };
    const own = await ctx.db.query('momentReactions').withIndex('by_momentId_and_userId', q => q.eq('momentId', row._id).eq('userId', me)).unique();
    if (own) await ctx.db.replace(own._id, value); else await ctx.db.insert('momentReactions', value);
    return null;
  }
});

export const report = mutation({
  args: { id: v.id('moments'), reason: reportReason, details: v.optional(v.string()) },
  returns: v.null(),
  handler: async (ctx, args) => {
    const me = await requireUser(ctx);
    const row = await theirs(ctx, me, args.id);
    await limit(ctx, 'report', me);
    // The words are copied in, so the officer can still read them after the moment has ended or been deleted.
    await fileReport(ctx, `moment:${row._id}`, row.userId, args.reason, [row.song.title, row.line, row.words, args.details].filter(Boolean).join(' | '));
    return null;
  }
});
