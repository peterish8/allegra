import type { UnifiedSong } from '../../../types/song';
import { withTimings } from './config';
import { HybridSearchEngine, type ProviderPage, type SearchMetric, type SearchProviders, type SearchSnapshot, type SearchTab } from './engine';
import { fromCatalogSong, fromYTPageItem, fromYTSong, type SearchItem } from './normalize';
import { deferred, flush, testClock } from './testClock';

const yt = (id: string, title = id, artists = ['Artist']): SearchItem =>
  fromYTSong({ videoId: id, title, artists, duration: 200, musicVideoType: 'MUSIC_VIDEO_TYPE_ATV' }, 0,
    { id: `m-${id}`, title, artist: artists.join(', '), highResArt: '', downloadUrl: 'u', source: 'Saavn', duration: 200 });
const saavn = (id: string, title = id, artist = 'Artist'): SearchItem =>
  fromCatalogSong({ id, title, artist, highResArt: '', downloadUrl: 'u', source: 'Saavn', duration: 200 } as UnifiedSong, 0);
const artist = (id: string, title: string): SearchItem => fromYTPageItem({ kind: 'artist', browseId: id, title }, 0);
const page = (items: SearchItem[], continuation?: string): ProviderPage => ({ items, ...(continuation ? { continuation } : {}) });
const keys = (s: SearchSnapshot | undefined) => (s?.items ?? []).map(i => i.key);

interface Call { query: string; tab: SearchTab; continuation?: string; signal: AbortSignal; partial: (p: ProviderPage) => void; answer: ReturnType<typeof deferred<ProviderPage | null>> }

function setup(timingOverrides: Parameters<typeof withTimings>[0] = {}) {
  const clock = testClock(1_000_000);
  const primaryCalls: Call[] = [];
  const fallbackCalls: { query: string; signal: AbortSignal; answer: ReturnType<typeof deferred<ProviderPage | null>> }[] = [];
  const metrics: SearchMetric[] = [];
  const providers: SearchProviders = {
    primary: (req, signal, partial) => {
      const answer = deferred<ProviderPage | null>();
      primaryCalls.push({ ...req, signal, partial, answer });
      return answer.promise;
    },
    fallback: (query, signal) => {
      const answer = deferred<ProviderPage | null>();
      fallbackCalls.push({ query, signal, answer });
      return answer.promise;
    },
  };
  const engine = new HybridSearchEngine({
    providers,
    timings: withTimings({ hedgeDelayMs: 600, catalogStart: 'hedged', staleAfterMs: 60_000, maxAgeMs: 600_000, ...timingOverrides }),
    scheduler: clock,
    metrics: m => metrics.push(m),
  });
  const updates: SearchSnapshot[] = [];
  const last = () => updates[updates.length - 1];
  return { clock, engine, primaryCalls, fallbackCalls, metrics, updates, last, onUpdate: (s: SearchSnapshot) => updates.push(s) };
}

