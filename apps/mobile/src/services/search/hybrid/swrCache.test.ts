import { SwrCache } from './swrCache';

const cache = (max = 3) => new SwrCache<string>({ maxEntries: max, staleAfterMs: 100, maxAgeMs: 1_000 });

describe('SwrCache', () => {
  it('misses what it never stored', () => {
    expect(cache().read('a', 0)).toEqual({ state: 'miss' });
  });

  it('is fresh, then stale, then gone', () => {
    const c = cache();
    c.write('a', 'A', 0);
    expect(c.read('a', 50)).toEqual({ state: 'fresh', value: 'A', ageMs: 50 });
    expect(c.read('a', 100)).toEqual({ state: 'stale', value: 'A', ageMs: 100 });
    expect(c.read('a', 1_000)).toEqual({ state: 'miss' });
    expect(c.size).toBe(0);
  });

  it('drops the least recently used entry when full', () => {
    const c = cache(2);
    c.write('a', 'A', 0);
    c.write('b', 'B', 0);
    c.read('a', 1);
    c.write('c', 'C', 2);
    expect(c.read('b', 3).state).toBe('miss');
    expect(c.read('a', 3).state).toBe('fresh');
    expect(c.read('c', 3).state).toBe('fresh');
  });

  it('a new answer for a key replaces the old one and its age', () => {
    const c = cache();
    c.write('a', 'old', 0);
    c.write('a', 'new', 500);
    expect(c.read('a', 550)).toEqual({ state: 'fresh', value: 'new', ageMs: 50 });
    expect(c.size).toBe(1);
  });

  it('exports the newest entries first and imports them back without reviving expired ones', () => {
    const c = cache(5);
    c.write('a', 'A', 0);
    c.write('b', 'B', 10);
    c.write('c', 'C', 20);
    const saved = c.export(2);
    expect(saved.map(e => e.key)).toEqual(['c', 'b']);
    const restored = cache(5);
    restored.import([...saved, { key: 'z', value: 'Z', at: -5_000 }], 30);
    expect(restored.read('c', 30).state).toBe('fresh');
    expect(restored.read('b', 30).state).toBe('fresh');
    expect(restored.read('z', 30).state).toBe('miss');
  });

  it('treats an answer dated in the future as unknown, not fresh', () => {
    const c = cache();
    c.write('a', 'A', 5_000);
    expect(c.read('a', 1_000).state).toBe('miss');
    c.import([{ key: 'b', value: 'B', at: 9_000 }], 1_000);
    expect(c.size).toBe(0);
  });

  it('ignores malformed imported rows', () => {
    const c = cache();
    c.import([{ key: '', value: 'x', at: 0 }, { key: 'k', value: 'v', at: Number.NaN }, null as never], 0);
    expect(c.size).toBe(0);
  });
});
