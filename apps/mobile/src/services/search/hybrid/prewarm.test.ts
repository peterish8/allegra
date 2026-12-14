import type { UnifiedSong } from '../../../types/song';
import { fromCatalogSong, fromYTPageItem, type SearchItem } from './normalize';
import { Prewarmer } from './prewarm';
import { flush, testClock } from './testClock';

const song = (id: string): SearchItem =>
  fromCatalogSong({ id, title: id, artist: 'A', highResArt: '', downloadUrl: '', source: 'Saavn' } as UnifiedSong, 0);
const artist = fromYTPageItem({ kind: 'artist', browseId: 'UC1', title: 'Artist' }, 0);

function setup(over: { delayMs?: number; count?: number; fail?: boolean } = {}) {
  const clock = testClock();
  const warmed: string[] = [];
  const prewarmer = new Prewarmer({
    delayMs: over.delayMs ?? 500,
    count: over.count ?? 2,
    scheduler: clock,
    warm: async item => {
      warmed.push(item.key);
      if (over.fail) throw new Error('no lyrics');
    },
  });
  return { clock, warmed, prewarmer };
}

describe('Prewarmer: getting the first songs ready while the list is looked at', () => {
  it('prepares the first two songs once the list has been still for the delay', async () => {
    const t = setup();
    t.prewarmer.schedule([artist, song('a'), song('b'), song('c')]);
    await t.clock.advance(499);
    expect(t.warmed).toEqual([]);
    await t.clock.advance(1);
    expect(t.warmed).toEqual(['saavn:song:a', 'saavn:song:b']);
  });

  it('a new list before the delay replaces the old one', async () => {
    const t = setup();
    t.prewarmer.schedule([song('a'), song('b')]);
    await t.clock.advance(300);
    t.prewarmer.schedule([song('x'), song('y')]);
    await t.clock.advance(500);
    expect(t.warmed).toEqual(['saavn:song:x', 'saavn:song:y']);
  });

  it('never prepares the same song twice', async () => {
    const t = setup();
    t.prewarmer.schedule([song('a'), song('b')]);
    await t.clock.advance(500);
    t.prewarmer.schedule([song('a'), song('c')]);
    await t.clock.advance(500);
    expect(t.warmed).toEqual(['saavn:song:a', 'saavn:song:b', 'saavn:song:c']);
  });

  it('cancel stops a pending round', async () => {
    const t = setup();
    t.prewarmer.schedule([song('a')]);
    t.prewarmer.cancel();
    await t.clock.advance(1_000);
    expect(t.warmed).toEqual([]);
    expect(t.clock.pending()).toBe(0);
  });

  it('a failure is quiet and the song may be tried again later', async () => {
    const t = setup({ fail: true });
    t.prewarmer.schedule([song('a')]);
    await t.clock.advance(500);
    await flush();
    t.prewarmer.schedule([song('a')]);
    await t.clock.advance(500);
    expect(t.warmed).toEqual(['saavn:song:a', 'saavn:song:a']);
  });

  it('a count of zero turns it off', async () => {
    const t = setup({ count: 0 });
    t.prewarmer.schedule([song('a')]);
    await t.clock.advance(1_000);
    expect(t.warmed).toEqual([]);
  });
});
