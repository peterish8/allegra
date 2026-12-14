/**
 * The two search providers behind HybridSearchEngine. YouTube Music answers first: its songs are matched to a
 * playable catalog row (resolver.ts) and reported as they are matched, in YouTube Music's own order. JioSaavn is
 * the catalog itself, searched directly when YouTube Music is slow or down. Both read one shared catalog request
 * per query, so priming the matcher and the fallback never cost two requests.
 */
import type { UnifiedSong } from '../../../types/song';
import type { YTSong } from '../../ytmusic/parsers';
import type { YTItem } from '../../ytmusic/browse';
import type { YTSearchPage } from '../../ytmusic/searchPage';
import type { CatalogSearch } from '../../ytmusic/resolver';
import { variantsIn } from '../../ytmusic/variants';
import { dedupeStreamable } from '../../stream/streamSong';
import type { ProviderPage, SearchProviders, SearchTab } from './engine';
import { InFlight } from './inflight';
import { fromCatalogSong, fromYTPageItem, fromYTSong, type SearchItem } from './normalize';

export interface ProviderDeps {
  /** One YouTube Music search page for the tab, or null when the request failed. */
  ytSearch(query: string, tab: SearchTab, options: { continuation?: string; signal: AbortSignal }): Promise<YTSearchPage | null>;
  /** The JioSaavn catalog search. Throws when it fails. */
  catalogSearch(query: string, signal: AbortSignal): Promise<UnifiedSong[]>;
  /** The playable catalog row for a YouTube Music song, or null when none is a confident match. */
  match(song: YTSong, search: CatalogSearch, primed: UnifiedSong[]): Promise<UnifiedSong | null>;
}

export interface ProviderOptions {
  /** Start the catalog search alongside YouTube Music to match its songs without a request each. */
  primeFromCatalog?: boolean;
  /**
   * How long a finished catalog answer is kept for the same query, so a fallback that starts after priming has
   * finished reuses it instead of asking again.
   */
  catalogKeepMs?: number;
  /** Clock for catalogKeepMs (tests). */
  now?: () => number;
  /** Songs matched at once. */
  concurrency?: number;
}

const DEFAULT_CONCURRENCY = 6;
const DEFAULT_CATALOG_KEEP_MS = 30_000;
const CATALOG_KEPT = 8;

const KIND_FOR_TAB: Record<Exclude<SearchTab, 'songs'>, Exclude<YTItem['kind'], 'song'>> = {
  artists: 'artist',
  albums: 'album',
  playlists: 'playlist',
};

const abortError = (): Error => Object.assign(new Error('Aborted'), { name: 'AbortError' });
const catalogKey = (query: string): string => query.trim().toLowerCase();
const withToken = (items: SearchItem[], continuation?: string): ProviderPage =>
  continuation ? { items, continuation } : { items };

/** Two YouTube Music listings can match one catalog row (an upload and the audio track): keep the first. */
const onePerPlayable = (items: readonly (SearchItem | null)[]): SearchItem[] => {
  const seen = new Set<string>();
  return items.filter((item): item is SearchItem => {
    if (!item?.song) return false;
    if (seen.has(item.song.id)) return false;
    seen.add(item.song.id);
    return true;
  });
};

