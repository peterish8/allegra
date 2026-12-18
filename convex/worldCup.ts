import { v } from 'convex/values';
import { applyCupCommand } from '../packages/shared/worldCup';
import { mutation, query, type QueryCtx } from './_generated/server';
import { requireSecret } from './profiles';
import { cupSong, worldCup } from './schema';

const owner = { secret: v.string(), userId: v.string() };
const key = { ...owner, id: v.string() };
const revision = v.number();
const command = v.union(
  v.object({ action: v.union(v.literal('start'), v.literal('undo'), v.literal('restart'), v.literal('reshuffle')), revision }),
  v.object({ action: v.literal('vote'), revision, battleId: v.string(), winnerId: v.string() }),
  v.object({ action: v.literal('replace'), revision, songId: v.string(), song: cupSong })
);

function find(ctx: QueryCtx, userId: string, id: string) {
  return ctx.db.query('worldCups').withIndex('by_userId_and_cup_id', q => q.eq('userId', userId).eq('cup.id', id)).unique();
}

export const list = query({
  args: { ...owner, archived: v.boolean(), before: v.optional(v.number()) },
  returns: v.array(worldCup),
  handler: async (ctx, args) => {
    requireSecret(args.secret);
    const before = args.before ?? Number.MAX_SAFE_INTEGER;
    const rows = (status: 'ready' | 'playing' | 'complete') => ctx.db.query('worldCups')
      .withIndex('by_userId_and_cup_status_and_cup_updatedAt', q => q.eq('userId', args.userId).eq('cup.status', status)
        .lt('cup.updatedAt', before)).order('desc').take(25);
    const entries = args.archived ? await rows('complete') : (await Promise.all([rows('ready'), rows('playing')])).flat();
    return entries.map(({ cup }) => cup).sort((a, b) => b.updatedAt - a.updatedAt).slice(0, 25);
  }
});

export const get = query({
  args: key,
  returns: v.union(worldCup, v.null()),
  handler: async (ctx, args) => {
    requireSecret(args.secret);
    return (await find(ctx, args.userId, args.id))?.cup ?? null;
  }
});

export const create = mutation({
  args: { ...owner, cup: worldCup },
  returns: v.union(worldCup, v.null()),
  handler: async (ctx, args) => {
    requireSecret(args.secret);
    const existing = await find(ctx, args.userId, args.cup.id);
    if (existing) return existing.cup;
    const profile = await ctx.db.query('profiles').withIndex('by_userId', q => q.eq('userId', args.userId)).unique();
    if (!profile || profile.isGuest) return null;
    await ctx.db.insert('worldCups', { userId: args.userId, cup: args.cup });
    return args.cup;
  }
});

export const change = mutation({
  args: { ...key, command },
  returns: v.union(v.object({ cup: worldCup }), v.object({ error: v.string() }), v.null()),
  handler: async (ctx, args) => {
    requireSecret(args.secret);
    const row = await find(ctx, args.userId, args.id);
    if (!row) return null;
    const result = applyCupCommand(row.cup, args.command, Date.now(), Math.random);
    if ('cup' in result && result.cup !== row.cup) await ctx.db.patch('worldCups', row._id, { cup: result.cup });
    return result;
  }
});
