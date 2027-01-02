import { v } from 'convex/values';
import { mutation, query, type QueryCtx, type MutationCtx } from './_generated/server';
import type { Id } from './_generated/dataModel';
import { handleRow, requireFriend } from './friends';
import { fail, limit, requireUser, presentNames, leaveSavedGuest } from './luvLink';

const homeId = v.id('luvLinkHomes');
const MAX_OWNED = 6;
const MAX_GUESTS = 19;
const MAX_SHARED = 100;

async function owned(ctx: QueryCtx | MutationCtx, owner: string) {
  return ctx.db.query('luvLinkHomes').withIndex('by_owner', q => q.eq('owner', owner)).take(MAX_OWNED);
}

async function guests(ctx: QueryCtx | MutationCtx, home: Id<'luvLinkHomes'>) {
  return ctx.db.query('luvLinkGuests').withIndex('by_home', q => q.eq('home', home)).take(MAX_GUESTS);
}

// Subscribe only while browsing rooms. No periodic writes or player subscriptions for a saved room.
export const savedRooms = query({
  args: {},
  returns: v.array(v.object({ id: homeId, title: v.string(), icon: v.number(), colour: v.number(),
    owned: v.boolean(), friends: v.array(v.string()), here: v.array(v.string()) })),
  handler: async ctx => {
    const me = await requireUser(ctx);
    const mine = await owned(ctx, me);
    const links = await ctx.db.query('luvLinkGuests').withIndex('by_guest', q => q.eq('guest', me)).take(MAX_SHARED);
    const shared = await Promise.all(links.map(link => ctx.db.get(link.home)));
    const result = [];
    for (const row of [...mine, ...shared]) {
      if (!row) continue;
      const members = [row.owner, ...(await guests(ctx, row._id)).map(g => g.guest)];
      const friends = await Promise.all(members.filter(id => id !== me).map(async id => (await handleRow(ctx, id))?.displayName ?? 'Friend'));
      const here = row.session ? await presentNames(ctx, row.session) : [];
      result.push({ id: row._id, title: row.title, icon: row.icon, colour: row.colour, owned: row.owner === me, friends, here });
    }
    return result;
  }
});

export const saveRoom = mutation({
  args: { names: v.array(v.string()), title: v.string(), icon: v.number(), colour: v.number() },
  returns: homeId,
  handler: async (ctx, args) => {
    const owner = await requireUser(ctx);
    const title = args.title.trim();
    if (!title || title.length > 32 || /[\u0000-\u001f]/.test(title)) fail('invalid_title', 'Give your room a name up to 32 characters.');
    if (!Number.isInteger(args.icon) || args.icon < 0 || args.icon >= 6 ||
        !Number.isInteger(args.colour) || args.colour < 0 || args.colour >= 5) fail('invalid_style', 'Choose a room icon and colour.');
    if (!args.names.length || args.names.length > MAX_GUESTS) fail('room_full', 'Choose between one and nineteen friends.');
    const mine = await owned(ctx, owner);
    if (mine.length >= MAX_OWNED) fail('room_limit', 'You already have six rooms.');
    await limit(ctx, 'inviteWrite', owner);
    const ids = new Set<string>();
    for (const name of args.names) {
      const guest = (await requireFriend(ctx, owner, name)).userId;
      const shared = await ctx.db.query('luvLinkGuests').withIndex('by_guest', q => q.eq('guest', guest)).take(MAX_SHARED);
      if (shared.length >= MAX_SHARED) fail('room_limit', 'A friend already belongs to too many rooms.');
      ids.add(guest);
    }
    if (ids.size !== args.names.length) fail('duplicate_friend', 'Choose each friend once.');
    const home = await ctx.db.insert('luvLinkHomes', { owner, title, icon: args.icon, colour: args.colour });
    for (const guest of ids) await ctx.db.insert('luvLinkGuests', { home, guest, owner });
    return home;
  }
});

export const forgetRoom = mutation({
  args: { id: homeId },
  returns: v.null(),
  handler: async (ctx, { id }) => {
    const me = await requireUser(ctx);
    const room = await ctx.db.get(id);
    if (!room) return null;
    const members = await guests(ctx, id);
    const link = members.find(m => m.guest === me);
    if (room.owner !== me && !link) return null;
    if (room.session && room.owner === me) {
      const current = await ctx.db.get(room.session);
      if (current?.status === 'active') {
        await ctx.db.patch(current._id, { status: 'closed', closedAtMs: Date.now(), revision: current.revision + 1 });
      }
    }
    if (room.owner === me) {
      for (const m of members) await ctx.db.delete(m._id);
      await ctx.db.delete(id);
    } else {
      if (link) {
        if (room.session) await leaveSavedGuest(ctx, room.session, me);
        await ctx.db.delete(link._id);
      }
    }
    return null;
  }
});
