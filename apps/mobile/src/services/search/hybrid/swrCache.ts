/**
 * A small LRU of answers with stale-while-revalidate ages: fresh answers are shown as they are, stale ones are
 * shown while a new answer loads, and anything past maxAge is forgotten. Times are passed in, so tests and the
 * engine share one clock.
 */

export type CacheRead<V> =
  | { state: 'fresh'; value: V; ageMs: number }
  | { state: 'stale'; value: V; ageMs: number }
  | { state: 'miss' };

export interface CachedEntry<V> { key: string; value: V; at: number }

export interface SwrCacheOptions { maxEntries: number; staleAfterMs: number; maxAgeMs: number }

export class SwrCache<V> {
  private readonly entries = new Map<string, { value: V; at: number }>();
  private readonly options: SwrCacheOptions;

  constructor(options: SwrCacheOptions) {
    this.options = options;
  }

  get size(): number {
    return this.entries.size;
  }

  read(key: string, now: number): CacheRead<V> {
    const hit = this.entries.get(key);
    if (!hit) return { state: 'miss' };
    const ageMs = now - hit.at;
    // Dated in the future (the clock was moved back): its age can't be known, so it is not trusted as fresh.
    if (ageMs < 0 || ageMs >= this.options.maxAgeMs) {
      this.entries.delete(key);
      return { state: 'miss' };
    }
    // Touch: most recently used goes to the end.
    this.entries.delete(key);
    this.entries.set(key, hit);
    return { state: ageMs < this.options.staleAfterMs ? 'fresh' : 'stale', value: hit.value, ageMs };
  }

  write(key: string, value: V, now: number): void {
    this.entries.delete(key);
    this.entries.set(key, { value, at: now });
    while (this.entries.size > Math.max(1, this.options.maxEntries)) {
      const oldest = this.entries.keys().next().value;
      if (oldest === undefined) break;
      this.entries.delete(oldest);
    }
  }

  delete(key: string): void {
    this.entries.delete(key);
  }

  clear(): void {
    this.entries.clear();
  }

  /** The `limit` most recently written entries, newest first, for saving on the phone. */
  export(limit: number): CachedEntry<V>[] {
    return [...this.entries.entries()]
      .map(([key, e]) => ({ key, value: e.value, at: e.at }))
      .sort((a, b) => b.at - a.at)
      .slice(0, Math.max(0, limit));
  }

  /** Restores saved entries (oldest first, so the newest end up most recent); expired, future-dated or malformed rows are skipped. */
  import(rows: readonly CachedEntry<V>[], now: number): void {
    const valid = rows.filter((row): row is CachedEntry<V> =>
      !!row && typeof row.key === 'string' && row.key.length > 0 && Number.isFinite(row.at) && row.at <= now && now - row.at < this.options.maxAgeMs);
    for (const row of [...valid].sort((a, b) => a.at - b.at)) this.write(row.key, row.value, row.at);
  }
}