describe('HybridSearchEngine: songs', () => {
  it('a fast YouTube Music answer is the answer, ranked, and JioSaavn is never asked', async () => {
    const t = setup();
    t.engine.search('kanimaa', 'songs', t.onUpdate);
    expect(t.last()).toMatchObject({ status: 'loading', items: [], cache: 'miss' });
    await t.clock.advance(250);
    t.primaryCalls[0].answer.resolve(page([yt('other', 'Something'), yt('k', 'Kanimaa')], 'NEXT'));
    await t.clock.advance(1_000);
    expect(t.last()).toMatchObject({ status: 'done', source: 'primary', continuation: 'NEXT' });
    expect(keys(t.last())).toEqual(['ytmusic:song:k', 'ytmusic:song:other']);
    expect(t.fallbackCalls).toHaveLength(0);
  });

  it('a slow YouTube Music answer shows JioSaavn at the hedge delay, then becomes YouTube Music\'s answer alone', async () => {
    const t = setup();
    t.engine.search('kanimaa', 'songs', t.onUpdate);
    await t.clock.advance(600);
    expect(t.fallbackCalls).toHaveLength(1);
    t.fallbackCalls[0].answer.resolve(page([saavn('s1', 'Kanimaa'), saavn('s2', 'Kanimaa Karaoke', 'Track Co')]));
    await flush();
    expect(t.last()).toMatchObject({ status: 'partial', source: 'fallback' });
    expect(keys(t.last())).toEqual(['saavn:song:s1', 'saavn:song:s2']);
    await t.clock.advance(400);
    t.primaryCalls[0].answer.resolve(page([yt('k', 'Kanimaa')]));
    await flush();
    expect(t.last()).toMatchObject({ status: 'done', source: 'primary' });
    expect(keys(t.last())).toEqual(['ytmusic:song:k']);
  });

  it('shows YouTube Music songs as they are matched, then the whole answer', async () => {
    const t = setup();
    t.engine.search('arijit', 'songs', t.onUpdate);
    await t.clock.advance(100);
    t.primaryCalls[0].partial(page([yt('a')]));
    await flush();
    expect(t.last()).toMatchObject({ status: 'partial', source: 'primary' });
    expect(keys(t.last())).toEqual(['ytmusic:song:a']);
    t.primaryCalls[0].partial(page([yt('a'), yt('b')]));
    t.primaryCalls[0].answer.resolve(page([yt('a'), yt('b'), yt('c')]));
    await t.clock.advance(1_000);
    expect(keys(t.last())).toEqual(['ytmusic:song:a', 'ytmusic:song:b', 'ytmusic:song:c']);
    expect(t.fallbackCalls).toHaveLength(0);
  });

  it('songs YouTube Music showed before running out of time stay the answer', async () => {
    const t = setup({ primaryTimeoutMs: 2_000 });
    t.engine.search('arijit', 'songs', t.onUpdate);
    await t.clock.advance(100);
    t.primaryCalls[0].partial(page([yt('a', 'Arijit song')]));
    await flush();
    await t.clock.advance(2_000);
    expect(t.last()).toMatchObject({ status: 'done', source: 'primary' });
    expect(keys(t.last())).toEqual(['ytmusic:song:a']);
    expect(t.engine.cacheState('arijit', 'songs')).toBe('stale');
  });

  it('when YouTube Music fails, JioSaavn is the answer and is kept only as a stale answer', async () => {
    const t = setup();
    t.engine.search('dil', 'songs', t.onUpdate);
    t.primaryCalls[0].answer.resolve(null);
    await flush();
    expect(t.fallbackCalls).toHaveLength(1);
    t.fallbackCalls[0].answer.resolve(page([saavn('s1', 'Dil')]));
    await flush();
    expect(t.last()).toMatchObject({ status: 'done', source: 'fallback' });
    // A fallback-only answer is shown at once next time, but asked again.
    t.engine.search('dil', 'songs', t.onUpdate);
    expect(t.last()).toMatchObject({ status: 'partial', cache: 'stale' });
    expect(t.primaryCalls).toHaveLength(2);
  });

  it('when both fail the search fails, and an empty answer is not a failure', async () => {
    const t = setup();
    t.engine.search('zzz', 'songs', t.onUpdate);
    t.primaryCalls[0].answer.reject(new Error('offline'));
    await flush();
    t.fallbackCalls[0].answer.resolve(null);
    await flush();
    expect(t.last()).toMatchObject({ status: 'failed', items: [] });
    t.engine.search('qqq', 'songs', t.onUpdate);
    t.primaryCalls[1].answer.resolve(page([]));
    await flush();
    t.fallbackCalls[1].answer.resolve(page([]));
    await flush();
    expect(t.last()).toMatchObject({ status: 'done', items: [] });
  });
});

