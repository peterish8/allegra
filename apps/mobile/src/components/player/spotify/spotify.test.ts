jest.mock('react-native-reanimated', () => ({ Easing: { bezier: () => (t: number) => t, linear: (t: number) => t } }));

import { activeLineAt, clockLabel, hasTimedLyrics, isPlainLyrics, lineState } from './lyricLines';
import { MIN_COVER, spotifyGeometry } from './spotifyLayout';
import { spotifyRoom } from './spotifyRoom';
import { hexToHsl } from '../../allegra/palette';
import { SpotifyMetrics } from '../../../constants/spotifyPlayerTheme';

describe('the stacked player layout', () => {
  it('finds the line being sung, and none before the first', () => {
    const times = [0.5, 4, 8.2, 12];
    expect(activeLineAt(times, 0)).toBe(-1);
    expect(activeLineAt(times, 0.5)).toBe(0);
    expect(activeLineAt(times, 7.99)).toBe(1);
    expect(activeLineAt(times, 8.2)).toBe(2);
    expect(activeLineAt(times, 300)).toBe(3);
    expect(activeLineAt([], 3)).toBe(-1);
  });

  it('lights sung lines, the line being sung, and leaves the rest dark', () => {
    expect(lineState(1, 2, false)).toBe('sung');
    expect(lineState(2, 2, false)).toBe('singing');
    expect(lineState(3, 2, false)).toBe('upcoming');
    expect(lineState(0, -1, false)).toBe('upcoming');
  });

  it('shows untimed lyrics whole and lit', () => {
    expect(isPlainLyrics([0, 0, 0])).toBe(true);
    expect(isPlainLyrics([0, 2, 4])).toBe(false);
    expect(lineState(5, -1, true)).toBe('sung');
  });

  it('shows the live line only for timed lyrics with words', () => {
    expect(hasTimedLyrics([{ timestamp: 0, text: '' }, { timestamp: 3, text: 'Hello' }, { timestamp: 6, text: 'again' }])).toBe(true);
    expect(hasTimedLyrics([{ timestamp: 0, text: 'Hello' }, { timestamp: 0, text: 'again' }])).toBe(false);
    expect(hasTimedLyrics([{ timestamp: 4, text: '  ' }])).toBe(false);
    expect(hasTimedLyrics([])).toBe(false);
  });

  it('makes room for the live line by shrinking the cover, never the lyrics card', () => {
    const without = spotifyGeometry(360, 720, 24, 16);
    const withLine = spotifyGeometry(360, 720, 24, 16, true);
    expect(withLine.liveLine).toBe(true);
    expect(without.liveLine).toBe(false);
    expect(withLine.coverSize).toBeLessThan(without.coverSize);
    expect(withLine.coverTop + withLine.coverSize + SpotifyMetrics.belowCover + SpotifyMetrics.liveLine + SpotifyMetrics.minCard).toBeLessThanOrEqual(720 - 16);
  });

  it('writes times as minutes and seconds', () => {
    expect(clockLabel(0)).toBe('0:00');
    expect(clockLabel(65.9)).toBe('1:05');
    expect(clockLabel(-3)).toBe('0:00');
    expect(clockLabel(Number.NaN)).toBe('0:00');
  });

  it('gives a tall phone a cover as wide as the screen allows', () => {
    const g = spotifyGeometry(412, 915, 24, 24);
    expect(g.coverSize).toBe(412 - 2 * SpotifyMetrics.gutter);
    expect(g.coverLeft).toBe(SpotifyMetrics.gutter);
  });

  it('shrinks the cover on a short phone so the lyrics card still shows', () => {
    const height = 640;
    const g = spotifyGeometry(360, height, 24, 16);
    expect(g.coverSize).toBeLessThan(360 - 2 * SpotifyMetrics.gutter);
    expect(g.coverTop + g.coverSize + SpotifyMetrics.belowCover + SpotifyMetrics.minCard).toBeLessThanOrEqual(height - 16);
    expect(g.coverLeft).toBe(Math.round((360 - g.coverSize) / 2));
  });

  it('never makes the cover smaller than a readable size', () => {
    expect(spotifyGeometry(360, 420, 24, 16).coverSize).toBe(MIN_COVER);
  });

  it('keeps the lyrics colour mid-toned whatever the cover', () => {
    for (const cover of ['#ffffff', '#000000', '#ffe600', '#1a0b3d', '#ee6b5f', '#808080']) {
      const { light } = hexToHsl(spotifyRoom(cover).lyrics);
      expect(light).toBeGreaterThanOrEqual(0.35);
      expect(light).toBeLessThanOrEqual(0.47);
    }
  });

  it('keeps a grey cover grey', () => {
    expect(hexToHsl(spotifyRoom('#808080').lyrics).sat).toBeLessThan(0.08);
    expect(hexToHsl(spotifyRoom('#ee6b5f').lyrics).sat).toBeGreaterThanOrEqual(0.29);
  });

  it('fades the room into a dark floor', () => {
    const room = spotifyRoom('#ffe600');
    expect(hexToHsl(room.top).light).toBeLessThanOrEqual(0.35);
    expect(hexToHsl(room.middle).light).toBeLessThan(hexToHsl(room.top).light);
    expect(room.bottom).toBe('#121212');
  });
});
