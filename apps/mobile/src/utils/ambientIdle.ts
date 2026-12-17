/**
 * Ambient mode that turns itself on. Pure rules for when it may start, the
 * idle delay choices (Settings → Playback), the repeat button's cycle and the
 * small things the dark screen shows (the clock, the burn-in nudge).
 */

/** The delays Settings offers, in seconds. */
export const AMBIENT_IDLE_CHOICES = [15, 30, 60, 120] as const;
export type AmbientIdleSeconds = typeof AMBIENT_IDLE_CHOICES[number];
export const DEFAULT_AMBIENT_IDLE_SECONDS: AmbientIdleSeconds = 30;

/** A saved delay that is not one of the choices (damaged, or from a later version) reads as the default. */
export const normalizeAmbientIdleSeconds = (value: unknown): AmbientIdleSeconds =>
  AMBIENT_IDLE_CHOICES.find(choice => choice === value) ?? DEFAULT_AMBIENT_IDLE_SECONDS;

export const ambientIdleLabel = (seconds: AmbientIdleSeconds): string =>
  seconds < 60 ? `${seconds} s` : `${seconds / 60} min`;

export interface AutoAmbientState {
  /** Settings → Playback → Ambient mode when idle. */
  enabled: boolean;
  /** Now Playing is the screen in front. */
  focused: boolean;
  /** The app is in the foreground. */
  appActive: boolean;
  /** A song is playing (it starts only while music plays). */
  playing: boolean;
  /** Ambient mode is already on. */
  ambient: boolean;
  /** Something the listener is using is open: lyrics, Up next, a sheet, the cover search. */
  busy: boolean;
}

/** Whether the idle countdown may run right now. Any touch on Now Playing starts it again. */
export const canAutoAmbient = (s: AutoAmbientState): boolean =>
  s.enabled && s.focused && s.appActive && s.playing && !s.ambient && !s.busy;

export type AmbientRepeat = 'off' | 'all' | 'one';

/** The ambient repeat button: off → all → one → off. */
export const nextAmbientRepeat = (mode: AmbientRepeat): AmbientRepeat =>
  mode === 'off' ? 'all' : mode === 'all' ? 'one' : 'off';

export const ambientRepeatLabel = (mode: AmbientRepeat): string =>
  mode === 'one' ? 'Repeating this song' : mode === 'all' ? 'Repeating the queue' : 'Repeat off';

const twoDigits = (n: number): string => `${n < 10 ? '0' : ''}${n}`;

/** The clock in the phone's 12 or 24 hour style: "9:05" or "09:05" / "21:05". */
export const ambientClock = (date: Date, hour12: boolean): string => {
  const h = date.getHours();
  const hour = hour12 ? String(h % 12 === 0 ? 12 : h % 12) : twoDigits(h);
  return `${hour}:${twoDigits(date.getMinutes())}`;
};

/** How long until the clock next shows a new minute. */
export const msToNextMinute = (date: Date): number => 60000 - (date.getSeconds() * 1000 + date.getMilliseconds());

/**
 * Where the content sits for the given minute: a few points off centre, moving
 * in a slow loop, so the same pixels never stay lit for long on an OLED screen.
 */
const SHIFTS: readonly { x: number; y: number }[] = [
  { x: 0, y: 0 }, { x: 4, y: -3 }, { x: 6, y: 2 }, { x: 2, y: 5 },
  { x: -3, y: 4 }, { x: -6, y: 0 }, { x: -4, y: -4 }, { x: 1, y: -6 },
];
export const ambientShift = (step: number): { x: number; y: number } => ({
  ...SHIFTS[((Math.floor(step) % SHIFTS.length) + SHIFTS.length) % SHIFTS.length],
});

/** How long the leave prompt stays up after a tap before it tucks itself away. */
export const LEAVE_PROMPT_MS = 4500;
