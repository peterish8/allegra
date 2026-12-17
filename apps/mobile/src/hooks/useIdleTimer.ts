import { useCallback, useEffect, useMemo, useRef } from 'react';

export interface IdleTimer {
  /** A finger came down: stop counting until it lifts. */
  hold: () => void;
  /** The finger lifted (or anything else counts as use): count again from zero. */
  restart: () => void;
}

/**
 * Calls `onIdle` once `delayMs` passes untouched while `armed`. `hold` and
 * `restart` are stable and cheap (no state, no render), so they can run on
 * every touch. A held finger never counts as idle. Becoming armed starts the
 * count (unless a finger is down); becoming unarmed stops it.
 */
export const useIdleTimer = (armed: boolean, delayMs: number, onIdle: () => void): IdleTimer => {
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);
  const held = useRef(false);
  const armedRef = useRef(armed);
  armedRef.current = armed;
  const delayRef = useRef(delayMs);
  delayRef.current = delayMs;
  const onIdleRef = useRef(onIdle);
  onIdleRef.current = onIdle;

  const clear = useCallback(() => {
    if (timer.current) {
      clearTimeout(timer.current);
      timer.current = null;
    }
  }, []);

  const start = useCallback(() => {
    clear();
    if (!armedRef.current || held.current) return;
    timer.current = setTimeout(() => {
      timer.current = null;
      if (armedRef.current) onIdleRef.current();
    }, delayRef.current);
  }, [clear]);

  const hold = useCallback(() => {
    held.current = true;
    clear();
  }, [clear]);
  const restart = useCallback(() => {
    held.current = false;
    start();
  }, [start]);

  useEffect(() => {
    start();
    return clear;
  }, [armed, delayMs, start, clear]);

  return useMemo(() => ({ hold, restart }), [hold, restart]);
};
