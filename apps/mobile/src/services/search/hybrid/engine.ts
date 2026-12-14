/**
 * The hybrid search engine: one answer per (tab, query), shared by every place that asks for it.
 *
 * - YouTube Music answers first (`providers.primary`); for songs, JioSaavn (`providers.fallback`) is hedged behind it
 *   (hedge.ts): shown only if YouTube Music has not answered by `hedgeDelayMs`, or has failed, and replaced by
 *   YouTube Music's answer whenever that arrives.
 * - Answers are kept in a stale-while-revalidate LRU (swrCache.ts): fresh ones are shown with no request, stale ones
 *   are shown while a new answer loads. An answer that only JioSaavn gave is kept as already stale, so it is asked
 *   again next time.
 * - A breaker per provider (providerHealth.ts) stops asking YouTube Music after repeated failures: songs then go
 *   straight to JioSaavn and other tabs fail fast.
 * - Every search has a generation: a new search from the same place replaces the old one, which stops receiving
 *   updates and is cancelled once nobody else wants its answer.
 *
 * The engine is pure TypeScript: providers, clock and metrics are injected, so every rule is tested at exact
 * milliseconds without a network. Results are deduplicated (normalize.ts) and ranked (rank.ts) here.
 */
import { SEARCH_TIMINGS, type SearchTimings } from './config';
import { hedge, realScheduler, type HedgeResult, type Scheduler, type SideOutcome } from './hedge';
import { dedupe, type SearchItem } from './normalize';
import { ProviderHealth, type HealthSnapshot } from './providerHealth';
import { rankItems } from './rank';
import { SwrCache, type CachedEntry } from './swrCache';

export type SearchTab = 'songs' | 'artists' | 'albums' | 'playlists';

export interface ProviderPage {
  items: SearchItem[];
  /** Token for the next page, when the provider has one. */
  continuation?: string;
}

export interface PrimaryRequest {
  query: string;
  tab: SearchTab;
  continuation?: string;
}

export interface SearchProviders {
  /** YouTube Music. Null means the request failed; `partial` reports songs as they become playable. */
  primary(request: PrimaryRequest, signal: AbortSignal, partial: (page: ProviderPage) => void): Promise<ProviderPage | null>;
  /** JioSaavn, for songs only. Null means the request failed. */
  fallback?(query: string, signal: AbortSignal): Promise<ProviderPage | null>;
}

export type SearchStatus = 'loading' | 'partial' | 'done' | 'failed';
export type AnswerSource = 'primary' | 'fallback' | 'cache';
export type CacheState = 'fresh' | 'stale' | 'miss';

export interface SearchSnapshot {
  query: string;
  tab: SearchTab;
  /** Grows with every search; a snapshot from an older generation is never delivered after a newer search. */
  generation: number;
  status: SearchStatus;
  items: SearchItem[];
  source?: AnswerSource;
  cache: CacheState;
  continuation?: string;
  loadingMore: boolean;
  /** The last next-page request failed; the same token can be tried again. */
  moreFailed: boolean;
}

export type SearchMetric =
  | { type: 'cache'; tab: SearchTab; state: CacheState }
  | { type: 'first-results'; tab: SearchTab; source: 'primary' | 'fallback'; ms: number }
  | { type: 'provider'; tab: SearchTab; provider: 'primary' | 'fallback'; outcome: SideOutcome; ms: number | null }
  | { type: 'done'; tab: SearchTab; status: SearchStatus; count: number; ms: number }
  /** A next page was added (and the answer saved again). */
  | { type: 'more'; tab: SearchTab; count: number; ms: number };

export interface CachedAnswer { items: SearchItem[]; continuation?: string }

export interface EngineOptions {
  providers: SearchProviders;
  timings?: SearchTimings;
  scheduler?: Scheduler;
  metrics?: (metric: SearchMetric) => void;
}

type RunState = Omit<SearchSnapshot, 'query' | 'tab' | 'generation'>;

interface Listener { owner: string; generation: number; query: string; onUpdate: (snapshot: SearchSnapshot) => void }