describe('HybridSearchEngine: caching', () => {
  it('answers a fresh repeat at once without asking anyone', async () => {
    const t = setup();
    t.engine.search('hukum', 'songs', t.onUpdate);
    t.primaryCalls[0].answer.resolve(page([yt('h', 'Hukum')]));
    await flush();
    expect(t.engine.cacheState('  HUKUM ', 'songs')).toBe('fresh');
    t.engine.search('  HUKUM ', 'songs', t.onUpdate);
    expect(t.last()).toMatchObject({ status: 'done', cache: 'fresh', source: 'cache' });
    expect(keys(t.last())).toEqual(['ytmusic:song:h']);
    expect(t.primaryCalls).toHaveLength(1);
    expect(t.metrics).toContainEqual({ type: 'cache', tab: 'songs', state: 'fresh' });
  });

  it('shows a stale answer at once and replaces it with the new one', async () => {
    const t = setup();
    t.engine.search('hukum', 'songs', t.onUpdate);
    t.primaryCalls[0].answer.resolve(page([yt('old', 'Hukum')]));
    await flush();
    await t.clock.advance(60_000);
    t.engine.search('hukum', 'songs', t.onUpdate);
    expect(t.last()).toMatchObject({ status: 'partial', cache: 'stale' });
    expect(keys(t.last())).toEqual(['ytmusic:song:old']);
    t.primaryCalls[1].answer.resolve(page([yt('new', 'Hukum')]));
    await flush();
    expect(t.last()).toMatchObject({ status: 'done' });
    expect(keys(t.last())).toEqual(['ytmusic:song:new']);
  });

  it('saves recent answers and restores them', async () => {
    const t = setup();
    t.engine.search('leo', 'songs', t.onUpdate);
    t.primaryCalls[0].answer.resolve(page([yt('l', 'Leo')]));
    await flush();
    const saved = t.engine.exportRecent();
    expect(saved).toHaveLength(1);
    const again = setup();
    again.engine.importRecent(JSON.parse(JSON.stringify(saved)));
    again.engine.search('leo', 'songs', again.onUpdate);
    expect(keys(again.last())).toEqual(['ytmusic:song:l']);
    expect(again.primaryCalls).toHaveLength(0);
  });
});

describe('HybridSearchEngine: cache keys and sharing', () => {
  it('keeps every word in the cache key, so "feat." searches are asked separately', async () => {
    const t = setup();
    t.engine.search('hukum', 'songs', t.onUpdate);
    t.primaryCalls[0].answer.resolve(page([yt('h', 'Hukum')]));
    await flush();
    expect(t.engine.cacheState('hukum feat. anirudh', 'songs')).toBe('miss');
  });

  it('two places showing a fresh cached answer share its next pages', async () => {
    const t = setup();
    t.engine.search('leo', 'albums', t.onUpdate);
    t.primaryCalls[0].answer.resolve(page([fromYTPageItem({ kind: 'album', browseId: 'MPRE1', title: 'Leo' }, 0)], 'P2'));
    await flush();
    t.engine.search('leo', 'albums', t.onUpdate, 'a');
    t.engine.search('leo', 'albums', t.onUpdate, 'b');
    expect(t.engine.loadMore('albums', 'a')).toBe(true);
    expect(t.engine.loadMore('albums', 'b')).toBe(false);
    expect(t.primaryCalls).toHaveLength(2);
  });
});

