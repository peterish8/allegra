/**
 * Every timing and size the hybrid search uses, in one place.
 *
 * These are the spec's starting values, not measured optima: tune them from real-phone traces
 * (androidPerformance search attempts) and the node benchmark in scripts/bench-search.mjs.
 * Nothing in the search code hard-codes a duration; it all reads a SearchTimings.
 */

export interface BreakerTimings {
  /** Consecutive failures (errors or timeouts, not empty answers) that open the breaker. */
  failureThreshold: number;
  /** How long the first open lasts before one probe request is let through. */
  openMs: number;
  /** Each failed probe doubles the open time, up to this. */
  maxOpenMs: number;
}

export interface SearchTimings {
  /** Debounce for query suggestions under the field. */
  autocompleteDebounceMs: number;
  /** Debounce for full results. */
  fullDebounceMs: number;
  /** Shortest query (in letters) that goes to the network. */
  minChars: number;
  /** How long YouTube Music has, alone, before JioSaavn's answer may be shown. */
  hedgeDelayMs: number;
  /**
   * When the JioSaavn request starts. 'parallel' (the app's behaviour before this change) fires it with
   * YouTube Music, because the same answer primes matching YouTube Music songs to playable ones. 'hedged'
   * holds it until hedgeDelayMs or until YouTube Music answers or fails, which saves a request on fast
   * networks and costs its latency on slow ones. Pick from measurements.
   */
  catalogStart: 'parallel' | 'hedged';
  /** Idle time on a result list before its first songs are prepared (lyrics, artwork). */
  prewarmDelayMs: number;
  /** How many of the first songs are prepared. */
  prewarmCount: number;
  /** In-memory answers kept, least recently used dropped first. */
  lruSize: number;
  /** Answers kept on the phone between launches. */
  recentSize: number;
  /** An answer younger than this is shown without asking again. */
  staleAfterMs: number;
  /** An answer older than staleAfterMs but younger than this is shown while a fresh one loads. */
  maxAgeMs: number;
  /** YouTube Music gives up after this. */
  primaryTimeoutMs: number;
  /** JioSaavn gives up after this. */
  fallbackTimeoutMs: number;
  /** Songs per page. */
  pageSize: number;
  breaker: Readonly<BreakerTimings>;
}

export const SEARCH_TIMINGS: Readonly<SearchTimings> = Object.freeze({
  autocompleteDebounceMs: 120,
  fullDebounceMs: 300,
  minChars: 2,
  hedgeDelayMs: 600,
  catalogStart: 'parallel',
  prewarmDelayMs: 500,
  prewarmCount: 2,
  lruSize: 80,
  recentSize: 24,
  staleAfterMs: 5 * 60_000,
  maxAgeMs: 24 * 60 * 60_000,
  primaryTimeoutMs: 6_000,
  fallbackTimeoutMs: 8_000,
  pageSize: 20,
  breaker: Object.freeze({ failureThreshold: 3, openMs: 15_000, maxOpenMs: 5 * 60_000 }),
} satisfies SearchTimings);

type Overrides = Partial<Omit<SearchTimings, 'breaker'>> & { breaker?: Partial<BreakerTimings> };

const num = (value: number | undefined, fallback: number, min: number): number =>
  typeof value === 'number' && Number.isFinite(value) ? Math.max(min, value) : fallback;

/** SEARCH_TIMINGS with some values changed; bad numbers fall back or are clamped. */
export function withTimings(overrides: Overrides = {}, base: Readonly<SearchTimings> = SEARCH_TIMINGS): SearchTimings {
  const maxAgeMs = num(overrides.maxAgeMs, base.maxAgeMs, 0);
  return {
    autocompleteDebounceMs: num(overrides.autocompleteDebounceMs, base.autocompleteDebounceMs, 0),
    fullDebounceMs: num(overrides.fullDebounceMs, base.fullDebounceMs, 0),
    minChars: Math.round(num(overrides.minChars, base.minChars, 1)),
    hedgeDelayMs: num(overrides.hedgeDelayMs, base.hedgeDelayMs, 0),
    catalogStart: overrides.catalogStart ?? base.catalogStart,
    prewarmDelayMs: num(overrides.prewarmDelayMs, base.prewarmDelayMs, 0),
    prewarmCount: Math.round(num(overrides.prewarmCount, base.prewarmCount, 0)),
    lruSize: Math.round(num(overrides.lruSize, base.lruSize, 1)),
    recentSize: Math.round(num(overrides.recentSize, base.recentSize, 0)),
    staleAfterMs: Math.min(num(overrides.staleAfterMs, base.staleAfterMs, 0), maxAgeMs),
    maxAgeMs,
    primaryTimeoutMs: num(overrides.primaryTimeoutMs, base.primaryTimeoutMs, 1),
    fallbackTimeoutMs: num(overrides.fallbackTimeoutMs, base.fallbackTimeoutMs, 1),
    pageSize: Math.round(num(overrides.pageSize, base.pageSize, 1)),
    breaker: {
      failureThreshold: Math.round(num(overrides.breaker?.failureThreshold, base.breaker.failureThreshold, 1)),
      openMs: num(overrides.breaker?.openMs, base.breaker.openMs, 0),
      maxOpenMs: num(overrides.breaker?.maxOpenMs, base.breaker.maxOpenMs, 0),
    },
  };
}

/** Letters, not UTF-16 units: "கா" is two letters. */
const letters = (text: string): number => [...text.trim()].length;

/**
 * How long to wait after a keystroke before asking the network, or null when the query is too short to ask.
 * A query whose answer is already cached is answered at once.
 */
export function searchDelayMs(
  query: string,
  kind: 'autocomplete' | 'full',
  timings: Readonly<SearchTimings> = SEARCH_TIMINGS,
  cached = false,
): number | null {
  if (letters(query) < timings.minChars) return null;
  if (cached) return 0;
  return kind === 'autocomplete' ? timings.autocompleteDebounceMs : timings.fullDebounceMs;
}