/** One answer being fetched (or shown) for a key, and everyone who wants it. */
interface Run {
  key: string;
  query: string;
  tab: SearchTab;
  state: RunState;
  listeners: Set<Listener>;
  controller: AbortController;
  settled: boolean;
  more: AbortController | null;
}

/**
 * Same words, same key: case, accents and spacing don't matter, but every word does (foldText drops "feat. …"
 * and the like, which would let "song feat. X" reuse the answer for "song").
 */
const queryKey = (query: string): string =>
  query.normalize('NFD').replace(/[\u0300-\u036f]/g, '').normalize('NFC').toLowerCase().replace(/\s+/g, ' ').trim();
const cacheKey = (tab: SearchTab, query: string) => `${tab}|${queryKey(query)}`;
const usable = (page: ProviderPage | null): page is ProviderPage => !!page && page.items.length > 0;

export class HybridSearchEngine {
  private readonly providers: SearchProviders;
  private readonly timings: SearchTimings;
  private readonly scheduler: Scheduler;
  private readonly metric: (metric: SearchMetric) => void;
  private readonly cache: SwrCache<CachedAnswer>;
  private readonly primaryHealth: ProviderHealth;
  private readonly runs = new Map<string, Run>();
  /** What each place (owner) on each tab is showing now. */
  private readonly slots = new Map<string, { run: Run; listener: Listener }>();
  private generation = 0;

  constructor(options: EngineOptions) {
    this.providers = options.providers;
    this.timings = options.timings ?? SEARCH_TIMINGS;
    this.scheduler = options.scheduler ?? realScheduler;
    this.metric = options.metrics ?? (() => undefined);
    this.cache = new SwrCache({ maxEntries: this.timings.lruSize, staleAfterMs: this.timings.staleAfterMs, maxAgeMs: this.timings.maxAgeMs });
    this.primaryHealth = new ProviderHealth(this.timings.breaker);
  }

  /**
   * Shows the answer for `query` on `tab` to `onUpdate`, replacing whatever `owner` was showing there. Returns a
   * function that stops the updates (and the request, once nobody else wants it).
   */
  search(query: string, tab: SearchTab, onUpdate: (snapshot: SearchSnapshot) => void, owner = 'default'): () => void {
    const slotKey = `${owner}|${tab}`;
    const previous = this.slots.get(slotKey);
    if (previous) this.leave(previous.run, previous.listener);
    const listener: Listener = { owner, generation: ++this.generation, query, onUpdate };
    const key = cacheKey(tab, query);
    let run = this.runs.get(key);
    if (run) {
      run.listeners.add(listener);
      this.slots.set(slotKey, { run, listener });
      this.deliver(run, listener);
    } else {
      run = this.start(key, query, tab, listener);
      this.slots.set(slotKey, { run, listener });
    }
    const joined = run;
    return () => {
      if (this.slots.get(slotKey)?.listener === listener) this.slots.delete(slotKey);
      this.leave(joined, listener);
    };
  }

  /** Asks for the next page of what `owner` shows on `tab`. False when there is nothing more to load right now. */
  loadMore(tab: SearchTab, owner = 'default'): boolean {
    const slot = this.slots.get(`${owner}|${tab}`);
    if (!slot) return false;
    const run = slot.run;
    const { continuation } = run.state;
    if (!continuation || run.state.loadingMore || !run.settled || run.listeners.size === 0) return false;
    if (!this.primaryHealth.canRequest(this.scheduler.now())) return false;
    const probe = this.primaryHealth.beginRequest(this.scheduler.now());
    const controller = new AbortController();
    run.more = controller;
    this.update(run, { loadingMore: true, moreFailed: false });
    const began = this.scheduler.now();
    let timedOut = false;
    const stopTimer = this.scheduler.setTimer(() => { timedOut = true; controller.abort(); }, this.timings.primaryTimeoutMs);
    this.providers.primary({ query: run.query, tab, continuation }, controller.signal, () => undefined)
      .catch(() => null)
      .then(page => {
        stopTimer();
        const now = this.scheduler.now();
        if (controller.signal.aborted && !timedOut) {
          // Cancelled (the place left, or its run was replaced): free the probe slot before anything else.
          this.primaryHealth.recordCancelled(probe);
          if (run.more === controller) run.more = null;
          return;
        }
        if (run.more !== controller) {
          this.primaryHealth.recordCancelled(probe);
          return;
        }
        run.more = null;
        if (!page || timedOut) {
          this.primaryHealth.recordFailure(now, probe);
          this.update(run, { loadingMore: false, moreFailed: true });
          return;
        }
        this.primaryHealth.recordSuccess(now - began, now);
        const items = dedupe([...run.state.items, ...rankItems(run.query, page.items)]);
        this.update(run, { items, continuation: page.continuation, loadingMore: false, moreFailed: false });
        this.cache.write(run.key, { items, continuation: page.continuation }, now);
        this.metric({ type: 'more', tab, count: items.length, ms: now - began });
      });
    return true;
  }

