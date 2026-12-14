/**
 * A hedged request with a preferred side. The primary (YouTube Music) starts at once. The fallback (JioSaavn)
 * starts after `delayMs`, or as soon as the primary fails or answers with nothing, or at once in 'parallel'
 * mode. The fallback's answer is shown only when the primary has not answered by `delayMs` (or has failed):
 * YouTube Music decides what a query means whenever it can answer in time.
 *
 * Unlike a plain "first wins" hedge, a fallback answer does not cancel the primary: the primary's later answer
 * is shown too and the caller merges it in. A primary answer does cancel a fallback that has not been shown.
 *
 * The primary may report partial answers while it works (songs as they are matched to the catalog); the first
 * usable one counts as the primary having answered. Timers come from an injected scheduler, so every rule here
 * is tested at exact milliseconds.
 */

export interface Scheduler {
  now(): number;
  /** Runs `fn` after `ms`; the returned function cancels it. */
  setTimer(fn: () => void, ms: number): () => void;
}

export const realScheduler: Scheduler = {
  now: () => Date.now(),
  setTimer: (fn, ms) => {
    const id = setTimeout(fn, ms);
    return () => clearTimeout(id);
  },
};

export type SideOutcome = 'ok' | 'empty' | 'error' | 'timeout' | 'cancelled' | 'skipped';
export type HedgeSource = 'primary' | 'fallback';

export interface SideResult { outcome: SideOutcome; ms: number | null }

export interface HedgeOptions<T> {
  /** Absent when the primary is not to be asked (its breaker is open). */
  primary?: (signal: AbortSignal, partial: (value: T) => void) => Promise<T>;
  /** Absent when there is no fallback for this kind of search. */
  fallback?: (signal: AbortSignal) => Promise<T>;
  usable: (value: T) => boolean;
  delayMs: number;
  fallbackStart: 'hedged' | 'parallel';
  primaryTimeoutMs: number;
  fallbackTimeoutMs: number;
  scheduler: Scheduler;
  signal?: AbortSignal;
  onValue: (source: HedgeSource, value: T) => void;
}

export interface HedgeResult { primary: SideResult; fallback: SideResult }

