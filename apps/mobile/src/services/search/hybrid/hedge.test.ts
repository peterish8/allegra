import { hedge, type HedgeOptions } from './hedge';
import { deferred, flush, testClock } from './testClock';

type Emit = { source: string; value: string[]; at: number };

function setup(over: Partial<HedgeOptions<string[]>> = {}) {
  const clock = testClock();
  const p = deferred<string[]>();
  const f = deferred<string[]>();
  const emits: Emit[] = [];
  const signals: { primary?: AbortSignal; fallback?: AbortSignal } = {};
  const started: string[] = [];
  const options: HedgeOptions<string[]> = {
    primary: signal => { signals.primary = signal; started.push(`primary@${clock.now()}`); return p.promise; },
    fallback: signal => { signals.fallback = signal; started.push(`fallback@${clock.now()}`); return f.promise; },
    usable: v => v.length > 0,
    delayMs: 600,
    fallbackStart: 'hedged',
    primaryTimeoutMs: 5_000,
    fallbackTimeoutMs: 5_000,
    scheduler: clock,
    onValue: (source, value) => emits.push({ source, value, at: clock.now() }),
    ...over,
  };
  const done = hedge(options);
  return { clock, p, f, emits, signals, started, done };
}

describe('hedge: YouTube Music first, JioSaavn after a delay', () => {
  it('a fast primary answers alone and the fallback never starts', async () => {
    const t = setup();
    await t.clock.advance(300);
    t.p.resolve(['yt']);
    await t.clock.advance(1_000);
    const result = await t.done;
    expect(t.emits).toEqual([{ source: 'primary', value: ['yt'], at: 300 }]);
    expect(t.started).toEqual(['primary@0']);
    expect(result.primary.outcome).toBe('ok');
    expect(result.fallback.outcome).toBe('skipped');
  });

  it('a slow primary lets the fallback start at the delay and show first; the primary still lands after', async () => {
    const t = setup();
    await t.clock.advance(600);
    expect(t.started).toEqual(['primary@0', 'fallback@600']);
    await t.clock.advance(200);
    t.f.resolve(['saavn']);
    await t.clock.advance(400);
    t.p.resolve(['yt']);
    await flush();
    const result = await t.done;
    expect(t.emits.map(e => `${e.source}@${e.at}`)).toEqual(['fallback@800', 'primary@1200']);
    expect(result.fallback.outcome).toBe('ok');
    expect(result.primary.outcome).toBe('ok');
  });

  it('a zero delay starts the fallback at once', async () => {
    const t = setup({ delayMs: 0 });
    await flush();
    expect(t.started).toEqual(['primary@0', 'fallback@0']);
    t.f.resolve(['saavn']);
    await flush();
    expect(t.emits.map(e => e.source)).toEqual(['fallback']);
    t.p.resolve(['yt']);
    await t.done;
  });

  it('a primary that fails early starts the fallback at once instead of waiting', async () => {
    const t = setup();
    await t.clock.advance(100);
    t.p.reject(new Error('offline'));
    await flush();
    expect(t.started).toEqual(['primary@0', 'fallback@100']);
    t.f.resolve(['saavn']);
    const result = await t.done;
    expect(t.emits.map(e => `${e.source}@${e.at}`)).toEqual(['fallback@100']);
    expect(result.primary.outcome).toBe('error');
  });

  it('an empty primary answer also hands over to the fallback', async () => {
    const t = setup();
    await t.clock.advance(50);
    t.p.resolve([]);
    await flush();
    t.f.resolve(['saavn']);
    const result = await t.done;
    expect(result.primary.outcome).toBe('empty');
    expect(t.emits.map(e => e.source)).toEqual(['fallback']);
  });

  it('in parallel mode both start together, but the fallback is held until the delay', async () => {
    const t = setup({ fallbackStart: 'parallel' });
    expect(t.started).toEqual(['primary@0', 'fallback@0']);
    await t.clock.advance(100);
    t.f.resolve(['saavn']);
    await t.clock.advance(100);
    expect(t.emits).toEqual([]);
    await t.clock.advance(400);
    expect(t.emits.map(e => `${e.source}@${e.at}`)).toEqual(['fallback@600']);
    t.p.resolve(['yt']);
    await t.done;
  });

  it('in parallel mode a primary inside the delay wins and the held fallback is never shown', async () => {
    const t = setup({ fallbackStart: 'parallel' });
    await t.clock.advance(100);
    t.f.resolve(['saavn']);
    await t.clock.advance(100);
    t.p.resolve(['yt']);
    await t.clock.advance(1_000);
    await t.done;
    expect(t.emits.map(e => e.source)).toEqual(['primary']);
  });

  it('once the primary answers, a fallback still loading is cancelled', async () => {
    const t = setup();
    await t.clock.advance(700);
    t.p.resolve(['yt']);
    await flush();
    expect(t.signals.fallback?.aborted).toBe(true);
    t.f.reject(new Error('aborted'));
    const result = await t.done;
    expect(result.fallback.outcome).toBe('cancelled');
  });

  it('a skipped primary (breaker open) starts the fallback straight away and shows it at once', async () => {
    const t = setup({ primary: undefined });
    expect(t.started).toEqual(['fallback@0']);
    t.f.resolve(['saavn']);
    const result = await t.done;
    expect(t.emits.map(e => `${e.source}@${e.at}`)).toEqual(['fallback@0']);
    expect(result.primary.outcome).toBe('skipped');
  });

  it('times a side out and aborts it', async () => {
    const t = setup({ primaryTimeoutMs: 1_000 });
    await t.clock.advance(1_000);
    expect(t.signals.primary?.aborted).toBe(true);
    t.f.resolve(['saavn']);
    await flush();
    const result = await t.done;
    expect(result.primary.outcome).toBe('timeout');
    expect(t.emits.map(e => e.source)).toEqual(['fallback']);
  });

  it('the caller cancelling aborts both and shows nothing more', async () => {
    const controller = new AbortController();
    const t = setup({ signal: controller.signal, fallbackStart: 'parallel' });
    controller.abort();
    await flush();
    expect(t.signals.primary?.aborted).toBe(true);
    expect(t.signals.fallback?.aborted).toBe(true);
    t.p.resolve(['yt']);
    t.f.resolve(['saavn']);
    const result = await t.done;
    expect(t.emits).toEqual([]);
    expect(result.primary.outcome).toBe('cancelled');
    expect(result.fallback.outcome).toBe('cancelled');
    expect(t.clock.pending()).toBe(0);
  });

  it('a primary that streams partial answers shows each, and the first one counts as answering', async () => {
    const clock = testClock();
    const emits: string[] = [];
    const f = deferred<string[]>();
    let started = false;
    const done = hedge<string[]>({
      primary: async (_signal, partial) => {
        partial(['a']);
        await new Promise<void>(r => clock.setTimer(r, 900));
        partial(['a', 'b']);
        return ['a', 'b', 'c'];
      },
      fallback: () => { started = true; return f.promise; },
      usable: v => v.length > 0,
      delayMs: 600,
      fallbackStart: 'hedged',
      primaryTimeoutMs: 5_000,
      fallbackTimeoutMs: 5_000,
      scheduler: clock,
      onValue: (source, value) => emits.push(`${source}:${value.join('')}`),
    });
    await clock.advance(1_000);
    await done;
    expect(started).toBe(false);
    expect(emits).toEqual(['primary:a', 'primary:ab', 'primary:abc']);
  });
});