  /** Whether an answer for this query is kept, and how old it is. */
  cacheState(query: string, tab: SearchTab): CacheState {
    return this.cache.read(cacheKey(tab, query), this.scheduler.now()).state;
  }

  health(): { primary: HealthSnapshot } {
    return { primary: this.primaryHealth.snapshot(this.scheduler.now()) };
  }

  /** The most recent answers, to save on the phone. */
  exportRecent(): CachedEntry<CachedAnswer>[] {
    return this.cache.export(this.timings.recentSize);
  }

  /** Restores saved answers; rows past their age or malformed are skipped. */
  importRecent(rows: readonly CachedEntry<CachedAnswer>[]): void {
    const valid = rows.filter(row => !!row && !!row.value && Array.isArray(row.value.items));
    this.cache.import(valid, this.scheduler.now());
  }

  private start(key: string, query: string, tab: SearchTab, listener: Listener): Run {
    const now = this.scheduler.now();
    const cached = this.cache.read(key, now);
    this.metric({ type: 'cache', tab, state: cached.state });
    const run: Run = {
      key,
      query,
      tab,
      state: {
        status: cached.state === 'fresh' ? 'done' : cached.state === 'stale' ? 'partial' : 'loading',
        items: cached.state === 'miss' ? [] : cached.value.items,
        source: cached.state === 'miss' ? undefined : 'cache',
        cache: cached.state,
        continuation: cached.state === 'miss' ? undefined : cached.value.continuation,
        loadingMore: false,
        moreFailed: false,
      },
      listeners: new Set([listener]),
      controller: new AbortController(),
      settled: cached.state === 'fresh',
      more: null,
    };
    this.deliver(run, listener);
    // Kept while anyone shows it (a fresh cache hit too), so other places share its state and its next pages.
    this.runs.set(key, run);
    if (cached.state === 'fresh') return run;
    this.fetch(run, now);
    return run;
  }

