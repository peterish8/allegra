import type { UnifiedSong } from '../../../types/song';
import type { YTSong } from '../../ytmusic/parsers';
import type { YTSearchPage } from '../../ytmusic/searchPage';
import type { ProviderPage } from './engine';
import { createProviders, type ProviderDeps } from './providers';
import { deferred, flush } from './testClock';

const yt = (id: string, title = id): YTSong => ({ videoId: id, title, artists: ['Artist'], duration: 200, musicVideoType: 'MUSIC_VIDEO_TYPE_ATV' });
const cat = (id: string, title = id, artist = 'Artist'): UnifiedSong =>
  ({ id, title, artist, highResArt: '', downloadUrl: `https://cdn/${id}`, source: 'Saavn', duration: 200 } as UnifiedSong);
const songsPage = (songs: YTSong[], continuation?: string): YTSearchPage =>
  ({ items: songs.map(song => ({ kind: 'song' as const, song })), ...(continuation ? { continuation } : {}) });
const keys = (page: ProviderPage | null) => (page?.items ?? []).map(i => i.key);
const signal = () => new AbortController().signal;

function deps(overrides: Partial<ProviderDeps> = {}) {
  const calls = { yt: [] as { query: string; tab: string; continuation?: string }[], catalog: [] as string[], primed: [] as UnifiedSong[][] };
  const base: ProviderDeps = {
    ytSearch: async (query, tab, options) => {
      calls.yt.push({ query, tab, continuation: options.continuation });
      return songsPage([yt('v1', 'One'), yt('v2', 'Two'), yt('v3', 'Three')], 'NEXT');
    },
    catalogSearch: async query => {
      calls.catalog.push(query);
      return [cat('c1', 'One'), cat('c3', 'Three')];
    },
    // Matches a YouTube Music song to the primed catalog row of the same title, else nothing.
    match: async (song, _search, primed) => {
      calls.primed.push(primed);
      return primed.find(c => c.title === song.title) ?? null;
    },
  };
  return { calls, deps: { ...base, ...overrides } };
}

describe('songs from YouTube Music', () => {
  it('keeps YouTube Music\'s songs that match a playable catalog row, in its order, with the page token', async () => {
    const { deps: d, calls } = deps();
    const page = await createProviders(d, { primeFromCatalog: true }).primary({ query: 'one', tab: 'songs' }, signal(), () => undefined);
    expect(keys(page)).toEqual(['ytmusic:song:v1', 'ytmusic:song:v3']);
    expect(page?.items[0].song?.id).toBe('c1');
    expect(page?.items.map(i => i.rank)).toEqual([0, 2]);
    expect(page?.continuation).toBe('NEXT');
    expect(calls.yt).toEqual([{ query: 'one', tab: 'songs', continuation: undefined }]);
  });

  it('reports songs as they are matched, growing only at the end', async () => {
    const gates = new Map(['One', 'Two', 'Three'].map(t => [t, deferred<UnifiedSong | null>()]));
    const { deps: d } = deps({ match: song => gates.get(song.title)!.promise });
    const partials: string[][] = [];
    const answer = createProviders(d, { primeFromCatalog: false, concurrency: 3 })
      .primary({ query: 'q', tab: 'songs' }, signal(), page => partials.push(keys(page)));
    await flush();
    gates.get('Two')!.resolve(cat('c2', 'Two'));
    await flush();
    expect(partials).toEqual([]);
    gates.get('One')!.resolve(cat('c1', 'One'));
    await flush();
    expect(partials).toEqual([['ytmusic:song:v1', 'ytmusic:song:v2']]);
    gates.get('Three')!.resolve(null);
    expect(keys(await answer)).toEqual(['ytmusic:song:v1', 'ytmusic:song:v2']);
  });

  it('primes matching with one shared catalog search, or skips it when the catalog waits', async () => {
    const primed = deps();
    const providers = createProviders(primed.deps, { primeFromCatalog: true });
    await Promise.all([
      providers.primary({ query: 'Kanimaa', tab: 'songs' }, signal(), () => undefined),
      providers.fallback!('kanimaa ', signal()),
    ]);
    expect(primed.calls.catalog).toEqual(['Kanimaa']);
    expect(primed.calls.primed[0].map(c => c.id)).toEqual(['c1', 'c3']);

    const hedged = deps();
    await createProviders(hedged.deps, { primeFromCatalog: false }).primary({ query: 'Kanimaa', tab: 'songs' }, signal(), () => undefined);
    expect(hedged.calls.catalog).toEqual([]);
    expect(hedged.calls.primed.every(p => p.length === 0)).toBe(true);
  });

  it('a fallback that starts after priming finished reuses its answer for a while', async () => {
    let clock = 0;
    const { deps: d, calls } = deps();
    const providers = createProviders(d, { primeFromCatalog: true, catalogKeepMs: 30_000, now: () => clock });
    await providers.primary({ query: 'Kanimaa', tab: 'songs' }, signal(), () => undefined);
    await providers.fallback!('kanimaa', signal());
    expect(calls.catalog).toEqual(['Kanimaa']);
    clock = 30_001;
    await providers.fallback!('kanimaa', signal());
    expect(calls.catalog).toHaveLength(2);
  });

  it('matches the top result card first when it is a song', async () => {
    const { deps: d } = deps({
      ytSearch: async () => ({ top: { kind: 'song' as const, song: yt('v3', 'Three') }, items: [{ kind: 'song' as const, song: yt('v1', 'One') }, { kind: 'song' as const, song: yt('v3', 'Three') }] }),
    });
    const page = await createProviders(d, { primeFromCatalog: true }).primary({ query: 'q', tab: 'songs' }, signal(), () => undefined);
    expect(keys(page)).toEqual(['ytmusic:song:v3', 'ytmusic:song:v1']);
  });

  it('still matches when the catalog search fails', async () => {
    const { deps: d } = deps({ catalogSearch: async () => { throw new Error('down'); }, match: async song => cat(`m-${song.videoId}`, song.title) });
    const page = await createProviders(d, { primeFromCatalog: true }).primary({ query: 'q', tab: 'songs' }, signal(), () => undefined);
    expect(keys(page)).toEqual(['ytmusic:song:v1', 'ytmusic:song:v2', 'ytmusic:song:v3']);
  });

  it('answers null when YouTube Music fails and an empty page when it has no songs', async () => {
    const failed = deps({ ytSearch: async () => null });
    expect(await createProviders(failed.deps).primary({ query: 'q', tab: 'songs' }, signal(), () => undefined)).toBeNull();
    const none = deps({ ytSearch: async () => ({ items: [], continuation: 'MORE' }) });
    expect(await createProviders(none.deps).primary({ query: 'q', tab: 'songs' }, signal(), () => undefined)).toEqual({ items: [], continuation: 'MORE' });
  });

  it('loads a next page by its token', async () => {
    const { deps: d, calls } = deps();
    await createProviders(d, { primeFromCatalog: true }).primary({ query: 'one', tab: 'songs', continuation: 'NEXT' }, signal(), () => undefined);
    expect(calls.yt).toEqual([{ query: 'one', tab: 'songs', continuation: 'NEXT' }]);
  });

  it('stops matching once the search is cancelled', async () => {
    const controller = new AbortController();
    let matched = 0;
    const { deps: d } = deps({ match: async song => { matched += 1; if (matched === 1) controller.abort(); return cat(song.videoId, song.title); } });
    await createProviders(d, { primeFromCatalog: false, concurrency: 1 }).primary({ query: 'q', tab: 'songs' }, controller.signal, () => undefined)
      .catch(() => null);
    expect(matched).toBe(1);
  });
});

