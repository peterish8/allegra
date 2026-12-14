import * as fs from 'fs';
import * as path from 'path';
import { CANVAS_REVEAL, PLAYER_RELEASE_DELAY_MS, SOURCE_CLEAR_DELAY_MS, canvasRevealReady, canvasSourcePlan } from './canvasPlayerPlan';

// Owner report (1.41.0): tapping the Apple Music style's full canvas down to the card closed the app on some phones.
// expo-video's `useVideoPlayer(source)` releases the old player during render whenever the source changes, while the
// mounted VideoView still draws it into its TextureView; the tap set the source to null that way.
const layer = fs.readFileSync(path.join(__dirname, 'CanvasVideoLayer.tsx'), 'utf8');
const code = layer.replace(/\/\*[\s\S]*?\*\//g, '').replace(/\/\/.*$/gm, '');

describe('canvas video player lifetime', () => {
  it('never rebuilds the player from a changing source', () => {
    expect(code).not.toMatch(/useVideoPlayer\(/);
    expect(code).toMatch(/lib\.createVideoPlayer\(null\)/);
  });

  it('switches clips in place and clears a gone clip only after the view has unmounted', () => {
    expect(code).toMatch(/player\.replaceAsync\(plan\.source\)/);
    expect(code).toMatch(/player\.replaceAsync\(null\)/);
    expect(code).toMatch(/if \(!canvas\) return null;/);
  });

  it('releases the player only after its view has gone, and survives a dev re-mount', () => {
    expect(code).toMatch(/setTimeout\(\(\) => \{[\s\S]*?p\?\.release\(\);[\s\S]*?\}, PLAYER_RELEASE_DELAY_MS\)/);
    expect(code).toMatch(/if \(releaseTimer\.current\) clearTimeout\(releaseTimer\.current\);/);
    expect(PLAYER_RELEASE_DELAY_MS).toBeGreaterThan(SOURCE_CLEAR_DELAY_MS);
  });

  it('keeps the canvas silent and out of the media session', () => {
    expect(code).toMatch(/p\.muted = true;/);
    expect(code).toMatch(/p\.audioMixingMode = 'mixWithOthers';/);
    expect(code).toMatch(/p\.showNowPlayingNotification = false;/);
  });
});

describe('canvasSourcePlan', () => {
  it('loads a clip with its stream type', () => {
    expect(canvasSourcePlan({ url: 'https://a/clip.m3u8', isHls: true })).toEqual({ kind: 'load', source: { uri: 'https://a/clip.m3u8', contentType: 'hls' } });
    expect(canvasSourcePlan({ url: 'https://a/clip.mp4', isHls: false })).toEqual({ kind: 'load', source: { uri: 'https://a/clip.mp4', contentType: 'auto' } });
  });

  it('clears a gone clip after a pause, never at once', () => {
    expect(canvasSourcePlan(null)).toEqual({ kind: 'clear', afterMs: SOURCE_CLEAR_DELAY_MS });
    expect(SOURCE_CLEAR_DELAY_MS).toBeGreaterThan(0);
  });
});

// Owner report (1.74.0): opening Now Playing, the cover faded to black for a moment before the canvas came in. A
// stream's first decoded frames can be black after its first-frame event, so with the light probe (the native wash
// reading the video surface) the reveal also waits until the picture actually has light in it.
describe('canvasRevealReady', () => {
  const base = { waitedMs: 0, sizeKnown: true, moving: true, playedS: 1, probe: false, lit: false };

  it('waits for the clip to have its size and to play a little, as before', () => {
    expect(canvasRevealReady({ ...base, sizeKnown: false })).toBe(false);
    expect(canvasRevealReady({ ...base, playedS: CANVAS_REVEAL.afterPlayedS / 2 })).toBe(false);
    expect(canvasRevealReady({ ...base, playedS: CANVAS_REVEAL.afterPlayedS })).toBe(true);
  });

  it('shows a paused or still clip once its size is known', () => {
    expect(canvasRevealReady({ ...base, moving: false, playedS: 0 })).toBe(true);
  });

  it('with the light probe, holds a moving clip that is still black', () => {
    expect(canvasRevealReady({ ...base, probe: true, lit: false })).toBe(false);
    expect(canvasRevealReady({ ...base, probe: true, lit: true })).toBe(true);
    expect(canvasRevealReady({ ...base, probe: true, lit: true, playedS: 0 })).toBe(false);
  });

  it('a paused or Reduce Motion clip does not wait for light', () => {
    expect(canvasRevealReady({ ...base, probe: true, lit: false, moving: false, playedS: 0 })).toBe(true);
    expect(canvasRevealReady({ ...base, probe: true, sizeKnown: false, moving: false, waitedMs: CANVAS_REVEAL.maxWaitMs })).toBe(true);
  });

  it('never waits forever: a clip dark by design still shows', () => {
    expect(canvasRevealReady({ ...base, sizeKnown: false, waitedMs: CANVAS_REVEAL.maxWaitMs })).toBe(true);
    expect(canvasRevealReady({ ...base, probe: true, waitedMs: CANVAS_REVEAL.maxWaitMs })).toBe(false);
    expect(canvasRevealReady({ ...base, probe: true, waitedMs: CANVAS_REVEAL.maxDarkWaitMs })).toBe(true);
    expect(CANVAS_REVEAL.maxDarkWaitMs).toBeGreaterThan(CANVAS_REVEAL.maxWaitMs);
  });

  it('takes its timings as settings', () => {
    const quick = { ...CANVAS_REVEAL, afterPlayedS: 0, maxDarkWaitMs: 100 };
    expect(canvasRevealReady({ ...base, playedS: 0 }, quick)).toBe(true);
    expect(canvasRevealReady({ ...base, probe: true, waitedMs: 100 }, quick)).toBe(true);
  });
});

describe('the canvas layer and the light probe', () => {
  const background = fs.readFileSync(path.join(__dirname, 'NowPlayingBackground.tsx'), 'utf8');
  const wash = fs.readFileSync(path.join(__dirname, 'player', 'NativeCanvasWash.tsx'), 'utf8');

  it('decides the reveal with canvasRevealReady', () => {
    expect(code).toMatch(/canvasRevealReady\(/);
    expect(code).not.toMatch(/REVEAL_MAX_MS|REVEAL_AFTER_S/);
  });

  it('asks the probe to watch only after the new clip has drawn its first frame', () => {
    expect(code).toMatch(/onAwaitLight\?\.\(firstFrame && canvas \? canvas\.url : null\)/);
    // The first frame is remembered per clip, so the old clip's frame never arms the new clip's probe.
    expect(code).toMatch(/const firstFrame = !!canvas && firstFrameUrl === canvas\.url;/);
  });

  it('wires the probe in Now Playing and reports which clip lit up', () => {
    expect(background).toMatch(/watchKey=\{/);
    expect(background).toMatch(/onLit=\{/);
    expect(background).toMatch(/litUrl=\{/);
    expect(wash).toMatch(/onLit/);
    expect(wash).toMatch(/watchKey/);
  });
});
