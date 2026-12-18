import type { CatalogService } from '../catalog/catalog.js';
import type { UnifiedSong } from '../types.js';
import { cupCatalogId } from '../shared/worldCup.js';
import { classify, normalize, rankCandidates, type MatchRequest, type MatchStatus, type Ranked, type SongVersion } from './match.js';

/** Searches in flight at once for one batch: enough to be quick, few enough not to flood the provider. */
export const BATCH_CONCURRENCY = 5;
/** Songs fetched per search before ranking. */
const CANDIDATES_PER_SEARCH = 10;

/** Runs `work` over `items` with at most `limit` in flight, keeping the results in input order. */
export async function mapBounded<T, R>(items: readonly T[], limit: number, work: (item: T, index: number) => Promise<R>): Promise<R[]> {
  const results = new Array<R>(items.length);
  let next = 0;
  const lanes = Array.from({ length: Math.min(limit, items.length) }, async () => {
    while (next < items.length) {
      const index = next;
      next += 1;
      results[index] = await work(items[index] as T, index);
    }
  });
  await Promise.all(lanes);
  return results;
}

export interface BatchQuery {
  readonly queryId?: string | undefined;
  readonly query?: string | undefined;
  readonly title?: string | undefined;
  readonly artist?: string | undefined;
  readonly album?: string | undefined;
}

export interface BatchOptions {
  readonly language?: string | undefined;
  readonly excludeVersions?: readonly SongVersion[] | undefined;
  readonly limitPerQuery: number;
}

/** A song as the batch tool reports it: no artwork or stream URL, and a confidence the model can threshold. */
export interface CompactSong {
  readonly id: string;
  readonly cupSongId?: string;
  readonly title: string;
  readonly artist: string;
  readonly album?: string;
  readonly language?: string;
  /** The catalog carries no release year, so this is never set. */
  readonly year?: number;
  /** Seconds. */
  readonly duration: number;
  readonly version: SongVersion;
  /** Heuristic score 0..1 (see scoreCandidate): 1 is an exact title and artist match. */
  readonly confidence: number;
}

export interface BatchResult {
  readonly queryId: string;
  readonly status: MatchStatus | 'error';
  readonly best?: CompactSong;
  readonly alternatives: readonly CompactSong[];
}

export function compactSong(entry: Ranked<UnifiedSong>): CompactSong {
  const song = entry.candidate;
  return {
    id: song.id,
    ...(song.source === 'Gaana' ? { cupSongId: cupCatalogId(song) } : {}),
    title: song.title,
    artist: song.artist,
    ...(song.album ? { album: song.album } : {}),
    ...(song.language ? { language: song.language } : {}),
    duration: song.duration,
    version: entry.version,
    confidence: Math.round(entry.score * 100) / 100
  };
}

function requestOf(query: BatchQuery, options: BatchOptions): MatchRequest {
  return { query: query.query, title: query.title, artist: query.artist, album: query.album, language: options.language, excludeVersions: options.excludeVersions };
}

function searchText(query: BatchQuery): string {
  return (query.query?.trim() || [query.title, query.artist].filter(Boolean).join(' ')).trim();
}

/** Two identical requests in one batch cost one search. */
function dedupeKey(query: BatchQuery): string {
  return JSON.stringify([query.query, query.title, query.artist, query.album].map((part) => normalize(part ?? '')));
}

async function resolveOne(catalog: Pick<CatalogService, 'search'>, query: BatchQuery, options: BatchOptions): Promise<Omit<BatchResult, 'queryId'>> {
  const request = requestOf(query, options);
  const found = new Map<string, UnifiedSong>();
  const run = async (text: string): Promise<void> => {
    const { results } = await catalog.search(text, CANDIDATES_PER_SEARCH, 0, { enrich: false });
    for (const song of results) if (!found.has(song.id)) found.set(song.id, song);
  };
  try {
    await run(searchText(query));
    let outcome = classify(rankCandidates(request, [...found.values()]), options.limitPerQuery - 1);
    // An artist spelled differently in the catalog can bury the song; the title alone often finds it.
    if (outcome.status === 'unmatched' && query.title && query.artist) {
      await run(query.title);
      outcome = classify(rankCandidates(request, [...found.values()]), options.limitPerQuery - 1);
    }
    return {
      status: outcome.status,
      ...(outcome.best ? { best: compactSong(outcome.best) } : {}),
      alternatives: outcome.alternatives.map(compactSong)
    };
  } catch {
    // One provider failure is that query's problem only; the rest of the batch still answers.
    return { status: 'error', alternatives: [] };
  }
}

export interface BatchSummary {
  readonly total: number;
  readonly matched: number;
  readonly ambiguous: number;
  readonly unmatched: number;
  readonly error: number;
}

export async function searchBatch(
  catalog: Pick<CatalogService, 'search'>,
  queries: readonly BatchQuery[],
  options: BatchOptions
): Promise<{ summary: BatchSummary; results: BatchResult[] }> {
  const unique = new Map<string, BatchQuery>();
  for (const query of queries) if (!unique.has(dedupeKey(query))) unique.set(dedupeKey(query), query);
  const keys = [...unique.keys()];
  const resolved = await mapBounded(keys, BATCH_CONCURRENCY, (key) => resolveOne(catalog, unique.get(key) as BatchQuery, options));
  const byKey = new Map(keys.map((key, index) => [key, resolved[index] as Omit<BatchResult, 'queryId'>] as const));
  const results = queries.map((query, index): BatchResult => ({ queryId: query.queryId ?? String(index), ...(byKey.get(dedupeKey(query)) as Omit<BatchResult, 'queryId'>) }));
  const count = (status: BatchResult['status']): number => results.filter((result) => result.status === status).length;
  return {
    summary: { total: results.length, matched: count('matched'), ambiguous: count('ambiguous'), unmatched: count('unmatched'), error: count('error') },
    results
  };
}
