import { ProviderHealth } from './providerHealth';

const breaker = { failureThreshold: 3, openMs: 1_000, maxOpenMs: 4_000 };

describe('ProviderHealth', () => {
  it('starts closed and lets requests through', () => {
    const h = new ProviderHealth(breaker);
    expect(h.state(0)).toBe('closed');
    expect(h.canRequest(0)).toBe(true);
  });

  it('opens after the threshold of consecutive failures, not before', () => {
    const h = new ProviderHealth(breaker);
    h.recordFailure(0);
    h.recordFailure(1);
    expect(h.canRequest(2)).toBe(true);
    h.recordFailure(2);
    expect(h.state(3)).toBe('open');
    expect(h.canRequest(3)).toBe(false);
  });

  it('a success in between resets the count', () => {
    const h = new ProviderHealth(breaker);
    h.recordFailure(0);
    h.recordFailure(1);
    h.recordSuccess(200, 2);
    h.recordFailure(3);
    h.recordFailure(4);
    expect(h.state(5)).toBe('closed');
  });

  it('after the open time lets exactly one probe through', () => {
    const h = new ProviderHealth(breaker);
    for (let i = 0; i < 3; i++) h.recordFailure(0);
    expect(h.state(1_000)).toBe('half-open');
    expect(h.canRequest(1_000)).toBe(true);
    h.beginRequest(1_000);
    expect(h.canRequest(1_001)).toBe(false);
  });

  it('a good probe closes it; a failed probe doubles the wait up to the cap', () => {
    const h = new ProviderHealth(breaker);
    for (let i = 0; i < 3; i++) h.recordFailure(0);
    h.recordFailure(1_000, h.beginRequest(1_000));
    expect(h.state(2_999)).toBe('open');
    expect(h.state(3_000)).toBe('half-open');
    h.recordFailure(3_000, h.beginRequest(3_000));
    expect(h.state(6_999)).toBe('open');
    h.recordFailure(7_000, h.beginRequest(7_000));
    // capped at 4 s
    expect(h.state(11_000)).toBe('half-open');
    h.beginRequest(11_000);
    h.recordSuccess(300, 11_000);
    expect(h.state(11_001)).toBe('closed');
    for (let i = 0; i < 3; i++) h.recordFailure(12_000);
    expect(h.state(12_999)).toBe('open');
    expect(h.state(13_000)).toBe('half-open');
  });

  it('a probe that ends without an answer frees the slot for the next one', () => {
    const h = new ProviderHealth(breaker);
    for (let i = 0; i < 3; i++) h.recordFailure(0);
    h.recordCancelled(h.beginRequest(1_000));
    expect(h.canRequest(1_001)).toBe(true);
  });

  it('only the probe changes half-open; a late failure of an older request does not', () => {
    const h = new ProviderHealth(breaker);
    for (let i = 0; i < 3; i++) h.recordFailure(0);
    const probe = h.beginRequest(1_000);
    expect(probe).toBe(true);
    expect(h.beginRequest(1_000)).toBe(false);
    h.recordFailure(1_200);
    expect(h.state(1_200)).toBe('half-open');
    expect(h.canRequest(1_200)).toBe(false);
    h.recordCancelled();
    expect(h.canRequest(1_200)).toBe(false);
    h.recordSuccess(200, 1_300);
    expect(h.state(1_300)).toBe('closed');
  });

  it('keeps a smoothed latency of successful answers', () => {
    const h = new ProviderHealth(breaker, 0.5);
    expect(h.snapshot(0).latencyMs).toBeNull();
    h.recordSuccess(100, 0);
    h.recordSuccess(300, 1);
    expect(h.snapshot(2).latencyMs).toBe(200);
  });
});
