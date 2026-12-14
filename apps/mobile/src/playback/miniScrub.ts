/**
 * The mini player's scrub, in plain numbers (1.41.0). Worklet-safe: the gesture calls these on the UI thread.
 */

/** The line's full (scrubbing) thickness, in dp. */
export const SCRUB_LINE = 6;
/** At rest the line is this share of its scrubbing thickness (6dp → 2.4dp); it grows to full under the finger. */
export const SCRUB_REST_SCALE = 0.4;

/**
 * After a seek, how far (seconds) the player's reported position may be from the target for the line to count it as
 * arrived. Until then the line holds the target, so a position event sent before the seek landed cannot pull it back.
 */
export const SEEK_SETTLE_S = 1.5;
/** How long the line holds a seek target before trusting the player again (buffering, a refused seek). */
export const SEEK_SETTLE_MAX_MS = 1500;

/** The player has caught up with a seek to `target` (a fraction): there is nothing more to hold. */
export const seekSettled = (target: number, position: number, duration: number): boolean => {
  'worklet';
  if (!(target >= 0) || !(duration > 0) || !Number.isFinite(duration)) return true;
  return Math.abs(position - target * duration) <= SEEK_SETTLE_S;
};

/**
 * The player itself has reported arriving at the seek target. The seek first writes the target into the shared
 * position at once (optimistic) and holds position events back while `seeking`; that write is the app's own guess,
 * not the player's, so it never confirms. Only a report after the hold that lands near the target does.
 */
export const seekConfirmed = (target: number, position: number, duration: number, seeking: boolean): boolean => {
  'worklet';
  if (!(target >= 0) || !(duration > 0) || !Number.isFinite(duration)) return true;
  if (seeking || position === target * duration) return false;
  return seekSettled(target, position, duration);
};

/**
 * The fraction the line draws: the finger while it is down (`held`), else a seek target still waiting for the
 * player (`pending`, until `pendingExpired`), else the song's own progress. -1 means "none" for held and pending.
 */
export const shownFraction = (held: number, pending: number, position: number, duration: number, pendingExpired: boolean): number => {
  'worklet';
  if (held >= 0) return held;
  if (pending >= 0 && !pendingExpired && !seekSettled(pending, position, duration)) return pending;
  if (!(duration > 0) || !Number.isFinite(duration) || !Number.isFinite(position)) return 0;
  return Math.max(0, Math.min(1, position / duration));
};

/**
 * Numbers each seek the line starts. A seek that ends (refused, or failed) may clear only the target it set itself:
 * by the time a slow refusal comes back, a newer seek may already be holding its own target.
 */
export const seekTokens = () => {
  let latest = 0;
  return {
    begin: (): number => ++latest,
    owns: (token: number): boolean => token === latest,
  };
};

/** Only a local song of known, finite length that is not loading can be scrubbed; a live stream cannot. */
export const canScrub = (duration: number, loading: boolean, hasSeek: boolean): boolean =>
  hasSeek && !loading && Number.isFinite(duration) && duration > 0;

/** A drag belongs to the song that was showing when it began: a skip mid-drag bumps the generation. */
export const gestureOwnsSong = (startGeneration: number, generation: number): boolean => {
  'worklet';
  return startGeneration === generation;
};

/** Where along the line a finger is, 0..1, from its x in the line's own frame. */
export const scrubFraction = (x: number, width: number): number => {
  'worklet';
  if (!(width > 0) || !Number.isFinite(x)) return 0;
  return Math.max(0, Math.min(1, x / width));
};

/**
 * How coarsely the seek band's spoken position follows the song. The position store ticks once a second and each tick
 * re-rendered the whole pill, for a number only TalkBack reads.
 */
export const SPOKEN_POSITION_STEP_S = 5;

/** The position as TalkBack speaks it: the start of the five-second step it is in, so it changes 1 time in 5 ticks. */
export const spokenPosition = (positionSec: number): number =>
  Number.isFinite(positionSec) && positionSec > 0 ? Math.floor(positionSec / SPOKEN_POSITION_STEP_S) * SPOKEN_POSITION_STEP_S : 0;

/** The second a fraction of the song is at; nothing to seek to without a known length. */
export const scrubSeconds = (fraction: number, duration: number): number | null =>
  Number.isFinite(duration) && duration > 0 ? Math.max(0, Math.min(duration, fraction * duration)) : null;
