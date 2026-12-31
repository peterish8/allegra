/**
 * Friends who are beside each other. A phone sends out a random token that lives three minutes, never a name; the server says
 * whose it is to a friend and to nobody else. That two phones met is not stored.
 */
import { v } from 'convex/values';

import { mutation } from './_generated/server';
import { areFriends, handleRow, limit, person, personOf, requireNamed, requireUser } from './friends';

export const TOKEN_MS = 3 * 60_000;

/** 16 random bytes as hex, replacing the caller's old ones. */
export const open = mutation({
  args: {},
  returns: v.object({ token: v.string(), expiresAt: v.number() }),
  handler: async (ctx) => {
    const me = (await requireNamed(ctx)).userId;
    await limit(ctx, 'nearbyOpen', me);
    const token = Array.from(crypto.getRandomValues(new Uint8Array(16)), b => b.toString(16).padStart(2, '0')).join('');
    const expiresAt = Date.now() + TOKEN_MS;
    const row = await ctx.db.query('nearby').withIndex('by_userId', q => q.eq('userId', me)).unique();
    if (row) await ctx.db.replace(row._id, { userId: me, token, expiresAt }); else await ctx.db.insert('nearby', { userId: me, token, expiresAt });
    return { token, expiresAt };
  }
});

export const close = mutation({
  args: {},
  returns: v.null(),
  handler: async (ctx) => {
    const me = await requireUser(ctx);
    const row = await ctx.db.query('nearby').withIndex('by_userId', q => q.eq('userId', me)).unique();
    if (row) await ctx.db.delete(row._id);
    return null;
  }
});

/** Only friends whose token is still good; anything else is simply left out. A mutation so that it can be limited. */
export const who = mutation({
  args: { tokens: v.array(v.string()) },
  returns: v.array(v.object({ token: v.string(), from: person })),
  handler: async (ctx, args) => {
    const me = (await requireNamed(ctx)).userId;
    await limit(ctx, 'nearbyWho', me);
    const out = [];
    for (const token of args.tokens.slice(0, 8)) {
      const row = await ctx.db.query('nearby').withIndex('by_token', q => q.eq('token', token)).unique();
      if (!row || row.expiresAt <= Date.now() || !(await areFriends(ctx, me, row.userId))) continue;
      const from = await handleRow(ctx, row.userId);
      if (from) out.push({ token, from: personOf(from) });
    }
    return out;
  }
});
