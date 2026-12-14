/**
 * What the canvas layer's single video player does when the shown clip changes (CanvasVideoLayer.tsx).
 *
 * The player lives as long as the layer and is never swapped: a clip loads into it in place, and when the clip goes
 * away the video view unmounts first and the player lets go of the clip only after a pause, once the TextureView has
 * detached. Releasing or clearing a player whose surface is still attached closed the app on some phones (1.41.1).
 */
import type { CanvasArtwork } from '../services/canvas/types';

/** After the layer unmounts, how long the player outlives its view before it is released. */
export const PLAYER_RELEASE_DELAY_MS = 1000;
/** After a clip goes away, how long the (already detached) player keeps it before clearing it. */
export const SOURCE_CLEAR_DELAY_MS = 600;

export interface CanvasSource {
  uri: string;
  contentType: 'hls' | 'auto';
}

export type CanvasSourcePlan =
  | { kind: 'load'; source: CanvasSource }
  | { kind: 'clear'; afterMs: number };

export const canvasSourcePlan = (canvas: Pick<CanvasArtwork, 'url' | 'isHls'> | null): CanvasSourcePlan =>
  canvas
    ? { kind: 'load', source: { uri: canvas.url, contentType: canvas.isHls ? 'hls' : 'auto' } }
    : { kind: 'clear', afterMs: SOURCE_CLEAR_DELAY_MS };

/**
 * When a new clip may dissolve in over the cover. Starting points tuned by eye on one phone, not measured
 * figures: change them here.
 */
export const CANVAS_REVEAL = {
  /** Playback past the first frame before a moving clip shows (seconds): a stream's first frames can stall. */
  afterPlayedS: 0.25,
  /** How often the layer checks the clip's progress (ms). */
  pollMs: 80,
  /** With no light probe, never wait longer than this after the first frame (ms). */
  maxWaitMs: 1500,
  /** With the light probe, the longest a clip that stays dark (dark by design) is held back (ms). */
  maxDarkWaitMs: 2500,
};

export type CanvasRevealTimings = typeof CANVAS_REVEAL;

export interface CanvasRevealInput {
  /** Since the clip's first frame (ms). */
  waitedMs: number;
  /** The clip's pixel size is known, so the view will not resize under the fade. */
  sizeKnown: boolean;
  /** The song plays and motion is allowed, so the clip should be moving. */
  moving: boolean;
  /** How far the clip has played since its first frame (seconds). */
  playedS: number;
  /** A native probe reads the video surface (Now Playing on Android). */
  probe: boolean;
  /** The probe has seen light in this clip's picture. */
  lit: boolean;
}

/**
 * Whether the clip is ready to dissolve in. Without a probe: its size is known and, when moving, it has played a
 * little. With the probe, a moving clip must also have light in it, because a stream can draw black frames after its first-frame
 * event and dissolving into those reads as the cover fading to black. Either way it never waits past its limit.
 */
export const canvasRevealReady = (input: CanvasRevealInput, timings: CanvasRevealTimings = CANVAS_REVEAL): boolean => {
  // A paused clip (or Reduce Motion) holds one still frame, so there is no light to wait for: only its size.
  const watchLight = input.probe && input.moving;
  if (input.waitedMs >= (watchLight ? timings.maxDarkWaitMs : timings.maxWaitMs)) return true;
  if (!input.sizeKnown) return false;
  if (input.moving && input.playedS < timings.afterPlayedS) return false;
  return !watchLight || input.lit;
};
