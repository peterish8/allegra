import { SEARCH_TIMINGS, searchDelayMs, withTimings } from './config';

describe('search timings', () => {
  it('starts from the spec values, which are starting points to tune on real phones', () => {
    expect(SEARCH_TIMINGS.autocompleteDebounceMs).toBe(120);
    expect(SEARCH_TIMINGS.fullDebounceMs).toBe(300);
    expect(SEARCH_TIMINGS.minChars).toBe(2);
    expect(SEARCH_TIMINGS.hedgeDelayMs).toBe(600);
    expect(SEARCH_TIMINGS.prewarmDelayMs).toBe(500);
    expect(SEARCH_TIMINGS.prewarmCount).toBe(2);
    expect(SEARCH_TIMINGS.lruSize).toBe(80);
  });

  it('is frozen, so a screen cannot change it for everyone by accident', () => {
    expect(Object.isFrozen(SEARCH_TIMINGS)).toBe(true);
    expect(Object.isFrozen(SEARCH_TIMINGS.breaker)).toBe(true);
  });

  it('overrides any value, the breaker one key at a time', () => {
    const tuned = withTimings({ hedgeDelayMs: 450, breaker: { failureThreshold: 5 } });
    expect(tuned.hedgeDelayMs).toBe(450);
    expect(tuned.breaker.failureThreshold).toBe(5);
    expect(tuned.breaker.openMs).toBe(SEARCH_TIMINGS.breaker.openMs);
    expect(tuned.fullDebounceMs).toBe(SEARCH_TIMINGS.fullDebounceMs);
  });

  it('keeps bad overrides inside sane bounds', () => {
    const tuned = withTimings({ hedgeDelayMs: -5, minChars: 0, lruSize: 0, prewarmCount: -1, fullDebounceMs: Number.NaN });
    expect(tuned.hedgeDelayMs).toBe(0);
    expect(tuned.minChars).toBe(1);
    expect(tuned.lruSize).toBe(1);
    expect(tuned.prewarmCount).toBe(0);
    expect(tuned.fullDebounceMs).toBe(SEARCH_TIMINGS.fullDebounceMs);
  });

  it('keeps the stale window inside the oldest answer it will still show', () => {
    const tuned = withTimings({ staleAfterMs: 10_000, maxAgeMs: 5_000 });
    expect(tuned.staleAfterMs).toBeLessThanOrEqual(tuned.maxAgeMs);
  });
});

describe('how long to wait before searching', () => {
  it('does not search below the minimum length', () => {
    expect(searchDelayMs('a', 'full')).toBeNull();
    expect(searchDelayMs('  a  ', 'autocomplete')).toBeNull();
  });

  it('waits less for suggestions than for full results', () => {
    expect(searchDelayMs('ar', 'autocomplete')).toBe(120);
    expect(searchDelayMs('ar', 'full')).toBe(300);
  });

  it('answers a query it already has without waiting', () => {
    expect(searchDelayMs('arijit', 'full', SEARCH_TIMINGS, true)).toBe(0);
  });

  it('counts characters, not UTF-16 units, so a short Tamil query is judged by what was typed', () => {
    expect(searchDelayMs('கா', 'full')).toBe(300);
    // One character outside the Basic Multilingual Plane is two UTF-16 units but still one letter.
    expect(searchDelayMs('𝄞', 'full')).toBeNull();
  });
});