describe('songs from JioSaavn', () => {
  it('leaves out versions nobody asked for and repeats of one song', async () => {
    const { deps: d } = deps({
      catalogSearch: async () => [cat('s1', 'Kanimaa'), cat('s2', 'Kanimaa (Slowed + Reverb)'), cat('s3', 'Kanimaa'), cat('s4', 'Kanimaa Karaoke')],
    });
    const page = await createProviders(d).fallback!('kanimaa', signal());
    expect(keys(page)).toEqual(['saavn:song:s1']);
    const asked = await createProviders(d).fallback!('kanimaa slowed reverb', signal());
    expect(keys(asked)).toEqual(['saavn:song:s1', 'saavn:song:s2']);
  });

  it('answers null when the catalog fails', async () => {
    const { deps: d } = deps({ catalogSearch: async () => { throw new Error('down'); } });
    expect(await createProviders(d).fallback!('q', signal())).toBeNull();
  });
});

describe('artists, albums and playlists', () => {
  it('keeps only the tab\'s kind, in order, with the page token', async () => {
    const { deps: d, calls } = deps({
      ytSearch: async (query, tab, options) => {
        calls.yt.push({ query, tab, continuation: options.continuation });
        return {
          items: [
            { kind: 'album', browseId: 'MPRE1', title: 'Leo', subtitle: 'Album • Anirudh', thumbnail: 'https://img/1' },
            { kind: 'artist', browseId: 'UC1', title: 'Anirudh' },
            { kind: 'album', browseId: 'MPRE2', title: 'Leo (Telugu)' },
          ],
          continuation: 'P2',
        };
      },
    });
    const page = await createProviders(d).primary({ query: 'leo', tab: 'albums', continuation: 'P1' }, signal(), () => undefined);
    expect(keys(page)).toEqual(['ytmusic:album:MPRE1', 'ytmusic:album:MPRE2']);
    expect(page?.items[0]).toMatchObject({ title: 'Leo', subtitle: 'Album • Anirudh', thumbnail: 'https://img/1', rank: 0 });
    expect(page?.continuation).toBe('P2');
    expect(calls.yt).toEqual([{ query: 'leo', tab: 'albums', continuation: 'P1' }]);
  });

  it('answers null when YouTube Music fails', async () => {
    const { deps: d } = deps({ ytSearch: async () => null });
    expect(await createProviders(d).primary({ query: 'leo', tab: 'artists' }, signal(), () => undefined)).toBeNull();
  });
});

describe('one row per playable song', () => {
  it('keeps the first YouTube Music listing when two match the same catalog row', async () => {
    const { deps: d } = deps({ match: async () => cat('c1', 'One') });
    const page = await createProviders(d).primary({ query: 'one', tab: 'songs' }, signal(), () => undefined);
    expect(keys(page)).toEqual(['ytmusic:song:v1']);
  });
});
