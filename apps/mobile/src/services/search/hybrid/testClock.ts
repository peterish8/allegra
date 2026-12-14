/**
 * A hand-driven clock for search tests: timers run only when a test advances time, so hedges, timeouts and
 * debounces are tested at exact milliseconds with no real waiting.
 */
import type { Scheduler } from './hedge';

export interface TestClock extends Scheduler {
  advance(ms: number): Promise<void>;
  pending(): number;
}

/** Lets every queued promise callback run. */
export const flush = async (): Promise<void> => {
  for (let i = 0; i < 10; i++) await new Promise<void>(resolve => setImmediate(resolve));
};

export function testClock(start = 0): TestClock {
  let now = start;
  let seq = 0;
  const timers: { id: number; at: number; fn: () => void }[] = [];
  return {
    now: () => now,
    setTimer(fn, ms) {
      const id = ++seq;
      timers.push({ id, at: now + Math.max(0, ms), fn });
      return () => {
        const i = timers.findIndex(t => t.id === id);
        if (i >= 0) timers.splice(i, 1);
      };
    },
    async advance(ms) {
      const end = now + ms;
      await flush();
      for (;;) {
        timers.sort((a, b) => a.at - b.at || a.id - b.id);
        const next = timers[0];
        if (!next || next.at > end) break;
        timers.shift();
        now = next.at;
        next.fn();
        await flush();
      }
      now = end;
      await flush();
    },
    pending: () => timers.length,
  };
}

/** A promise the test settles by hand. */
export function deferred<T>() {
  let resolve!: (value: T) => void;
  let reject!: (error: unknown) => void;
  const promise = new Promise<T>((res, rej) => { resolve = res; reject = rej; });
  return { promise, resolve, reject };
}