describe('HybridSearchEngine: many searches at once', () => {
  it('drops answers to a query that has been replaced', async () => {
    const t = setup();
    t.engine.search('ka', 'songs', t.onUpdate);
    t.engine.search('kan', 'songs', t.onUpdate);
    expect(t.primaryCalls[0].signal.aborted).toBe(true);
    t.primaryCalls[0].answer.resolve(page([yt('stale')]));
    t.primaryCalls[1].answer.resolve(page([yt('fresh')]));
    await flush();
    expect(t.updates.every(u => u.query === 'kan' || u.status === 'loading')).toBe(true);
    expect(keys(t.last())).toEqual(['ytmusic:song:fresh']);
    expect(t.last().generation).toBeGreaterThan(t.updates[0].generation);
  });

  it('two places asking the same thing share one request', async () => {
    const t = setup();
    const shelf: SearchSnapshot[] = [];
    const tab: SearchSnapshot[] = [];
    t.engine.search('anirudh', 'artists', s => shelf.push(s), 'shelf');
    t.engine.search('anirudh', 'artists', s => tab.push(s), 'tab');
    expect(t.primaryCalls).toHaveLength(1);
    t.primaryCalls[0].answer.resolve(page([artist('UC1', 'Anirudh Ravichander')]));
    await flush();
    expect(keys(shelf[shelf.length - 1])).toEqual(['ytmusic:artist:UC1']);
    expect(keys(tab[tab.length - 1])).toEqual(['ytmusic:artist:UC1']);
  });

  it('leaving aborts the request only when nobody else wants it', async () => {
    const t = setup();
    const stopShelf = t.engine.search('anirudh', 'artists', () => {}, 'shelf');
    const stopTab = t.engine.search('anirudh', 'artists', () => {}, 'tab');
    stopShelf();
    expect(t.primaryCalls[0].signal.aborted).toBe(false);
    stopTab();
    await flush();
    expect(t.primaryCalls[0].signal.aborted).toBe(true);
  });
});

describe('HybridSearchEngine: provider health', () => {
  it('after repeated YouTube Music failures, songs go straight to JioSaavn and other tabs fail fast', async () => {
    const t = setup({ breaker: { failureThreshold: 2, openMs: 30_000, maxOpenMs: 60_000 } });
    for (const q of ['aa', 'bb']) {
      t.engine.search(q, 'songs', t.onUpdate);
      t.primaryCalls[t.primaryCalls.length - 1].answer.resolve(null);
      await flush();
      t.fallbackCalls[t.fallbackCalls.length - 1].answer.resolve(page([saavn(q)]));
      await flush();
    }
    expect(t.engine.health().primary.state).toBe('open');
    const asked = t.primaryCalls.length;
    t.engine.search('cc', 'songs', t.onUpdate);
    expect(t.primaryCalls).toHaveLength(asked);
    expect(t.fallbackCalls[t.fallbackCalls.length - 1].query).toBe('cc');
    t.engine.search('cc', 'albums', t.onUpdate);
    expect(t.last()).toMatchObject({ tab: 'albums', status: 'failed' });
    expect(t.primaryCalls).toHaveLength(asked);
  });

  it('a YouTube Music request that runs past its timeout counts as a failure', async () => {
    const t = setup({ primaryTimeoutMs: 2_000 });
    t.engine.search('slow', 'albums', t.onUpdate);
    await t.clock.advance(2_000);
    expect(t.primaryCalls[0].signal.aborted).toBe(true);
    expect(t.last()).toMatchObject({ status: 'failed' });
    expect(t.metrics).toContainEqual({ type: 'provider', tab: 'albums', provider: 'primary', outcome: 'timeout', ms: null });
    expect(t.engine.health().primary.consecutiveFailures).toBe(1);
  });
});

