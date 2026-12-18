/** Keep the completed state on screen before opening another Android activity.
 * The caller cancels this when the completed panel is hidden or the app loses focus.
 */
export const COMPLETION_DISPLAY_MS = 750;

export function scheduleCompletedInstall(canInstall: () => boolean, install: () => void): () => void {
  const timer = setTimeout(() => {
    if (canInstall()) install();
  }, COMPLETION_DISPLAY_MS);
  return () => clearTimeout(timer);
}
