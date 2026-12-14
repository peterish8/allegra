/**
 * Keeps the most recent search answers on the phone between launches, so a search opened again after a restart
 * shows its last answer at once (as stale, while a fresh one loads). Writes wait for a quiet moment so typing
 * never waits on storage, and a damaged or older value reads as nothing rather than as an error.
 */
import type { Scheduler } from './hedge';
import type { CachedAnswer } from './engine';
import type { CachedEntry } from './swrCache';

export interface KeyValueStore {
  getItem(key: string): Promise<string | null>;
  setItem(key: string, value: string): Promise<void>;
}

export interface RecentStoreOptions {
  key: string;
  /** Quiet time before a write. */
  delayMs: number;
  scheduler: Scheduler;
  /** Changes each answer read back, e.g. to route old audio links through a fresh one. */
  revive?: (answer: CachedAnswer) => CachedAnswer;
}

const VERSION = 1;

const isRow = (row: unknown): row is CachedEntry<CachedAnswer> => {
  if (!row || typeof row !== 'object') return false;
  const r = row as Partial<CachedEntry<CachedAnswer>>;
  return typeof r.key === 'string' && r.key.length > 0 && typeof r.at === 'number' && Number.isFinite(r.at)
    && !!r.value && Array.isArray(r.value.items);
};

export function createRecentStore(storage: KeyValueStore, options: RecentStoreOptions) {
  let cancel: (() => void) | null = null;
  let pending: CachedEntry<CachedAnswer>[] | null = null;

  const write = () => {
    cancel = null;
    const rows = pending;
    pending = null;
    if (!rows) return;
    storage.setItem(options.key, JSON.stringify({ version: VERSION, rows })).catch(() => undefined);
  };

  return {
    async load(): Promise<CachedEntry<CachedAnswer>[]> {
      let text: string | null;
      try {
        text = await storage.getItem(options.key);
      } catch {
        return [];
      }
      if (!text) return [];
      let saved: unknown;
      try {
        saved = JSON.parse(text);
      } catch {
        return [];
      }
      if (!saved || typeof saved !== 'object') return [];
      const { version, rows } = saved as { version?: unknown; rows?: unknown };
      if (version !== VERSION || !Array.isArray(rows)) return [];
      const revive = options.revive ?? (answer => answer);
      // One damaged answer is skipped; the rest are still restored.
      const revived: CachedEntry<CachedAnswer>[] = [];
      for (const row of rows.filter(isRow)) {
        try {
          revived.push({ ...row, value: revive(row.value) });
        } catch {
          // skip this row
        }
      }
      return revived;
    },

    save(rows: CachedEntry<CachedAnswer>[]): void {
      pending = rows;
      cancel?.();
      cancel = options.scheduler.setTimer(write, options.delayMs);
    },
  };
}
