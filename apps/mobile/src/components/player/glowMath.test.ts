import { liftColor, MINI_BLOBS, oscillate, PLAYER_BLOBS, rgba, rotatedColorAt, shouldAdvanceGlow, toRgb } from './glowMath';

describe("Echo's glow maths", () => {
  it('oscillate follows min + (max - min) * ((sin(2π(p + phase)) + 1) / 2)', () => {
    expect(oscillate([0, 1, 0], 0)).toBeCloseTo(0.5);
    expect(oscillate([0, 1, 0], 0.25)).toBeCloseTo(1);
    expect(oscillate([0, 1, 0], 0.75)).toBeCloseTo(0);
    expect(oscillate([1, 0, 0.2], 0.05)).toBeCloseTo(0);
  });

  it('rotatedColorAt walks round the palette as progress goes 0 → 1', () => {
    const palette = [toRgb('#ff0000'), toRgb('#00ff00'), toRgb('#0000ff')];
    expect(rotatedColorAt(palette, 0, 0)).toEqual([255, 0, 0]);
    // A third of the way through, colour 0 has become colour 1.
    expect(rotatedColorAt(palette, 0, 1 / 3).map(Math.round)).toEqual([0, 255, 0]);
    // Halfway between entries it's an even mix.
    expect(rotatedColorAt(palette, 0, 1 / 6).map(Math.round)).toEqual([128, 128, 0]);
    // Index wraps like Kotlin's % size.
    expect(rotatedColorAt(palette, 4, 0)).toEqual([0, 255, 0]);
  });

  it('keeps Echo’s six player glows, and four livelier mini glows with one highlight', () => {
    expect(PLAYER_BLOBS).toHaveLength(6);
    expect(PLAYER_BLOBS.map(b => b.alphas)).toEqual([[0.85, 0.5], [0.8, 0.45], [0.75, 0.4], [0.7, 0.35], [0.65, 0.3], [0.6, 0.25]]);
    expect(MINI_BLOBS).toHaveLength(4);
    // Pools narrower than the bar, so its colour visibly moves, and one lifted toward white.
    for (const b of MINI_BLOBS) {
      // Every mini pool breathes: an animated radius range, never a fixed size.
      expect(typeof b.r).not.toBe('number');
      if (typeof b.r === 'number') continue;
      expect(b.r[0]).toBeLessThan(b.r[1]);
      expect(b.r[1]).toBeLessThanOrEqual(0.6);
    }
    expect(MINI_BLOBS.filter(b => (b.lift ?? 0) > 0)).toHaveLength(1);
    expect(liftColor([0, 100, 200], 0.5)).toEqual([127.5, 177.5, 227.5]);
    expect(liftColor([0, 100, 200], 0)).toEqual([0, 100, 200]);
    expect(rgba([10, 20, 30], 0.5)).toBe('rgba(10, 20, 30, 0.5)');
  });

  it('holds the glow still under Reduce Motion while leaving it rendered', () => {
    expect(shouldAdvanceGlow(true, true, true)).toBe(false);
    expect(shouldAdvanceGlow(true, true, false)).toBe(true);
    expect(shouldAdvanceGlow(false, true, false)).toBe(false);
  });
});
