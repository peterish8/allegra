/**
 * Keeps JavaScript's timers running for a moment while the app is in the background (Android).
 *
 * React Native holds every JS timer while the app is in the background unless a headless task is running
 * (`JavaTimerManager`). The player asks JavaScript for a radio top-up or a fresh stream link with the screen off, and
 * those requests waited on their timeouts until the app was opened. The native player starts this task for a few
 * seconds each time (`JsAwake.kt`); the task itself only waits, which is what keeps the timers going.
 */
import { AppRegistry, Platform } from 'react-native';

/** Same key as `JsAwake.TASK` in Kotlin. */
export const JS_AWAKE_TASK = 'JsAwake';

const MAX_AWAKE_MS = 60_000;

/** How long the task holds, from the native data (`{ ms }`), bounded. */
export function awakeMs(data: unknown): number {
  const ms = data && typeof data === 'object' ? (data as { ms?: unknown }).ms : undefined;
  return typeof ms === 'number' && Number.isFinite(ms) ? Math.min(MAX_AWAKE_MS, Math.max(0, ms)) : 0;
}

export function registerJsAwake(): void {
  if (Platform.OS !== 'android') return;
  AppRegistry.registerHeadlessTask(JS_AWAKE_TASK, () => async (data: unknown) => {
    const ms = awakeMs(data);
    if (ms > 0) await new Promise<void>(resolve => setTimeout(resolve, ms));
  });
}