  private fetch(run: Run, began: number): void {
    const { tab, query } = run;
    const canPrimary = this.primaryHealth.canRequest(began);
    const fallback = tab === 'songs' ? this.providers.fallback : undefined;
    if (!canPrimary && !fallback) {
      this.finish(run, 'failed', began, null);
      return;
    }
    const probe = canPrimary && this.primaryHealth.beginRequest(began);
    let firstShown = false;
    let primaryDone = false;
    const show = (source: 'primary' | 'fallback', page: ProviderPage) => {
      if (!firstShown) {
        firstShown = true;
        this.metric({ type: 'first-results', tab, source, ms: this.scheduler.now() - began });
      }
      const done = source === 'primary' && primaryDone;
      this.update(run, {
        status: done ? 'done' : 'partial',
        items: rankItems(query, dedupe(page.items)),
        source,
        continuation: source === 'primary' ? page.continuation : undefined,
      });
    };
    let primaryAnswer: ProviderPage | null = null;
    let primaryPage: ProviderPage | null = null;
    let primaryShown = false;
    let fallbackAnswer: ProviderPage | null = null;
    hedge<ProviderPage>({
      primary: canPrimary
        ? (signal, partial) => this.providers.primary({ query, tab }, signal, partial).then(page => {
          if (!page) throw new Error('primary failed');
          primaryDone = true;
          primaryPage = page;
          if (usable(page)) primaryAnswer = page;
          return page;
        })
        : undefined,
      fallback: fallback
        ? signal => fallback.call(this.providers, query, signal).then(page => {
          if (!page) throw new Error('fallback failed');
          return page;
        })
        : undefined,
      usable,
      delayMs: this.timings.hedgeDelayMs,
      fallbackStart: this.timings.catalogStart,
      primaryTimeoutMs: this.timings.primaryTimeoutMs,
      fallbackTimeoutMs: this.timings.fallbackTimeoutMs,
      scheduler: this.scheduler,
      signal: run.controller.signal,
      onValue: (source, page) => {
        if (source === 'fallback') fallbackAnswer = page;
        else primaryShown = true;
        show(source, page);
      },
    }).then(result => {
      this.recordHealth(canPrimary, probe, result);
      for (const side of ['primary', 'fallback'] as const) {
        if (result[side].outcome !== 'skipped') this.metric({ type: 'provider', tab, provider: side, outcome: result[side].outcome, ms: result[side].ms });
      }
      if (run.controller.signal.aborted) return;
      const now = this.scheduler.now();
      if (primaryAnswer) {
        this.cache.write(run.key, { items: run.state.items, continuation: run.state.continuation }, now);
        this.finish(run, 'done', began, null);
      } else if (primaryShown || fallbackAnswer) {
        // YouTube Music showed some songs and then ran out of time, or only JioSaavn answered: what is shown is
        // the answer, kept as already stale so the next search shows it at once and asks YouTube Music again.
        this.cache.write(run.key, { items: run.state.items }, now - this.timings.staleAfterMs);
        this.finish(run, 'done', began, null);
      } else if (result.primary.outcome === 'empty' || result.fallback.outcome === 'empty') {
        // An empty first page can still point at later ones; keep its continuation so Load more can reach them.
        const fromPrimary = result.primary.outcome === 'empty';
        const continuation = fromPrimary ? (primaryPage as ProviderPage | null)?.continuation : undefined;
        this.cache.write(run.key, { items: [], continuation }, now - this.timings.staleAfterMs);
        this.finish(run, 'done', began, { items: [], source: fromPrimary ? 'primary' : 'fallback', continuation });
      } else {
        this.finish(run, 'failed', began, null);
      }
    });
  }

  private recordHealth(asked: boolean, probe: boolean, result: HedgeResult): void {
    if (!asked) return;
    const now = this.scheduler.now();
    const { outcome, ms } = result.primary;
    if (outcome === 'ok' || outcome === 'empty') this.primaryHealth.recordSuccess(ms ?? 0, now);
    else if (outcome === 'error' || outcome === 'timeout') this.primaryHealth.recordFailure(now, probe);
    else this.primaryHealth.recordCancelled(probe);
  }

  private finish(run: Run, status: SearchStatus, began: number, patch: Partial<RunState> | null): void {
    run.settled = true;
    // A failed run is forgotten so the next search asks again; an answered one stays shared until nobody shows it.
    if (status === 'failed' && this.runs.get(run.key) === run) this.runs.delete(run.key);
    this.update(run, { ...patch, status });
    this.metric({ type: 'done', tab: run.tab, status, count: run.state.items.length, ms: this.scheduler.now() - began });
  }

  private update(run: Run, patch: Partial<RunState>): void {
    run.state = { ...run.state, ...patch };
    for (const listener of run.listeners) this.deliver(run, listener);
  }

  private deliver(run: Run, listener: Listener): void {
    const { continuation, source, ...rest } = run.state;
    listener.onUpdate({
      query: listener.query,
      tab: run.tab,
      generation: listener.generation,
      ...rest,
      ...(source ? { source } : {}),
      ...(continuation ? { continuation } : {}),
    });
  }

  private leave(run: Run, listener: Listener): void {
    if (!run.listeners.delete(listener)) return;
    if (run.listeners.size > 0) return;
    run.more?.abort();
    run.more = null;
    if (!run.settled) run.controller.abort();
    if (this.runs.get(run.key) === run) this.runs.delete(run.key);
  }
}
