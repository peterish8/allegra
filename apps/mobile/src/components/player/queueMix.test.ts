import { heardKeys, MIX_FILL, rebuildUpcoming, songKey } from './queueMix';

type S = { id: string; title: string; artist?: string };
const s = (id: string, title = id, artist = 'A'): S => ({ id, title, artist });
const heardSet = (...ids: string[]) => (song: S) => ids.includes(song.id);

describe('rebuildUpcoming', () => {
  const queue = [s('h1'), s('now'), s('k1'), s('u1'), s('k2'), s('u2')];

  it('keeps what already played and the playing song exactly as they were', () => {
    const out = rebuildUpcoming(queue, 1, 'familiar', heardSet('k1', 'k2'), []);
    expect(out.queue.slice(0, 2)).toEqual([queue[0], queue[1]]);
  });

  it('Familiar drops the songs never heard and keeps the heard ones in order', () => {
    const out = rebuildUpcoming(queue, 1, 'familiar', heardSet('k1', 'k2'), []);
    expect(out.queue.map(x => x.id)).toEqual(['h1', 'now', 'k1', 'k2']);
    expect(out.removed).toBe(2);
    expect(out.added).toBe(0);
  });

  it('Discover does the reverse', () => {
    const out = rebuildUpcoming(queue, 1, 'discover', heardSet('k1', 'k2'), []);
    expect(out.queue.map(x => x.id)).toEqual(['h1', 'now', 'u1', 'u2']);
  });

  it('refills to the old length from the pool, only with songs of the chosen kind', () => {
    const pool = [s('u9'), s('k8'), s('k9'), s('k7')];
    const out = rebuildUpcoming(queue, 1, 'familiar', heardSet('k1', 'k2', 'k7', 'k8', 'k9'), pool);
    // Four were upcoming; two stay and two come from the pool in its order, skipping the unheard one.
    expect(out.queue.map(x => x.id)).toEqual(['h1', 'now', 'k1', 'k2', 'k8', 'k9']);
    expect(out.added).toBe(2);
  });

  it('never adds a song already in the queue, by id or by the same title and artist', () => {
    const pool = [s('k1'), { id: 'other-id', title: 'K2', artist: 'a' }, s('now'), s('h1'), s('k5')];
    const out = rebuildUpcoming(queue, 1, 'familiar', song => song.id !== 'u1' && song.id !== 'u2', pool);
    expect(out.queue.map(x => x.id)).toEqual(['h1', 'now', 'k1', 'k2', 'k5']);
  });

  it('fills an empty tail up to MIX_FILL songs', () => {
    const pool = Array.from({ length: MIX_FILL + 5 }, (_, i) => s(`k${i + 10}`));
    const out = rebuildUpcoming([s('now')], 0, 'familiar', () => true, pool);
    expect(out.queue).toHaveLength(1 + MIX_FILL);
  });

  it('keeps a long queue its length, adding at most 50 songs', () => {
    const long = [s('now'), ...Array.from({ length: 80 }, (_, i) => s(`u${i}`))];
    const pool = Array.from({ length: 120 }, (_, i) => s(`k${i + 200}`));
    const out = rebuildUpcoming(long, 0, 'familiar', song => song.id.startsWith('k'), pool);
    expect(out.removed).toBe(80);
    expect(out.added).toBe(50);
    const longKept = [s('now'), ...Array.from({ length: 30 }, (_, i) => s(`k${i}`)), ...Array.from({ length: 50 }, (_, i) => s(`u${i}`))];
    const refilled = rebuildUpcoming(longKept, 0, 'familiar', song => song.id.startsWith('k'), pool);
    expect(refilled.queue).toHaveLength(81);
  });

  it('leaves the queue alone when nothing is playing', () => {
    const out = rebuildUpcoming(queue, -1, 'familiar', heardSet(), []);
    expect(out.queue).toBe(queue);
    expect(out.changed).toBe(false);
  });

  it('says nothing changed when every upcoming song already fits', () => {
    const out = rebuildUpcoming(queue, 1, 'familiar', () => true, []);
    expect(out.changed).toBe(false);
  });
});

describe('heardKeys', () => {
  it('counts a library song with plays, and anything in the stream history', () => {
    const keys = heardKeys(
      [{ title: 'Kesariya', artist: 'Arijit Singh', playCount: 3 }, { title: 'New One', artist: 'X', playCount: 0 }],
      [{ title: 'Vaathi Coming', artist: 'Anirudh' }],
    );
    expect(keys.has(songKey({ title: 'kesariya', artist: 'ARIJIT SINGH' }))).toBe(true);
    expect(keys.has(songKey({ title: 'Vaathi Coming', artist: 'Anirudh' }))).toBe(true);
    expect(keys.has(songKey({ title: 'New One', artist: 'X' }))).toBe(false);
  });
});