export function createProviders(deps: ProviderDeps, options: ProviderOptions = {}): SearchProviders {
  const catalog = new InFlight<UnifiedSong[]>();
  const concurrency = Math.max(1, options.concurrency ?? DEFAULT_CONCURRENCY);
  const keepMs = Math.max(0, options.catalogKeepMs ?? DEFAULT_CATALOG_KEEP_MS);
  const now = options.now ?? Date.now;
  /** Finished catalog answers, newest last, so a fallback after priming doesn't ask a second time. */
  const kept = new Map<string, { rows: UnifiedSong[]; at: number }>();
  const sharedCatalog = (query: string, signal: AbortSignal): Promise<UnifiedSong[]> => {
    const key = catalogKey(query);
    const hit = kept.get(key);
    if (hit && now() - hit.at <= keepMs && now() >= hit.at) {
      if (signal.aborted) return Promise.reject(abortError());
      return Promise.resolve(hit.rows);
    }
    kept.delete(key);
    return catalog.run(key, inner => deps.catalogSearch(query, inner), signal).then(rows => {
      if (keepMs > 0) {
        kept.delete(key);
        kept.set(key, { rows, at: now() });
        while (kept.size > CATALOG_KEPT) kept.delete(kept.keys().next().value as string);
      }
      return rows;
    });
  };

  /** Matches songs with bounded concurrency, reporting them only as an unbroken prefix so a list grows at its end. */
  const matchSongs = async (
    songs: YTSong[],
    primed: UnifiedSong[],
    signal: AbortSignal,
    partial: (page: ProviderPage) => void,
    continuation?: string,
  ): Promise<SearchItem[]> => {
    const search: CatalogSearch = query => deps.catalogSearch(query, signal);
    const out: (SearchItem | null)[] = new Array(songs.length).fill(null);
    const settled: boolean[] = new Array(songs.length).fill(false);
    let cursor = 0;
    let prefix = 0;
    let shown = 0;
    const ready = () => onePerPlayable(out.slice(0, prefix));
    const worker = async () => {
      while (cursor < songs.length) {
        if (signal.aborted) throw abortError();
        const i = cursor++;
        const playable = await deps.match(songs[i], search, primed).catch(() => null);
        out[i] = playable ? fromYTSong(songs[i], i, playable) : null;
        settled[i] = true;
        while (prefix < songs.length && settled[prefix]) prefix++;
        const items = ready();
        if (items.length > shown && prefix < songs.length && !signal.aborted) {
          shown = items.length;
          partial(withToken(items, continuation));
        }
      }
    };
    await Promise.all(Array.from({ length: Math.min(concurrency, songs.length) }, worker));
    if (signal.aborted) throw abortError();
    return onePerPlayable(out);
  };

  return {
    async primary(request, signal, partial) {
      const { query, tab, continuation } = request;
      // Started before YouTube Music is awaited, so a fallback asking for the same query joins this request.
      const primedP = options.primeFromCatalog && tab === 'songs'
        ? sharedCatalog(query, signal).catch(() => [] as UnifiedSong[])
        : Promise.resolve([] as UnifiedSong[]);
      const page = await deps.ytSearch(query, tab, { continuation, signal });
      if (signal.aborted) throw abortError();
      if (!page) return null;

      if (tab !== 'songs') {
        const kind = KIND_FOR_TAB[tab];
        const seen = new Set<string>();
        const items: SearchItem[] = [];
        for (const item of [...(page.top ? [page.top] : []), ...page.items]) {
          if (item.kind === 'song' || item.kind !== kind || seen.has(item.browseId)) continue;
          seen.add(item.browseId);
          items.push(fromYTPageItem(item, items.length));
        }
        return withToken(items, page.continuation);
      }

      // The top result card comes first when it is a song; a song listed in both places is matched once.
      const listed = [...(page.top ? [page.top] : []), ...page.items].flatMap(item => (item.kind === 'song' ? [item.song] : []));
      const seenIds = new Set<string>();
      const songs = listed.filter(song => !seenIds.has(song.videoId) && !!seenIds.add(song.videoId));
      if (songs.length === 0) return withToken([], page.continuation);
      const primed = await primedP;
      return withToken(await matchSongs(songs, primed, signal, partial, page.continuation), page.continuation);
    },

    async fallback(query, signal) {
      let rows: UnifiedSong[];
      try {
        rows = await sharedCatalog(query, signal);
      } catch (error) {
        if (signal.aborted) throw error;
        return null;
      }
      // Covers, karaoke and slowed edits only when the query asks for them, as in catalog matching.
      const wanted = new Set(variantsIn(query));
      const plain = rows.filter(row => variantsIn(row.title).every(v => wanted.has(v)));
      return { items: dedupeStreamable(plain).map((row, i) => fromCatalogSong(row, i)) };
    },
  };
}
