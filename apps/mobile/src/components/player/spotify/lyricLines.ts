/**
 * Which lyric line is being sung, for the stacked layout's lyrics card and full lyrics. Worklet-safe: the
 * player's position lives on the UI thread and the line is worked out there, so the list only re-renders when
 * the line actually changes.
 */
export type LineState = 'sung' | 'singing' | 'upcoming';

/** Lyrics with no timing (every line at 0): shown whole, all lit, nothing follows the song. */
export const isPlainLyrics = (timestamps: readonly number[]): boolean =>
  timestamps.length > 0 && timestamps.every(t => t === 0);

/** A lyric line as the player has it: its start (seconds), its words and, from word-synced sources, word times. */
export interface TimedLine {
  timestamp: number;
  text: string;
  words?: readonly { start: number }[];
}

/**
 * When a line starts. Some word-synced sources leave the line's own time at 0 and time only its words; the first
 * word's start is then the line's start, as the regular lyrics view reads it.
 */
export const lineStart = (line: TimedLine): number => {
  if (line.timestamp > 0) return line.timestamp;
  const first = line.words?.[0]?.start;
  return typeof first === 'number' && Number.isFinite(first) && first > 0 ? first : line.timestamp;
};

/** Lines with words, timed (not all at 0): only these can follow the song, on the card or under the cover. */
export const hasTimedLyrics = (lines: readonly TimedLine[]): boolean => {
  const shown = lines.filter(line => line.text.trim().length > 0);
  return shown.length > 0 && !isPlainLyrics(shown.map(lineStart));
};

/** The line whose time has come and whose next line's has not; -1 before the first line or with no lines. */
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
