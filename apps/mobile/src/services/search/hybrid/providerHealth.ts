/**
 * A circuit breaker per provider. After `failureThreshold` failures in a row the provider is skipped for
 * `openMs`; then one probe request goes through. A good probe closes the breaker, a failed one doubles the
 * wait (capped at `maxOpenMs`). Empty answers are answers, not failures: only errors and timeouts count.
 * Also keeps a smoothed latency of good answers for traces.
 */
import type { BreakerTimings } from './config';

export type BreakerState = 'closed' | 'open' | 'half-open';

export interface HealthSnapshot {
  state: BreakerState;
  consecutiveFailures: number;
  /** Exponentially smoothed latency of successful requests; null before the first. */
  latencyMs: number | null;
  /** When an open breaker next lets a probe through. */
  retryAt: number | null;
}

export class ProviderHealth {
  private readonly timings: BreakerTimings;
  private readonly alpha: number;
  private failures = 0;
  private trips = 0;
  private openUntil: number | null = null;
  private probing = false;
  private latency: number | null = null;

  constructor(timings: BreakerTimings, latencySmoothing = 0.3) {
    this.timings = timings;
    this.alpha = latencySmoothing;
  }

  state(now: number): BreakerState {
    if (this.openUntil === null) return 'closed';
    return now < this.openUntil ? 'open' : 'half-open';
  }

  canRequest(now: number): boolean {
    const state = this.state(now);
    if (state === 'closed') return true;
    if (state === 'open') return false;
    return !this.probing;
  }

  /**
   * Marks a request as started. In half-open it takes the one probe slot and returns true; pass that back to
   * recordFailure or recordCancelled so only the probe itself decides what half-open does next.
   */
  beginRequest(now: number): boolean {
    if (this.state(now) !== 'half-open' || this.probing) return false;
    this.probing = true;
    return true;
  }

  recordSuccess(latencyMs: number, _now: number): void {
    this.failures = 0;
    this.trips = 0;
    this.openUntil = null;
    this.probing = false;
    if (Number.isFinite(latencyMs) && latencyMs >= 0) {
      this.latency = this.latency === null ? latencyMs : this.latency + this.alpha * (latencyMs - this.latency);
    }
  }

  /**
   * A failed request. A failed probe opens the breaker again for longer; a failure of a request started before
   * the breaker opened only counts, so a late answer can't stretch the wait or take the probe's place.
   */
  recordFailure(now: number, probe = false): void {
    if (probe) this.probing = false;
    this.failures += 1;
    const trip = probe || (this.openUntil === null && this.failures >= this.timings.failureThreshold);
    if (trip) {
      this.trips += 1;
      const wait = Math.min(this.timings.maxOpenMs, this.timings.openMs * 2 ** (this.trips - 1));
      this.openUntil = now + wait;
    }
  }

  /** A request that was cancelled says nothing about the provider; a cancelled probe frees the probe slot. */
  recordCancelled(probe = false): void {
    if (probe) this.probing = false;
  }

  snapshot(now: number): HealthSnapshot {
    const state = this.state(now);
    return {
      state,
      consecutiveFailures: this.failures,
      latencyMs: this.latency === null ? null : Math.round(this.latency),
      retryAt: state === 'open' ? this.openUntil : null,
    };
  }
}