describe('HybridSearchEngine: pages', () => {
  it('loads the next page, appends it without reordering what is shown, and keeps the next token', async () => {
    const t = setup();
    t.engine.search('leo', 'albums', t.onUpdate);
    t.primaryCalls[0].answer.resolve(page([fromYTPageItem({ kind: 'album', browseId: 'MPRE1', title: 'Leo' }, 0)], 'P2'));
    await flush();
    expect(t.engine.loadMore('albums')).toBe(true);
    expect(t.last()).toMatchObject({ loadingMore: true });
    expect(t.primaryCalls[1]).toMatchObject({ query: 'leo', tab: 'albums', continuation: 'P2' });
    expect(t.engine.loadMore('albums')).toBe(false);
    t.primaryCalls[1].answer.resolve(page([
      fromYTPageItem({ kind: 'album', browseId: 'MPRE1', title: 'Leo' }, 0),
      fromYTPageItem({ kind: 'album', browseId: 'MPRE2', title: 'Leo (Telugu)' }, 1),
    ], 'P3'));
    await flush();
    expect(keys(t.last())).toEqual(['ytmusic:album:MPRE1', 'ytmusic:album:MPRE2']);
    expect(t.last()).toMatchObject({ loadingMore: false, continuation: 'P3', status: 'done' });
  });

  it('a failed next page keeps what is shown and the same token to try again', async () => {
    const t = setup();
    t.engine.search('leo', 'albums', t.onUpdate);
    t.primaryCalls[0].answer.resolve(page([fromYTPageItem({ kind: 'album', browseId: 'MPRE1', title: 'Leo' }, 0)], 'P2'));
    await flush();
    t.engine.loadMore('albums');
    t.primaryCalls[1].answer.resolve(null);
    await flush();
    expect(t.last()).toMatchObject({ loadingMore: false, continuation: 'P2', moreFailed: true });
    expect(keys(t.last())).toEqual(['ytmusic:album:MPRE1']);
  });

  it('an empty first page keeps its token so later pages can still be reached', async () => {
    const t = setup();
    t.engine.search('leo', 'albums', t.onUpdate);
    t.primaryCalls[0].answer.resolve(page([], 'P2'));
    await flush();
    expect(t.last()).toMatchObject({ status: 'done', continuation: 'P2' });
    expect(t.engine.loadMore('albums')).toBe(true);
    expect(t.primaryCalls[1]).toMatchObject({ continuation: 'P2' });
  });

  it('a cancelled next page frees the breaker\'s probe slot', async () => {
    const t = setup({ breaker: { failureThreshold: 1, openMs: 1_000, maxOpenMs: 4_000 } });
    const stop = t.engine.search('leo', 'albums', t.onUpdate);
    t.primaryCalls[0].answer.resolve(page([fromYTPageItem({ kind: 'album', browseId: 'MPRE1', title: 'Leo' }, 0)], 'P2'));
    await flush();
    t.engine.search('x', 'artists', t.onUpdate);
    t.primaryCalls[1].answer.resolve(null);
    await flush();
    expect(t.engine.health().primary.state).toBe('open');
    await t.clock.advance(1_000);
    expect(t.engine.loadMore('albums')).toBe(true);
    stop();
    expect(t.primaryCalls[2].signal.aborted).toBe(true);
    t.primaryCalls[2].answer.resolve(null);
    await flush();
    expect(t.engine.health().primary.state).toBe('half-open');
    t.engine.search('y', 'artists', t.onUpdate);
    expect(t.primaryCalls).toHaveLength(4);
  });

  it('has nothing more to load without a token', async () => {
    const t = setup();
    t.engine.search('leo', 'albums', t.onUpdate);
    t.primaryCalls[0].answer.resolve(page([]));
    await flush();
    expect(t.engine.loadMore('albums')).toBe(false);
  });
});

describe('HybridSearchEngine: metrics', () => {
  it('reports each provider, the first results and the end', async () => {
    const t = setup();
    t.engine.search('hukum', 'songs', t.onUpdate);
    await t.clock.advance(300);
    t.primaryCalls[0].answer.resolve(page([yt('h', 'Hukum')]));
    await flush();
    expect(t.metrics).toContainEqual({ type: 'cache', tab: 'songs', state: 'miss' });
    expect(t.metrics).toContainEqual({ type: 'first-results', tab: 'songs', source: 'primary', ms: 300 });
    expect(t.metrics).toContainEqual({ type: 'provider', tab: 'songs', provider: 'primary', outcome: 'ok', ms: 300 });
    expect(t.metrics).toContainEqual({ type: 'done', tab: 'songs', status: 'done', count: 1, ms: 300 });
  });
});
