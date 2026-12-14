/**
 * The app's one hybrid search engine, wired to the real providers: YouTube Music through InnerTube (metadata
 * only), JioSaavn through the catalog search, catalog matching through resolver.ts. Recent answers are kept on
 * the phone, the first songs of a list are prepared while the listener reads it, and every search reports
 * timings to a small in-memory log that the benchmark and debug builds read.
 */
import AsyncStorage from '@react-native-async-storage/async-storage';
import { Image } from 'expo-image';
import { ALLEGRA_API_URL } from '../../account/config';
import { lyricaService } from '../../LyricaService';
import { searchMusic } from '../../MultiSourceSearchService';
import { withRoutedStream } from '../../stream/streamSong';
import { resolveToCatalog } from '../../ytmusic/resolver';
import { YTMusicClient } from '../../ytmusic/YTMusicClient';
import { SEARCH_TIMINGS } from './config';
import { HybridSearchEngine, type SearchMetric } from './engine';
import { realScheduler } from './hedge';
import { Prewarmer } from './prewarm';
import { createProviders } from './providers';
import { createRecentStore } from './recentStore';

const RECENT_KEY = 'luvlyrics-hybrid-search-recent';
const RECENT_WRITE_DELAY_MS = 2_000;
const METRIC_LOG_SIZE = 200;

const metricLog: (SearchMetric & { at: number })[] = [];

/** The latest search timings, oldest first: cache hits, first results, provider outcomes and totals. */
export const recentSearchMetrics = (): readonly (SearchMetric & { at: number })[] => metricLog;

const recent = createRecentStore(AsyncStorage, {
  key: RECENT_KEY,
  delayMs: RECENT_WRITE_DELAY_MS,
  scheduler: realScheduler,
  // A saved catalog link can go stale between launches; the app's own stream route finds a fresh one.
  revive: answer => ({
    ...answer,
    items: answer.items.map(item => (item.song ? { ...item, song: withRoutedStream(item.song, ALLEGRA_API_URL) } : item)),
  }),
});

export const searchEngine: HybridSearchEngine = new HybridSearchEngine({
  providers: createProviders(
    {
      ytSearch: (query, tab, { continuation, signal }) => YTMusicClient.searchPage(query, tab, { continuation, signal }),
      catalogSearch: (query, signal) => searchMusic(query, undefined, undefined, { signal, relevance: true, strict: true }),
      match: resolveToCatalog,
    },
    { primeFromCatalog: SEARCH_TIMINGS.catalogStart === 'parallel' },
  ),
  timings: SEARCH_TIMINGS,
  metrics: metric => {
    metricLog.push({ ...metric, at: Date.now() });
    if (metricLog.length > METRIC_LOG_SIZE) metricLog.splice(0, metricLog.length - METRIC_LOG_SIZE);
    // Saved after each answer and each next page, so reopening shows everything that was loaded.
    if ((metric.type === 'done' && metric.status === 'done') || metric.type === 'more') recent.save(searchEngine.exportRecent());
  },
});

let restored: Promise<void> | null = null;

/** Reads the answers saved by the last launch into the engine, once. Safe to call from every mount. */
export const restoreRecentSearches = (): Promise<void> => {
  restored ??= recent.load().then(rows => searchEngine.importRecent(rows)).catch(() => undefined);
  return restored;
};

/** Lyrics and cover art for the first songs of a list, while the listener reads it. */
export const searchPrewarmer = new Prewarmer({
  delayMs: SEARCH_TIMINGS.prewarmDelayMs,
  count: SEARCH_TIMINGS.prewarmCount,
  scheduler: realScheduler,
  warm: async item => {
    const song = item.song;
    if (!song) return;
    lyricaService.warm(song.title, song.artist, song.duration);
    const art = song.highResArt || song.thumbnail;
    if (art) await Image.prefetch(art);
  },
});