export function hedge<T>(options: HedgeOptions<T>): Promise<HedgeResult> {
  const { scheduler, usable } = options;
  const cancellers: (() => void)[] = [];
  const result: HedgeResult = { primary: { outcome: 'skipped', ms: null }, fallback: { outcome: 'skipped', ms: null } };
  let primaryAnswered = false;
  let primarySettled = !options.primary;
  let delayPassed = options.delayMs <= 0;
  let finished = false;
  let held: T | null = null;
  let fallbackShown = false;
  let fallbackController: AbortController | null = null;
  let fallbackRunning: Promise<void> | null = null;
  let primaryRunning: Promise<void> | null = null;
  let cancelled = options.signal?.aborted ?? false;

  const controllers: AbortController[] = [];
  const cancelAll = () => {
    cancelled = true;
    for (const c of controllers) c.abort();
    for (const cancel of cancellers.splice(0)) cancel();
  };
  if (options.signal) options.signal.addEventListener('abort', cancelAll, { once: true });

  const emit = (source: HedgeSource, value: T) => {
    if (!cancelled && !finished) options.onValue(source, value);
  };

  const showHeldFallback = () => {
    if (held === null || fallbackShown || primaryAnswered || cancelled) return;
    if (!delayPassed && !primarySettled) return;
    fallbackShown = true;
    emit('fallback', held);
    held = null;
  };

  const run = <V>(
    side: HedgeSource,
    timeoutMs: number,
    work: (signal: AbortSignal) => Promise<V>,
    controller: AbortController,
  ): Promise<{ outcome: SideOutcome; value?: V }> => {
    controllers.push(controller);
    let timedOut = false;
    const stopTimer = scheduler.setTimer(() => { timedOut = true; controller.abort(); }, timeoutMs);
    cancellers.push(stopTimer);
    const began = scheduler.now();
    // A side settles when it is aborted even if its work ignores the signal, so nothing waits on a dead request.
    const aborted = new Promise<never>((_, reject) => {
      if (controller.signal.aborted) reject(new Error('aborted'));
      else controller.signal.addEventListener('abort', () => reject(new Error('aborted')), { once: true });
    });
    return Promise.race([work(controller.signal), aborted]).then(
      value => {
        stopTimer();
        if (cancelled || controller.signal.aborted) return { outcome: timedOut ? 'timeout' as const : 'cancelled' as const };
        result[side].ms = scheduler.now() - began;
        return { outcome: 'ok' as const, value };
      },
      () => {
        stopTimer();
        if (timedOut) return { outcome: 'timeout' as const };
        if (cancelled || controller.signal.aborted) return { outcome: 'cancelled' as const };
        result[side].ms = scheduler.now() - began;
        return { outcome: 'error' as const };
      },
    );
  };

  const startFallback = () => {
    if (!options.fallback || fallbackRunning || cancelled || primaryAnswered) return;
    fallbackController = new AbortController();
    const fallback = options.fallback;
    result.fallback.outcome = 'cancelled';
    fallbackRunning = run('fallback', options.fallbackTimeoutMs, signal => fallback(signal), fallbackController).then(({ outcome, value }) => {
      if (outcome === 'ok') {
        if (value !== undefined && usable(value)) {
          result.fallback.outcome = 'ok';
          held = value;
          showHeldFallback();
        } else {
          result.fallback.outcome = 'empty';
        }
      } else {
        result.fallback.outcome = outcome;
      }
    });
  };

  if (cancelled) {
    return Promise.resolve({ primary: { outcome: options.primary ? 'cancelled' : 'skipped', ms: null }, fallback: { outcome: 'skipped', ms: null } });
  }

  if (options.primary) {
    const primary = options.primary;
    result.primary.outcome = 'cancelled';
    primaryRunning = run('primary', options.primaryTimeoutMs, signal => primary(signal, partial => {
      if (cancelled || !usable(partial)) return;
      if (!primaryAnswered) {
        primaryAnswered = true;
        if (!fallbackShown) fallbackController?.abort();
      }
      emit('primary', partial);
    }), new AbortController()).then(({ outcome, value }) => {
      primarySettled = true;
      if (outcome === 'ok') {
        if (value !== undefined && usable(value)) {
          result.primary.outcome = 'ok';
          if (!primaryAnswered) {
            primaryAnswered = true;
            if (!fallbackShown) fallbackController?.abort();
          }
          emit('primary', value);
        } else {
          result.primary.outcome = primaryAnswered ? 'ok' : 'empty';
        }
      } else {
        result.primary.outcome = primaryAnswered && outcome !== 'cancelled' ? 'ok' : outcome;
      }
      if (!primaryAnswered) {
        startFallback();
        showHeldFallback();
      }
    });
  }

  if (!options.primary || options.fallbackStart === 'parallel') startFallback();
  if (delayPassed) {
    // A zero delay starts the fallback straight away (its answer still waits until the primary has had its turn).
    startFallback();
  } else {
    cancellers.push(scheduler.setTimer(() => {
      delayPassed = true;
      startFallback();
      showHeldFallback();
    }, options.delayMs));
  }

  const settle = async (): Promise<HedgeResult> => {
    // The fallback may start after the primary settles, so wait for whichever is running until both are done.
    for (;;) {
      const running = [primaryRunning, fallbackRunning].filter((p): p is Promise<void> => p !== null);
      await Promise.all(running);
      const stillRunning = [primaryRunning, fallbackRunning].filter((p): p is Promise<void> => p !== null);
      if (stillRunning.length === running.length) break;
    }
    finished = true;
    for (const cancel of cancellers.splice(0)) cancel();
    options.signal?.removeEventListener('abort', cancelAll);
    if (result.fallback.outcome !== 'skipped' && !fallbackShown && result.fallback.outcome === 'ok' && primaryAnswered) {
      // Answered, but the primary had already answered: it was never needed.
      result.fallback.outcome = 'cancelled';
    }
    return result;
  };
  return settle();
}
