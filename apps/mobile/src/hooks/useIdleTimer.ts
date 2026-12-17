import { useCallback, useEffect, useRef } from 'react';

/**
 * Calls `onIdle` once `delayMs` passes with no `restart()` while `armed`.
 * `restart` is stable and cheap (no state, no render), so it can run on every
 * touch: it clears the countdown and, while armed, starts it again. Becoming
 * armed starts it; becoming unarmed stops it.
 */
export const useIdleTimer = (armed: boolean, delayMs: number, onIdle: () => void): (() => void) => {
  const timer = useRef<ReturnType<typeof setTimeout> | null>(null);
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

  const restart = useCallback(() => {
    clear();
    if (!armedRef.current) return;
    timer.current = setTimeout(() => {
      timer.current = null;
      if (armedRef.current) onIdleRef.current();
    }, delayRef.current);
  }, [clear]);

  useEffect(() => {
    restart();
    return clear;
  }, [armed, delayMs, restart, clear]);

  return restart;
};
