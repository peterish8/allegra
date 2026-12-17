/**
 * A per-listener budget for the tools that spend shared quota (translation, recommendations).
 *
 * The HTTP limiter in app.ts counts requests; it cannot see which tool a JSON-RPC body calls, and
 * every assistant user arrives from the same few provider addresses. This counts tool calls per
 * listener instead. Like the HTTP limiter it lives in memory on one function instance: a first
 * line, not a global quota, and it costs no database call. The map is bounded so a burst of
 * distinct listeners cannot grow an instance's memory without limit.
 */
export class ToolThrottle {
  private readonly windows = new Map<string, { start: number; count: number }>();

  public constructor(
    private readonly limit: number,
    private readonly windowMs: number,
    private readonly now: () => number = Date.now,
    private readonly maxKeys = 5_000
  ) {}

  /** True when this call fits in the listener's budget (and counts it). */
  public take(key: string): boolean {
    const at = this.now();
    const current = this.windows.get(key);
    if (!current || at - current.start >= this.windowMs) {
      if (current) this.windows.delete(key); // re-insert so the map stays oldest-first
      else if (this.windows.size >= this.maxKeys) this.prune(at);
      this.windows.set(key, { start: at, count: 1 });
      return true;
    }
    if (current.count >= this.limit) return false;
    current.count += 1;
    return true;
  }

  private prune(at: number): void {
    for (const [key, window] of this.windows) if (at - window.start >= this.windowMs) this.windows.delete(key);
    // Still full of live windows: drop the oldest entry (Map keeps insertion order).
    if (this.windows.size >= this.maxKeys) {
      const oldest = this.windows.keys().next();
      if (!oldest.done) this.windows.delete(oldest.value);
    }
  }
}
