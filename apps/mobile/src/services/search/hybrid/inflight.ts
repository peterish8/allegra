/**
 * One request per key at a time: callers asking the same thing while it is loading share the answer. The
 * request is aborted only when every caller has given up, so one screen leaving does not cancel another's
 * answer. A settled request is forgotten; caching answers is SwrCache's job, not this one's.
 */

const abortError = (): Error => Object.assign(new Error('Aborted'), { name: 'AbortError' });

interface Entry<T> { promise: Promise<T>; controller: AbortController; waiting: number }

export class InFlight<T> {
  private readonly entries = new Map<string, Entry<T>>();

  get size(): number {
    return this.entries.size;
  }

  run(key: string, start: (signal: AbortSignal) => Promise<T>, signal?: AbortSignal): Promise<T> {
    if (signal?.aborted) return Promise.reject(abortError());
    let entry = this.entries.get(key);
    if (!entry) {
      const controller = new AbortController();
      const created: Entry<T> = { promise: Promise.resolve().then(() => start(controller.signal)), controller, waiting: 0 };
      const forget = () => { if (this.entries.get(key) === created) this.entries.delete(key); };
      created.promise.then(forget, forget);
      this.entries.set(key, created);
      entry = created;
    }
    const shared = entry;
    shared.waiting += 1;
    if (!signal) return shared.promise;
    return new Promise<T>((resolve, reject) => {
      let left = false;
      const leave = () => {
        if (left) return;
        left = true;
        shared.waiting -= 1;
        if (shared.waiting <= 0) {
          shared.controller.abort();
          if (this.entries.get(key) === shared) this.entries.delete(key);
        }
        reject(abortError());
      };
      signal.addEventListener('abort', leave, { once: true });
      shared.promise.then(
        value => { if (left) return; left = true; signal.removeEventListener('abort', leave); resolve(value); },
        error => { if (left) return; left = true; signal.removeEventListener('abort', leave); reject(error); },
      );
    });
  }
}
