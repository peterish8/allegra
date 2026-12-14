/**
 * Gets the first songs of a result list ready while the listener reads it: after `delayMs` with no new list,
 * the first `count` songs that can play are handed to `warm` (the app warms their lyrics and artwork). Each
 * song is warmed once per session; a failed warm is forgotten so a later list can try again.
 */
import type { Scheduler } from './hedge';
import type { SearchItem } from './normalize';

export interface PrewarmOptions {
  delayMs: number;
  count: number;
  scheduler: Scheduler;
  warm: (item: SearchItem) => Promise<void>;
  /** Songs remembered as warmed; the oldest are forgotten past this. */
  memory?: number;
}

export class Prewarmer {
  private readonly options: PrewarmOptions;
  private readonly warmed = new Set<string>();
  private cancelTimer: (() => void) | null = null;

  constructor(options: PrewarmOptions) {
    this.options = options;
  }

  schedule(items: readonly SearchItem[]): void {
    this.cancel();
    if (this.options.count <= 0) return;
    const picks = items
      .filter(item => item.kind === 'song' && item.song && !this.warmed.has(item.key))
      .slice(0, this.options.count);
    if (picks.length === 0) return;
    this.cancelTimer = this.options.scheduler.setTimer(() => {
      this.cancelTimer = null;
      for (const item of picks) this.warmOne(item);
    }, this.options.delayMs);
  }

  cancel(): void {
    this.cancelTimer?.();
    this.cancelTimer = null;
  }

  private warmOne(item: SearchItem): void {
    if (this.warmed.has(item.key)) return;
    this.warmed.add(item.key);
    const limit = this.options.memory ?? 200;
    while (this.warmed.size > limit) {
      const oldest = this.warmed.values().next().value;
      if (oldest === undefined) break;
      this.warmed.delete(oldest);
    }
    this.options.warm(item).catch(() => { this.warmed.delete(item.key); });
  }
}
