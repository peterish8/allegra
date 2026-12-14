import type { CachedEntry } from './swrCache';
import type { CachedAnswer } from './engine';
import { createRecentStore, type KeyValueStore } from './recentStore';
import { testClock } from './testClock';

const row = (key: string, at: number, title = key): CachedEntry<CachedAnswer> => ({
  key,
  at,
  value: { items: [{ key: `ytmusic:song:${key}`, kind: 'song', provider: 'ytmusic', title, artists: ['A'], rank: 0 }] },
});

function memory(initial: Record<string, string> = {}) {
  const data = new Map(Object.entries(initial));
  const writes: string[] = [];
  const store: KeyValueStore = {
    getItem: async key => data.get(key) ?? null,
    setItem: async (key, value) => { writes.push(value); data.set(key, value); },
  };
  return { store, writes, data };
}

describe('recent answers on the phone', () => {
  it('reads back what it saved', async () => {
    const clock = testClock();
    const { store } = memory();
    const recent = createRecentStore(store, { key: 'k', delayMs: 1000, scheduler: clock });
    recent.save([row('songs|a', 5), row('songs|b', 4)]);
    await clock.advance(1000);
    expect((await recent.load()).map(r => r.key)).toEqual(['songs|a', 'songs|b']);
  });

  it('waits for a quiet moment and writes only the latest', async () => {
    const clock = testClock();
    const { store, writes } = memory();
    const recent = createRecentStore(store, { key: 'k', delayMs: 1000, scheduler: clock });
    recent.save([row('songs|a', 1)]);
    await clock.advance(500);
    recent.save([row('songs|b', 2)]);
    await clock.advance(999);
    expect(writes).toHaveLength(0);
    await clock.advance(1);
    expect(writes).toHaveLength(1);
    expect(writes[0]).toContain('songs|b');
    expect(writes[0]).not.toContain('songs|a');
  });

  it('reads nothing from a missing, damaged or foreign value', async () => {
    const clock = testClock();
    for (const saved of [undefined, '{not json', '"text"', JSON.stringify({ version: 99, rows: [row('songs|a', 1)] })]) {
      const { store } = memory(saved === undefined ? {} : { k: saved });
      expect(await createRecentStore(store, { key: 'k', delayMs: 0, scheduler: clock }).load()).toEqual([]);
    }
  });

  it('drops rows that are not answers', async () => {
    const clock = testClock();
    const saved = JSON.stringify({ version: 1, rows: [row('songs|a', 1), { key: 'songs|b', at: 2 }, { key: 3, at: 3, value: { items: [] } }, null] });
    const { store } = memory({ k: saved });
    expect((await createRecentStore(store, { key: 'k', delayMs: 0, scheduler: clock }).load()).map(r => r.key)).toEqual(['songs|a']);
  });

  it('changes each saved answer on the way back in', async () => {
    const clock = testClock();
    const { store } = memory({ k: JSON.stringify({ version: 1, rows: [row('songs|a', 1, 'old')] }) });
    const recent = createRecentStore(store, {
      key: 'k', delayMs: 0, scheduler: clock,
      revive: answer => ({ ...answer, items: answer.items.map(item => ({ ...item, title: 'new' })) }),
    });
    expect((await recent.load())[0].value.items[0].title).toBe('new');
  });

  it('skips one answer that fails to come back and keeps the rest', async () => {
    const clock = testClock();
    const { store } = memory({ k: JSON.stringify({ version: 1, rows: [row('songs|a', 2, 'bad'), row('songs|b', 1)] }) });
    const recent = createRecentStore(store, {
      key: 'k', delayMs: 0, scheduler: clock,
      revive: answer => {
        if (answer.items[0].title === 'bad') throw new Error('damaged');
        return answer;
      },
    });
    expect((await recent.load()).map(r => r.key)).toEqual(['songs|b']);
  });

  it('keeps working when the phone refuses to read or write', async () => {
    const clock = testClock();
    const store: KeyValueStore = { getItem: async () => { throw new Error('io'); }, setItem: async () => { throw new Error('io'); } };
    const recent = createRecentStore(store, { key: 'k', delayMs: 0, scheduler: clock });
    expect(await recent.load()).toEqual([]);
    recent.save([row('songs|a', 1)]);
    await clock.advance(1);
  });
});
