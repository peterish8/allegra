import {
  SCRUB_LINE, SCRUB_REST_SCALE, SEEK_SETTLE_S, canScrub, gestureOwnsSong, scrubFraction, scrubSeconds, seekConfirmed, seekSettled, seekTokens, shownFraction,
  spokenPosition,
} from './miniScrub';

describe('mini player scrub (1.41.0)', () => {
  it('follows the finger along the line and never leaves it', () => {
    expect(scrubFraction(50, 200)).toBe(0.25);
    expect(scrubFraction(-20, 200)).toBe(0);
    expect(scrubFraction(260, 200)).toBe(1);
  });

  it('is safe before the line is measured', () => {
    expect(scrubFraction(10, 0)).toBe(0);
    expect(scrubFraction(Number.NaN, 200)).toBe(0);
  });

  it('seeks to the matching second, and not at all without a known length', () => {
    expect(scrubSeconds(0.5, 200)).toBe(100);
    expect(scrubSeconds(1.2, 200)).toBe(200);
    expect(scrubSeconds(0.5, 0)).toBeNull();
    expect(scrubSeconds(0.5, Number.NaN)).toBeNull();
  });

  it('rests thin and thickens under the finger', () => {
    expect(SCRUB_REST_SCALE).toBeGreaterThan(0);
    expect(SCRUB_REST_SCALE).toBeLessThan(1);
    // 1.74.0 (owner's reference): a 2 to 3dp line at rest on the card's bottom edge.
    expect(SCRUB_LINE * SCRUB_REST_SCALE).toBeGreaterThanOrEqual(2);
    expect(SCRUB_LINE * SCRUB_REST_SCALE).toBeLessThanOrEqual(3);
  });
});

describe('the position TalkBack speaks on the seek band', () => {
  it('holds still between five-second steps, so the pill re-renders once in five ticks', () => {
    const spoken = [10, 11, 12, 13, 14, 15, 16].map(spokenPosition);
    expect(spoken).toEqual([10, 10, 10, 10, 10, 15, 15]);
    expect(new Set([0, 1, 2, 3, 4].map(spokenPosition)).size).toBe(1);
  });

  it('is never ahead of the song and is safe before a position is known', () => {
    expect(spokenPosition(14.99)).toBeLessThanOrEqual(14.99);
    expect(spokenPosition(-3)).toBe(0);
    expect(spokenPosition(Number.NaN)).toBe(0);
  });
});

// 1.74.0: the line under the finger, the seek it commits, and the moments after it.
describe('what the scrub line shows', () => {
  it('follows the finger while it is down, whatever the song reports', () => {
    expect(shownFraction(0.8, -1, 10, 100, false)).toBe(0.8);
    expect(shownFraction(0, 0.5, 10, 100, false)).toBe(0);
  });

  it('holds the seek target until the player catches up, so a late position event cannot pull it back', () => {
    // Just released at 60%: the player still reports the old 10s.
    expect(shownFraction(-1, 0.6, 10, 100, false)).toBe(0.6);
    // The player has arrived.
    expect(seekSettled(0.6, 60.4, 100)).toBe(true);
    expect(seekSettled(0.6, 10, 100)).toBe(false);
    expect(seekSettled(0.6, 60 + SEEK_SETTLE_S + 0.5, 100)).toBe(false);
    // Waited long enough (buffering, a seek the player refused): the line trusts the player again.
    expect(shownFraction(-1, 0.6, 10, 100, true)).toBeCloseTo(0.1, 6);
  });

  it('shows the song’s own progress at rest, clamped, and nothing before a length is known', () => {
    expect(shownFraction(-1, -1, 25, 100, false)).toBe(0.25);
    expect(shownFraction(-1, -1, 120, 100, false)).toBe(1);
    expect(shownFraction(-1, -1, -3, 100, false)).toBe(0);
    expect(shownFraction(-1, -1, 25, 0, false)).toBe(0);
    expect(shownFraction(-1, -1, 25, Number.NaN, false)).toBe(0);
  });

  it('does not take the seek\'s own optimistic write, or anything during the hold, as the player arriving', () => {
    expect(seekConfirmed(0.6, 60, 100, false)).toBe(false);
    expect(seekConfirmed(0.6, 60.4, 100, true)).toBe(false);
    expect(seekConfirmed(0.6, 60.4, 100, false)).toBe(true);
    expect(seekConfirmed(0.6, 10, 100, false)).toBe(false);
    expect(seekConfirmed(-1, 10, 100, true)).toBe(true);
  });

  it('counts a seek as settled when there is nothing to wait for', () => {
    expect(seekSettled(0.5, 3, 0)).toBe(true);
    expect(seekSettled(-1, 3, 100)).toBe(true);
  });

  it('reaches both ends of the song', () => {
    expect(scrubSeconds(scrubFraction(-40, 300), 200)).toBe(0);
    expect(scrubSeconds(scrubFraction(340, 300), 200)).toBe(200);
  });
});

describe('when the line can be scrubbed', () => {
  it('needs a known length and a song that is not loading', () => {
    expect(canScrub(200, false, true)).toBe(true);
    expect(canScrub(0, false, true)).toBe(false);
    expect(canScrub(Number.NaN, false, true)).toBe(false);
    expect(canScrub(Number.POSITIVE_INFINITY, false, true)).toBe(false);
    expect(canScrub(200, true, true)).toBe(false);
    // A remote (Connect) player or one with no seek handler.
    expect(canScrub(200, false, false)).toBe(false);
  });

  it('never lets a drag begun on one song seek the next', () => {
    expect(gestureOwnsSong(3, 3)).toBe(true);
    expect(gestureOwnsSong(3, 4)).toBe(false);
  });
});

describe('seek ownership', () => {
  it('lets a refused seek clear its own target only while it is the latest', () => {
    const seeks = seekTokens();
    const first = seeks.begin();
    expect(seeks.owns(first)).toBe(true);
    const second = seeks.begin();
    // The first seek is refused after the second started: it must leave the second's target alone.
    expect(seeks.owns(first)).toBe(false);
    expect(seeks.owns(second)).toBe(true);
  });

  it('keeps separate counts for separate lines', () => {
    const a = seekTokens();
    const b = seekTokens();
    const token = a.begin();
    b.begin();
    b.begin();
    expect(a.owns(token)).toBe(true);
  });
});
