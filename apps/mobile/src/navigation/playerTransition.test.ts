import { SHEET_OVERPULL, cardSize, sheetTravelMs, miniContentOpacity, miniRideY, miniGlowOpacity, settleTarget, sheetProgressAt, sheetYForDrag } from './playerTransition';

describe('settleTarget', () => {
  it('lets a fast flick decide, whatever the distance', () => {
    expect(settleTarget(0.1, -1200, 600)).toBe('open');
    expect(settleTarget(0.9, 1200, 600)).toBe('closed');
  });

  it('goes where the finger was heading: past half opens, short of it closes', () => {
    expect(settleTarget(0.62, 0, 600)).toBe('open');
    expect(settleTarget(0.4, 0, 600)).toBe('closed');
  });

  it('adds a little momentum, so a slow upward drift tips a drag that stopped just short', () => {
    expect(settleTarget(0.45, -500, 600)).toBe('open');
    expect(settleTarget(0.55, 500, 600)).toBe('closed');
  });

  it('can be reversed midway: the same position settles either way depending on the last movement', () => {
    expect(settleTarget(0.5, -300, 600)).toBe('open');
    expect(settleTarget(0.5, 300, 600)).toBe('closed');
  });
});

describe('what fades when', () => {
  it('clears the mini player\'s text before the sheet rises over it', () => {
    expect(miniContentOpacity(0)).toBe(1);
    expect(miniContentOpacity(0.09)).toBeCloseTo(0.5, 5);
    expect(miniContentOpacity(0.18)).toBe(0);
    expect(miniContentOpacity(1)).toBe(0);
  });

  it('fades the mini player\'s glow out over the middle of the travel', () => {
    expect(miniGlowOpacity(0.3)).toBe(0);
    expect(miniGlowOpacity(0.34)).toBe(0);
    expect(miniGlowOpacity(0.53)).toBeCloseTo(0.5, 5);
    expect(miniGlowOpacity(0.75)).toBe(1);
  });
});

describe('the artwork card', () => {
  it('fits the screen\'s margins, never grows past 342 and shrinks on a short screen so it clears the controls', () => {
    expect(cardSize(360, 800, 100)).toBe(312);
    expect(cardSize(600, 1000, 100)).toBe(342);
    expect(cardSize(360, 520, 100)).toBe(160);
  });
});

// Regression (1.69.0): the sheet must track the finger 1:1 both ways at any speed, settle on release by position and
// velocity, turn around mid-flight, and end on exactly one mini player (the pill rode nothing and was drawn over a
// sheet still sliding above it at the end of every close).
describe('the sheet under a finger', () => {
  const restY = 600;

  it('follows the finger continuously in both directions, whatever the step size', () => {
    const grab = 0;
    let previous = sheetProgressAt(sheetYForDrag(grab, 0, restY), restY);
    expect(previous).toBe(1);
    // Down in uneven steps (slow, then a fast jump), then back up over the same path.
    const path = [3, 7, 20, 90, 260, 300, 420, 300, 120, 40, 5, 0];
    for (let i = 0; i < path.length; i++) {
      const p = sheetProgressAt(sheetYForDrag(grab, path[i], restY), restY);
      expect(p).toBeCloseTo(1 - path[i] / restY, 6);
      const goingDown = i === 0 || path[i] > path[i - 1];
      if (goingDown) expect(p).toBeLessThan(previous); else expect(p).toBeGreaterThan(previous);
      previous = p;
    }
  });

  it('carries on from where it was grabbed, so a grab mid-spring never jumps', () => {
    expect(sheetYForDrag(240, 0, restY)).toBe(240);
    expect(sheetYForDrag(240, -100, restY)).toBe(140);
    expect(sheetYForDrag(240, 100, restY)).toBe(340);
  });

  it('stops at the mini player and resists past the open edge instead of detaching', () => {
    expect(sheetYForDrag(500, 400, restY)).toBe(restY);
    const over = sheetYForDrag(0, -400, restY);
    expect(over).toBeLessThan(0);
    expect(over).toBeGreaterThan(-SHEET_OVERPULL);
    expect(Math.abs(sheetYForDrag(0, -40, restY))).toBeLessThan(40);
    expect(sheetProgressAt(over, restY)).toBe(1);
  });

  it('settles on release by position and velocity, including after a reversal', () => {
    // Dragged most of the way down, then pushed back up: the upward release reopens it.
    const y = sheetYForDrag(0, 420, restY);
    expect(settleTarget(sheetProgressAt(y, restY), 0, restY)).toBe('closed');
    expect(settleTarget(sheetProgressAt(sheetYForDrag(y, -40, restY), restY), -900, restY)).toBe('open');
    // A short, fast flick down closes; a slow short drag springs back open.
    expect(settleTarget(sheetProgressAt(sheetYForDrag(0, 30, restY), restY), 1200, restY)).toBe('closed');
    expect(settleTarget(sheetProgressAt(sheetYForDrag(0, 30, restY), restY), 100, restY)).toBe('open');
  });

  it('keeps the mini player on the sheet’s top edge at every point of the travel', () => {
    for (const p of [0, 0.02, 0.09, 0.18, 0.5, 0.9, 1]) {
      const sheetTop = restY * (1 - p);
      expect(restY + miniRideY(p, restY, false)).toBeCloseTo(sheetTop, 6);
    }
  });

  it('ends on one full-width mini player: in place, fully shown, the sheet gone under it', () => {
    expect(miniRideY(0, restY, false)).toBe(0);
    expect(miniContentOpacity(0)).toBe(1);
    expect(sheetProgressAt(restY, restY)).toBe(0);
    // Over the last 18% of a close the pill comes in, but it is riding the sheet, never parked under it.
    expect(miniContentOpacity(0.09)).toBeGreaterThan(0);
    expect(restY + miniRideY(0.09, restY, false)).toBeCloseTo(restY * 0.91, 6);
  });

  it('keeps the pill still under Reduce Motion, where the sheet fades instead of sliding', () => {
    expect(miniRideY(0.5, restY, true)).toBe(0);
    expect(miniRideY(0, restY, true)).toBe(0);
  });
});

// 1.74.0 (owner: "very simple easing, no complex animation, feel native"): the sheet opens and closes on one eased
// timing instead of a spring. A sheet already part of the way there takes part of the time.
describe('sheetTravelMs', () => {
  it('takes the full time for the whole trip', () => {
    expect(sheetTravelMs(800, 800, 320, 160)).toBe(320);
  });

  it('takes part of the time for part of the trip, never less than the shortest', () => {
    expect(sheetTravelMs(400, 800, 320, 160)).toBe(160);
    expect(sheetTravelMs(600, 800, 320, 160)).toBe(240);
    expect(sheetTravelMs(20, 800, 320, 160)).toBe(160);
  });

  it('is never more than the full time, and copes with a zero-height sheet', () => {
    expect(sheetTravelMs(2000, 800, 320, 160)).toBe(320);
    expect(sheetTravelMs(0, 0, 320, 160)).toBe(160);
  });
});
