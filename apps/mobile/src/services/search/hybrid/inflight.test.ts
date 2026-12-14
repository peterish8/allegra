import { InFlight } from './inflight';
import { deferred, flush } from './testClock';

describe('InFlight', () => {
  it('runs one request for callers asking the same thing at once', async () => {
    const shared = new InFlight<string>();
    const d = deferred<string>();
    let starts = 0;
    const start = () => { starts++; return d.promise; };
    const a = shared.run('k', start);
    const b = shared.run('k', start);
    d.resolve('answer');
    expect(await a).toBe('answer');
    expect(await b).toBe('answer');
    expect(starts).toBe(1);
  });

  it('asks again once the first answer has landed', async () => {
    const shared = new InFlight<number>();
    let starts = 0;
    await shared.run('k', async () => ++starts);
    await shared.run('k', async () => ++starts);
    expect(starts).toBe(2);
  });

  it('keeps the request alive while anyone still wants it, and aborts it when nobody does', async () => {
    const shared = new InFlight<string>();
    let seen: AbortSignal | undefined;
    const d = deferred<string>();
    const first = new AbortController();
    const second = new AbortController();
    const a = shared.run('k', signal => { seen = signal; return d.promise; }, first.signal);
    const b = shared.run('k', () => d.promise, second.signal);
    const aGaveUp = expect(a).rejects.toThrow();
    const bGaveUp = expect(b).rejects.toThrow();
    first.abort();
    await flush();
    expect(seen?.aborted).toBe(false);
    await aGaveUp;
    second.abort();
    await flush();
    expect(seen?.aborted).toBe(true);
    await bGaveUp;
    expect(shared.size).toBe(0);
  });

  it('a caller that has already given up does not start anything', async () => {
    const shared = new InFlight<string>();
    const gone = new AbortController();
    gone.abort();
    let started = false;
    await expect(shared.run('k', async () => { started = true; return 'x'; }, gone.signal)).rejects.toThrow();
    expect(started).toBe(false);
  });

  it('shares a failure too, then forgets it', async () => {
    const shared = new InFlight<string>();
    const d = deferred<string>();
    const a = shared.run('k', () => d.promise);
    const b = shared.run('k', () => d.promise);
    d.reject(new Error('down'));
    await expect(a).rejects.toThrow('down');
    await expect(b).rejects.toThrow('down');
    expect(shared.size).toBe(0);
  });
});
