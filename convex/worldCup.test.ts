/// <reference types="vite/client" />
import { makeFunctionReference } from 'convex/server';
import { convexTest } from 'convex-test';
import { afterEach, expect, test, vi } from 'vitest';
import type { WorldCup } from '../packages/shared/worldCup';
import { api } from './_generated/api';
import schema from './schema';

const modules = { ...import.meta.glob('./**/*.ts'), ...import.meta.glob('./_generated/*.js') };
const secret = 'world-cup-tests';
const get = makeFunctionReference<'query'>('worldCup:get');
const list = makeFunctionReference<'query'>('worldCup:list');
const create = makeFunctionReference<'mutation'>('worldCup:create');
const change = makeFunctionReference<'mutation'>('worldCup:change');
afterEach(() => vi.unstubAllEnvs());

test('Convex keeps the same private bracket across clients, rejects stale votes, and erases account Cups', async () => {
  vi.stubEnv('CONVEX_SERVER_SECRET', secret);
  const system = convexTest(schema, modules);
  const key = { secret, id: 'first-cup', userId: 'owner' };
  const cup: WorldCup = { id: key.id, name: 'Private Cup', description: '', mode: 'ai', status: 'ready',
    songs: Array.from({ length: 8 }, (_, index) => ({ id: `s${index}`, title: `Song ${index}`, artist: 'Artist',
      artwork: '', duration: 60, source: 'Saavn' })), votes: [], revision: 0, updatedAt: 1 };
  await system.mutation(api.profiles.save, { secret, user: { userId: key.userId, createdAt: new Date().toISOString(),
    isGuest: false, likedSongIds: [], libraries: [], recentlyPlayed: [], settings: {} } });
  await expect(system.mutation(create, { secret, userId: key.userId, cup })).resolves.toMatchObject({ status: 'ready' });
  await expect(system.query(get, { ...key, userId: 'stranger' })).resolves.toBeNull();
  await expect(system.query(list, { secret, userId: 'stranger', archived: false })).resolves.toEqual([]);
  await system.mutation(change, { ...key, command: { action: 'start', revision: 0 } });
  const vote = { action: 'vote', revision: 1, battleId: 'first-cup:8:1', winnerId: 's0' };
  const competing = await Promise.all([system.mutation(change, { ...key, command: vote }),
    system.mutation(change, { ...key, command: { ...vote, winnerId: 's1' } })]);
  expect(competing.filter(result => 'cup' in result)).toHaveLength(1);
  await expect(system.query(get, key)).resolves.toMatchObject({ status: 'playing', revision: 2 });
  await system.mutation(api.account.erase, { secret, userId: key.userId });
  await expect(system.query(get, key)).resolves.toBeNull();
});
