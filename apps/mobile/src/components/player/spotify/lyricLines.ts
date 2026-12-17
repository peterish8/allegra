/**
 * Which lyric line is being sung, for the stacked layout's lyrics card and full lyrics. Worklet-safe: the
 * player's position lives on the UI thread and the line is worked out there, so the list only re-renders when
 * the line actually changes.
 */
export type LineState = 'sung' | 'singing' | 'upcoming';

/** Lyrics with no timing (every line at 0): shown whole, all lit, nothing follows the song. */
export const isPlainLyrics = (timestamps: readonly number[]): boolean =>
  timestamps.length > 0 && timestamps.every(t => t === 0);

/** The line whose time has come and whose next line's has not; -1 before the first line or with no lines. */
/** Lines with words, timed (not all at 0): only these can follow the song, on the card or under the cover. */
export const hasTimedLyrics = (lines: readonly { timestamp: number; text: string }[]): boolean => {
  const shown = lines.filter(line => line.text.trim().length > 0);
  return shown.length > 0 && !isPlainLyrics(shown.map(line => line.timestamp));
};

export const activeLineAt = (timestamps: readonly number[], seconds: number): number => {
  'worklet';
  let left = 0;
  let right = timestamps.length - 1;
  let result = -1;
  while (left <= right) {
    const mid = Math.floor((left + right) / 2);
    if (timestamps[mid] <= seconds) {
      result = mid;
      left = mid + 1;
    } else {
      right = mid - 1;
    }
  }
  return result;
};

export const lineState = (index: number, active: number, plain: boolean): LineState => {
  if (plain) return 'sung';
  if (index === active) return 'singing';
  return index < active ? 'sung' : 'upcoming';
};

/** The time label under the progress line: m:ss, never negative. */
export const clockLabel = (seconds: number): string => {
  const s = Math.max(0, Math.floor(Number.isFinite(seconds) ? seconds : 0));
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;
};
